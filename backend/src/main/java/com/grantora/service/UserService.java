package com.grantora.service;

import com.grantora.entity.District;
import com.grantora.entity.DistrictOfficerAssignment;
import com.grantora.entity.State;
import com.grantora.entity.User;
import com.grantora.entity.Role;
import com.grantora.repository.DistrictOfficerAssignmentRepository;
import com.grantora.repository.DistrictRepository;
import com.grantora.repository.StateRepository;
import com.grantora.repository.UserRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

@Service
@Transactional
public class UserService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuditService auditService;
    private StateRepository stateRepository;
    private DistrictRepository districtRepository;
    private DistrictOfficerAssignmentRepository assignmentRepository;
    private GeoMasterService geoMasterService;

    public UserService(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            AuditService auditService) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.auditService = auditService;
    }

    @Autowired(required = false)
    public void setGeoDependencies(
            StateRepository stateRepository,
            DistrictRepository districtRepository,
            DistrictOfficerAssignmentRepository assignmentRepository,
            GeoMasterService geoMasterService) {
        this.stateRepository = stateRepository;
        this.districtRepository = districtRepository;
        this.assignmentRepository = assignmentRepository;
        this.geoMasterService = geoMasterService;
    }

    public List<User> getAllUsers() {
        return userRepository.findAll();
    }

    public User getUserById(Long id) {
        return userRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found: " + id));
    }

    public User createUser(User user) {
        if (user.getEmail() == null || user.getEmail().isBlank()
                || user.getFullName() == null || user.getFullName().isBlank()
                || user.getPassword() == null || user.getPassword().length() < 8
                || user.getRole() == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Name, email, role, and a password of at least eight characters are required");
        }

        String normalizedEmail = user.getEmail().trim().toLowerCase();
        if (userRepository.existsByEmail(normalizedEmail)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "Email already registered: " + normalizedEmail);
        }

        user.setEmail(normalizedEmail);
        user.setFullName(user.getFullName().trim());
        if (user.getPhone() != null) {
            user.setPhone(user.getPhone().trim());
        }

        validateOfficerJurisdiction(user);

        user.setPassword(passwordEncoder.encode(user.getPassword()));

        if (user.getActive() == null) {
            user.setActive(true);
        }

        User createdUser = userRepository.save(user);
        syncDistrictOfficerAssignment(createdUser);

        auditService.recordAudit(
                "USER_CREATED",
                "ADMIN_MANAGEMENT",
                "User",
                createdUser.getId(),
                "Created user: " + createdUser.getEmail() + " (" + createdUser.getRole()
                        + (createdUser.getOfficerLevel() != null ? "/" + createdUser.getOfficerLevel() : "") + ")");

        return createdUser;
    }

    public User updateUser(Long id, User updatedUser) {
        User existingUser = getUserById(id);

        String newEmail = updatedUser.getEmail() != null ? updatedUser.getEmail().trim().toLowerCase() : null;
        if (newEmail == null || newEmail.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Email is required");
        }

        if (!existingUser.getEmail().equalsIgnoreCase(newEmail) && userRepository.existsByEmail(newEmail)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "Email already registered: " + newEmail);
        }

        existingUser.setFullName(updatedUser.getFullName() != null ? updatedUser.getFullName().trim() : existingUser.getFullName());
        existingUser.setEmail(newEmail);
        existingUser.setPhone(updatedUser.getPhone() != null ? updatedUser.getPhone().trim() : null);
        if (updatedUser.getRole() != null) {
            existingUser.setRole(updatedUser.getRole());
        } else if (existingUser.getRole() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "User role is required");
        }
        if (updatedUser.getActive() != null) {
            existingUser.setActive(updatedUser.getActive());
        }
        existingUser.setOfficerLevel(updatedUser.getOfficerLevel());
        existingUser.setJurisdictionState(updatedUser.getJurisdictionState());
        existingUser.setJurisdictionDistrict(updatedUser.getJurisdictionDistrict());
        existingUser.setJurisdictionStateId(updatedUser.getJurisdictionStateId());
        existingUser.setJurisdictionDistrictId(updatedUser.getJurisdictionDistrictId());

        validateOfficerJurisdiction(existingUser);

        User savedUser = userRepository.save(existingUser);
        syncDistrictOfficerAssignment(savedUser);

        auditService.recordAudit(
                "USER_UPDATED",
                "ADMIN_MANAGEMENT",
                "User",
                savedUser.getId(),
                "Updated user: " + savedUser.getEmail() + " (" + savedUser.getRole()
                        + (savedUser.getOfficerLevel() != null ? "/" + savedUser.getOfficerLevel() : "") + ")");

        return savedUser;
    }

    public void deleteUser(Long id) {
        User user = getUserById(id);
        userRepository.delete(user);

        auditService.recordAudit(
                "USER_DELETED",
                "ADMIN_MANAGEMENT",
                "User",
                id,
                "Deleted user: " + user.getEmail());
    }

    private void validateOfficerJurisdiction(User user) {
        if (user.getRole() != Role.OFFICER) {
            user.setOfficerLevel(null);
            user.setJurisdictionState(null);
            user.setJurisdictionDistrict(null);
            user.setJurisdictionStateEntity(null);
            user.setJurisdictionDistrictEntity(null);
            return;
        }

        String level = user.getOfficerLevel() != null
                ? user.getOfficerLevel().trim().toUpperCase(Locale.ROOT)
                : null;
        user.setOfficerLevel(level);

        if (level == null
                || !List.of("FIELD", "DISTRICT", "FINANCE").contains(level)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Officer level must be FIELD, DISTRICT, or FINANCE");
        }

        State resolvedState = null;
        if (user.getJurisdictionStateId() != null && stateRepository != null) {
            resolvedState = stateRepository.findById(user.getJurisdictionStateId())
                    .orElseThrow(() -> new ResponseStatusException(
                            HttpStatus.BAD_REQUEST, "Selected jurisdiction state was not found"));
            user.setJurisdictionStateEntity(resolvedState);
            user.setJurisdictionState(resolvedState.getName());
        } else if (user.getJurisdictionState() != null && !user.getJurisdictionState().isBlank() && geoMasterService != null) {
            resolvedState = geoMasterService.findStateByNameOrCode(user.getJurisdictionState()).orElse(null);
            if (resolvedState != null) {
                user.setJurisdictionStateEntity(resolvedState);
                user.setJurisdictionState(resolvedState.getName());
            }
        }

        if ("FINANCE".equals(level)) {
            if (user.getJurisdictionState() == null || user.getJurisdictionState().isBlank()) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "Officer jurisdiction state is required");
            }
            user.setJurisdictionDistrict(null);
            user.setJurisdictionDistrictEntity(null);
            return;
        }

        if (user.getJurisdictionDistrictId() != null && districtRepository != null) {
            District resolvedDistrict = districtRepository.findByIdWithState(user.getJurisdictionDistrictId())
                    .orElseThrow(() -> new ResponseStatusException(
                            HttpStatus.BAD_REQUEST, "Selected jurisdiction district was not found"));
            if (resolvedState != null && !Objects.equals(resolvedDistrict.getState().getId(), resolvedState.getId())) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST, "Selected district does not belong to the selected state");
            }
            user.setJurisdictionStateEntity(resolvedDistrict.getState());
            user.setJurisdictionDistrictEntity(resolvedDistrict);
            user.setJurisdictionState(resolvedDistrict.getState().getName());
            user.setJurisdictionDistrict(resolvedDistrict.getName());
            return;
        }

        if (user.getJurisdictionState() == null
                || user.getJurisdictionState().isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Officer jurisdiction state is required");
        }

        if (user.getJurisdictionDistrict() == null
                || user.getJurisdictionDistrict().isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Field and district officers require a district");
        }

        if (resolvedState != null && geoMasterService != null) {
            District resolvedDistrict = geoMasterService
                    .findDistrictByStateAndName(resolvedState, user.getJurisdictionDistrict())
                    .orElse(null);
            if (resolvedDistrict != null) {
                user.setJurisdictionDistrictEntity(resolvedDistrict);
                user.setJurisdictionDistrict(resolvedDistrict.getName());
            }
        }
    }

    private void syncDistrictOfficerAssignment(User user) {
        if (assignmentRepository == null || user.getRole() != Role.OFFICER) {
            return;
        }
        String level = user.getOfficerLevel();
        if (!"FIELD".equals(level) && !"DISTRICT".equals(level)) {
            return;
        }
        District district = user.getJurisdictionDistrictEntity();
        if (district == null) {
            return;
        }
        DistrictOfficerAssignment assignment = assignmentRepository
                .findByDistrict_IdAndOfficer_IdAndOfficerLevel(district.getId(), user.getId(), level)
                .orElseGet(DistrictOfficerAssignment::new);
        assignment.setDistrict(district);
        assignment.setOfficer(user);
        assignment.setOfficerLevel(level);
        assignment.setActive(Boolean.TRUE.equals(user.getActive()));
        if (assignment.getAssignedAt() == null) {
            assignment.setAssignedAt(LocalDateTime.now());
        }
        assignmentRepository.save(assignment);
    }
}

package com.grantora.service;

import com.grantora.dto.RegisterRequest;
import com.grantora.dto.LoginRequest;
import com.grantora.entity.Beneficiary;
import com.grantora.entity.District;
import com.grantora.entity.Role;
import com.grantora.entity.State;
import com.grantora.entity.User;
import com.grantora.repository.BeneficiaryRepository;
import com.grantora.repository.DistrictRepository;
import com.grantora.repository.UserRepository;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.Locale;
import java.util.Map;
import java.util.Objects;

@Service
public class AuthService {

    private final UserRepository userRepository;
    private final JwtService jwtService;
    private BeneficiaryRepository beneficiaryRepository;
    private DistrictRepository districtRepository;
    private BeneficiaryEmailService beneficiaryEmailService;

    private final BCryptPasswordEncoder passwordEncoder =
            new BCryptPasswordEncoder();

    public AuthService(
            UserRepository userRepository,
            JwtService jwtService) {

        this.userRepository = userRepository;
        this.jwtService = jwtService;
    }

    @Autowired(required = false)
    public void setGeoDependencies(
            BeneficiaryRepository beneficiaryRepository,
            DistrictRepository districtRepository) {
        this.beneficiaryRepository = beneficiaryRepository;
        this.districtRepository = districtRepository;
    }

    @Autowired(required = false)
    public void setBeneficiaryEmailService(BeneficiaryEmailService beneficiaryEmailService) {
        this.beneficiaryEmailService = beneficiaryEmailService;
    }

    // Registration
    @Transactional
    public User register(RegisterRequest request) {

        if (request.getRole() != null && !request.getRole().isBlank()) {
            String requestedRole = request.getRole().trim();
            if (!Role.BENEFICIARY.name().equalsIgnoreCase(requestedRole)) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "Self-registration is only permitted for the BENEFICIARY role. Officer and Administrator accounts must be created by an Administrator.");
            }
        }

        if (userRepository.existsByEmail(request.getEmail().trim().toLowerCase())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Email already registered");
        }

        District resolvedDistrict = resolveRegistrationDistrict(request);

        User user = new User();

        user.setFullName(request.getFullName().trim());
        user.setEmail(request.getEmail().trim().toLowerCase());
        user.setPhone(request.getPhone() != null ? request.getPhone().trim() : null);

        user.setPassword(
                passwordEncoder.encode(request.getPassword()));

        user.setRole(Role.BENEFICIARY);
        user.setActive(true);

        User savedUser = userRepository.save(user);

        Beneficiary savedBeneficiary = null;
        if (resolvedDistrict != null && beneficiaryRepository != null) {
            Beneficiary beneficiary = new Beneficiary();
            beneficiary.setUser(savedUser);
            beneficiary.setStateEntity(resolvedDistrict.getState());
            beneficiary.setDistrictEntity(resolvedDistrict);
            beneficiary.setState(resolvedDistrict.getState().getName());
            beneficiary.setDistrict(resolvedDistrict.getName());
            savedBeneficiary = beneficiaryRepository.save(beneficiary);
        }

        if (beneficiaryEmailService != null) {
            beneficiaryEmailService.sendWelcomeEmail(savedUser, savedBeneficiary);
        }

        return savedUser;
    }

    private District resolveRegistrationDistrict(RegisterRequest request) {
        if (request.getDistrictId() == null) {
            return null;
        }
        if (districtRepository == null) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE, "Geographical master data is not initialized.");
        }
        District district = districtRepository.findByIdWithState(request.getDistrictId())
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.BAD_REQUEST, "Selected district was not found."));
        State state = district.getState();
        if (!Boolean.TRUE.equals(district.getActive()) || !Boolean.TRUE.equals(state.getActive())) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Selected state or district is currently inactive.");
        }
        if (request.getStateId() != null && !Objects.equals(state.getId(), request.getStateId())) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Selected district does not belong to the selected state.");
        }
        return district;
    }

    // Login
    public Map<String, Object> login(LoginRequest request) {

        String email = request.getEmail().trim().toLowerCase();

        User user = userRepository.findByEmail(email)
                .orElseThrow(() ->
                        new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid email or password"));

        if (user.getPassword() == null || !passwordEncoder.matches(
                request.getPassword(),
                user.getPassword())) {

            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid email or password");
        }

        if (!Boolean.TRUE.equals(user.getActive())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Account is inactive");
        }

        validateSelectedRole(request.getRole(), user);

        String token = jwtService.generateToken(user);

        java.util.Map<String, Object> response = new java.util.HashMap<>();
        response.put("message", "Login successful");
        response.put("token", token);
        response.put("userId", user.getId());
        response.put("fullName", user.getFullName());
        response.put("email", user.getEmail());
        response.put("role", user.getRole().name());
        if (user.getOfficerLevel() != null) {
            response.put("officerLevel", user.getOfficerLevel());
        }
        if (user.getJurisdictionState() != null) {
            response.put("jurisdictionState", user.getJurisdictionState());
        }
        if (user.getJurisdictionDistrict() != null) {
            response.put("jurisdictionDistrict", user.getJurisdictionDistrict());
        }

        return response;
    }

    private void validateSelectedRole(String requestedRole, User user) {
        if (requestedRole == null) {
            return;
        }
        if (requestedRole.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Role selection is required");
        }

        String normalizedRole = requestedRole.trim().toUpperCase(Locale.ROOT);
        String officerLevel = user.getOfficerLevel() == null
                ? ""
                : user.getOfficerLevel().trim().toUpperCase(Locale.ROOT);

        boolean matches = switch (normalizedRole) {
            case "ADMIN" -> user.getRole() == Role.ADMIN;
            case "BENEFICIARY" -> user.getRole() == Role.BENEFICIARY;
            case "FIELD_OFFICER" -> user.getRole() == Role.OFFICER && "FIELD".equals(officerLevel);
            case "DISTRICT_OFFICER" -> user.getRole() == Role.OFFICER && "DISTRICT".equals(officerLevel);
            case "FINANCE_OFFICER" -> user.getRole() == Role.OFFICER && "FINANCE".equals(officerLevel);
            case "STATE_OFFICER" -> user.getRole() == Role.OFFICER && "STATE".equals(officerLevel);
            default -> throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid role selection. Choose ADMIN, BENEFICIARY, FIELD_OFFICER, DISTRICT_OFFICER, FINANCE_OFFICER, or STATE_OFFICER.");
        };

        if (!matches) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Selected role does not match your account role.");
        }
    }
}

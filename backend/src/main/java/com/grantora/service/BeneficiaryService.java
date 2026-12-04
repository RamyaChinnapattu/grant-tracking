
package com.grantora.service;

import com.grantora.dto.BeneficiaryRequest;
import com.grantora.dto.BeneficiaryResponse;
import com.grantora.entity.Beneficiary;
import com.grantora.entity.District;
import com.grantora.entity.Role;
import com.grantora.entity.State;
import com.grantora.entity.User;
import com.grantora.repository.BeneficiaryRepository;
import com.grantora.repository.DistrictRepository;
import com.grantora.repository.UserRepository;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Objects;

@Service
@Transactional
public class BeneficiaryService {

    private final BeneficiaryRepository beneficiaryRepository;
    private final UserRepository userRepository;
    private DistrictRepository districtRepository;
    private GeoMasterService geoMasterService;

    public BeneficiaryService(
            BeneficiaryRepository beneficiaryRepository,
            UserRepository userRepository) {
        this.beneficiaryRepository = beneficiaryRepository;
        this.userRepository = userRepository;
    }

    @Autowired(required = false)
    public void setGeoDependencies(
            DistrictRepository districtRepository,
            GeoMasterService geoMasterService) {
        this.districtRepository = districtRepository;
        this.geoMasterService = geoMasterService;
    }

    private User getUserByEmail(String email) {
        return userRepository.findByEmail(email)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Authenticated user account not found."));
    }

    private User getBeneficiaryUser(String email) {
        User user = getUserByEmail(email);
        if (user.getRole() != Role.BENEFICIARY) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN, "Only beneficiary accounts can manage beneficiary profiles.");
        }
        return user;
    }

    private BeneficiaryResponse toResponse(Beneficiary beneficiary) {
        User user = beneficiary.getUser();
        State stateEntity = beneficiary.getStateEntity();
        District districtEntity = beneficiary.getDistrictEntity();

        return new BeneficiaryResponse(
                beneficiary.getId(),
                user.getId(),
                user.getFullName(),
                user.getEmail(),
                user.getPhone(),
                beneficiary.getDateOfBirth(),
                beneficiary.getAnnualIncome(),
                beneficiary.getAddress(),
                stateEntity != null ? stateEntity.getName() : beneficiary.getState(),
                districtEntity != null ? districtEntity.getName() : beneficiary.getDistrict(),
                beneficiary.getCategory(),
                stateEntity != null ? stateEntity.getId() : null,
                districtEntity != null ? districtEntity.getId() : null,
                districtEntity != null ? districtEntity.getCode() : null
        );
    }

    public List<BeneficiaryResponse> getAllBeneficiaries() {
        return beneficiaryRepository.findAll()
                .stream()
                .map(this::toResponse)
                .toList();
    }

    public BeneficiaryResponse getMyProfile(String email) {
        User user = getBeneficiaryUser(email);
        return beneficiaryRepository.findByUser_Id(user.getId())
                .map(this::toResponse)
                .orElseGet(() -> new BeneficiaryResponse(
                        null,
                        user.getId(),
                        user.getFullName(),
                        user.getEmail(),
                        user.getPhone(),
                        null,
                        null,
                        null,
                        null,
                        null,
                        null));
    }

    public BeneficiaryResponse createMyProfile(
            String email,
            BeneficiaryRequest request) {

        User user = userRepository.findByEmailForUpdate(email)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Authenticated user account not found."));
        if (user.getRole() != Role.BENEFICIARY) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN, "Only beneficiary accounts can manage beneficiary profiles.");
        }

        Beneficiary existing = beneficiaryRepository.findByUser_Id(user.getId()).orElse(null);
        if (existing != null) {
            applyRequest(existing, request);
            return toResponse(beneficiaryRepository.save(existing));
        }

        Beneficiary beneficiary = new Beneficiary();
        beneficiary.setUser(user);
        applyRequest(beneficiary, request);

        return toResponse(beneficiaryRepository.save(beneficiary));
    }

    public BeneficiaryResponse updateMyProfile(
            String email,
            BeneficiaryRequest request) {

        User user = getBeneficiaryUser(email);

        Beneficiary beneficiary = beneficiaryRepository
                .findByUser_Id(user.getId())
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Beneficiary profile is not initialized."));

        applyRequest(beneficiary, request);

        return toResponse(beneficiaryRepository.save(beneficiary));
    }

    private void applyRequest(
            Beneficiary beneficiary,
            BeneficiaryRequest request) {

        beneficiary.setDateOfBirth(request.dateOfBirth());
        beneficiary.setAnnualIncome(request.annualIncome());
        beneficiary.setAddress(request.address());
        applyGeographicalLocation(beneficiary, request);
        beneficiary.setCategory(request.category());
        if (request.phone() != null) {
            beneficiary.getUser().setPhone(request.phone().trim());
        }
        if (request.fullName() != null && !request.fullName().isBlank()) {
            beneficiary.getUser().setFullName(request.fullName().trim());
        }
    }

    private void applyGeographicalLocation(Beneficiary beneficiary, BeneficiaryRequest request) {
        if (request.districtId() != null && districtRepository != null) {
            District district = districtRepository.findByIdWithState(request.districtId())
                    .orElseThrow(() -> new ResponseStatusException(
                            HttpStatus.BAD_REQUEST, "Selected district was not found."));
            State state = district.getState();
            if (!Boolean.TRUE.equals(district.getActive()) || !Boolean.TRUE.equals(state.getActive())) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST, "Selected state or district is currently inactive.");
            }
            if (request.stateId() != null && !Objects.equals(state.getId(), request.stateId())) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST, "Selected district does not belong to the selected state.");
            }
            beneficiary.setStateEntity(state);
            beneficiary.setDistrictEntity(district);
            beneficiary.setState(state.getName());
            beneficiary.setDistrict(district.getName());
            return;
        }

        beneficiary.setState(request.state());
        beneficiary.setDistrict(request.district());

        if (geoMasterService != null && request.state() != null && !request.state().isBlank()) {
            State matchedState = geoMasterService.findStateByNameOrCode(request.state()).orElse(null);
            beneficiary.setStateEntity(matchedState);
            if (matchedState != null && request.district() != null && !request.district().isBlank()) {
                District matchedDistrict = geoMasterService.findDistrictByStateAndName(matchedState, request.district()).orElse(null);
                beneficiary.setDistrictEntity(matchedDistrict);
                if (matchedDistrict != null) {
                    beneficiary.setState(matchedState.getName());
                    beneficiary.setDistrict(matchedDistrict.getName());
                }
            } else {
                beneficiary.setDistrictEntity(null);
            }
        }
    }

    public BeneficiaryResponse getBeneficiaryById(Long id) {
        Beneficiary beneficiary = beneficiaryRepository.findById(id)
                .orElseThrow(() ->
                        new RuntimeException("Beneficiary not found: " + id));

        return toResponse(beneficiary);
    }

    public void deleteBeneficiary(Long id) {
        Beneficiary beneficiary = beneficiaryRepository.findById(id)
                .orElseThrow(() ->
                        new RuntimeException("Beneficiary not found: " + id));

        beneficiaryRepository.delete(beneficiary);
    }
}

package com.grantora.service;

import com.grantora.dto.RegisterRequest;
import com.grantora.dto.VerificationDecisionRequest;
import com.grantora.entity.*;
import com.grantora.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class GeoRoutingAndWorkflowTest {

    private GrantApplicationRepository applicationRepository;
    private UserRepository userRepository;
    private ApplicationVerificationRepository historyRepository;
    private ApplicationDocumentRepository documentRepository;
    private VerificationRoutingRuleRepository routingRules;
    private DistrictOfficerAssignmentRepository assignmentRepository;
    private VerificationWorkflowService workflow;

    private State karnataka;
    private District udupi;
    private Beneficiary beneficiary;
    private GrantApplication application;

    @BeforeEach
    void setUp() throws Exception {
        applicationRepository = mock(GrantApplicationRepository.class);
        userRepository = mock(UserRepository.class);
        historyRepository = mock(ApplicationVerificationRepository.class);
        documentRepository = mock(ApplicationDocumentRepository.class);
        routingRules = mock(VerificationRoutingRuleRepository.class);
        assignmentRepository = mock(DistrictOfficerAssignmentRepository.class);

        workflow = new VerificationWorkflowService(
                applicationRepository,
                userRepository,
                historyRepository,
                documentRepository,
                routingRules);
        workflow.setDistrictOfficerAssignments(assignmentRepository);

        karnataka = new State();
        setId(karnataka, 29L);
        karnataka.setCode("KA");
        karnataka.setName("Karnataka");
        karnataka.setType(StateType.STATE);
        karnataka.setActive(true);

        udupi = new District();
        setId(udupi, 2901L);
        udupi.setState(karnataka);
        udupi.setCode("KA-UDUP");
        udupi.setName("Udupi");
        udupi.setActive(true);

        User beneficiaryUser = new User();
        setId(beneficiaryUser, 1L);
        beneficiaryUser.setRole(Role.BENEFICIARY);
        beneficiaryUser.setEmail("beneficiary.udupi@test.local");
        beneficiaryUser.setFullName("Udupi Citizen");
        beneficiaryUser.setActive(true);

        beneficiary = new Beneficiary();
        setId(beneficiary, 50L);
        beneficiary.setUser(beneficiaryUser);
        beneficiary.setStateEntity(karnataka);
        beneficiary.setDistrictEntity(udupi);
        beneficiary.setState("Karnataka");
        beneficiary.setDistrict("Udupi");

        Scheme scheme = new Scheme();
        setId(scheme, 5L);
        scheme.setSchemeName("Skill Grant");

        application = new GrantApplication();
        setId(application, 200L);
        application.setBeneficiary(beneficiary);
        application.setState(karnataka);
        application.setDistrict(udupi);
        application.setScheme(scheme);
        application.setRequestedAmount(new BigDecimal("25000.00"));
        application.setStatus(GrantApplicationStatus.DRAFT);

        when(userRepository.findByEmail("beneficiary.udupi@test.local")).thenReturn(Optional.of(beneficiaryUser));
        when(applicationRepository.save(any(GrantApplication.class))).thenAnswer(inv -> inv.getArgument(0));
        when(applicationRepository.findByIdForUpdate(200L)).thenReturn(Optional.of(application));
        when(historyRepository.save(any(ApplicationVerification.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    void registrationWithDistrictIdCreatesLinkedBeneficiaryProfile() throws Exception {
        UserRepository authUserRepo = mock(UserRepository.class);
        JwtService jwtService = mock(JwtService.class);
        BeneficiaryRepository beneficiaryRepo = mock(BeneficiaryRepository.class);
        DistrictRepository districtRepo = mock(DistrictRepository.class);

        AuthService authService = new AuthService(authUserRepo, jwtService);
        authService.setGeoDependencies(beneficiaryRepo, districtRepo);

        when(authUserRepo.existsByEmail("new.udupi@test.local")).thenReturn(false);
        when(districtRepo.findByIdWithState(2901L)).thenReturn(Optional.of(udupi));
        when(authUserRepo.save(any(User.class))).thenAnswer(inv -> {
            User u = inv.getArgument(0);
            try {
                setId(u, 999L);
            } catch (Exception ignored) {}
            return u;
        });

        RegisterRequest req = new RegisterRequest("New Citizen", "new.udupi@test.local", "StrongPass1!", "9876543210");
        req.setStateId(29L);
        req.setDistrictId(2901L);

        authService.register(req);

        verify(beneficiaryRepo).save(argThat(b ->
                b.getDistrictEntity() != null
                        && b.getDistrictEntity().getId().equals(2901L)
                        && "KA-UDUP".equals(b.getDistrictEntity().getCode())
                        && "Udupi".equals(b.getDistrict())
                        && "Karnataka".equals(b.getState())));
    }

    @Test
    void missingOfficerPlacesApplicationInAdminUnassignedQueueAndAutoRoutesWhenAssigned() throws Exception {
        when(assignmentRepository.findActiveByDistrictIdAndLevel(2901L, "FIELD")).thenReturn(List.of());
        when(userRepository.findAll()).thenReturn(List.of());

        GrantApplication submitted = workflow.submit(application, "beneficiary.udupi@test.local");

        assertEquals(GrantApplicationStatus.READY_FOR_VERIFICATION, submitted.getStatus());
        assertEquals(VerificationStage.FIELD, submitted.getWorkflowStage());
        assertNull(submitted.getAssignedOfficer(), "Missing Field Officer should place app in unassigned queue");

        User admin = new User();
        setId(admin, 99L);
        admin.setRole(Role.ADMIN);
        admin.setEmail("admin@test.local");
        admin.setActive(true);
        when(userRepository.findByEmail("admin@test.local")).thenReturn(Optional.of(admin));
        when(applicationRepository.findAllByOrderByIdDesc()).thenReturn(List.of(submitted));

        List<GrantApplication> unassigned = workflow.getUnassignedQueue("admin@test.local", true);
        assertEquals(1, unassigned.size());
        assertEquals(200L, unassigned.get(0).getId());

        // Now assign a Field Officer to Udupi via DistrictOfficerAssignment
        User udupiFieldOfficer = new User();
        setId(udupiFieldOfficer, 301L);
        udupiFieldOfficer.setRole(Role.OFFICER);
        udupiFieldOfficer.setOfficerLevel("FIELD");
        udupiFieldOfficer.setJurisdictionStateEntity(karnataka);
        udupiFieldOfficer.setJurisdictionDistrictEntity(udupi);
        udupiFieldOfficer.setJurisdictionState("Karnataka");
        udupiFieldOfficer.setJurisdictionDistrict("Udupi");
        udupiFieldOfficer.setActive(true);

        DistrictOfficerAssignment assignment = new DistrictOfficerAssignment();
        assignment.setDistrict(udupi);
        assignment.setOfficer(udupiFieldOfficer);
        assignment.setOfficerLevel("FIELD");
        assignment.setActive(true);

        when(assignmentRepository.findActiveByDistrictIdAndLevel(2901L, "FIELD"))
                .thenReturn(List.of(assignment));

        List<GrantApplication> routed = workflow.autoRouteUnassigned(2901L, "admin@test.local", true);
        assertEquals(1, routed.size());
        assertEquals(udupiFieldOfficer, routed.get(0).getAssignedOfficer());
    }

    @Test
    void multiDistrictAssignedOfficerCanReviewAndAdvanceToDistrictAndFinance() throws Exception {
        User multiDistrictFieldOfficer = new User();
        setId(multiDistrictFieldOfficer, 401L);
        multiDistrictFieldOfficer.setRole(Role.OFFICER);
        multiDistrictFieldOfficer.setOfficerLevel("FIELD");
        multiDistrictFieldOfficer.setEmail("field.coastal@test.local");
        multiDistrictFieldOfficer.setActive(true);
        // Primary jurisdiction is Dakshina Kannada, also assigned to Udupi via DistrictOfficerAssignment
        multiDistrictFieldOfficer.setJurisdictionState("Karnataka");
        multiDistrictFieldOfficer.setJurisdictionDistrict("Dakshina Kannada");

        User udupiDistrictOfficer = new User();
        setId(udupiDistrictOfficer, 402L);
        udupiDistrictOfficer.setRole(Role.OFFICER);
        udupiDistrictOfficer.setOfficerLevel("DISTRICT");
        udupiDistrictOfficer.setJurisdictionStateEntity(karnataka);
        udupiDistrictOfficer.setJurisdictionDistrictEntity(udupi);
        udupiDistrictOfficer.setEmail("district.udupi@test.local");
        udupiDistrictOfficer.setActive(true);

        User kaFinanceOfficer = new User();
        setId(kaFinanceOfficer, 403L);
        kaFinanceOfficer.setRole(Role.OFFICER);
        kaFinanceOfficer.setOfficerLevel("FINANCE");
        kaFinanceOfficer.setJurisdictionStateEntity(karnataka);
        kaFinanceOfficer.setJurisdictionState("Karnataka");
        kaFinanceOfficer.setEmail("finance.ka@test.local");
        kaFinanceOfficer.setActive(true);

        DistrictOfficerAssignment fieldAssignment = new DistrictOfficerAssignment();
        fieldAssignment.setDistrict(udupi);
        fieldAssignment.setOfficer(multiDistrictFieldOfficer);
        fieldAssignment.setOfficerLevel("FIELD");
        fieldAssignment.setActive(true);

        when(assignmentRepository.findActiveByDistrictIdAndLevel(2901L, "FIELD"))
                .thenReturn(List.of(fieldAssignment));
        when(assignmentRepository.existsByDistrict_IdAndOfficer_IdAndOfficerLevelAndActiveTrue(
                2901L, 401L, "FIELD")).thenReturn(true);
        when(assignmentRepository.findActiveByDistrictIdAndLevel(2901L, "DISTRICT"))
                .thenReturn(List.of());
        when(userRepository.findAll()).thenReturn(List.of(udupiDistrictOfficer, kaFinanceOfficer));
        when(userRepository.findByEmail("field.coastal@test.local")).thenReturn(Optional.of(multiDistrictFieldOfficer));
        when(userRepository.findByEmail("district.udupi@test.local")).thenReturn(Optional.of(udupiDistrictOfficer));
        when(userRepository.findByEmail("finance.ka@test.local")).thenReturn(Optional.of(kaFinanceOfficer));
        when(documentRepository.countByApplication_Id(200L)).thenReturn(1L);

        workflow.submit(application, "beneficiary.udupi@test.local");
        assertEquals(multiDistrictFieldOfficer, application.getAssignedOfficer());

        workflow.decide(
                200L,
                "field.coastal@test.local",
                false,
                new VerificationDecisionRequest(
                        VerificationDecision.VERIFIED, "Verified in field", true, true, true, true));
        assertEquals(VerificationStage.DISTRICT, application.getWorkflowStage());
        assertEquals(udupiDistrictOfficer, application.getAssignedOfficer());

        workflow.decide(
                200L,
                "district.udupi@test.local",
                false,
                new VerificationDecisionRequest(
                        VerificationDecision.APPROVED, "District approved", false, false, false, false));
        assertEquals(VerificationStage.FINANCE, application.getWorkflowStage());
        assertEquals(kaFinanceOfficer, application.getAssignedOfficer());
    }

    private void setId(Object entity, Long id) throws Exception {
        Field f = entity.getClass().getDeclaredField("id");
        f.setAccessible(true);
        f.set(entity, id);
    }
}

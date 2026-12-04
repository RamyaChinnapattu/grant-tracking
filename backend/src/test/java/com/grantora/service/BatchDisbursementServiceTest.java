package com.grantora.service;

import com.grantora.controller.DisbursementController;
import com.grantora.dto.*;
import com.grantora.entity.*;
import com.grantora.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class BatchDisbursementServiceTest {

    private DisbursementPlanRepository planRepository;
    private DisbursementInstallmentRepository installmentRepository;
    private DisbursementMilestoneRepository milestoneRepository;
    private MilestoneComplianceRepository complianceRepository;
    private DisbursementReminderConfigRepository reminderConfigRepository;
    private GrantApplicationRepository applicationRepository;
    private SchemeRepository schemeRepository;
    private UserRepository userRepository;
    private WorkflowAutomationService workflowAutomationService;

    private DisbursementReleaseBatchRepository batchRepository;
    private DisbursementBatchItemRepository batchItemRepository;
    private DisbursementReleaseTransactionRepository transactionRepository;
    private ApplicationDocumentRepository applicationDocumentRepository;
    private GrantUtilizationRepository utilizationRepository;

    private DisbursementService disbursementService;
    private BatchDisbursementService batchDisbursementService;

    private User adminUser;
    private User fieldOfficerUser;
    private User financeKarnataka;
    private User financeMaharashtra;
    private User beneficiaryUser;
    private Beneficiary beneficiary;
    private Scheme scheme;
    private GrantApplication application;
    private DisbursementPlan plan;
    private DisbursementInstallment stage1;
    private DisbursementInstallment stage2;
    private DisbursementInstallment stage3;

    private final Map<Long, DisbursementPlan> planStore = new LinkedHashMap<>();
    private final Map<Long, DisbursementInstallment> instStore = new LinkedHashMap<>();
    private final Map<Long, DisbursementReleaseBatch> batchStore = new LinkedHashMap<>();
    private final List<DisbursementReleaseTransaction> txStore = new ArrayList<>();
    private long nextBatchId = 100L;
    private long nextItemId = 500L;
    private long nextTxId = 900L;

    @BeforeEach
    void setUp() {
        planRepository = mock(DisbursementPlanRepository.class);
        installmentRepository = mock(DisbursementInstallmentRepository.class);
        milestoneRepository = mock(DisbursementMilestoneRepository.class);
        complianceRepository = mock(MilestoneComplianceRepository.class);
        reminderConfigRepository = mock(DisbursementReminderConfigRepository.class);
        applicationRepository = mock(GrantApplicationRepository.class);
        schemeRepository = mock(SchemeRepository.class);
        userRepository = mock(UserRepository.class);
        workflowAutomationService = mock(WorkflowAutomationService.class);

        batchRepository = mock(DisbursementReleaseBatchRepository.class);
        batchItemRepository = mock(DisbursementBatchItemRepository.class);
        transactionRepository = mock(DisbursementReleaseTransactionRepository.class);
        applicationDocumentRepository = mock(ApplicationDocumentRepository.class);
        utilizationRepository = mock(GrantUtilizationRepository.class);

        batchDisbursementService = new BatchDisbursementService(
                planRepository,
                installmentRepository,
                batchRepository,
                batchItemRepository,
                transactionRepository,
                applicationDocumentRepository,
                userRepository,
                workflowAutomationService);
        batchDisbursementService.setUtilizationRepository(utilizationRepository);

        disbursementService = new DisbursementService(
                planRepository,
                installmentRepository,
                milestoneRepository,
                complianceRepository,
                reminderConfigRepository,
                applicationRepository,
                schemeRepository,
                userRepository,
                workflowAutomationService);
        disbursementService.setBatchDisbursementService(batchDisbursementService);
        disbursementService.setBatchItemRepository(batchItemRepository);

        adminUser = new User();
        adminUser.setId(1L);
        adminUser.setEmail("admin@grantora.gov");
        adminUser.setFullName("Admin User");
        adminUser.setRole(Role.ADMIN);
        adminUser.setActive(true);

        fieldOfficerUser = new User();
        fieldOfficerUser.setId(2L);
        fieldOfficerUser.setEmail("field@grantora.gov");
        fieldOfficerUser.setFullName("Field Officer");
        fieldOfficerUser.setRole(Role.OFFICER);
        fieldOfficerUser.setOfficerLevel("FIELD");
        fieldOfficerUser.setJurisdictionState("Karnataka");
        fieldOfficerUser.setActive(true);

        financeKarnataka = new User();
        financeKarnataka.setId(3L);
        financeKarnataka.setEmail("finance.ka@grantora.gov");
        financeKarnataka.setFullName("Finance Officer KA");
        financeKarnataka.setRole(Role.OFFICER);
        financeKarnataka.setOfficerLevel("FINANCE");
        financeKarnataka.setJurisdictionState("Karnataka");
        financeKarnataka.setJurisdictionStateId(11L);
        financeKarnataka.setActive(true);

        financeMaharashtra = new User();
        financeMaharashtra.setId(4L);
        financeMaharashtra.setEmail("finance.mh@grantora.gov");
        financeMaharashtra.setFullName("Finance Officer MH");
        financeMaharashtra.setRole(Role.OFFICER);
        financeMaharashtra.setOfficerLevel("FINANCE");
        financeMaharashtra.setJurisdictionState("Maharashtra");
        financeMaharashtra.setJurisdictionStateId(21L);
        financeMaharashtra.setActive(true);

        beneficiaryUser = new User();
        beneficiaryUser.setId(5L);
        beneficiaryUser.setEmail("ben@grantora.gov");
        beneficiaryUser.setFullName("Ananya Rao");
        beneficiaryUser.setRole(Role.BENEFICIARY);
        beneficiaryUser.setActive(true);

        when(userRepository.findByEmail("admin@grantora.gov")).thenReturn(Optional.of(adminUser));
        when(userRepository.findByEmail("field@grantora.gov")).thenReturn(Optional.of(fieldOfficerUser));
        when(userRepository.findByEmail("finance.ka@grantora.gov")).thenReturn(Optional.of(financeKarnataka));
        when(userRepository.findByEmail("finance.mh@grantora.gov")).thenReturn(Optional.of(financeMaharashtra));
        when(userRepository.findByEmail("ben@grantora.gov")).thenReturn(Optional.of(beneficiaryUser));

        beneficiary = new Beneficiary();
        beneficiary.setId(20L);
        beneficiary.setUser(beneficiaryUser);
        beneficiary.setState("Karnataka");
        beneficiary.setDistrict("Udupi");

        scheme = new Scheme();
        scheme.setId(30L);
        scheme.setSchemeName("Agri Equipment Subsidy");
        scheme.setDepartment("Agriculture");
        scheme.setAllocatedFunds(new BigDecimal("1000000.00"));
        scheme.setMaximumGrantAmount(new BigDecimal("200000.00"));

        application = new GrantApplication();
        ReflectionTestUtils.setField(application, "id", 40L);
        application.setBeneficiary(beneficiary);
        application.setScheme(scheme);
        application.setStatus(GrantApplicationStatus.APPROVED);
        application.setRequestedAmount(new BigDecimal("100000.00"));

        plan = new DisbursementPlan();
        plan.setId(1L);
        plan.setApplication(application);
        plan.setScheme(scheme);
        plan.setTotalApprovedAmount(new BigDecimal("100000.00"));
        plan.setTotalDisbursedAmount(BigDecimal.ZERO);
        plan.setPlanStatus(DisbursementPlanStatus.ACTIVE);
        plan.setCreatedBy(adminUser);

        stage1 = buildInstallment(101L, 1, "Stage 1 - Advance", new BigDecimal("40.00"), new BigDecimal("40000.00"), LocalDate.now().plusDays(1));
        stage2 = buildInstallment(102L, 2, "Stage 2 - Progress", new BigDecimal("30.00"), new BigDecimal("30000.00"), LocalDate.now().plusDays(15));
        stage3 = buildInstallment(103L, 3, "Stage 3 - Final", new BigDecimal("30.00"), new BigDecimal("30000.00"), LocalDate.now().plusDays(30));
        plan.setInstallments(new ArrayList<>(List.of(stage1, stage2, stage3)));

        planStore.put(plan.getId(), plan);
        instStore.put(stage1.getId(), stage1);
        instStore.put(stage2.getId(), stage2);
        instStore.put(stage3.getId(), stage3);

        wireRepositories();
    }

    private DisbursementInstallment buildInstallment(
            Long id, int number, String title, BigDecimal pct, BigDecimal amt, LocalDate releaseDate) {
        DisbursementInstallment inst = new DisbursementInstallment();
        inst.setId(id);
        inst.setPlan(plan);
        inst.setInstallmentNumber(number);
        inst.setTitle(title);
        inst.setPercentage(pct);
        inst.setAmount(amt);
        inst.setPlannedReleaseDate(releaseDate);
        inst.setStatus(InstallmentStatus.PLANNED);
        inst.setExpenditureReportRequired(false);
        return inst;
    }

    private void wireRepositories() {
        when(planRepository.findById(anyLong())).thenAnswer(inv -> Optional.ofNullable(planStore.get(inv.<Long>getArgument(0))));
        when(planRepository.findAllByOrderByCreatedAtDesc()).thenAnswer(inv -> new ArrayList<>(planStore.values()));
        when(planRepository.save(any(DisbursementPlan.class))).thenAnswer(inv -> {
            DisbursementPlan p = inv.getArgument(0);
            planStore.put(p.getId(), p);
            return p;
        });

        when(installmentRepository.findByIdForUpdate(anyLong())).thenAnswer(inv -> Optional.ofNullable(instStore.get(inv.<Long>getArgument(0))));
        when(installmentRepository.findById(anyLong())).thenAnswer(inv -> Optional.ofNullable(instStore.get(inv.<Long>getArgument(0))));
        when(installmentRepository.save(any(DisbursementInstallment.class))).thenAnswer(inv -> {
            DisbursementInstallment inst = inv.getArgument(0);
            instStore.put(inst.getId(), inst);
            return inst;
        });
        when(installmentRepository.existsByPaymentReference(anyString())).thenAnswer(inv -> {
            String ref = inv.getArgument(0);
            return instStore.values().stream().anyMatch(i -> ref.equals(i.getPaymentReference()));
        });

        when(batchRepository.findById(anyLong())).thenAnswer(inv -> Optional.ofNullable(batchStore.get(inv.<Long>getArgument(0))));
        when(batchRepository.findByIdForUpdate(anyLong())).thenAnswer(inv -> Optional.ofNullable(batchStore.get(inv.<Long>getArgument(0))));
        when(batchRepository.findAllByOrderByCreatedAtDesc()).thenAnswer(inv -> new ArrayList<>(batchStore.values()));
        when(batchRepository.existsByReleaseReference(anyString())).thenAnswer(inv -> {
            String ref = inv.getArgument(0);
            return batchStore.values().stream().anyMatch(b -> ref.equals(b.getReleaseReference()));
        });
        when(batchRepository.save(any(DisbursementReleaseBatch.class))).thenAnswer(inv -> {
            DisbursementReleaseBatch b = inv.getArgument(0);
            if (b.getId() == null) b.setId(nextBatchId++);
            if (b.getItems() != null) {
                for (DisbursementBatchItem item : b.getItems()) {
                    if (item.getId() == null) item.setId(nextItemId++);
                }
            }
            batchStore.put(b.getId(), b);
            return b;
        });

        when(batchItemRepository.existsByActiveInstallmentLock(anyString())).thenAnswer(inv -> {
            String lock = inv.getArgument(0);
            return batchStore.values().stream()
                    .flatMap(b -> b.getItems().stream())
                    .anyMatch(item -> lock.equals(item.getActiveInstallmentLock()));
        });
        when(batchItemRepository.findByInstallment_IdOrderByIdAsc(anyLong())).thenAnswer(inv -> {
            Long instId = inv.getArgument(0);
            return batchStore.values().stream()
                    .flatMap(b -> b.getItems().stream())
                    .filter(item -> item.getInstallment() != null && instId.equals(item.getInstallment().getId()))
                    .sorted(Comparator.comparing(DisbursementBatchItem::getId, Comparator.nullsLast(Long::compareTo)))
                    .toList();
        });
        when(batchItemRepository.findFirstByInstallment_IdAndItemStatusInOrderByIdDesc(anyLong(), anyCollection()))
                .thenAnswer(inv -> {
                    Long instId = inv.getArgument(0);
                    Collection<BatchReleaseStatus> statuses = inv.getArgument(1);
                    return batchStore.values().stream()
                            .flatMap(b -> b.getItems().stream())
                            .filter(item -> item.getInstallment() != null
                                    && instId.equals(item.getInstallment().getId())
                                    && statuses.contains(item.getItemStatus()))
                            .max(Comparator.comparing(DisbursementBatchItem::getId, Comparator.nullsLast(Long::compareTo)));
                });
        when(batchItemRepository.findByPlan_IdOrderByIdAsc(anyLong())).thenAnswer(inv -> {
            Long pid = inv.getArgument(0);
            return batchStore.values().stream()
                    .flatMap(b -> b.getItems().stream())
                    .filter(item -> item.getPlan() != null && pid.equals(item.getPlan().getId()))
                    .sorted(Comparator.comparing(DisbursementBatchItem::getId, Comparator.nullsLast(Long::compareTo)))
                    .toList();
        });
        when(batchItemRepository.existsByPlan_IdAndItemStatus(anyLong(), any(BatchReleaseStatus.class))).thenAnswer(inv -> {
            Long pid = inv.getArgument(0);
            BatchReleaseStatus st = inv.getArgument(1);
            return batchStore.values().stream()
                    .flatMap(b -> b.getItems().stream())
                    .anyMatch(i -> i.getPlan() != null && pid.equals(i.getPlan().getId()) && i.getItemStatus() == st);
        });

        when(transactionRepository.save(any(DisbursementReleaseTransaction.class))).thenAnswer(inv -> {
            DisbursementReleaseTransaction tx = inv.getArgument(0);
            if (tx.getId() == null) ReflectionTestUtils.setField(tx, "id", nextTxId++);
            txStore.add(tx);
            return tx;
        });
        when(transactionRepository.findAllByOrderByOccurredAtDesc()).thenAnswer(inv -> {
            List<DisbursementReleaseTransaction> copy = new ArrayList<>(txStore);
            Collections.reverse(copy);
            return copy;
        });
        when(transactionRepository.findByPlan_IdOrderByOccurredAtDesc(anyLong())).thenAnswer(inv -> {
            Long pid = inv.getArgument(0);
            List<DisbursementReleaseTransaction> list = new ArrayList<>(txStore.stream()
                    .filter(t -> t.getPlan() != null && pid.equals(t.getPlan().getId()))
                    .toList());
            Collections.reverse(list);
            return list;
        });
        when(transactionRepository.findByBatch_IdOrderByOccurredAtAsc(anyLong())).thenAnswer(inv -> {
            Long bid = inv.getArgument(0);
            return txStore.stream()
                    .filter(t -> t.getBatch() != null && bid.equals(t.getBatch().getId()))
                    .toList();
        });
        when(applicationDocumentRepository.findMetadataByApplicationId(anyLong())).thenReturn(List.of());
    }

    @Test
    void fullThreeStageWorkflow_executesInOrderEnforcesConditionsAndCompletesPlan() {
        // Admin plan visible in Finance Officer dashboard with accurate amounts
        FinanceDashboardResponse initialDash = batchDisbursementService.getFinanceDashboard("finance.ka@grantora.gov");
        assertEquals(new BigDecimal("100000.00"), initialDash.totalPlannedAmount());
        assertEquals(0, BigDecimal.ZERO.compareTo(initialDash.totalReleasedAmount()));
        assertEquals(new BigDecimal("100000.00"), initialDash.remainingAmount());
        assertEquals(1, initialDash.plans().size());
        assertEquals(3, initialDash.eligibleCandidates().size());
        assertEquals(1, initialDash.readyStagesCount());
        List<FinanceDashboardResponse.EligibleStageCandidate> readyCandidates = initialDash.eligibleCandidates().stream()
                .filter(FinanceDashboardResponse.EligibleStageCandidate::conditionsMet)
                .toList();
        assertEquals(1, readyCandidates.size(), "Only Stage 1 should initially be eligible");
        assertEquals(1, readyCandidates.get(0).stageNumber());

        // Require verified expenditure report after Stage 1 to test condition gating on Stage 2
        stage1.setExpenditureReportRequired(true);

        // Stage 1: Finance creates & confirms batch
        DisbursementBatchResponse b1 = batchDisbursementService.createBatch(
                new CreateBatchReleaseRequest(
                        scheme.getId(), 1, "Stage 1 Batch", LocalDate.now().plusDays(1),
                        new BigDecimal("40000.00"), null, "DBT_PFMS", "Ready for Stage 1", true,
                        List.of(new CreateBatchReleaseRequest.BatchItemAllocationRequest(stage1.getId(), new BigDecimal("40000.00")))),
                "finance.ka@grantora.gov");
        assertEquals(BatchReleaseStatus.PENDING_CONFIRMATION, b1.status());

        DisbursementBatchResponse b1Released = batchDisbursementService.confirmBatchRelease(
                b1.id(),
                new BatchDecisionRequest("UTR-S1-0001", "DBT_PFMS", LocalDate.now(), "Released Stage 1 tranche", null),
                "finance.ka@grantora.gov");
        assertEquals(BatchReleaseStatus.RELEASED, b1Released.status());
        assertEquals("UTR-S1-0001", b1Released.releaseReference());
        assertEquals(InstallmentStatus.DISBURSED, stage1.getStatus());
        assertEquals(new BigDecimal("40000.00"), plan.getTotalDisbursedAmount());
        assertEquals(DisbursementPlanStatus.ACTIVE, plan.getPlanStatus());

        // Stage 2 cannot be released yet because Stage 1 expenditure report is not verified
        ResponseStatusException blockedEx = assertThrows(ResponseStatusException.class, () ->
                batchDisbursementService.createBatch(
                        new CreateBatchReleaseRequest(
                                scheme.getId(), 2, "Stage 2 Early Attempt", LocalDate.now().plusDays(5),
                                new BigDecimal("30000.00"), null, "DBT_PFMS", null, true,
                                List.of(new CreateBatchReleaseRequest.BatchItemAllocationRequest(stage2.getId(), new BigDecimal("30000.00")))),
                        "finance.ka@grantora.gov"));
        assertEquals(HttpStatus.BAD_REQUEST, blockedEx.getStatusCode());
        assertTrue(blockedEx.getReason().contains("expenditure/utilization report"));

        // Verify expenditure report for Stage 1 -> unlocks Stage 2
        GrantUtilizationRecord report = new GrantUtilizationRecord();
        report.setInstallment(stage1);
        report.setStatus(GrantUtilizationStatus.VERIFIED);
        when(utilizationRepository.existsByInstallment_Id(stage1.getId())).thenReturn(true);
        when(utilizationRepository.findByInstallment_Id(stage1.getId())).thenReturn(List.of(report));

        DisbursementBatchResponse b2 = batchDisbursementService.createBatch(
                new CreateBatchReleaseRequest(
                        scheme.getId(), 2, "Stage 2 Batch", LocalDate.now().plusDays(15),
                        new BigDecimal("30000.00"), "UTR-S2-0002", "DBT_PFMS", "Conditions passed", true,
                        List.of(new CreateBatchReleaseRequest.BatchItemAllocationRequest(stage2.getId(), new BigDecimal("30000.00")))),
                "finance.ka@grantora.gov");
        DisbursementBatchResponse b2Released = batchDisbursementService.confirmBatchRelease(
                b2.id(),
                new BatchDecisionRequest("UTR-S2-0002", "DBT_PFMS", LocalDate.now(), "Released Stage 2", null),
                "finance.ka@grantora.gov");
        assertEquals(BatchReleaseStatus.RELEASED, b2Released.status());
        assertEquals(new BigDecimal("70000.00"), plan.getTotalDisbursedAmount());

        // Stage 3: confirm final stage -> plan transitions to COMPLETED
        DisbursementBatchResponse b3 = batchDisbursementService.createBatch(
                new CreateBatchReleaseRequest(
                        scheme.getId(), 3, "Stage 3 Batch", LocalDate.now().plusDays(30),
                        new BigDecimal("30000.00"), "UTR-S3-0003", "BANK_TRANSFER", "Final tranche", false,
                        List.of(new CreateBatchReleaseRequest.BatchItemAllocationRequest(stage3.getId(), new BigDecimal("30000.00")))),
                "finance.ka@grantora.gov");
        assertEquals(BatchReleaseStatus.READY_FOR_RELEASE, b3.status());
        batchDisbursementService.submitBatchForConfirmation(b3.id(), new BatchDecisionRequest(null, null, null, "Submit Stage 3", null), "finance.ka@grantora.gov");
        DisbursementBatchResponse b3Released = batchDisbursementService.confirmBatchRelease(
                b3.id(),
                new BatchDecisionRequest("UTR-S3-0003", "BANK_TRANSFER", LocalDate.now(), "Final release complete", null),
                "finance.ka@grantora.gov");
        assertEquals(BatchReleaseStatus.RELEASED, b3Released.status());
        assertEquals(new BigDecimal("100000.00"), plan.getTotalDisbursedAmount());
        assertEquals(DisbursementPlanStatus.COMPLETED, plan.getPlanStatus());

        // Enriched Plan Response for Admin sync shows all 3 stage summaries & release history
        DisbursementPlanResponse adminView = disbursementService.getPlanById(plan.getId(), "admin@grantora.gov");
        assertEquals(DisbursementPlanStatus.COMPLETED, adminView.planStatus());
        assertEquals(3, adminView.stageSummaries().size());
        assertTrue(adminView.stageSummaries().stream().allMatch(s -> s.releaseStatus() == BatchReleaseStatus.RELEASED));
        assertEquals("UTR-S1-0001", adminView.stageSummaries().get(0).releaseReference());
        assertEquals("UTR-S2-0002", adminView.stageSummaries().get(1).releaseReference());
        assertEquals("UTR-S3-0003", adminView.stageSummaries().get(2).releaseReference());
        assertFalse(adminView.releaseHistory().isEmpty());
    }

    @Test
    void securityAndJurisdiction_rejectsUnauthorizedRolesAndOtherStates() {
        // Non-Finance users blocked from Finance Officer batch execution
        assertEquals(HttpStatus.FORBIDDEN, assertThrows(ResponseStatusException.class,
                () -> batchDisbursementService.createBatch(
                        new CreateBatchReleaseRequest(scheme.getId(), 1, "T", null, new BigDecimal("40000.00"),
                                null, null, null, false,
                                List.of(new CreateBatchReleaseRequest.BatchItemAllocationRequest(stage1.getId(), new BigDecimal("40000.00")))),
                        "field@grantora.gov")).getStatusCode());

        assertEquals(HttpStatus.FORBIDDEN, assertThrows(ResponseStatusException.class,
                () -> batchDisbursementService.createBatch(
                        new CreateBatchReleaseRequest(scheme.getId(), 1, "T", null, new BigDecimal("40000.00"),
                                null, null, null, false,
                                List.of(new CreateBatchReleaseRequest.BatchItemAllocationRequest(stage1.getId(), new BigDecimal("40000.00")))),
                        "ben@grantora.gov")).getStatusCode());

        assertEquals(HttpStatus.FORBIDDEN, assertThrows(ResponseStatusException.class,
                () -> batchDisbursementService.createBatch(
                        new CreateBatchReleaseRequest(scheme.getId(), 1, "T", null, new BigDecimal("40000.00"),
                                null, null, null, false,
                                List.of(new CreateBatchReleaseRequest.BatchItemAllocationRequest(stage1.getId(), new BigDecimal("40000.00")))),
                        "admin@grantora.gov")).getStatusCode());

        // Different state Finance Officer cannot see Karnataka plan or create batch for it
        FinanceDashboardResponse mhDash = batchDisbursementService.getFinanceDashboard("finance.mh@grantora.gov");
        assertTrue(mhDash.plans().isEmpty());

        ResponseStatusException mhEx = assertThrows(ResponseStatusException.class, () ->
                batchDisbursementService.createBatch(
                        new CreateBatchReleaseRequest(scheme.getId(), 1, "Cross-state", null, new BigDecimal("40000.00"),
                                null, null, null, false,
                                List.of(new CreateBatchReleaseRequest.BatchItemAllocationRequest(stage1.getId(), new BigDecimal("40000.00")))),
                        "finance.mh@grantora.gov"));
        assertEquals(HttpStatus.FORBIDDEN, mhEx.getStatusCode());

        // Finance Officer cannot amend Admin disbursement plan
        ResponseStatusException amendEx = assertThrows(ResponseStatusException.class, () ->
                disbursementService.amendPlan(
                        plan.getId(),
                        new AmendDisbursementPlanRequest("Attempted finance edit", null, List.of(
                                new InstallmentRequest(1, "S1", new BigDecimal("50"), null, LocalDate.now(), null),
                                new InstallmentRequest(2, "S2", new BigDecimal("25"), null, LocalDate.now().plusDays(10), null),
                                new InstallmentRequest(3, "S3", new BigDecimal("25"), null, LocalDate.now().plusDays(20), null))),
                        "finance.ka@grantora.gov"));
        assertEquals(HttpStatus.FORBIDDEN, amendEx.getStatusCode());
    }

    @Test
    void amountTamperingAndDuplicates_areBlocked() {
        // Finance Officer cannot alter Admin-approved stage allocation
        ResponseStatusException itemMismatch = assertThrows(ResponseStatusException.class, () ->
                batchDisbursementService.createBatch(
                        new CreateBatchReleaseRequest(
                                scheme.getId(), 1, "Tampered Allocation", null, new BigDecimal("45000.00"),
                                null, null, null, true,
                                List.of(new CreateBatchReleaseRequest.BatchItemAllocationRequest(stage1.getId(), new BigDecimal("45000.00")))),
                        "finance.ka@grantora.gov"));
        assertEquals(HttpStatus.BAD_REQUEST, itemMismatch.getStatusCode());
        assertTrue(itemMismatch.getReason().contains("cannot modify Admin-approved stage amount"));

        // Total batch amount must equal sum of selected allocations
        ResponseStatusException totalMismatch = assertThrows(ResponseStatusException.class, () ->
                batchDisbursementService.createBatch(
                        new CreateBatchReleaseRequest(
                                scheme.getId(), 1, "Wrong Batch Total", null, new BigDecimal("50000.00"),
                                null, null, null, true,
                                List.of(new CreateBatchReleaseRequest.BatchItemAllocationRequest(stage1.getId(), new BigDecimal("40000.00")))),
                        "finance.ka@grantora.gov"));
        assertEquals(HttpStatus.BAD_REQUEST, totalMismatch.getStatusCode());

        // Create and confirm Stage 1
        DisbursementBatchResponse b1 = batchDisbursementService.createBatch(
                new CreateBatchReleaseRequest(
                        scheme.getId(), 1, "Stage 1", null, new BigDecimal("40000.00"),
                        null, null, null, true,
                        List.of(new CreateBatchReleaseRequest.BatchItemAllocationRequest(stage1.getId(), new BigDecimal("40000.00")))),
                "finance.ka@grantora.gov");

        // Creating second batch for same installment fails while locked
        ResponseStatusException dupLock = assertThrows(ResponseStatusException.class, () ->
                batchDisbursementService.createBatch(
                        new CreateBatchReleaseRequest(
                                scheme.getId(), 1, "Duplicate Batch", null, new BigDecimal("40000.00"),
                                null, null, null, true,
                                List.of(new CreateBatchReleaseRequest.BatchItemAllocationRequest(stage1.getId(), new BigDecimal("40000.00")))),
                        "finance.ka@grantora.gov"));
        assertEquals(HttpStatus.CONFLICT, dupLock.getStatusCode());

        batchDisbursementService.confirmBatchRelease(
                b1.id(),
                new BatchDecisionRequest("UTR-DUP-CHECK", "DBT_PFMS", LocalDate.now(), "OK", null),
                "finance.ka@grantora.gov");

        // Duplicate confirm fails (409)
        ResponseStatusException dupConfirm = assertThrows(ResponseStatusException.class, () ->
                batchDisbursementService.confirmBatchRelease(
                        b1.id(),
                        new BatchDecisionRequest("UTR-OTHER", "DBT_PFMS", LocalDate.now(), "Retry", null),
                        "finance.ka@grantora.gov"));
        assertEquals(HttpStatus.CONFLICT, dupConfirm.getStatusCode());

        // Duplicate reference on Stage 2 fails (409)
        DisbursementBatchResponse b2 = batchDisbursementService.createBatch(
                new CreateBatchReleaseRequest(
                        scheme.getId(), 2, "Stage 2", null, new BigDecimal("30000.00"),
                        null, null, null, true,
                        List.of(new CreateBatchReleaseRequest.BatchItemAllocationRequest(stage2.getId(), new BigDecimal("30000.00")))),
                "finance.ka@grantora.gov");
        ResponseStatusException dupRef = assertThrows(ResponseStatusException.class, () ->
                batchDisbursementService.confirmBatchRelease(
                        b2.id(),
                        new BatchDecisionRequest("UTR-DUP-CHECK", "DBT_PFMS", LocalDate.now(), "Reuse UTR", null),
                        "finance.ka@grantora.gov"));
        assertEquals(HttpStatus.CONFLICT, dupRef.getStatusCode());
    }

    @Test
    void holdResumeAndRejectLifecycle_unlocksInstallmentOnReject() {
        DisbursementBatchResponse b1 = batchDisbursementService.createBatch(
                new CreateBatchReleaseRequest(
                        scheme.getId(), 1, "Stage 1 Review", null, new BigDecimal("40000.00"),
                        null, null, null, true,
                        List.of(new CreateBatchReleaseRequest.BatchItemAllocationRequest(stage1.getId(), new BigDecimal("40000.00")))),
                "finance.ka@grantora.gov");

        // Put ON_HOLD
        DisbursementBatchResponse held = batchDisbursementService.putBatchOnHold(
                b1.id(),
                new BatchDecisionRequest(null, null, null, "Need bank verification", "Bank IFSC mismatch"),
                "finance.ka@grantora.gov");
        assertEquals(BatchReleaseStatus.ON_HOLD, held.status());
        assertEquals(InstallmentStatus.ON_HOLD, stage1.getStatus());

        // Confirm blocked while ON_HOLD
        assertEquals(HttpStatus.CONFLICT, assertThrows(ResponseStatusException.class, () ->
                batchDisbursementService.confirmBatchRelease(
                        b1.id(),
                        new BatchDecisionRequest("UTR-HOLD-01", "DBT_PFMS", LocalDate.now(), null, null),
                        "finance.ka@grantora.gov")).getStatusCode());

        // Resume to READY_FOR_RELEASE
        DisbursementBatchResponse resumed = batchDisbursementService.resumeBatch(
                b1.id(),
                new BatchDecisionRequest(null, null, null, "IFSC confirmed", null),
                "finance.ka@grantora.gov");
        assertEquals(BatchReleaseStatus.READY_FOR_RELEASE, resumed.status());
        assertEquals(InstallmentStatus.READY_FOR_DISBURSEMENT, stage1.getStatus());

        // Reject unlocks installment so a clean replacement batch can be prepared
        DisbursementBatchResponse rejected = batchDisbursementService.rejectBatch(
                b1.id(),
                new BatchDecisionRequest(null, null, null, "Superseded batch", "Wrong batch metadata"),
                "finance.ka@grantora.gov");
        assertEquals(BatchReleaseStatus.REJECTED, rejected.status());
        assertEquals(InstallmentStatus.PLANNED, stage1.getStatus());

        DisbursementBatchResponse recreated = batchDisbursementService.createBatch(
                new CreateBatchReleaseRequest(
                        scheme.getId(), 1, "Corrected Stage 1", null, new BigDecimal("40000.00"),
                        null, null, null, true,
                        List.of(new CreateBatchReleaseRequest.BatchItemAllocationRequest(stage1.getId(), new BigDecimal("40000.00")))),
                "finance.ka@grantora.gov");
        assertEquals(BatchReleaseStatus.PENDING_CONFIRMATION, recreated.status());
    }

    @Test
    void adminAmendPlan_updatesUnreleasedStagesAndProtectsReleasedOrPending() {
        // Release Stage 1
        DisbursementBatchResponse b1 = batchDisbursementService.createBatch(
                new CreateBatchReleaseRequest(
                        scheme.getId(), 1, "S1", null, new BigDecimal("40000.00"),
                        "UTR-AMEND-1", "DBT_PFMS", "Released", true,
                        List.of(new CreateBatchReleaseRequest.BatchItemAllocationRequest(stage1.getId(), new BigDecimal("40000.00")))),
                "finance.ka@grantora.gov");
        batchDisbursementService.confirmBatchRelease(
                b1.id(),
                new BatchDecisionRequest("UTR-AMEND-1", "DBT_PFMS", LocalDate.now(), "Paid S1", null),
                "finance.ka@grantora.gov");

        // Attempting to change released Stage 1 share fails (409)
        assertEquals(HttpStatus.CONFLICT, assertThrows(ResponseStatusException.class, () ->
                disbursementService.amendPlan(
                        plan.getId(),
                        new AmendDisbursementPlanRequest("Try editing Stage 1", null, List.of(
                                new InstallmentRequest(1, "S1", new BigDecimal("50.00"), null, stage1.getPlannedReleaseDate(), null),
                                new InstallmentRequest(2, "S2", new BigDecimal("25.00"), null, LocalDate.now().plusDays(20), null),
                                new InstallmentRequest(3, "S3", new BigDecimal("25.00"), null, LocalDate.now().plusDays(40), null))),
                        "admin@grantora.gov")).getStatusCode());

        // Amending unreleased Stage 2 (20%) & Stage 3 (40%) while Stage 1 stays 40% succeeds
        LocalDate newS2Date = LocalDate.now().plusDays(25);
        LocalDate newS3Date = LocalDate.now().plusDays(50);
        DisbursementPlanResponse amended = disbursementService.amendPlan(
                plan.getId(),
                new AmendDisbursementPlanRequest("Rebalance unreleased tranches", "Updated schedule", List.of(
                        new InstallmentRequest(1, stage1.getTitle(), new BigDecimal("40.00"), null, stage1.getPlannedReleaseDate(), null),
                        new InstallmentRequest(2, "Stage 2 - Amended Mid", new BigDecimal("20.00"), null, newS2Date, null),
                        new InstallmentRequest(3, "Stage 3 - Amended Final", new BigDecimal("40.00"), null, newS3Date, null))),
                "admin@grantora.gov");

        assertEquals(new BigDecimal("20000.00"), stage2.getAmount());
        assertEquals(new BigDecimal("40000.00"), stage3.getAmount());
        assertEquals(newS2Date, stage2.getPlannedReleaseDate());
        assertTrue(amended.auditHistory().stream().anyMatch(a -> "AMENDED".equals(a.action())));

        // Create a PENDING_CONFIRMATION batch on Stage 2 -> Admin amend is blocked (409)
        batchDisbursementService.createBatch(
                new CreateBatchReleaseRequest(
                        scheme.getId(), 2, "Pending S2", null, new BigDecimal("20000.00"),
                        null, null, null, true,
                        List.of(new CreateBatchReleaseRequest.BatchItemAllocationRequest(stage2.getId(), new BigDecimal("20000.00")))),
                "finance.ka@grantora.gov");

        assertEquals(HttpStatus.CONFLICT, assertThrows(ResponseStatusException.class, () ->
                disbursementService.amendPlan(
                        plan.getId(),
                        new AmendDisbursementPlanRequest("Blocked while pending", null, List.of(
                                new InstallmentRequest(1, stage1.getTitle(), new BigDecimal("40.00"), null, stage1.getPlannedReleaseDate(), null),
                                new InstallmentRequest(2, "Stage 2", new BigDecimal("20.00"), null, newS2Date, null),
                                new InstallmentRequest(3, "Stage 3", new BigDecimal("40.00"), null, newS3Date, null))),
                        "admin@grantora.gov")).getStatusCode());
    }

    @Test
    void controllerPreAuthorizeAnnotations_enforceStrictRoleAndFinanceSeparation() throws Exception {
        Method amendMethod = DisbursementController.class.getMethod("amendPlan", Long.class,
                org.springframework.security.core.Authentication.class, AmendDisbursementPlanRequest.class);
        assertEquals("hasRole('ADMIN')", amendMethod.getAnnotation(PreAuthorize.class).value());

        Method createBatchMethod = DisbursementController.class.getMethod("createBatch",
                org.springframework.security.core.Authentication.class, CreateBatchReleaseRequest.class);
        assertEquals("hasAuthority('LEVEL_FINANCE')", createBatchMethod.getAnnotation(PreAuthorize.class).value());

        Method confirmMethod = DisbursementController.class.getMethod("confirmBatch",
                Long.class, org.springframework.security.core.Authentication.class, BatchDecisionRequest.class);
        assertEquals("hasAuthority('LEVEL_FINANCE')", confirmMethod.getAnnotation(PreAuthorize.class).value());
    }
}

package com.grantora.service;

import com.grantora.dto.*;
import com.grantora.entity.*;
import com.grantora.repository.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

@Service
@Transactional
public class BatchDisbursementService {

    private static final String RELEASE_INSTRUCTION_DISCLAIMER =
            "Authorized release instruction recorded (pending external banking settlement).";

    private final DisbursementPlanRepository planRepository;
    private final DisbursementInstallmentRepository installmentRepository;
    private final DisbursementReleaseBatchRepository batchRepository;
    private final DisbursementBatchItemRepository batchItemRepository;
    private final DisbursementReleaseTransactionRepository transactionRepository;
    private final ApplicationDocumentRepository applicationDocumentRepository;
    private final UserRepository userRepository;
    private final WorkflowAutomationService workflowAutomationService;

    private GrantUtilizationRepository utilizationRepository;
    private BeneficiaryEmailService beneficiaryEmailService;

    public BatchDisbursementService(
            DisbursementPlanRepository planRepository,
            DisbursementInstallmentRepository installmentRepository,
            DisbursementReleaseBatchRepository batchRepository,
            DisbursementBatchItemRepository batchItemRepository,
            DisbursementReleaseTransactionRepository transactionRepository,
            ApplicationDocumentRepository applicationDocumentRepository,
            UserRepository userRepository,
            WorkflowAutomationService workflowAutomationService) {
        this.planRepository = planRepository;
        this.installmentRepository = installmentRepository;
        this.batchRepository = batchRepository;
        this.batchItemRepository = batchItemRepository;
        this.transactionRepository = transactionRepository;
        this.applicationDocumentRepository = applicationDocumentRepository;
        this.userRepository = userRepository;
        this.workflowAutomationService = workflowAutomationService;
    }

    @Autowired(required = false)
    public void setUtilizationRepository(GrantUtilizationRepository utilizationRepository) {
        this.utilizationRepository = utilizationRepository;
    }

    @Autowired(required = false)
    public void setBeneficiaryEmailService(BeneficiaryEmailService beneficiaryEmailService) {
        this.beneficiaryEmailService = beneficiaryEmailService;
    }

    @Transactional(readOnly = true)
    public FinanceDashboardResponse getFinanceDashboard(String actorEmail) {
        User actor = getUser(actorEmail);
        boolean isAdmin = actor.getRole() == Role.ADMIN;
        if (!isAdmin) {
            requireFinanceOfficer(actor);
        }

        List<DisbursementPlan> visiblePlans = planRepository.findAllByOrderByCreatedAtDesc().stream()
                .filter(p -> p != null && p.getPlanStatus() != DisbursementPlanStatus.CANCELLED)
                .filter(p -> isAdmin || matchesFinanceState(actor, p))
                .toList();

        Set<Long> visiblePlanIds = visiblePlans.stream().map(DisbursementPlan::getId).collect(Collectors.toSet());

        List<DisbursementReleaseBatch> visibleBatches = batchRepository.findAllByOrderByCreatedAtDesc().stream()
                .filter(b -> isAdmin || matchesBatchJurisdiction(actor, b))
                .toList();

        List<DisbursementBatchResponse> batchResponses = visibleBatches.stream()
                .map(this::toBatchResponse)
                .toList();

        List<FinanceDashboardResponse.EligibleStageCandidate> candidates = new ArrayList<>();
        Set<Long> distinctBeneficiaryIds = new HashSet<>();

        BigDecimal totalPlanned = BigDecimal.ZERO;
        BigDecimal totalReleased = BigDecimal.ZERO;

        for (DisbursementPlan plan : visiblePlans) {
            if (plan.getTotalApprovedAmount() != null) {
                totalPlanned = totalPlanned.add(plan.getTotalApprovedAmount());
            }
            if (plan.getTotalDisbursedAmount() != null) {
                totalReleased = totalReleased.add(plan.getTotalDisbursedAmount());
            }
            GrantApplication app = plan.getApplication();
            Beneficiary ben = app != null ? app.getBeneficiary() : null;
            if (ben != null && ben.getId() != null) {
                distinctBeneficiaryIds.add(ben.getId());
            }
            Scheme scheme = plan.getScheme();
            List<DisbursementInstallment> installments = plan.getInstallments() == null
                    ? Collections.emptyList()
                    : plan.getInstallments();

            for (DisbursementInstallment inst : installments) {
                StageEvaluation eval = evaluateInstallmentStage(plan, inst);
                candidates.add(new FinanceDashboardResponse.EligibleStageCandidate(
                        plan.getId(),
                        inst.getId(),
                        app != null ? app.getId() : null,
                        scheme != null ? scheme.getId() : null,
                        scheme != null ? scheme.getSchemeName() : "Scheme",
                        ben != null ? ben.getId() : null,
                        ben != null && ben.getUser() != null ? ben.getUser().getFullName() : "Beneficiary",
                        resolveDistrict(ben, app),
                        resolveState(ben, app),
                        inst.getInstallmentNumber(),
                        inst.getTitle(),
                        inst.getAmount(),
                        inst.getPlannedReleaseDate(),
                        inst.getActualDisbursementDate(),
                        eval.effectiveStatus(),
                        eval.conditionsMet(),
                        eval.activeItem() != null,
                        eval.activeItem() != null && eval.activeItem().getBatch() != null
                                ? eval.activeItem().getBatch().getId() : null,
                        eval.activeItem() != null && eval.activeItem().getBatch() != null
                                ? eval.activeItem().getBatch().getBatchCode() : null,
                        eval.blockingReasons(),
                        collectSupportingDocuments(app, inst)));
            }
        }

        BigDecimal remaining = totalPlanned.subtract(totalReleased).max(BigDecimal.ZERO);
        long pendingBatches = batchResponses.stream()
                .filter(b -> b.status() == BatchReleaseStatus.READY_FOR_RELEASE
                        || b.status() == BatchReleaseStatus.PENDING_CONFIRMATION
                        || b.status() == BatchReleaseStatus.ON_HOLD)
                .count();
        long readyStages = candidates.stream()
                .filter(c -> c.stageStatus() == BatchReleaseStatus.READY_FOR_RELEASE && !c.lockedInActiveBatch())
                .count();
        long onHoldBatches = batchResponses.stream().filter(b -> b.status() == BatchReleaseStatus.ON_HOLD).count();
        long rejectedBatches = batchResponses.stream().filter(b -> b.status() == BatchReleaseStatus.REJECTED).count();

        List<DisbursementPlanResponse> planResponses = visiblePlans.stream()
                .map(this::toEnrichedPlanResponse)
                .toList();

        List<ReleaseTransactionResponse> releaseHistory = transactionRepository.findAllByOrderByOccurredAtDesc().stream()
                .filter(tx -> isAdmin
                        || (tx.getPlan() != null && visiblePlanIds.contains(tx.getPlan().getId()))
                        || (tx.getBatch() != null && matchesBatchJurisdiction(actor, tx.getBatch())))
                .map(this::toTransactionResponse)
                .toList();

        return new FinanceDashboardResponse(
                totalPlanned,
                totalReleased,
                remaining,
                pendingBatches,
                visiblePlans.size(),
                distinctBeneficiaryIds.size(),
                readyStages,
                onHoldBatches,
                rejectedBatches,
                planResponses,
                batchResponses,
                candidates,
                releaseHistory);
    }

    @Transactional(readOnly = true)
    public List<DisbursementBatchResponse> getBatches(String actorEmail) {
        User actor = getUser(actorEmail);
        boolean isAdmin = actor.getRole() == Role.ADMIN;
        if (!isAdmin) {
            requireFinanceOfficer(actor);
        }
        return batchRepository.findAllByOrderByCreatedAtDesc().stream()
                .filter(b -> isAdmin || matchesBatchJurisdiction(actor, b))
                .map(this::toBatchResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public DisbursementBatchResponse getBatchById(Long batchId, String actorEmail) {
        User actor = getUser(actorEmail);
        boolean isAdmin = actor.getRole() == Role.ADMIN;
        if (!isAdmin) {
            requireFinanceOfficer(actor);
        }
        DisbursementReleaseBatch batch = batchRepository.findById(batchId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Release batch not found."));
        if (!isAdmin && !matchesBatchJurisdiction(actor, batch)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Release batch is outside the Finance Officer's state jurisdiction.");
        }
        return toBatchResponse(batch);
    }

    public DisbursementBatchResponse createBatch(CreateBatchReleaseRequest request, String financeEmail) {
        User financeOfficer = requireFinanceOfficer(getUser(financeEmail));

        if (request.items() == null || request.items().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "At least one beneficiary stage allocation must be included in a batch.");
        }

        Set<Long> seenInstallments = new HashSet<>();
        List<DisbursementInstallment> lockedInstallments = new ArrayList<>();
        Map<Long, BigDecimal> requestedAllocations = new LinkedHashMap<>();

        for (CreateBatchReleaseRequest.BatchItemAllocationRequest itemReq : request.items()) {
            if (!seenInstallments.add(itemReq.installmentId())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Duplicate installment #" + itemReq.installmentId() + " in batch request.");
            }
            DisbursementInstallment inst = installmentRepository.findByIdForUpdate(itemReq.installmentId())
                    .orElseThrow(() -> new ResponseStatusException(
                            HttpStatus.NOT_FOUND, "Installment #" + itemReq.installmentId() + " not found."));
            lockedInstallments.add(inst);
            requestedAllocations.put(inst.getId(), itemReq.allocatedAmount());
        }

        Scheme scheme = null;
        BigDecimal computedTotal = BigDecimal.ZERO;
        LocalDate earliestPlannedDate = request.plannedReleaseDate();
        Set<String> conditionLabels = new LinkedHashSet<>();

        for (DisbursementInstallment inst : lockedInstallments) {
            DisbursementPlan plan = inst.getPlan();
            if (plan == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Installment #" + inst.getId() + " has no associated disbursement plan.");
            }
            if (plan.getPlanStatus() != DisbursementPlanStatus.ACTIVE) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Disbursement plan #" + plan.getId() + " is not ACTIVE (status: " + plan.getPlanStatus() + ").");
            }
            if (!matchesFinanceState(financeOfficer, plan)) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                        "Plan #" + plan.getId() + " is outside the Finance Officer's state jurisdiction.");
            }
            if (plan.getScheme() == null || !Objects.equals(plan.getScheme().getId(), request.schemeId())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "All batch items must belong to scheme #" + request.schemeId() + ".");
            }
            scheme = plan.getScheme();

            if (!Objects.equals(inst.getInstallmentNumber(), request.stageNumber())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "All items in this batch must belong to Stage " + request.stageNumber() + ".");
            }

            if (inst.getStatus() == InstallmentStatus.DISBURSED) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Installment #" + inst.getId() + " (Stage " + inst.getInstallmentNumber() + ") has already been released.");
            }

            String lockKey = lockKeyFor(inst.getId());
            if (batchItemRepository.existsByActiveInstallmentLock(lockKey)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Stage " + inst.getInstallmentNumber() + " for Plan #" + plan.getId()
                                + " is already included in an active/pending/released batch.");
            }

            BigDecimal requestedAmount = requestedAllocations.get(inst.getId());
            if (requestedAmount == null || inst.getAmount() == null
                    || requestedAmount.compareTo(inst.getAmount()) != 0) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        String.format(
                                "Beneficiary allocation mismatch for Plan #%d Stage %d: Finance Officer cannot modify Admin-approved stage amount (expected ₹%s, received ₹%s).",
                                plan.getId(), inst.getInstallmentNumber(),
                                inst.getAmount() != null ? inst.getAmount().toPlainString() : "0",
                                requestedAmount != null ? requestedAmount.toPlainString() : "0"));
            }

            BigDecimal currentDisbursed = plan.getTotalDisbursedAmount() != null ? plan.getTotalDisbursedAmount() : BigDecimal.ZERO;
            if (currentDisbursed.add(requestedAmount).compareTo(plan.getTotalApprovedAmount()) > 0) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Including Stage " + inst.getInstallmentNumber() + " would exceed the Admin-approved amount for Plan #" + plan.getId());
            }

            List<String> blocking = validateStageConditions(plan, inst);
            if (!blocking.isEmpty()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Release conditions are not satisfied for Plan #" + plan.getId()
                                + " Stage " + inst.getInstallmentNumber() + ": " + String.join(" ", blocking));
            }

            computedTotal = computedTotal.add(requestedAmount);
            if (earliestPlannedDate == null || (inst.getPlannedReleaseDate() != null
                    && inst.getPlannedReleaseDate().isBefore(earliestPlannedDate))) {
                earliestPlannedDate = inst.getPlannedReleaseDate();
            }
            if (inst.getMilestones() != null) {
                inst.getMilestones().forEach(m -> {
                    if (m.getTitle() != null) conditionLabels.add(m.getTitle());
                });
            }
        }

        if (request.totalBatchAmount() != null && request.totalBatchAmount().compareTo(computedTotal) != 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    String.format(
                            "Total batch amount (₹%s) must exactly match the sum of beneficiary stage allocations (₹%s).",
                            request.totalBatchAmount().toPlainString(), computedTotal.toPlainString()));
        }

        String normalizedRef = trimOrNull(request.releaseReference());
        if (normalizedRef != null && (batchRepository.existsByReleaseReference(normalizedRef)
                || installmentRepository.existsByPaymentReference(normalizedRef))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Release reference '" + normalizedRef + "' has already been used.");
        }

        BatchReleaseStatus initialStatus = request.submitForConfirmation()
                ? BatchReleaseStatus.PENDING_CONFIRMATION
                : BatchReleaseStatus.READY_FOR_RELEASE;

        DisbursementReleaseBatch batch = new DisbursementReleaseBatch();
        batch.setBatchCode(generateBatchCode(request.stageNumber()));
        batch.setScheme(scheme);
        batch.setStageNumber(request.stageNumber());
        batch.setTitle(request.title() != null && !request.title().isBlank()
                ? request.title().trim()
                : scheme.getSchemeName() + " — Stage " + request.stageNumber() + " Batch Release");
        batch.setPlannedReleaseDate(earliestPlannedDate);
        batch.setTotalBatchAmount(computedTotal);
        batch.setReleasedAmount(BigDecimal.ZERO);
        batch.setStatus(initialStatus);
        batch.setReleaseReference(normalizedRef);
        batch.setPaymentMethod(trimOrNull(request.paymentMethod()) != null
                ? request.paymentMethod().trim()
                : "DBT_PFMS");
        batch.setRemarks(trimOrNull(request.remarks()));
        batch.setConditionSummary(conditionLabels.isEmpty()
                ? "Verified stage conditions & prior stage compliance"
                : String.join("; ", conditionLabels));
        batch.setPreparedBy(financeOfficer);

        for (DisbursementInstallment inst : lockedInstallments) {
            DisbursementPlan plan = inst.getPlan();
            GrantApplication app = plan.getApplication();
            Beneficiary ben = app != null ? app.getBeneficiary() : null;

            DisbursementBatchItem item = new DisbursementBatchItem();
            item.setPlan(plan);
            item.setInstallment(inst);
            item.setApplication(app);
            item.setBeneficiary(ben);
            item.setAllocatedAmount(inst.getAmount());
            item.setReleasedAmount(BigDecimal.ZERO);
            item.setItemStatus(initialStatus);
            item.setActiveInstallmentLock(lockKeyFor(inst.getId()));
            batch.addItem(item);

            if (inst.getStatus() == InstallmentStatus.PLANNED) {
                inst.setStatus(InstallmentStatus.READY_FOR_DISBURSEMENT);
                installmentRepository.save(inst);
            }
        }

        DisbursementReleaseBatch saved = batchRepository.save(batch);

        for (DisbursementBatchItem item : saved.getItems()) {
            DisbursementReleaseTransaction tx = buildTx(
                    saved,
                    item.getPlan(),
                    saved.getStageNumber(),
                    request.submitForConfirmation() ? "SUBMITTED_FOR_CONFIRMATION" : "BATCH_PREPARED",
                    null,
                    initialStatus.name(),
                    item.getAllocatedAmount(),
                    normalizedRef,
                    saved.getRemarks() != null ? saved.getRemarks() : "Stage " + saved.getStageNumber() + " batch prepared for release.",
                    financeOfficer);
            transactionRepository.save(tx);

            item.getPlan().addAuditEntry(new DisbursementPlanAudit(
                    item.getPlan(),
                    financeOfficer,
                    request.submitForConfirmation() ? "BATCH_PENDING_CONFIRMATION" : "BATCH_PREPARED",
                    String.format("Prepared %s for Stage %d (₹%s) — Status: %s",
                            saved.getBatchCode(), saved.getStageNumber(),
                            item.getAllocatedAmount().toPlainString(), initialStatus.name())));
            planRepository.save(item.getPlan());
        }

        return toBatchResponse(batchRepository.findById(saved.getId()).orElse(saved));
    }

    public DisbursementBatchResponse submitBatchForConfirmation(
            Long batchId, BatchDecisionRequest request, String financeEmail) {
        User financeOfficer = requireFinanceOfficer(getUser(financeEmail));
        DisbursementReleaseBatch batch = batchRepository.findByIdForUpdate(batchId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Release batch not found."));
        ensureBatchJurisdiction(financeOfficer, batch);

        if (batch.getStatus() != BatchReleaseStatus.READY_FOR_RELEASE
                && batch.getStatus() != BatchReleaseStatus.ON_HOLD) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Only READY_FOR_RELEASE or ON_HOLD batches can be submitted for confirmation (current: "
                            + batch.getStatus() + ").");
        }

        List<DisbursementInstallment> lockedInsts = lockBatchInstallments(batch);
        validateBatchReadyForExecution(batch, lockedInsts);

        if (request != null && trimOrNull(request.releaseReference()) != null) {
            String ref = request.releaseReference().trim();
            if (!ref.equals(batch.getReleaseReference())
                    && (batchRepository.existsByReleaseReference(ref) || installmentRepository.existsByPaymentReference(ref))) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Release reference '" + ref + "' has already been used.");
            }
            batch.setReleaseReference(ref);
        }
        if (request != null && trimOrNull(request.paymentMethod()) != null) {
            batch.setPaymentMethod(request.paymentMethod().trim());
        }
        if (request != null && trimOrNull(request.remarks()) != null) {
            batch.setRemarks(request.remarks().trim());
        }

        BatchReleaseStatus prev = batch.getStatus();
        batch.setStatus(BatchReleaseStatus.PENDING_CONFIRMATION);
        batch.setDecisionReason(null);
        for (DisbursementBatchItem item : batch.getItems()) {
            item.setItemStatus(BatchReleaseStatus.PENDING_CONFIRMATION);
        }
        for (DisbursementInstallment inst : lockedInsts) {
            if (inst.getStatus() == InstallmentStatus.ON_HOLD || inst.getStatus() == InstallmentStatus.PLANNED) {
                inst.setStatus(InstallmentStatus.READY_FOR_DISBURSEMENT);
                installmentRepository.save(inst);
            }
        }

        DisbursementReleaseBatch saved = batchRepository.save(batch);
        recordTransactionsForBatch(saved, "SUBMITTED_FOR_CONFIRMATION", prev.name(),
                BatchReleaseStatus.PENDING_CONFIRMATION.name(),
                saved.getReleaseReference(),
                saved.getRemarks() != null ? saved.getRemarks() : "Batch submitted for final release confirmation.",
                financeOfficer);
        return toBatchResponse(saved);
    }

    public DisbursementBatchResponse confirmBatchRelease(
            Long batchId, BatchDecisionRequest request, String financeEmail) {
        User financeOfficer = requireFinanceOfficer(getUser(financeEmail));
        DisbursementReleaseBatch batch = batchRepository.findByIdForUpdate(batchId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Release batch not found."));
        ensureBatchJurisdiction(financeOfficer, batch);

        if (batch.getStatus() == BatchReleaseStatus.RELEASED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "This release batch has already been confirmed and released. Duplicate release is prohibited.");
        }
        if (batch.getStatus() == BatchReleaseStatus.REJECTED || batch.getStatus() == BatchReleaseStatus.ON_HOLD) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Cannot confirm release while batch status is " + batch.getStatus() + ".");
        }

        String ref = request != null && trimOrNull(request.releaseReference()) != null
                ? request.releaseReference().trim()
                : trimOrNull(batch.getReleaseReference());
        if (ref == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "A valid transaction / release reference is strictly required to confirm release.");
        }
        if ((!ref.equals(batch.getReleaseReference()) && batchRepository.existsByReleaseReference(ref))
                || installmentRepository.existsByPaymentReference(ref)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Release reference '" + ref + "' has already been recorded for another release.");
        }

        List<DisbursementInstallment> lockedInsts = lockBatchInstallments(batch);
        validateBatchReadyForExecution(batch, lockedInsts);

        // Reconcile total batch amount against item allocations
        BigDecimal sumItems = batch.getItems().stream()
                .map(DisbursementBatchItem::getAllocatedAmount)
                .filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        if (batch.getTotalBatchAmount() == null || sumItems.compareTo(batch.getTotalBatchAmount()) != 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Batch reconciliation mismatch: beneficiary allocations do not equal total batch amount.");
        }

        String method = request != null && trimOrNull(request.paymentMethod()) != null
                ? request.paymentMethod().trim()
                : (trimOrNull(batch.getPaymentMethod()) != null ? batch.getPaymentMethod() : "DBT_PFMS");
        String remarks = request != null && trimOrNull(request.remarks()) != null
                ? request.remarks().trim()
                : trimOrNull(batch.getRemarks());

        LocalDateTime now = LocalDateTime.now();
        if (request != null && request.actualReleaseDate() != null) {
            now = request.actualReleaseDate().atTime(now.toLocalTime());
        }

        BatchReleaseStatus prevStatus = batch.getStatus();
        batch.setStatus(BatchReleaseStatus.RELEASED);
        batch.setReleasedAmount(sumItems);
        batch.setActualReleaseDate(now);
        batch.setConfirmedAt(now);
        batch.setConfirmedBy(financeOfficer);
        batch.setReleaseReference(ref);
        batch.setPaymentMethod(method);
        batch.setRemarks(remarks);
        batch.setDecisionReason(null);
        batch.setReleaseInstructionNote(RELEASE_INSTRUCTION_DISCLAIMER);

        boolean multiItem = batch.getItems().size() > 1;
        Map<Long, DisbursementInstallment> instById = lockedInsts.stream()
                .collect(Collectors.toMap(DisbursementInstallment::getId, i -> i));

        for (DisbursementBatchItem item : batch.getItems()) {
            DisbursementInstallment inst = instById.get(item.getInstallment().getId());
            DisbursementPlan plan = inst.getPlan();

            String instPaymentRef = multiItem ? ref + "-I" + inst.getId() : ref;
            if (installmentRepository.existsByPaymentReference(instPaymentRef)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Payment reference '" + instPaymentRef + "' already exists on another installment.");
            }

            item.setReleasedAmount(item.getAllocatedAmount());
            item.setItemStatus(BatchReleaseStatus.RELEASED);

            inst.setStatus(InstallmentStatus.DISBURSED);
            inst.setActualDisbursementDate(now);
            inst.setPaymentReference(instPaymentRef);
            inst.setPaymentMethod(method);
            inst.setDisbursedBy(financeOfficer);
            inst.setDisbursementRemarks(remarks != null ? remarks : RELEASE_INSTRUCTION_DISCLAIMER);

            BigDecimal prevDisbursed = plan.getTotalDisbursedAmount() != null
                    ? plan.getTotalDisbursedAmount()
                    : BigDecimal.ZERO;
            BigDecimal nextDisbursed = prevDisbursed.add(inst.getAmount());
            if (nextDisbursed.compareTo(plan.getTotalApprovedAmount()) > 0) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Over-disbursement blocked for Plan #" + plan.getId());
            }
            plan.setTotalDisbursedAmount(nextDisbursed);
            plan.addAuditEntry(new DisbursementPlanAudit(
                    plan,
                    financeOfficer,
                    "STAGE_RELEASED",
                    String.format(
                            "Stage %d released via %s (₹%s, Ref: %s). %s%s",
                            inst.getInstallmentNumber(),
                            batch.getBatchCode(),
                            inst.getAmount().toPlainString(),
                            instPaymentRef,
                            RELEASE_INSTRUCTION_DISCLAIMER,
                            remarks != null ? " Remarks: " + remarks : "")));

            boolean allStagesDisbursed = plan.getInstallments().stream()
                    .allMatch(other -> other.getId().equals(inst.getId())
                            || other.getStatus() == InstallmentStatus.DISBURSED);
            if (allStagesDisbursed) {
                plan.setPlanStatus(DisbursementPlanStatus.COMPLETED);
            } else {
                // Only promote next stage to READY_FOR_DISBURSEMENT if ALL its configured conditions are satisfied
                plan.getInstallments().stream()
                        .filter(other -> other.getInstallmentNumber() != null
                                && inst.getInstallmentNumber() != null
                                && other.getInstallmentNumber() == inst.getInstallmentNumber() + 1)
                        .findFirst()
                        .ifPresent(nextInst -> {
                            List<String> nextBlocking = validateStageConditions(plan, nextInst);
                            if (nextBlocking.isEmpty() && nextInst.getStatus() == InstallmentStatus.PLANNED) {
                                nextInst.setStatus(InstallmentStatus.READY_FOR_DISBURSEMENT);
                                installmentRepository.save(nextInst);
                            }
                        });
            }

            installmentRepository.save(inst);
            planRepository.save(plan);

            GrantApplication app = plan.getApplication();
            if (app != null && app.getBeneficiary() != null && app.getBeneficiary().getUser() != null) {
                workflowAutomationService.notify(
                        app.getBeneficiary().getUser(),
                        "batch_release:" + batch.getId() + ":" + inst.getId(),
                        String.format(
                                "Stage %d grant release instruction of ₹%s recorded (%s, Ref: %s).",
                                inst.getInstallmentNumber(), inst.getAmount().toPlainString(),
                                batch.getBatchCode(), instPaymentRef),
                        app.getId());
                if (beneficiaryEmailService != null) {
                    beneficiaryEmailService.sendDisbursementReleasedEmail(inst);
                }
            }
        }

        DisbursementReleaseBatch saved = batchRepository.save(batch);
        recordTransactionsForBatch(
                saved,
                "RELEASE_CONFIRMED",
                prevStatus.name(),
                BatchReleaseStatus.RELEASED.name(),
                ref,
                remarks != null ? remarks : RELEASE_INSTRUCTION_DISCLAIMER,
                financeOfficer);

        return toBatchResponse(saved);
    }

    public DisbursementBatchResponse putBatchOnHold(
            Long batchId, BatchDecisionRequest request, String financeEmail) {
        User financeOfficer = requireFinanceOfficer(getUser(financeEmail));
        DisbursementReleaseBatch batch = batchRepository.findByIdForUpdate(batchId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Release batch not found."));
        ensureBatchJurisdiction(financeOfficer, batch);

        if (batch.getStatus() == BatchReleaseStatus.RELEASED || batch.getStatus() == BatchReleaseStatus.REJECTED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Cannot place a " + batch.getStatus() + " batch on hold.");
        }
        String reason = request != null ? trimOrNull(request.reason() != null ? request.reason() : request.remarks()) : null;
        if (reason == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A hold reason is required.");
        }

        BatchReleaseStatus prev = batch.getStatus();
        batch.setStatus(BatchReleaseStatus.ON_HOLD);
        batch.setDecisionReason(reason);
        if (request != null && trimOrNull(request.remarks()) != null) {
            batch.setRemarks(request.remarks().trim());
        }
        for (DisbursementBatchItem item : batch.getItems()) {
            item.setItemStatus(BatchReleaseStatus.ON_HOLD);
            DisbursementInstallment inst = installmentRepository.findByIdForUpdate(item.getInstallment().getId())
                    .orElse(item.getInstallment());
            if (inst.getStatus() != InstallmentStatus.DISBURSED) {
                inst.setStatus(InstallmentStatus.ON_HOLD);
                installmentRepository.save(inst);
            }
            item.getPlan().addAuditEntry(new DisbursementPlanAudit(
                    item.getPlan(),
                    financeOfficer,
                    "BATCH_ON_HOLD",
                    String.format("Stage %d (%s) placed ON_HOLD: %s",
                            batch.getStageNumber(), batch.getBatchCode(), reason)));
            planRepository.save(item.getPlan());
        }

        DisbursementReleaseBatch saved = batchRepository.save(batch);
        recordTransactionsForBatch(saved, "PUT_ON_HOLD", prev.name(), BatchReleaseStatus.ON_HOLD.name(),
                saved.getReleaseReference(), reason, financeOfficer);
        return toBatchResponse(saved);
    }

    public DisbursementBatchResponse resumeBatch(
            Long batchId, BatchDecisionRequest request, String financeEmail) {
        User financeOfficer = requireFinanceOfficer(getUser(financeEmail));
        DisbursementReleaseBatch batch = batchRepository.findByIdForUpdate(batchId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Release batch not found."));
        ensureBatchJurisdiction(financeOfficer, batch);

        if (batch.getStatus() != BatchReleaseStatus.ON_HOLD) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Only ON_HOLD batches can be resumed (current: " + batch.getStatus() + ").");
        }

        List<DisbursementInstallment> lockedInsts = lockBatchInstallments(batch);
        validateBatchReadyForExecution(batch, lockedInsts);

        batch.setStatus(BatchReleaseStatus.READY_FOR_RELEASE);
        batch.setDecisionReason(null);
        String remarks = request != null && trimOrNull(request.remarks()) != null
                ? request.remarks().trim()
                : "Resumed from hold after verification.";
        batch.setRemarks(remarks);

        for (DisbursementBatchItem item : batch.getItems()) {
            item.setItemStatus(BatchReleaseStatus.READY_FOR_RELEASE);
        }
        for (DisbursementInstallment inst : lockedInsts) {
            if (inst.getStatus() == InstallmentStatus.ON_HOLD || inst.getStatus() == InstallmentStatus.PLANNED) {
                inst.setStatus(InstallmentStatus.READY_FOR_DISBURSEMENT);
                installmentRepository.save(inst);
            }
        }

        DisbursementReleaseBatch saved = batchRepository.save(batch);
        recordTransactionsForBatch(saved, "RESUMED_TO_READY", BatchReleaseStatus.ON_HOLD.name(),
                BatchReleaseStatus.READY_FOR_RELEASE.name(), saved.getReleaseReference(), remarks, financeOfficer);
        return toBatchResponse(saved);
    }

    public DisbursementBatchResponse rejectBatch(
            Long batchId, BatchDecisionRequest request, String financeEmail) {
        User financeOfficer = requireFinanceOfficer(getUser(financeEmail));
        DisbursementReleaseBatch batch = batchRepository.findByIdForUpdate(batchId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Release batch not found."));
        ensureBatchJurisdiction(financeOfficer, batch);

        if (batch.getStatus() == BatchReleaseStatus.RELEASED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Released batches cannot be rejected.");
        }
        if (batch.getStatus() == BatchReleaseStatus.REJECTED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Release batch has already been rejected.");
        }

        String reason = request != null ? trimOrNull(request.reason() != null ? request.reason() : request.remarks()) : null;
        if (reason == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A rejection reason is required.");
        }

        BatchReleaseStatus prev = batch.getStatus();
        batch.setStatus(BatchReleaseStatus.REJECTED);
        batch.setDecisionReason(reason);
        batch.setRemarks(request != null && trimOrNull(request.remarks()) != null ? request.remarks().trim() : reason);
        // Clear unique release reference on rejected batch so a fresh reference isn't blocked if unconfirmed
        batch.setReleaseReference(null);

        for (DisbursementBatchItem item : batch.getItems()) {
            item.setItemStatus(BatchReleaseStatus.REJECTED);
            item.setActiveInstallmentLock(null); // Unlock installment so a corrected batch can be prepared later

            DisbursementInstallment inst = installmentRepository.findByIdForUpdate(item.getInstallment().getId())
                    .orElse(item.getInstallment());
            if (inst.getStatus() != InstallmentStatus.DISBURSED) {
                inst.setStatus(InstallmentStatus.PLANNED);
                installmentRepository.save(inst);
            }
            item.getPlan().addAuditEntry(new DisbursementPlanAudit(
                    item.getPlan(),
                    financeOfficer,
                    "BATCH_REJECTED",
                    String.format("Stage %d (%s) REJECTED by Finance Officer: %s",
                            batch.getStageNumber(), batch.getBatchCode(), reason)));
            planRepository.save(item.getPlan());
        }

        DisbursementReleaseBatch saved = batchRepository.save(batch);
        recordTransactionsForBatch(saved, "REJECTED", prev.name(), BatchReleaseStatus.REJECTED.name(),
                null, reason, financeOfficer);
        return toBatchResponse(saved);
    }

    @Transactional(readOnly = true)
    public List<DisbursementBatchResponse.SupportingDocumentSummary> getPlanDocuments(
            Long planId, String actorEmail) {
        User actor = getUser(actorEmail);
        DisbursementPlan plan = planRepository.findById(planId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Disbursement plan not found."));
        if (actor.getRole() != Role.ADMIN) {
            requireFinanceOfficer(actor);
            if (!matchesFinanceState(actor, plan)) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                        "Plan is outside the Finance Officer's state jurisdiction.");
            }
        }
        return collectAllPlanDocuments(plan);
    }

    @Transactional(readOnly = true)
    public ApplicationDocument getApplicationDocumentForFinance(
            Long planId, Long documentId, String actorEmail) {
        User actor = getUser(actorEmail);
        DisbursementPlan plan = planRepository.findById(planId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Disbursement plan not found."));
        if (actor.getRole() != Role.ADMIN) {
            requireFinanceOfficer(actor);
            if (!matchesFinanceState(actor, plan)) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                        "Plan is outside the Finance Officer's state jurisdiction.");
            }
        }
        GrantApplication app = plan.getApplication();
        if (app == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Application not found for this plan.");
        }
        return applicationDocumentRepository.findByIdAndApplication_Id(documentId, app.getId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Application document not found."));
    }

    // ==========================================
    // CONDITION EVALUATION & ENRICHED RESPONSES
    // ==========================================

    public DisbursementPlanResponse toEnrichedPlanResponse(DisbursementPlan plan) {
        GrantApplication app = plan.getApplication();
        Beneficiary ben = app != null ? app.getBeneficiary() : null;
        Scheme scheme = plan.getScheme();
        List<DisbursementInstallment> installments = plan.getInstallments() == null
                ? Collections.emptyList()
                : plan.getInstallments();

        BigDecimal scheduledTotal = installments.stream()
                .map(DisbursementInstallment::getAmount)
                .filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal approved = plan.getTotalApprovedAmount() != null ? plan.getTotalApprovedAmount() : BigDecimal.ZERO;
        BigDecimal disbursed = plan.getTotalDisbursedAmount() != null ? plan.getTotalDisbursedAmount() : BigDecimal.ZERO;
        BigDecimal remaining = approved.subtract(disbursed).max(BigDecimal.ZERO);

        List<DisbursementInstallmentResponse> instResponses = new ArrayList<>();
        List<DisbursementPlanResponse.StageReleaseSummaryResponse> stageSummaries = new ArrayList<>();

        for (DisbursementInstallment inst : installments) {
            StageEvaluation eval = evaluateInstallmentStage(plan, inst);
            instResponses.add(toInstallmentResponse(inst, eval));

            DisbursementBatchItem activeOrLatest = eval.latestItem();
            DisbursementReleaseBatch batch = activeOrLatest != null ? activeOrLatest.getBatch() : null;
            BigDecimal stagePlanned = inst.getAmount() != null ? inst.getAmount() : BigDecimal.ZERO;
            BigDecimal stageReleased = inst.getStatus() == InstallmentStatus.DISBURSED ? stagePlanned : BigDecimal.ZERO;
            BigDecimal stageRemaining = stagePlanned.subtract(stageReleased).max(BigDecimal.ZERO);

            String financeRemarks = inst.getDisbursementRemarks();
            if (financeRemarks == null && batch != null) {
                financeRemarks = batch.getDecisionReason() != null ? batch.getDecisionReason() : batch.getRemarks();
            }

            stageSummaries.add(new DisbursementPlanResponse.StageReleaseSummaryResponse(
                    inst.getId(),
                    inst.getInstallmentNumber(),
                    inst.getTitle(),
                    stagePlanned,
                    stageReleased,
                    stageRemaining,
                    inst.getPlannedReleaseDate(),
                    inst.getActualDisbursementDate(),
                    eval.effectiveStatus(),
                    inst.getPaymentReference() != null ? inst.getPaymentReference()
                            : (batch != null ? batch.getReleaseReference() : null),
                    financeRemarks,
                    inst.getDisbursedBy() != null ? inst.getDisbursedBy().getFullName()
                            : (batch != null && batch.getConfirmedBy() != null
                                    ? batch.getConfirmedBy().getFullName() : null),
                    batch != null ? batch.getId() : null,
                    batch != null ? batch.getBatchCode() : null,
                    eval.conditionsMet(),
                    eval.blockingReasons()));
        }

        List<DisbursementPlanResponse.PlanAuditEntryResponse> auditResponses = (plan.getAuditHistory() == null
                ? Collections.<DisbursementPlanAudit>emptyList()
                : plan.getAuditHistory()).stream()
                .map(a -> new DisbursementPlanResponse.PlanAuditEntryResponse(
                        a.getId(),
                        a.getAction(),
                        a.getDetails(),
                        a.getActor() != null ? a.getActor().getFullName() : "System",
                        a.getOccurredAt()))
                .toList();

        List<ReleaseTransactionResponse> releaseHistory = plan.getId() == null
                ? List.of()
                : transactionRepository.findByPlan_IdOrderByOccurredAtDesc(plan.getId()).stream()
                        .map(this::toTransactionResponse)
                        .toList();

        return new DisbursementPlanResponse(
                plan.getId(),
                app != null ? app.getId() : null,
                scheme != null ? scheme.getId() : null,
                scheme != null ? scheme.getSchemeName() : "Unknown Scheme",
                scheme != null ? scheme.getDepartment() : "General",
                ben != null ? ben.getId() : null,
                ben != null && ben.getUser() != null ? ben.getUser().getFullName() : "Beneficiary",
                resolveState(ben, app),
                resolveDistrict(ben, app),
                approved,
                disbursed,
                scheduledTotal,
                remaining,
                plan.getPlanStatus(),
                plan.getNotes(),
                plan.getCreatedBy() != null ? plan.getCreatedBy().getFullName() : "Admin",
                plan.getCreatedAt(),
                plan.getUpdatedAt(),
                instResponses,
                auditResponses,
                stageSummaries,
                releaseHistory);
    }

    private StageEvaluation evaluateInstallmentStage(DisbursementPlan plan, DisbursementInstallment inst) {
        List<DisbursementBatchItem> items = inst.getId() == null
                ? List.of()
                : batchItemRepository.findByInstallment_IdOrderByIdAsc(inst.getId());
        DisbursementBatchItem activeItem = items.stream()
                .filter(i -> i.getActiveInstallmentLock() != null)
                .findFirst()
                .orElse(null);
        DisbursementBatchItem latestItem = items.isEmpty() ? null : items.get(items.size() - 1);

        if (inst.getStatus() == InstallmentStatus.DISBURSED) {
            return new StageEvaluation(BatchReleaseStatus.RELEASED, true, List.of(), activeItem, latestItem);
        }

        List<String> blocking = validateStageConditions(plan, inst);
        boolean conditionsMet = blocking.isEmpty();

        BatchReleaseStatus effective;
        if (activeItem != null && activeItem.getBatch() != null) {
            effective = activeItem.getBatch().getStatus();
        } else if (inst.getStatus() == InstallmentStatus.ON_HOLD) {
            effective = BatchReleaseStatus.ON_HOLD;
        } else if (latestItem != null && latestItem.getItemStatus() == BatchReleaseStatus.REJECTED) {
            effective = conditionsMet ? BatchReleaseStatus.REJECTED : BatchReleaseStatus.PLANNED;
        } else if (conditionsMet) {
            effective = BatchReleaseStatus.READY_FOR_RELEASE;
        } else {
            effective = BatchReleaseStatus.PLANNED;
        }

        return new StageEvaluation(effective, conditionsMet, blocking, activeItem, latestItem);
    }

    public List<String> validateStageConditions(DisbursementPlan plan, DisbursementInstallment inst) {
        List<String> reasons = new ArrayList<>();
        if (plan.getPlanStatus() != DisbursementPlanStatus.ACTIVE) {
            reasons.add("Plan is not ACTIVE (" + plan.getPlanStatus() + ").");
            return reasons;
        }
        if (plan.getApplication() != null && plan.getApplication().getStatus() != GrantApplicationStatus.APPROVED) {
            reasons.add("Application status is not APPROVED.");
        }
        if (inst.getInstallmentNumber() != null && inst.getInstallmentNumber() > 1) {
            List<DisbursementInstallment> priors = (plan.getInstallments() == null ? List.<DisbursementInstallment>of()
                    : plan.getInstallments()).stream()
                    .filter(p -> p.getInstallmentNumber() != null
                            && p.getInstallmentNumber() < inst.getInstallmentNumber())
                    .sorted(Comparator.comparing(DisbursementInstallment::getInstallmentNumber))
                    .toList();

            for (DisbursementInstallment prior : priors) {
                if (prior.getStatus() != InstallmentStatus.DISBURSED) {
                    reasons.add("Stage " + prior.getInstallmentNumber() + " must be released first.");
                } else if (utilizationRepository != null && prior.getId() != null) {
                    boolean reportRequired = prior.isExpenditureReportRequired()
                            || utilizationRepository.existsByInstallment_Id(prior.getId());
                    if (reportRequired) {
                        List<GrantUtilizationRecord> reports = utilizationRepository.findByInstallment_Id(prior.getId());
                        boolean hasVerified = reports.stream().anyMatch(r -> r.getStatus() == GrantUtilizationStatus.VERIFIED);
                        boolean hasOpen = reports.stream().anyMatch(r ->
                                r.getStatus() != GrantUtilizationStatus.VERIFIED
                                        && r.getStatus() != GrantUtilizationStatus.REJECTED);
                        if (!hasVerified || hasOpen) {
                            reasons.add("Stage " + prior.getInstallmentNumber()
                                    + " requires a verified expenditure/utilization report.");
                        }
                    }
                }
            }
        }

        List<DisbursementMilestone> milestones = inst.getMilestones() == null ? List.of() : inst.getMilestones();
        for (DisbursementMilestone m : milestones) {
            if (Boolean.TRUE.equals(m.getNonCompliant())) {
                reasons.add("Milestone '" + m.getTitle() + "' is flagged non-compliant.");
            }
            List<MilestoneCompliance> activeComps = m.getCompliances() == null ? List.of()
                    : m.getCompliances().stream().filter(this::isEffectiveCompliance).toList();
            boolean compliancesDone = activeComps.stream().allMatch(this::isComplianceSatisfied);
            if (!compliancesDone) {
                reasons.add("Pending Stage " + inst.getInstallmentNumber()
                        + " compliance verification (Field, District, and Finance reviews required).");
            }
            boolean milestoneCompleted = m.getStatus() == MilestoneStatus.COMPLETED
                    && (m.getProgressPercentage() == null || m.getProgressPercentage() >= 100);
            if (!milestoneCompleted && (!compliancesDone || activeComps.isEmpty())) {
                reasons.add("Milestone '" + m.getTitle() + "' is not yet marked 100% completed.");
            }
        }
        return reasons;
    }

    private List<DisbursementInstallment> lockBatchInstallments(DisbursementReleaseBatch batch) {
        List<Long> ids = batch.getItems().stream()
                .map(i -> i.getInstallment().getId())
                .sorted()
                .toList();
        List<DisbursementInstallment> locked = new ArrayList<>();
        for (Long id : ids) {
            locked.add(installmentRepository.findByIdForUpdate(id)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Installment #" + id + " not found.")));
        }
        return locked;
    }

    private void validateBatchReadyForExecution(
            DisbursementReleaseBatch batch,
            List<DisbursementInstallment> lockedInstallments) {
        Map<Long, DisbursementInstallment> byId = lockedInstallments.stream()
                .collect(Collectors.toMap(DisbursementInstallment::getId, i -> i));

        for (DisbursementBatchItem item : batch.getItems()) {
            DisbursementInstallment inst = byId.get(item.getInstallment().getId());
            DisbursementPlan plan = inst.getPlan();
            if (plan == null || plan.getPlanStatus() != DisbursementPlanStatus.ACTIVE) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Plan #" + (plan != null ? plan.getId() : "?") + " is not ACTIVE.");
            }
            if (inst.getStatus() == InstallmentStatus.DISBURSED) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Installment #" + inst.getId() + " has already been disbursed.");
            }
            if (inst.getAmount() == null || item.getAllocatedAmount() == null
                    || item.getAllocatedAmount().compareTo(inst.getAmount()) != 0) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Stage allocation mismatch for Plan #" + plan.getId() + " Stage " + inst.getInstallmentNumber());
            }
            BigDecimal currentDisbursed = plan.getTotalDisbursedAmount() != null ? plan.getTotalDisbursedAmount() : BigDecimal.ZERO;
            if (currentDisbursed.add(item.getAllocatedAmount()).compareTo(plan.getTotalApprovedAmount()) > 0) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Release would exceed approved grant amount for Plan #" + plan.getId());
            }
            List<String> blocking = validateStageConditions(plan, inst);
            if (!blocking.isEmpty()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Conditions not met for Plan #" + plan.getId() + " Stage " + inst.getInstallmentNumber()
                                + ": " + String.join(" ", blocking));
            }
        }
    }

    private DisbursementBatchResponse toBatchResponse(DisbursementReleaseBatch batch) {
        List<DisbursementBatchResponse.BatchItemResponse> itemResponses = (batch.getItems() == null
                ? List.<DisbursementBatchItem>of()
                : batch.getItems()).stream()
                .map(item -> {
                    DisbursementPlan plan = item.getPlan();
                    DisbursementInstallment inst = item.getInstallment();
                    GrantApplication app = item.getApplication();
                    Beneficiary ben = item.getBeneficiary();
                    List<String> blocking = (plan != null && inst != null && inst.getStatus() != InstallmentStatus.DISBURSED)
                            ? validateStageConditions(plan, inst)
                            : List.of();
                    return new DisbursementBatchResponse.BatchItemResponse(
                            item.getId(),
                            plan != null ? plan.getId() : null,
                            inst != null ? inst.getId() : null,
                            app != null ? app.getId() : null,
                            ben != null ? ben.getId() : null,
                            ben != null && ben.getUser() != null ? ben.getUser().getFullName() : "Beneficiary",
                            resolveDistrict(ben, app),
                            resolveState(ben, app),
                            inst != null ? inst.getInstallmentNumber() : batch.getStageNumber(),
                            inst != null ? inst.getTitle() : batch.getTitle(),
                            inst != null ? inst.getPlannedReleaseDate() : batch.getPlannedReleaseDate(),
                            item.getAllocatedAmount(),
                            item.getReleasedAmount(),
                            item.getItemStatus(),
                            blocking.isEmpty(),
                            blocking,
                            collectSupportingDocuments(app, inst));
                })
                .toList();

        List<ReleaseTransactionResponse> txs = (batch.getId() == null
                ? List.<DisbursementReleaseTransaction>of()
                : transactionRepository.findByBatch_IdOrderByOccurredAtAsc(batch.getId())).stream()
                .map(this::toTransactionResponse)
                .toList();

        return new DisbursementBatchResponse(
                batch.getId(),
                batch.getBatchCode(),
                batch.getScheme() != null ? batch.getScheme().getId() : null,
                batch.getScheme() != null ? batch.getScheme().getSchemeName() : "Scheme",
                batch.getStageNumber(),
                batch.getTitle(),
                batch.getPlannedReleaseDate(),
                batch.getActualReleaseDate(),
                batch.getTotalBatchAmount(),
                batch.getReleasedAmount(),
                batch.getStatus(),
                batch.getReleaseReference(),
                batch.getPaymentMethod(),
                batch.getReleaseInstructionNote(),
                batch.getRemarks(),
                batch.getDecisionReason(),
                batch.getConditionSummary(),
                batch.getPreparedBy() != null ? batch.getPreparedBy().getFullName() : null,
                batch.getConfirmedBy() != null ? batch.getConfirmedBy().getFullName() : null,
                batch.getCreatedAt(),
                batch.getConfirmedAt(),
                itemResponses.size(),
                itemResponses,
                txs);
    }

    private List<DisbursementBatchResponse.SupportingDocumentSummary> collectAllPlanDocuments(DisbursementPlan plan) {
        List<DisbursementBatchResponse.SupportingDocumentSummary> docs = new ArrayList<>();
        GrantApplication app = plan.getApplication();
        if (app != null && app.getId() != null) {
            for (ApplicationDocumentResponse doc : applicationDocumentRepository.findMetadataByApplicationId(app.getId())) {
                docs.add(new DisbursementBatchResponse.SupportingDocumentSummary(
                        "APPLICATION",
                        doc.id(),
                        doc.fileName(),
                        "ATTACHED",
                        "/api/disbursements/plans/" + plan.getId() + "/application-documents/" + doc.id()));
            }
        }
        if (plan.getInstallments() != null) {
            for (DisbursementInstallment inst : plan.getInstallments()) {
                if (inst.getMilestones() != null) {
                    for (DisbursementMilestone m : inst.getMilestones()) {
                        if (m.getCompliances() != null) {
                            for (MilestoneCompliance c : m.getCompliances()) {
                                if (c.getDocumentData() != null && c.getDocumentData().length > 0) {
                                    docs.add(new DisbursementBatchResponse.SupportingDocumentSummary(
                                            "COMPLIANCE",
                                            c.getId(),
                                            "Stage " + inst.getInstallmentNumber() + ": " + c.getRequirementTitle()
                                                    + (c.getDocumentFileName() != null ? " (" + c.getDocumentFileName() + ")" : ""),
                                            c.getStatus().name(),
                                            "/api/disbursements/compliance/" + c.getId() + "/document"));
                                }
                            }
                        }
                    }
                }
            }
        }
        return docs;
    }

    private List<DisbursementBatchResponse.SupportingDocumentSummary> collectSupportingDocuments(
            GrantApplication app, DisbursementInstallment inst) {
        List<DisbursementBatchResponse.SupportingDocumentSummary> docs = new ArrayList<>();
        Long planId = inst != null && inst.getPlan() != null ? inst.getPlan().getId() : null;
        if (app != null && app.getId() != null && planId != null) {
            for (ApplicationDocumentResponse doc : applicationDocumentRepository.findMetadataByApplicationId(app.getId())) {
                docs.add(new DisbursementBatchResponse.SupportingDocumentSummary(
                        "APPLICATION",
                        doc.id(),
                        doc.fileName(),
                        "ATTACHED",
                        "/api/disbursements/plans/" + planId + "/application-documents/" + doc.id()));
            }
        }
        if (inst != null && inst.getMilestones() != null) {
            for (DisbursementMilestone m : inst.getMilestones()) {
                if (m.getCompliances() != null) {
                    for (MilestoneCompliance c : m.getCompliances()) {
                        if (c.getDocumentData() != null && c.getDocumentData().length > 0) {
                            docs.add(new DisbursementBatchResponse.SupportingDocumentSummary(
                                    "COMPLIANCE",
                                    c.getId(),
                                    c.getRequirementTitle() + (c.getDocumentFileName() != null
                                            ? " (" + c.getDocumentFileName() + ")" : ""),
                                    c.getStatus().name(),
                                    "/api/disbursements/compliance/" + c.getId() + "/document"));
                        }
                    }
                }
            }
        }
        return docs;
    }

    private DisbursementInstallmentResponse toInstallmentResponse(
            DisbursementInstallment inst, StageEvaluation eval) {
        List<DisbursementMilestone> milestones = inst.getMilestones() == null ? List.of() : inst.getMilestones();
        List<DisbursementMilestoneResponse> milestoneResponses = milestones.stream()
                .map(m -> new DisbursementMilestoneResponse(
                        m.getId(),
                        inst.getId(),
                        inst.getInstallmentNumber(),
                        inst.getTitle(),
                        inst.getPlan() != null ? inst.getPlan().getId() : null,
                        inst.getPlan() != null && inst.getPlan().getApplication() != null ? inst.getPlan().getApplication().getId() : null,
                        inst.getPlan() != null && inst.getPlan().getScheme() != null ? inst.getPlan().getScheme().getSchemeName() : null,
                        null,
                        m.getTitle(),
                        m.getDescription(),
                        m.getDueDate(),
                        m.getAmount(),
                        m.getStatus(),
                        m.getProgressPercentage(),
                        m.getNonCompliant(),
                        m.getNonComplianceReason(),
                        m.getCompletedAt(),
                        (m.getCompliances() == null ? List.<MilestoneCompliance>of() : m.getCompliances()).stream()
                                .filter(this::isEffectiveCompliance)
                                .map(c -> new MilestoneComplianceResponse(
                                        c.getId(), m.getId(), m.getTitle(),
                                        c.getRequirementTitle(), c.getDescription(), c.getSubmissionNotes(),
                                        c.getStatus(), c.getDocumentFileName(), c.getDocumentContentType(),
                                        c.getDocumentFileSize(), c.getDocumentData() != null && c.getDocumentData().length > 0,
                                        c.getSubmittedAt(),
                                        c.getSubmittedBy() != null ? c.getSubmittedBy().getFullName() : null,
                                        c.getVerifiedBy() != null ? c.getVerifiedBy().getFullName() : null,
                                        c.getVerifiedAt(), c.getVerificationRemarks(), c.isRequired(),
                                        c.getCurrentReviewStage() != null ? c.getCurrentReviewStage().name() : null,
                                        c.getCurrentReviewCycle()))
                                .toList()))
                .toList();

        return new DisbursementInstallmentResponse(
                inst.getId(),
                inst.getPlan() != null ? inst.getPlan().getId() : null,
                inst.getInstallmentNumber(),
                inst.getTitle(),
                inst.getPercentage(),
                inst.getAmount(),
                inst.getPlannedReleaseDate(),
                inst.getActualDisbursementDate(),
                inst.getStatus(),
                inst.getPaymentReference(),
                inst.getPaymentMethod(),
                inst.getDisbursedBy() != null ? inst.getDisbursedBy().getFullName() : null,
                inst.getDisbursementRemarks(),
                milestoneResponses,
                eval.conditionsMet());
    }

    private ReleaseTransactionResponse toTransactionResponse(DisbursementReleaseTransaction tx) {
        DisbursementReleaseBatch b = tx.getBatch();
        return new ReleaseTransactionResponse(
                tx.getId(),
                b != null ? b.getId() : null,
                b != null ? b.getBatchCode() : null,
                tx.getPlan() != null ? tx.getPlan().getId() : null,
                b != null && b.getScheme() != null ? b.getScheme().getSchemeName() : null,
                tx.getStageNumber(),
                tx.getAction(),
                tx.getFromStatus(),
                tx.getToStatus(),
                tx.getAmount(),
                tx.getReleaseReference(),
                tx.getRemarks(),
                tx.getActor() != null ? tx.getActor().getFullName() : "System",
                tx.getOccurredAt());
    }

    private void recordTransactionsForBatch(
            DisbursementReleaseBatch batch,
            String action,
            String fromStatus,
            String toStatus,
            String releaseReference,
            String remarks,
            User actor) {
        if (batch.getItems() == null || batch.getItems().isEmpty()) {
            transactionRepository.save(buildTx(batch, null, batch.getStageNumber(),
                    action, fromStatus, toStatus, batch.getTotalBatchAmount(), releaseReference, remarks, actor));
            return;
        }
        for (DisbursementBatchItem item : batch.getItems()) {
            transactionRepository.save(buildTx(
                    batch,
                    item.getPlan(),
                    batch.getStageNumber(),
                    action,
                    fromStatus,
                    toStatus,
                    item.getAllocatedAmount(),
                    releaseReference,
                    remarks,
                    actor));
        }
    }

    private DisbursementReleaseTransaction buildTx(
            DisbursementReleaseBatch batch,
            DisbursementPlan plan,
            Integer stageNumber,
            String action,
            String fromStatus,
            String toStatus,
            BigDecimal amount,
            String releaseReference,
            String remarks,
            User actor) {
        DisbursementReleaseTransaction tx = new DisbursementReleaseTransaction();
        tx.setBatch(batch);
        tx.setPlan(plan);
        tx.setStageNumber(stageNumber);
        tx.setAction(action);
        tx.setFromStatus(fromStatus);
        tx.setToStatus(toStatus);
        tx.setAmount(amount != null ? amount : BigDecimal.ZERO);
        tx.setReleaseReference(releaseReference);
        tx.setRemarks(remarks);
        tx.setActor(actor);
        return tx;
    }

    private boolean isEffectiveCompliance(MilestoneCompliance c) {
        if (c == null) return false;
        if (c.getRequirement() != null) return c.getRequirement().isActive();
        boolean hasDoc = c.getDocumentData() != null && c.getDocumentData().length > 0;
        boolean hasHistory = c.getReviewHistory() != null && !c.getReviewHistory().isEmpty();
        boolean pending = c.getStatus() == ComplianceStatus.PENDING || c.getStatus() == ComplianceStatus.OVERDUE;
        if (!hasDoc && !hasHistory && pending && c.getRequirementTitle() != null
                && ((c.getRequirementTitle().startsWith("Stage ")
                        && c.getRequirementTitle().endsWith("Utilization Certificate & Invoices"))
                        || "Milestone Completion Certificate".equals(c.getRequirementTitle()))) {
            return false;
        }
        return true;
    }

    private boolean isComplianceSatisfied(MilestoneCompliance c) {
        if (c == null) return false;
        if (!c.isRequired()) return true;
        if (c.getStatus() == ComplianceStatus.WAIVED) return true;
        if (c.getStatus() != ComplianceStatus.PAYMENT_ELIGIBLE) return false;
        int cycle = c.getCurrentReviewCycle();
        if (cycle <= 0 || c.getStageReviews() == null || c.getStageReviews().isEmpty()) {
            return false;
        }
        boolean hasField = c.getStageReviews().stream().anyMatch(r ->
                Objects.equals(r.getReviewCycle(), cycle) && r.getStage() == VerificationStage.FIELD && "APPROVED".equals(r.getDecision()));
        boolean hasDistrict = c.getStageReviews().stream().anyMatch(r ->
                Objects.equals(r.getReviewCycle(), cycle) && r.getStage() == VerificationStage.DISTRICT && "APPROVED".equals(r.getDecision()));
        boolean hasFinance = c.getStageReviews().stream().anyMatch(r ->
                Objects.equals(r.getReviewCycle(), cycle) && r.getStage() == VerificationStage.FINANCE && "APPROVED".equals(r.getDecision()));
        return hasField && hasDistrict && hasFinance;
    }

    private User getUser(String email) {
        return userRepository.findByEmail(email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found."));
    }

    private User requireFinanceOfficer(User actor) {
        if (actor == null || actor.getRole() != Role.OFFICER
                || !"FINANCE".equalsIgnoreCase(actor.getOfficerLevel())
                || !Boolean.TRUE.equals(actor.getActive())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Only active Finance Officers can perform finance batch release operations.");
        }
        return actor;
    }

    private boolean matchesBatchJurisdiction(User financeOfficer, DisbursementReleaseBatch batch) {
        if (batch == null || batch.getItems() == null || batch.getItems().isEmpty()) {
            return false;
        }
        return batch.getItems().stream().allMatch(item -> matchesFinanceState(financeOfficer, item.getPlan()));
    }

    private void ensureBatchJurisdiction(User financeOfficer, DisbursementReleaseBatch batch) {
        if (!matchesBatchJurisdiction(financeOfficer, batch)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Release batch is outside the Finance Officer's state jurisdiction.");
        }
    }

    private boolean matchesFinanceState(User financeOfficer, DisbursementPlan plan) {
        if (plan == null || plan.getApplication() == null) {
            return false;
        }
        GrantApplication app = plan.getApplication();
        Beneficiary ben = app.getBeneficiary();
        if (financeOfficer.getJurisdictionStateId() != null) {
            Long benStateId = app.getState() != null ? app.getState().getId()
                    : (ben != null && ben.getStateEntity() != null ? ben.getStateEntity().getId() : null);
            if (benStateId != null) {
                return Objects.equals(financeOfficer.getJurisdictionStateId(), benStateId);
            }
        }
        String benState = resolveState(ben, app);
        String offState = financeOfficer.getJurisdictionState();
        if (benState == null || benState.isBlank() || offState == null || offState.isBlank()) {
            return false;
        }
        return benState.replaceAll("\\s+", "").equalsIgnoreCase(offState.replaceAll("\\s+", ""));
    }

    private String resolveState(Beneficiary ben, GrantApplication app) {
        if (app != null && app.getState() != null && app.getState().getName() != null) {
            return app.getState().getName();
        }
        if (ben != null && ben.getStateEntity() != null && ben.getStateEntity().getName() != null) {
            return ben.getStateEntity().getName();
        }
        return ben != null ? ben.getState() : null;
    }

    private String resolveDistrict(Beneficiary ben, GrantApplication app) {
        if (app != null && app.getDistrict() != null && app.getDistrict().getName() != null) {
            return app.getDistrict().getName();
        }
        if (ben != null && ben.getDistrictEntity() != null && ben.getDistrictEntity().getName() != null) {
            return ben.getDistrictEntity().getName();
        }
        return ben != null ? ben.getDistrict() : null;
    }

    private String lockKeyFor(Long installmentId) {
        return "INST-" + installmentId;
    }

    private String generateBatchCode(Integer stageNumber) {
        String datePart = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMddHHmmss"));
        String randomSuffix = UUID.randomUUID().toString().substring(0, 6).toUpperCase(Locale.ROOT);
        return "REL-S" + stageNumber + "-" + datePart + "-" + randomSuffix;
    }

    private String trimOrNull(String val) {
        return val == null || val.isBlank() ? null : val.trim();
    }

    private record StageEvaluation(
            BatchReleaseStatus effectiveStatus,
            boolean conditionsMet,
            List<String> blockingReasons,
            DisbursementBatchItem activeItem,
            DisbursementBatchItem latestItem
    ) {}
}

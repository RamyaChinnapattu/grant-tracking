package com.grantora.dto;

import com.grantora.entity.BatchReleaseStatus;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public record FinanceDashboardResponse(
        BigDecimal totalPlannedAmount,
        BigDecimal totalReleasedAmount,
        BigDecimal remainingAmount,
        long pendingReleaseBatchesCount,
        long totalPlansCount,
        long totalBeneficiariesCount,
        long readyStagesCount,
        long onHoldBatchesCount,
        long rejectedBatchesCount,
        List<DisbursementPlanResponse> plans,
        List<DisbursementBatchResponse> batches,
        List<EligibleStageCandidate> eligibleCandidates,
        List<ReleaseTransactionResponse> releaseHistory
) {
    public record EligibleStageCandidate(
            Long planId,
            Long installmentId,
            Long applicationId,
            Long schemeId,
            String schemeName,
            Long beneficiaryId,
            String beneficiaryName,
            String beneficiaryDistrict,
            String beneficiaryState,
            Integer stageNumber,
            String stageTitle,
            BigDecimal plannedAmount,
            LocalDate plannedReleaseDate,
            LocalDateTime actualReleaseDate,
            BatchReleaseStatus stageStatus,
            boolean conditionsMet,
            boolean lockedInActiveBatch,
            Long activeBatchId,
            String activeBatchCode,
            List<String> blockingReasons,
            List<DisbursementBatchResponse.SupportingDocumentSummary> supportingDocuments
    ) {}
}

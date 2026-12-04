package com.grantora.dto;

import com.grantora.entity.BatchReleaseStatus;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public record DisbursementBatchResponse(
        Long id,
        String batchCode,
        Long schemeId,
        String schemeName,
        Integer stageNumber,
        String title,
        LocalDate plannedReleaseDate,
        LocalDateTime actualReleaseDate,
        BigDecimal totalBatchAmount,
        BigDecimal releasedAmount,
        BatchReleaseStatus status,
        String releaseReference,
        String paymentMethod,
        String releaseInstructionNote,
        String remarks,
        String decisionReason,
        String conditionSummary,
        String preparedByName,
        String confirmedByName,
        LocalDateTime createdAt,
        LocalDateTime confirmedAt,
        int beneficiaryCount,
        List<BatchItemResponse> items,
        List<ReleaseTransactionResponse> transactions
) {
    public record SupportingDocumentSummary(
            String sourceType,
            Long documentId,
            String title,
            String status,
            String downloadUrl
    ) {}

    public record BatchItemResponse(
            Long id,
            Long planId,
            Long installmentId,
            Long applicationId,
            Long beneficiaryId,
            String beneficiaryName,
            String beneficiaryDistrict,
            String beneficiaryState,
            Integer stageNumber,
            String stageTitle,
            LocalDate plannedReleaseDate,
            BigDecimal allocatedAmount,
            BigDecimal releasedAmount,
            BatchReleaseStatus itemStatus,
            boolean conditionReady,
            List<String> blockingReasons,
            List<SupportingDocumentSummary> supportingDocuments
    ) {}
}

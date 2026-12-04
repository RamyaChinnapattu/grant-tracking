package com.grantora.dto;

import com.grantora.entity.BatchReleaseStatus;
import com.grantora.entity.DisbursementPlanStatus;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public record DisbursementPlanResponse(
    Long id,
    Long applicationId,
    Long schemeId,
    String schemeName,
    String schemeDepartment,
    Long beneficiaryId,
    String beneficiaryName,
    String beneficiaryState,
    String beneficiaryDistrict,
    BigDecimal totalApprovedAmount,
    BigDecimal totalDisbursedAmount,
    BigDecimal totalScheduledAmount,
    BigDecimal remainingAmount,
    DisbursementPlanStatus planStatus,
    String notes,
    String createdByName,
    LocalDateTime createdAt,
    LocalDateTime updatedAt,
    List<DisbursementInstallmentResponse> installments,
    List<PlanAuditEntryResponse> auditHistory,
    List<StageReleaseSummaryResponse> stageSummaries,
    List<ReleaseTransactionResponse> releaseHistory
) {
    public DisbursementPlanResponse(
            Long id,
            Long applicationId,
            Long schemeId,
            String schemeName,
            String schemeDepartment,
            Long beneficiaryId,
            String beneficiaryName,
            String beneficiaryState,
            String beneficiaryDistrict,
            BigDecimal totalApprovedAmount,
            BigDecimal totalDisbursedAmount,
            BigDecimal totalScheduledAmount,
            BigDecimal remainingAmount,
            DisbursementPlanStatus planStatus,
            String notes,
            String createdByName,
            LocalDateTime createdAt,
            LocalDateTime updatedAt,
            List<DisbursementInstallmentResponse> installments) {
        this(
                id,
                applicationId,
                schemeId,
                schemeName,
                schemeDepartment,
                beneficiaryId,
                beneficiaryName,
                beneficiaryState,
                beneficiaryDistrict,
                totalApprovedAmount,
                totalDisbursedAmount,
                totalScheduledAmount,
                remainingAmount,
                planStatus,
                notes,
                createdByName,
                createdAt,
                updatedAt,
                installments,
                List.of(),
                List.of(),
                List.of());
    }

    public record PlanAuditEntryResponse(
            Long id,
            String action,
            String details,
            String actorName,
            LocalDateTime occurredAt
    ) {}

    public record StageReleaseSummaryResponse(
            Long installmentId,
            Integer stageNumber,
            String title,
            BigDecimal plannedAmount,
            BigDecimal releasedAmount,
            BigDecimal remainingAmount,
            LocalDate plannedReleaseDate,
            LocalDateTime actualReleaseDate,
            BatchReleaseStatus releaseStatus,
            String releaseReference,
            String financeRemarks,
            String releasedByName,
            Long batchId,
            String batchCode,
            boolean conditionsMet,
            List<String> blockingReasons
    ) {}
}

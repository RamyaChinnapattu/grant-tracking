package com.grantora.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public record CreateBatchReleaseRequest(
        @NotNull(message = "Scheme ID is required") Long schemeId,
        @NotNull(message = "Stage number is required") @Min(1) @Max(3) Integer stageNumber,
        String title,
        LocalDate plannedReleaseDate,
        BigDecimal totalBatchAmount,
        String releaseReference,
        String paymentMethod,
        String remarks,
        boolean submitForConfirmation,
        @NotEmpty(message = "At least one beneficiary stage allocation must be selected")
        List<@Valid BatchItemAllocationRequest> items
) {
    public record BatchItemAllocationRequest(
            @NotNull(message = "Installment ID is required") Long installmentId,
            @NotNull(message = "Allocated amount is required") @DecimalMin(value = "0.01", message = "Allocated amount must be positive")
            BigDecimal allocatedAmount
    ) {}
}

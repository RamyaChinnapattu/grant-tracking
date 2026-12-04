package com.grantora.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import java.util.List;

public record AmendDisbursementPlanRequest(
        @NotBlank(message = "Amendment reason is required for audit trail")
        String amendmentReason,
        String notes,
        @NotEmpty(message = "Installment stages are required")
        List<@Valid InstallmentRequest> installments
) {}

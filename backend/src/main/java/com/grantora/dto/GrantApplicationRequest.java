package com.grantora.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.List;

public record GrantApplicationRequest(
        @NotNull Long schemeId,
        @NotBlank @Size(max = 10000) String applicationDetails,
        @NotNull @DecimalMin(value = "0.01") @Digits(integer = 10, fraction = 2)
        BigDecimal requestedAmount,
        @Size(max = 100) List<EligibilityAnswer> eligibilityAnswers,
        @JsonAlias({"applicationSubmissionStatus"})
        @Size(max = 40) String submissionStatus
) {
    public GrantApplicationRequest(
            Long schemeId,
            String applicationDetails,
            BigDecimal requestedAmount,
            List<EligibilityAnswer> eligibilityAnswers) {
        this(schemeId, applicationDetails, requestedAmount, eligibilityAnswers, null);
    }
}

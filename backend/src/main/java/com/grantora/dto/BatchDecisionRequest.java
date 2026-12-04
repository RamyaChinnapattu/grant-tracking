package com.grantora.dto;

import java.time.LocalDate;

public record BatchDecisionRequest(
        String releaseReference,
        String paymentMethod,
        LocalDate actualReleaseDate,
        String remarks,
        String reason
) {}

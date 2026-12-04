package com.grantora.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record ReleaseTransactionResponse(
        Long id,
        Long batchId,
        String batchCode,
        Long planId,
        String schemeName,
        Integer stageNumber,
        String action,
        String fromStatus,
        String toStatus,
        BigDecimal amount,
        String releaseReference,
        String remarks,
        String actorName,
        LocalDateTime occurredAt
) {}

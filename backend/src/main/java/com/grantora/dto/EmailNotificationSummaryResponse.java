package com.grantora.dto;

import java.time.LocalDateTime;
import java.util.List;

public record EmailNotificationSummaryResponse(
        boolean mailEnabled,
        boolean smtpConfigured,
        String smtpHost,
        int smtpPort,
        String fromAddress,
        String configurationMessage,
        long queuedCount,
        long sentToSmtpCount,
        long failedCount,
        long totalCount,
        List<EmailLogEntryResponse> logs
) {
    public record EmailLogEntryResponse(
            Long id,
            Long beneficiaryId,
            Long userId,
            Long applicationId,
            String recipientEmail,
            String notificationType,
            String triggerEvent,
            String subject,
            String status,
            int attemptCount,
            LocalDateTime createdAt,
            LocalDateTime lastAttemptAt,
            LocalDateTime sentAt,
            String failureReason
    ) {}
}

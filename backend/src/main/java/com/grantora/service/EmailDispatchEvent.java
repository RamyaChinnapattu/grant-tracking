package com.grantora.service;

public record EmailDispatchEvent(
        Long emailLogId,
        EmailDeliveryExecutor.SmtpRuntimeConfig runtimeConfig
) {
    public EmailDispatchEvent(Long emailLogId) {
        this(emailLogId, null);
    }
}

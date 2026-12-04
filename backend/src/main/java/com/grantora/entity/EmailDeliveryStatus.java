package com.grantora.entity;

public enum EmailDeliveryStatus {
    QUEUED,
    SENT_TO_SMTP,
    FAILED,
    /** Legacy alias kept for backwards database compatibility; migrated to QUEUED */
    PENDING,
    /** Legacy alias kept for backwards database compatibility; migrated to SENT_TO_SMTP */
    SENT;

    public boolean isQueued() {
        return this == QUEUED || this == PENDING;
    }

    public boolean isSentToSmtp() {
        return this == SENT_TO_SMTP || this == SENT;
    }
}

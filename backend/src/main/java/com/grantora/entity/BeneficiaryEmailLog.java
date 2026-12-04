package com.grantora.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "beneficiary_email_logs", indexes = {
    @Index(name = "ix_email_log_app", columnList = "application_id"),
    @Index(name = "ix_email_log_beneficiary", columnList = "beneficiary_id"),
    @Index(name = "ix_email_log_user", columnList = "user_id"),
    @Index(name = "ix_email_log_status", columnList = "status"),
    @Index(name = "ix_email_log_idempotency", columnList = "idempotency_key", unique = true)
})
public class BeneficiaryEmailLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "beneficiary_id")
    private Long beneficiaryId;

    @Column(name = "user_id")
    private Long userId;

    @Column(name = "application_id")
    private Long applicationId;

    @Column(name = "recipient_email", nullable = false, length = 150)
    private String recipientEmail;

    @Column(name = "notification_type", nullable = false, length = 50)
    @Enumerated(EnumType.STRING)
    private BeneficiaryEmailType notificationType;

    @Column(name = "trigger_event", length = 100)
    private String triggerEvent;

    @Column(name = "subject", nullable = false, length = 250)
    private String subject;

    @Column(name = "plain_text_body", columnDefinition = "TEXT")
    private String plainTextBody;

    @Column(name = "html_body", columnDefinition = "LONGTEXT")
    private String htmlBody;

    @Column(name = "idempotency_key", nullable = false, unique = true, length = 180)
    private String idempotencyKey;

    @Column(name = "status", nullable = false, length = 30)
    @Enumerated(EnumType.STRING)
    private EmailDeliveryStatus status = EmailDeliveryStatus.QUEUED;

    @Column(name = "attempt_count", nullable = false)
    private int attemptCount = 0;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(name = "last_attempt_at")
    private LocalDateTime lastAttemptAt;

    @Column(name = "next_retry_at")
    private LocalDateTime nextRetryAt;

    @Column(name = "sent_at")
    private LocalDateTime sentAt;

    @Column(name = "failure_reason", columnDefinition = "TEXT")
    private String failureReason;

    public BeneficiaryEmailLog() {
    }

    public BeneficiaryEmailLog(Long beneficiaryId, Long applicationId, String recipientEmail,
                               BeneficiaryEmailType notificationType, String subject, String idempotencyKey) {
        this(beneficiaryId, null, applicationId, recipientEmail, notificationType,
                notificationType != null ? notificationType.name() : null, subject, null, null, idempotencyKey);
    }

    public BeneficiaryEmailLog(Long beneficiaryId, Long userId, Long applicationId, String recipientEmail,
                               BeneficiaryEmailType notificationType, String triggerEvent,
                               String subject, String plainTextBody, String htmlBody, String idempotencyKey) {
        this.beneficiaryId = beneficiaryId;
        this.userId = userId;
        this.applicationId = applicationId;
        this.recipientEmail = recipientEmail;
        this.notificationType = notificationType;
        this.triggerEvent = triggerEvent;
        this.subject = subject;
        this.plainTextBody = plainTextBody;
        this.htmlBody = htmlBody;
        this.idempotencyKey = idempotencyKey;
        this.status = EmailDeliveryStatus.QUEUED;
        this.attemptCount = 0;
        this.createdAt = LocalDateTime.now();
    }

    public Long getId() {
        return id;
    }

    public Long getBeneficiaryId() {
        return beneficiaryId;
    }

    public void setBeneficiaryId(Long beneficiaryId) {
        this.beneficiaryId = beneficiaryId;
    }

    public Long getUserId() {
        return userId;
    }

    public void setUserId(Long userId) {
        this.userId = userId;
    }

    public Long getApplicationId() {
        return applicationId;
    }

    public void setApplicationId(Long applicationId) {
        this.applicationId = applicationId;
    }

    public String getRecipientEmail() {
        return recipientEmail;
    }

    public void setRecipientEmail(String recipientEmail) {
        this.recipientEmail = recipientEmail;
    }

    public BeneficiaryEmailType getNotificationType() {
        return notificationType;
    }

    public void setNotificationType(BeneficiaryEmailType notificationType) {
        this.notificationType = notificationType;
    }

    public String getTriggerEvent() {
        return triggerEvent;
    }

    public void setTriggerEvent(String triggerEvent) {
        this.triggerEvent = triggerEvent;
    }

    public String getSubject() {
        return subject;
    }

    public void setSubject(String subject) {
        this.subject = subject;
    }

    public String getPlainTextBody() {
        return plainTextBody;
    }

    public void setPlainTextBody(String plainTextBody) {
        this.plainTextBody = plainTextBody;
    }

    public String getHtmlBody() {
        return htmlBody;
    }

    public void setHtmlBody(String htmlBody) {
        this.htmlBody = htmlBody;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public void setIdempotencyKey(String idempotencyKey) {
        this.idempotencyKey = idempotencyKey;
    }

    public EmailDeliveryStatus getStatus() {
        return status;
    }

    public void setStatus(EmailDeliveryStatus status) {
        this.status = status;
    }

    public int getAttemptCount() {
        return attemptCount;
    }

    public void setAttemptCount(int attemptCount) {
        this.attemptCount = attemptCount;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }

    public LocalDateTime getLastAttemptAt() {
        return lastAttemptAt;
    }

    public void setLastAttemptAt(LocalDateTime lastAttemptAt) {
        this.lastAttemptAt = lastAttemptAt;
    }

    public LocalDateTime getNextRetryAt() {
        return nextRetryAt;
    }

    public void setNextRetryAt(LocalDateTime nextRetryAt) {
        this.nextRetryAt = nextRetryAt;
    }

    public LocalDateTime getSentAt() {
        return sentAt;
    }

    public void setSentAt(LocalDateTime sentAt) {
        this.sentAt = sentAt;
    }

    public String getFailureReason() {
        return failureReason;
    }

    public void setFailureReason(String failureReason) {
        this.failureReason = failureReason;
    }

    public void recordAttempt() {
        this.attemptCount += 1;
        this.lastAttemptAt = LocalDateTime.now();
    }

    public void markSent() {
        this.status = EmailDeliveryStatus.SENT_TO_SMTP;
        this.sentAt = LocalDateTime.now();
        this.lastAttemptAt = this.sentAt;
        this.nextRetryAt = null;
        this.failureReason = null;
    }

    public void markFailed(String reason) {
        markFailed(reason, null);
    }

    public void markFailed(String reason, LocalDateTime nextRetryAt) {
        this.status = EmailDeliveryStatus.FAILED;
        this.failureReason = reason;
        this.lastAttemptAt = LocalDateTime.now();
        this.nextRetryAt = nextRetryAt;
    }
}

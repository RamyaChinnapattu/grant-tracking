package com.grantora.service;

import com.grantora.entity.BeneficiaryEmailLog;
import com.grantora.entity.EmailDeliveryStatus;
import com.grantora.repository.BeneficiaryEmailLogRepository;
import jakarta.mail.internet.AddressException;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.List;

@Service
public class EmailDeliveryExecutor {

    private static final Logger log = LoggerFactory.getLogger(EmailDeliveryExecutor.class);

    public record SmtpRuntimeConfig(
            boolean mailEnabled,
            boolean validateSmtpProperties,
            String smtpHost,
            int smtpPort,
            String smtpUsername,
            String smtpPassword,
            boolean smtpAuth,
            String fromAddress,
            String fromName,
            int maxRetryAttempts
    ) {}

    private final ObjectProvider<JavaMailSender> mailSenderProvider;
    private final BeneficiaryEmailLogRepository emailLogRepository;

    @Value("${grantora.mail.enabled:false}")
    private boolean mailEnabled;

    @Value("${spring.mail.host:}")
    private String smtpHost;

    @Value("${spring.mail.port:587}")
    private int smtpPort;

    @Value("${spring.mail.username:}")
    private String smtpUsername;

    @Value("${spring.mail.password:}")
    private String smtpPassword;

    @Value("${spring.mail.properties.mail.smtp.auth:true}")
    private boolean smtpAuth;

    @Value("${grantora.mail.from-address:notifications@grantora.gov.in}")
    private String fromAddress;

    @Value("${grantora.mail.from-name:Grantora Administration}")
    private String fromName;

    @Value("${grantora.mail.max-retries:3}")
    private int maxRetryAttempts;

    public EmailDeliveryExecutor(
            ObjectProvider<JavaMailSender> mailSenderProvider,
            BeneficiaryEmailLogRepository emailLogRepository) {
        this.mailSenderProvider = mailSenderProvider;
        this.emailLogRepository = emailLogRepository;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void onEmailQueued(EmailDispatchEvent event) {
        if (event == null || event.emailLogId() == null) {
            return;
        }
        attemptDelivery(event.emailLogId(), event.runtimeConfig());
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public BeneficiaryEmailLog attemptDelivery(Long logId) {
        return attemptDelivery(logId, null);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public BeneficiaryEmailLog attemptDelivery(Long logId, SmtpRuntimeConfig overrideConfig) {
        BeneficiaryEmailLog logEntry = emailLogRepository.findById(logId).orElse(null);
        if (logEntry == null) {
            return null;
        }
        if (logEntry.getStatus() != null && logEntry.getStatus().isSentToSmtp()) {
            return logEntry;
        }

        SmtpRuntimeConfig cfg = overrideConfig != null ? overrideConfig : currentConfig();
        return executeSmtpSend(logEntry, cfg, emailLogRepository, mailSenderProvider);
    }

    @Scheduled(fixedDelayString = "${grantora.mail.retry-delay-ms:300000}")
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void scheduledRetryFailedAndQueued() {
        SmtpRuntimeConfig cfg = currentConfig();
        if (!cfg.mailEnabled() || mailSenderProvider.getIfAvailable() == null) {
            return;
        }
        if (cfg.smtpAuth() && (isBlank(cfg.smtpUsername()) || isBlank(cfg.smtpPassword()))) {
            return;
        }
        List<BeneficiaryEmailLog> eligible = emailLogRepository.findRetryEligible(
                List.of(EmailDeliveryStatus.FAILED, EmailDeliveryStatus.QUEUED, EmailDeliveryStatus.PENDING),
                Math.max(1, cfg.maxRetryAttempts()),
                LocalDateTime.now());
        for (BeneficiaryEmailLog entry : eligible) {
            if (!isBlank(entry.getHtmlBody())) {
                executeSmtpSend(entry, cfg, emailLogRepository, mailSenderProvider);
            }
        }
    }

    public SmtpRuntimeConfig currentConfig() {
        return new SmtpRuntimeConfig(
                mailEnabled,
                true,
                smtpHost != null ? smtpHost.trim() : "",
                smtpPort,
                smtpUsername != null ? smtpUsername.trim() : "",
                smtpPassword != null ? smtpPassword : "",
                smtpAuth,
                fromAddress != null ? fromAddress.trim() : "",
                fromName != null ? fromName.trim() : "Grantora Administration",
                Math.max(1, maxRetryAttempts)
        );
    }

    public static BeneficiaryEmailLog executeSmtpSend(
            BeneficiaryEmailLog logEntry,
            SmtpRuntimeConfig cfg,
            BeneficiaryEmailLogRepository repo,
            ObjectProvider<JavaMailSender> senderProvider) {

        String recipient = logEntry.getRecipientEmail() != null ? logEntry.getRecipientEmail().trim() : "";
        if (!isValidEmailAddress(recipient)) {
            logEntry.recordAttempt();
            logEntry.markFailed("Invalid recipient email address format: '" + recipient + "'", null);
            return repo.save(logEntry);
        }

        JavaMailSender mailSender = senderProvider != null ? senderProvider.getIfAvailable() : null;
        if (!cfg.mailEnabled()) {
            logEntry.setStatus(EmailDeliveryStatus.QUEUED);
            logEntry.setFailureReason("Email delivery is disabled (GRANTORA_MAIL_ENABLED=false). Queued safely without dropping.");
            return repo.save(logEntry);
        }

        if (mailSender == null) {
            logEntry.recordAttempt();
            logEntry.markFailed("JavaMailSender bean unavailable. Configure SPRING_MAIL_HOST and SMTP properties.",
                    nextRetryTime(logEntry.getAttemptCount(), cfg.maxRetryAttempts()));
            return repo.save(logEntry);
        }

        if (cfg.validateSmtpProperties() && isBlank(cfg.smtpHost())) {
            logEntry.recordAttempt();
            logEntry.markFailed("SMTP host is not configured (SPRING_MAIL_HOST).",
                    nextRetryTime(logEntry.getAttemptCount(), cfg.maxRetryAttempts()));
            return repo.save(logEntry);
        }

        if (cfg.validateSmtpProperties() && cfg.smtpAuth() && (isBlank(cfg.smtpUsername()) || isBlank(cfg.smtpPassword()))) {
            logEntry.recordAttempt();
            logEntry.markFailed(
                    "SMTP authentication credentials missing: configure GRANTORA_EMAIL and GRANTORA_EMAIL_PASSWORD environment variables.",
                    nextRetryTime(logEntry.getAttemptCount(), cfg.maxRetryAttempts()));
            return repo.save(logEntry);
        }

        String resolvedFrom = resolveFromAddress(cfg);
        if (!isValidEmailAddress(resolvedFrom)) {
            logEntry.recordAttempt();
            logEntry.markFailed("Invalid sender address configured (GRANTORA_MAIL_FROM): '" + resolvedFrom + "'", null);
            return repo.save(logEntry);
        }

        logEntry.recordAttempt();
        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(
                    message,
                    MimeMessageHelper.MULTIPART_MODE_MIXED_RELATED,
                    StandardCharsets.UTF_8.name()
            );

            helper.setTo(recipient);
            helper.setFrom(new InternetAddress(resolvedFrom,
                    !isBlank(cfg.fromName()) ? cfg.fromName() : "Grantora Administration",
                    StandardCharsets.UTF_8.name()));
            helper.setSubject(logEntry.getSubject());

            String plain = !isBlank(logEntry.getPlainTextBody())
                    ? logEntry.getPlainTextBody()
                    : stripHtmlFallback(logEntry.getHtmlBody(), logEntry.getSubject());
            String html = !isBlank(logEntry.getHtmlBody())
                    ? logEntry.getHtmlBody()
                    : "<pre>" + plain + "</pre>";

            helper.setText(plain, html);

            mailSender.send(message);

            logEntry.markSent();
            log.info("Email #{} sent to SMTP provider for {} [Type: {}, Trigger: {}]",
                    logEntry.getId(), recipient, logEntry.getNotificationType(), logEntry.getTriggerEvent());
            return repo.save(logEntry);

        } catch (Exception ex) {
            String rawMsg = ex.getMessage() != null ? ex.getMessage() : ex.getClass().getSimpleName();
            String safeMsg = sanitizeError(rawMsg, cfg.smtpPassword());
            LocalDateTime retryAt = nextRetryTime(logEntry.getAttemptCount(), cfg.maxRetryAttempts());
            logEntry.markFailed(safeMsg, retryAt);
            log.error("Failed SMTP send for email log #{} to {} (attempt {}/{}): {}",
                    logEntry.getId(), recipient, logEntry.getAttemptCount(), cfg.maxRetryAttempts(), safeMsg);
            return repo.save(logEntry);
        }
    }

    public static boolean isValidEmailAddress(String email) {
        if (isBlank(email) || email.contains(" ")) {
            return false;
        }
        int atIdx = email.indexOf('@');
        if (atIdx <= 0 || atIdx != email.lastIndexOf('@')) {
            return false;
        }
        String domain = email.substring(atIdx + 1);
        if (!domain.contains(".") || domain.startsWith(".") || domain.endsWith(".")) {
            return false;
        }
        try {
            InternetAddress parsed = new InternetAddress(email, true);
            parsed.validate();
            return true;
        } catch (AddressException ex) {
            return false;
        }
    }

    private static String resolveFromAddress(SmtpRuntimeConfig cfg) {
        if (!isBlank(cfg.fromAddress())) {
            return cfg.fromAddress();
        }
        return cfg.smtpUsername();
    }

    private static LocalDateTime nextRetryTime(int currentAttempts, int maxAttempts) {
        if (currentAttempts >= maxAttempts) {
            return null;
        }
        long delayMinutes = Math.min(60, (long) Math.pow(2, Math.max(0, currentAttempts - 1)) * 5L);
        return LocalDateTime.now().plusMinutes(delayMinutes);
    }

    private static String sanitizeError(String msg, String secret) {
        if (msg == null) return "SMTP error";
        String cleaned = msg;
        if (!isBlank(secret)) {
            cleaned = cleaned.replace(secret, "***");
        }
        return cleaned.length() > 1000 ? cleaned.substring(0, 1000) : cleaned;
    }

    private static String stripHtmlFallback(String html, String subject) {
        if (isBlank(html)) return subject != null ? subject : "";
        return html.replaceAll("<[^>]+>", " ").replaceAll("\\s+", " ").trim();
    }

    private static boolean isBlank(String s) {
        return s == null || s.trim().isEmpty();
    }
}

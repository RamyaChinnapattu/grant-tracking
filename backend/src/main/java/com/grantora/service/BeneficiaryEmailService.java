package com.grantora.service;

import com.grantora.dto.EmailNotificationSummaryResponse;
import com.grantora.entity.*;
import com.grantora.repository.BeneficiaryEmailLogRepository;
import com.grantora.repository.BeneficiaryRepository;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

@Service
public class BeneficiaryEmailService {

    private static final Logger log = LoggerFactory.getLogger(BeneficiaryEmailService.class);
    private static final DateTimeFormatter DATE_TIME_FORMAT = DateTimeFormatter.ofPattern("dd MMM yyyy, hh:mm a");
    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("dd MMM yyyy");

    private final ObjectProvider<JavaMailSender> mailSenderProvider;
    private final BeneficiaryEmailLogRepository emailLogRepository;

    private ApplicationEventPublisher eventPublisher;
    private EmailDeliveryExecutor deliveryExecutor;
    private BeneficiaryRepository beneficiaryRepository;

    @Value("${grantora.mail.enabled:false}")
    private boolean mailEnabled = false;

    @Value("${spring.mail.host:}")
    private String smtpHost = "";

    @Value("${spring.mail.port:587}")
    private int smtpPort = 587;

    @Value("${spring.mail.username:}")
    private String smtpUsername = "";

    @Value("${spring.mail.password:}")
    private String smtpPassword = "";

    @Value("${spring.mail.properties.mail.smtp.auth:true}")
    private boolean smtpAuth = false;

    @Value("${grantora.mail.from-address:notifications@grantora.gov.in}")
    private String fromAddress = "notifications@grantora.gov.in";

    @Value("${grantora.mail.from-name:Grantora Administration}")
    private String fromName = "Grantora Administration";

    @Value("${grantora.mail.app-url:http://localhost:5173}")
    private String appUrl = "http://localhost:5173";

    @Value("${grantora.mail.max-retries:3}")
    private int maxRetryAttempts = 3;

    private boolean validateSmtpProperties = false;

    public BeneficiaryEmailService(
            ObjectProvider<JavaMailSender> mailSenderProvider,
            BeneficiaryEmailLogRepository emailLogRepository) {
        this.mailSenderProvider = mailSenderProvider;
        this.emailLogRepository = emailLogRepository;
    }

    @PostConstruct
    void validateStartupMailConfig() {
        this.validateSmtpProperties = true;
        if (mailEnabled) {
            if (isBlank(smtpHost)) {
                log.warn("GRANTORA_MAIL_ENABLED=true but SPRING_MAIL_HOST is empty. Emails will be marked FAILED until SMTP host is configured.");
            } else if (smtpAuth && (isBlank(smtpUsername) || isBlank(smtpPassword))) {
                log.warn("GRANTORA_MAIL_ENABLED=true with smtp.auth=true but GRANTORA_EMAIL/GRANTORA_EMAIL_PASSWORD are not set. Emails will fail with actionable credential errors until configured.");
            } else {
                log.info("Grantora SMTP notification service enabled (host={}, port={}, from={}).", smtpHost, smtpPort, fromAddress);
            }
        } else {
            log.info("Grantora SMTP sending disabled (GRANTORA_MAIL_ENABLED=false). Notification logs will be queued safely.");
        }
    }

    @Autowired(required = false)
    public void setDispatchDependencies(
            ApplicationEventPublisher eventPublisher,
            EmailDeliveryExecutor deliveryExecutor,
            BeneficiaryRepository beneficiaryRepository) {
        this.eventPublisher = eventPublisher;
        this.deliveryExecutor = deliveryExecutor;
        this.beneficiaryRepository = beneficiaryRepository;
    }

    // ==========================================
    // EMAIL 1: WELCOME EMAIL (REGISTRATION)
    // ==========================================

    @Transactional
    public void sendWelcomeEmail(User user) {
        if (user == null) {
            return;
        }
        Beneficiary attachedBeneficiary = null;
        if (beneficiaryRepository != null && user.getId() != null) {
            attachedBeneficiary = beneficiaryRepository.findByUser_Id(user.getId()).orElse(null);
        }
        sendWelcomeEmail(user, attachedBeneficiary);
    }

    @Transactional
    public void sendWelcomeEmail(User user, Beneficiary beneficiary) {
        if (user == null) {
            return;
        }
        Long beneficiaryId = beneficiary != null ? beneficiary.getId() : null;
        String idKey = user.getId() != null
                ? "welcome_user:" + user.getId()
                : "welcome_email:" + safeLower(user.getEmail());
        String subject = "Welcome to Grantora – Your Beneficiary Account Is Registered";
        String loginUrl = appUrl + "/beneficiary/schemes";

        String[][] rows = {
                {"Registered Name", safeText(user.getFullName(), "Beneficiary")},
                {"Registered Email", safeText(user.getEmail(), "N/A")},
                {"Account Role", "Beneficiary"},
                {"Registration Status", "Active & Ready"}
        };

        String primaryMessage = "Welcome to Grantora! Your beneficiary account has been successfully registered on the Digital Subsidy & Grant Administration Platform.";
        String nextSteps = "Next Steps: Log in with your registered email address, complete your beneficiary profile and district details, and explore active government grant schemes eligible for your household or enterprise.";

        EmailContent content = renderEmailContent(
                safeText(user.getFullName(), "Beneficiary"),
                null,
                "Welcome to Grantora",
                "#0284c7",
                primaryMessage,
                rows,
                nextSteps,
                "Log In & Explore Schemes",
                loginUrl
        );

        queueOrDispatchForUser(
                user,
                beneficiaryId,
                null,
                BeneficiaryEmailType.WELCOME,
                "USER_REGISTERED",
                subject,
                content,
                idKey
        );
    }

    // ==========================================
    // EMAIL 2: APPLICATION SUBMITTED EMAIL
    // ==========================================

    @Transactional
    public void sendApplicationSubmittedEmail(GrantApplication application) {
        if (application == null || application.getBeneficiary() == null) {
            return;
        }

        Beneficiary beneficiary = application.getBeneficiary();
        String schemeName = resolveSchemeName(application);
        String appRef = "APP-" + application.getId();
        String submittedDate = application.getSubmittedAt() != null
                ? application.getSubmittedAt().format(DATE_TIME_FORMAT)
                : LocalDateTime.now().format(DATE_TIME_FORMAT);
        String statusText = application.getStatus() != null ? application.getStatus().name() : "READY_FOR_VERIFICATION";

        String subject = String.format("Grantora: Application Submitted Successfully (%s) - %s", appRef, schemeName);
        String idempotencyKey = "app_submitted:" + application.getId();
        String ctaUrl = appUrl + "/beneficiary/applications";

        EmailContent content = renderEmailContent(
                resolveBeneficiaryName(beneficiary),
                application.getId(),
                "Application Submitted",
                "#0284c7",
                "Your grant application has been submitted successfully and has entered the official district verification workflow.",
                new String[][]{
                        {"Beneficiary Name", resolveBeneficiaryName(beneficiary)},
                        {"Application ID", "#" + application.getId() + " (" + appRef + ")"},
                        {"Scheme Name", schemeName},
                        {"Submission Date & Time", submittedDate},
                        {"Current Status", formatStatusLabel(statusText)},
                        {"Requested Grant Amount", application.getRequestedAmount() != null ? "₹" + application.getRequestedAmount().toPlainString() : "N/A"}
                },
                "Track Your Application: Log in to your Grantora Beneficiary Dashboard and open 'My Applications' to follow each verification stage (Field, District, and Finance) in real time.",
                "Track Your Application",
                ctaUrl
        );

        dispatchEmail(beneficiary, application.getId(), BeneficiaryEmailType.APPLICATION_SUBMITTED,
                "APPLICATION_SUBMITTED", subject, content, idempotencyKey);
    }

    // ==========================================
    // EMAIL 3: APPLICATION STATUS UPDATE EMAIL
    // ==========================================

    @Transactional
    public void sendStatusUpdateEmail(GrantApplication application, VerificationStage stage, String stageSummary) {
        sendStatusUpdateEmail(
                application,
                null,
                application != null ? application.getStatus() : null,
                stage,
                null,
                stageSummary
        );
    }

    @Transactional
    public void sendStatusUpdateEmail(
            GrantApplication application,
            GrantApplicationStatus previousStatus,
            GrantApplicationStatus newStatus,
            VerificationStage stage,
            Long transitionId,
            String remarks) {

        if (application == null || application.getBeneficiary() == null) {
            return;
        }
        if (stage == null && newStatus == null) {
            return;
        }

        Beneficiary beneficiary = application.getBeneficiary();
        String schemeName = resolveSchemeName(application);
        String appRef = "APP-" + application.getId();

        String stageLabel;
        String statusBadge;
        String nextStep;

        if (previousStatus == GrantApplicationStatus.NEEDS_CORRECTION
                && (newStatus == GrantApplicationStatus.READY_FOR_VERIFICATION
                    || newStatus == GrantApplicationStatus.SUBMITTED
                    || newStatus == GrantApplicationStatus.UNDER_VERIFICATION)) {
            stageLabel = "Corrections Resubmitted";
            statusBadge = stage != null ? "RESUBMITTED TO " + stage.name() + " REVIEW" : "RESUBMITTED";
            nextStep = "Your corrected application has been resubmitted and routed back to the "
                    + (stage != null ? stage.name().toLowerCase(Locale.ROOT) : "assigned")
                    + " officer for verification.";
        } else if (stage == VerificationStage.FIELD) {
            stageLabel = "Field Verified – Under District Review";
            statusBadge = "UNDER DISTRICT REVIEW";
            nextStep = "Your application has passed Field Verification and has been forwarded to the District Officer for review.";
        } else if (stage == VerificationStage.DISTRICT) {
            stageLabel = "District Verified – Under Finance / State Review";
            statusBadge = "UNDER FINANCE REVIEW";
            nextStep = "Your application received District Officer approval and has advanced to Financial Verification & Sanction Review.";
        } else if (stage == VerificationStage.FINANCE) {
            stageLabel = "Finance Review Update";
            statusBadge = newStatus != null ? formatStatusLabel(newStatus.name()) : "UNDER FINANCE REVIEW";
            nextStep = "Financial review has progressed for your application.";
        } else {
            stageLabel = formatStatusLabel(newStatus != null ? newStatus.name() : "STATUS_UPDATED");
            statusBadge = stageLabel;
            nextStep = "Your grant application status has been updated in the Grantora workflow.";
        }

        String summaryText = !isBlank(remarks) ? remarks.trim() : nextStep;
        String subject = String.format("Grantora: Status Update (%s) - %s", statusBadge, appRef);
        String transitionToken = transitionId != null
                ? "t" + transitionId
                : (stage != null ? stage.name() : (newStatus != null ? newStatus.name() : "UPDATE"));
        String idempotencyKey = "status_update:" + application.getId() + ":" + transitionToken;
        String ctaUrl = appUrl + "/beneficiary/applications";

        EmailContent content = renderEmailContent(
                resolveBeneficiaryName(beneficiary),
                application.getId(),
                statusBadge,
                "#2563eb",
                nextStep,
                new String[][]{
                        {"Application ID", "#" + application.getId() + " (" + appRef + ")"},
                        {"Scheme Name", schemeName},
                        {"Workflow Milestone", stageLabel},
                        {"New Application Status", newStatus != null ? formatStatusLabel(newStatus.name()) : statusBadge},
                        {"Officer / System Remarks", summaryText}
                },
                "You can log in to your Beneficiary Dashboard anytime to view the full verification timeline and next stage officer status.",
                "View Application Status",
                ctaUrl
        );

        dispatchEmail(beneficiary, application.getId(), BeneficiaryEmailType.STATUS_UPDATE,
                "STATUS_" + transitionToken.toUpperCase(Locale.ROOT), subject, content, idempotencyKey);
    }

    // ==========================================
    // EMAIL 4: CORRECTION REQUIRED EMAIL
    // ==========================================

    @Transactional
    public void sendCorrectionRequiredEmail(GrantApplication application, String remarks) {
        sendCorrectionRequiredEmail(
                application,
                application != null ? application.getWorkflowStage() : null,
                null,
                remarks
        );
    }

    @Transactional
    public void sendCorrectionRequiredEmail(
            GrantApplication application,
            VerificationStage returnedByStage,
            Long transitionId,
            String remarks) {

        if (application == null || application.getBeneficiary() == null) {
            return;
        }

        Beneficiary beneficiary = application.getBeneficiary();
        String schemeName = resolveSchemeName(application);
        String appRef = "APP-" + application.getId();
        String officerRemarks = !isBlank(remarks)
                ? remarks.trim()
                : "Please review and update your application details or supporting documents as requested.";
        String returningOfficerLabel = returnedByStage != null
                ? formatStageOfficerTitle(returnedByStage)
                : "Reviewing Officer";

        String subject = String.format("Action Required: Corrections Requested for Application %s (%s)", appRef, schemeName);
        String transitionToken = transitionId != null
                ? "v" + transitionId
                : shortHash(returningOfficerLabel + "|" + officerRemarks + "|" + LocalDate.now());
        String idempotencyKey = "correction:" + application.getId() + ":" + transitionToken;
        String ctaUrl = appUrl + "/beneficiary/applications";

        EmailContent content = renderEmailContent(
                resolveBeneficiaryName(beneficiary),
                application.getId(),
                "Correction Required",
                "#d97706",
                returningOfficerLabel + " has returned your grant application for corrections before verification can continue.",
                new String[][]{
                        {"Application ID", "#" + application.getId() + " (" + appRef + ")"},
                        {"Scheme Name", schemeName},
                        {"Returned By", returningOfficerLabel},
                        {"Current Status", "NEEDS CORRECTION"},
                        {"Reason & Officer Remarks", officerRemarks}
                },
                "How to Resubmit: Log in to your Grantora account, open Application #" + application.getId()
                        + ", update the requested fields or upload corrected supporting documents, and submit the revised application.",
                "Log In & Submit Corrections",
                ctaUrl
        );

        dispatchEmail(beneficiary, application.getId(), BeneficiaryEmailType.CORRECTION_REQUIRED,
                "CORRECTION_REQUIRED_" + (returnedByStage != null ? returnedByStage.name() : "OFFICER"),
                subject, content, idempotencyKey);
    }

    // ==========================================
    // EMAIL 5: FINAL DECISION & DISBURSEMENT UPDATES
    // ==========================================

    @Transactional
    public void sendFinalDecisionEmail(GrantApplication application, boolean approved, BigDecimal sanctionedAmount, String remarks) {
        if (application == null || application.getBeneficiary() == null) {
            return;
        }

        Beneficiary beneficiary = application.getBeneficiary();
        String schemeName = resolveSchemeName(application);
        String appRef = "APP-" + application.getId();

        if (approved) {
            String subject = String.format("Grantora: Application %s Approved – Next Steps for Disbursement (%s)", appRef, schemeName);
            String idempotencyKey = "final_decision_approved:" + application.getId();
            String amountFormatted = sanctionedAmount != null ? "₹" + sanctionedAmount.toPlainString() : "Approved Grant Amount";
            String ctaUrl = appUrl + "/beneficiary/my-grant";
            String officerNote = !isBlank(remarks) ? remarks.trim() : "Application approved across Field, District, and Finance reviews.";

            EmailContent content = renderEmailContent(
                    resolveBeneficiaryName(beneficiary),
                    application.getId(),
                    "Final Approval – Sanctioned",
                    "#16a34a",
                    "Your grant application has passed all verification stages and has been officially approved.",
                    new String[][]{
                            {"Application ID", "#" + application.getId() + " (" + appRef + ")"},
                            {"Scheme Name", schemeName},
                            {"Final Decision Status", "APPROVED"},
                            {"Sanctioned Grant Amount", amountFormatted},
                            {"Approval Date", LocalDate.now().format(DATE_FORMAT)},
                            {"Approval Remarks", officerNote}
                    },
                    "Important Notice & Next Steps: Application approval confirms scheme sanction, NOT that funds have already been transferred. "
                            + "The Administrator will configure your 3-stage disbursement plan and compliance milestones. Funds are released stage-by-stage only after required conditions are satisfied and a Finance Officer confirms each release.",
                    "View Disbursement Schedule",
                    ctaUrl
            );

            dispatchEmail(beneficiary, application.getId(), BeneficiaryEmailType.FINAL_DECISION,
                    "FINAL_DECISION_APPROVED", subject, content, idempotencyKey);
        } else {
            String subject = String.format("Grantora: Final Application Decision (%s) - Rejected", appRef);
            String idempotencyKey = "final_decision_rejected:" + application.getId();
            String rejectionReason = !isBlank(remarks)
                    ? remarks.trim()
                    : "Application did not satisfy the scheme eligibility or verification requirements.";
            String ctaUrl = appUrl + "/beneficiary/applications";

            EmailContent content = renderEmailContent(
                    resolveBeneficiaryName(beneficiary),
                    application.getId(),
                    "Application Rejected",
                    "#dc2626",
                    "After formal multi-stage review, your grant application could not be approved.",
                    new String[][]{
                            {"Application ID", "#" + application.getId() + " (" + appRef + ")"},
                            {"Scheme Name", schemeName},
                            {"Final Decision Status", "REJECTED"},
                            {"Decision Remarks", rejectionReason}
                    },
                    "You can log in to your Grantora account to review the complete evaluation notes and explore other eligible grant schemes.",
                    "View Application Decision",
                    ctaUrl
            );

            dispatchEmail(beneficiary, application.getId(), BeneficiaryEmailType.FINAL_DECISION,
                    "FINAL_DECISION_REJECTED", subject, content, idempotencyKey);
        }
    }

    @Transactional
    public void sendDisbursementReleasedEmail(DisbursementInstallment installment) {
        if (installment == null || installment.getPlan() == null || installment.getPlan().getApplication() == null) {
            return;
        }
        // Only send release email when release confirmation is actually recorded as DISBURSED
        if (installment.getStatus() != InstallmentStatus.DISBURSED) {
            log.warn("Skipped disbursement release email for installment #{}: status is {} (not DISBURSED).",
                    installment.getId(), installment.getStatus());
            return;
        }

        DisbursementPlan plan = installment.getPlan();
        GrantApplication application = plan.getApplication();
        Beneficiary beneficiary = application.getBeneficiary();
        if (beneficiary == null) {
            return;
        }

        String schemeName = resolveSchemeName(application);
        String appRef = "APP-" + application.getId();
        String planRef = plan.getId() != null ? "Plan #" + plan.getId() : "N/A";
        String amountFormatted = installment.getAmount() != null ? "₹" + installment.getAmount().toPlainString() : "N/A";
        String stageTitle = !isBlank(installment.getTitle()) ? " (" + installment.getTitle().trim() + ")" : "";
        String referenceNo = !isBlank(installment.getPaymentReference())
                ? installment.getPaymentReference().trim()
                : "Not available yet";
        String recordedReleaseDate = installment.getActualDisbursementDate() != null
                ? installment.getActualDisbursementDate().format(DATE_TIME_FORMAT)
                : LocalDateTime.now().format(DATE_TIME_FORMAT);

        String subject = String.format("Grantora: Stage %d Disbursement Released (%s) - %s",
                installment.getInstallmentNumber(), amountFormatted, appRef);
        String idempotencyKey = "disb_released:" + installment.getId();
        String ctaUrl = appUrl + "/beneficiary/my-grant?tab=schedule";

        EmailContent content = renderEmailContent(
                resolveBeneficiaryName(beneficiary),
                application.getId(),
                "Disbursement Stage Released",
                "#16a34a",
                String.format("Stage %d of your grant disbursement plan has been confirmed as released by the Finance Officer.", installment.getInstallmentNumber()),
                new String[][]{
                        {"Application ID", "#" + application.getId() + " (" + appRef + ")"},
                        {"Scheme Name", schemeName},
                        {"Disbursement Plan ID", planRef},
                        {"Release Stage", "Stage " + installment.getInstallmentNumber() + stageTitle},
                        {"Released Amount", amountFormatted},
                        {"Recorded Release Date", recordedReleaseDate},
                        {"Reference Number", referenceNo}
                },
                "Release & Compliance Note: Grantora has recorded this authorized stage release instruction under the reference shown above. Actual credit timing depends on external banking/PFMS settlement. Please log in to record expenditure utilization and upload required supporting receipts before subsequent stages.",
                "View Disbursement & Upload Receipts",
                ctaUrl
        );

        dispatchEmail(beneficiary, application.getId(), BeneficiaryEmailType.DISBURSEMENT_COMPLIANCE,
                "DISBURSEMENT_STAGE_" + installment.getInstallmentNumber() + "_RELEASED",
                subject, content, idempotencyKey);
    }

    @Transactional
    public void sendInstallmentStatusUpdateEmail(DisbursementInstallment installment, InstallmentStatus oldStatus, InstallmentStatus newStatus, String remarks) {
        if (installment == null || installment.getPlan() == null || installment.getPlan().getApplication() == null) {
            return;
        }
        if (newStatus != InstallmentStatus.READY_FOR_DISBURSEMENT && newStatus != InstallmentStatus.ON_HOLD) {
            return;
        }

        DisbursementPlan plan = installment.getPlan();
        GrantApplication application = plan.getApplication();
        Beneficiary beneficiary = application.getBeneficiary();
        if (beneficiary == null) {
            return;
        }

        String schemeName = resolveSchemeName(application);
        String appRef = "APP-" + application.getId();
        String planRef = plan.getId() != null ? "Plan #" + plan.getId() : "N/A";
        String badgeColor = newStatus == InstallmentStatus.READY_FOR_DISBURSEMENT ? "#0284c7" : "#ea580c";
        String title = newStatus == InstallmentStatus.READY_FOR_DISBURSEMENT
                ? "Installment Ready for Release"
                : "Installment Placed On Hold";
        String statusNote = newStatus == InstallmentStatus.READY_FOR_DISBURSEMENT
                ? "Milestone conditions have been fulfilled. This stage is queued for Finance Officer release authorization."
                : (!isBlank(remarks) ? remarks.trim() : "This disbursement stage has been placed on hold pending verification.");

        String subject = String.format("Grantora: Stage %d %s - %s",
                installment.getInstallmentNumber(), newStatus.name(), appRef);
        String idempotencyKey = "installment_status:" + installment.getId() + ":" + newStatus.name();
        String ctaUrl = appUrl + "/beneficiary/my-grant?tab=schedule";

        EmailContent content = renderEmailContent(
                resolveBeneficiaryName(beneficiary),
                application.getId(),
                title,
                badgeColor,
                statusNote,
                new String[][]{
                        {"Application ID", "#" + application.getId() + " (" + appRef + ")"},
                        {"Scheme Name", schemeName},
                        {"Disbursement Plan ID", planRef},
                        {"Release Stage", "Stage " + installment.getInstallmentNumber() + " (" + safeText(installment.getTitle(), "Stage") + ")"},
                        {"Scheduled Amount", installment.getAmount() != null ? "₹" + installment.getAmount().toPlainString() : "N/A"},
                        {"Stage Status", newStatus.name()}
                },
                "Log in to your Grantora portal to track stage readiness, compliance conditions, and upcoming releases.",
                "View My Grant",
                ctaUrl
        );

        dispatchEmail(beneficiary, application.getId(), BeneficiaryEmailType.DISBURSEMENT_COMPLIANCE,
                "INSTALLMENT_STATUS_" + newStatus.name(), subject, content, idempotencyKey);
    }

    @Transactional
    public void sendComplianceReminderEmail(MilestoneCompliance compliance, String eventType) {
        if (compliance == null || compliance.getMilestone() == null
                || compliance.getMilestone().getInstallment() == null
                || compliance.getMilestone().getInstallment().getPlan() == null) {
            return;
        }

        GrantApplication application = compliance.getMilestone().getInstallment().getPlan().getApplication();
        if (application == null || application.getBeneficiary() == null) {
            return;
        }

        Beneficiary beneficiary = application.getBeneficiary();
        String schemeName = resolveSchemeName(application);
        String appRef = "APP-" + application.getId();
        String deadlineFormatted = compliance.getSubmissionDeadline() != null
                ? compliance.getSubmissionDeadline().format(DATE_FORMAT)
                : "Upcoming Deadline";

        boolean isOverdue = "OVERDUE".equalsIgnoreCase(eventType);
        String subject = isOverdue
                ? String.format("URGENT: Compliance Requirement Overdue - %s (%s)", compliance.getRequirementTitle(), appRef)
                : String.format("Reminder: Compliance Requirement Due on %s - %s", deadlineFormatted, appRef);

        String badgeColor = isOverdue ? "#dc2626" : "#d97706";
        String title = isOverdue ? "Mandatory Compliance Overdue" : "Compliance Milestone Reminder";
        String summary = isOverdue
                ? "A mandatory compliance requirement has exceeded its submission deadline. Non-compliance may temporarily hold subsequent grant disbursements."
                : "This is a reminder that supporting milestone documentation is due for submission.";

        String idempotencyKey = "compliance_reminder:" + compliance.getId() + ":" + eventType + ":" + LocalDate.now();
        String ctaUrl = appUrl + "/beneficiary/my-grant?tab=documents";

        EmailContent content = renderEmailContent(
                resolveBeneficiaryName(beneficiary),
                application.getId(),
                title,
                badgeColor,
                summary,
                new String[][]{
                        {"Application ID", "#" + application.getId() + " (" + appRef + ")"},
                        {"Scheme Name", schemeName},
                        {"Milestone", compliance.getMilestone().getTitle()},
                        {"Requirement Title", compliance.getRequirementTitle()},
                        {"Submission Deadline", deadlineFormatted},
                        {"Current Status", isOverdue ? "OVERDUE" : "PENDING SUBMISSION"}
                },
                "Action Required: Please log in to your Beneficiary workspace and upload the required proof/certificate to ensure uninterrupted fund release.",
                "Upload Compliance Evidence",
                ctaUrl
        );

        dispatchEmail(beneficiary, application.getId(), BeneficiaryEmailType.DISBURSEMENT_COMPLIANCE,
                "COMPLIANCE_" + eventType, subject, content, idempotencyKey);
    }

    @Transactional
    public void sendComplianceActionRequiredEmail(MilestoneCompliance compliance, String decision, String remarks) {
        if (compliance == null || compliance.getMilestone() == null
                || compliance.getMilestone().getInstallment() == null
                || compliance.getMilestone().getInstallment().getPlan() == null) {
            return;
        }

        GrantApplication application = compliance.getMilestone().getInstallment().getPlan().getApplication();
        if (application == null || application.getBeneficiary() == null) {
            return;
        }

        Beneficiary beneficiary = application.getBeneficiary();
        String schemeName = resolveSchemeName(application);
        String appRef = "APP-" + application.getId();

        boolean isRejected = "REJECTED".equalsIgnoreCase(decision);
        String subject = String.format("Action Required: Compliance Evidence %s - %s",
                isRejected ? "Rejected" : "Correction Required", appRef);
        String title = isRejected ? "Compliance Evidence Rejected" : "Compliance Correction Required";
        String badgeColor = isRejected ? "#dc2626" : "#ea580c";
        String officerRemarks = !isBlank(remarks) ? remarks.trim() : "Uploaded evidence does not meet configured requirements.";

        String idempotencyKey = "compliance_action:" + compliance.getId() + ":" + decision + ":"
                + shortHash(officerRemarks + "|" + LocalDate.now());
        String ctaUrl = appUrl + "/beneficiary/my-grant?tab=documents";

        EmailContent content = renderEmailContent(
                resolveBeneficiaryName(beneficiary),
                application.getId(),
                title,
                badgeColor,
                "An officer has reviewed your submitted compliance document and noted that action is required.",
                new String[][]{
                        {"Application ID", "#" + application.getId() + " (" + appRef + ")"},
                        {"Scheme Name", schemeName},
                        {"Milestone", compliance.getMilestone().getTitle()},
                        {"Requirement", compliance.getRequirementTitle()},
                        {"Review Decision", decision},
                        {"Reviewer Remarks", officerRemarks}
                },
                "Action Required: Please upload a revised, valid document resolving the reviewer's remarks.",
                "Submit Revised Evidence",
                ctaUrl
        );

        dispatchEmail(beneficiary, application.getId(), BeneficiaryEmailType.DISBURSEMENT_COMPLIANCE,
                "COMPLIANCE_ACTION_" + decision, subject, content, idempotencyKey);
    }

    // ==========================================
    // ADMIN MONITORING, RETRY & TEST EMAIL TOOLS
    // ==========================================

    @Transactional(readOnly = true)
    public EmailNotificationSummaryResponse getAdminEmailSummary() {
        List<BeneficiaryEmailLog> all = emailLogRepository.findAllByOrderByCreatedAtDesc();
        long queued = all.stream().filter(l -> l.getStatus() != null && l.getStatus().isQueued()).count();
        long sentToSmtp = all.stream().filter(l -> l.getStatus() != null && l.getStatus().isSentToSmtp()).count();
        long failed = all.stream().filter(l -> l.getStatus() == EmailDeliveryStatus.FAILED).count();

        boolean senderPresent = mailSenderProvider != null && mailSenderProvider.getIfAvailable() != null;
        boolean credentialsPresent = !smtpAuth || (!isBlank(smtpUsername) && !isBlank(smtpPassword));
        boolean smtpConfigured = mailEnabled && senderPresent && !isBlank(smtpHost) && credentialsPresent;

        String configMessage;
        if (!mailEnabled) {
            configMessage = "SMTP sending is disabled (GRANTORA_MAIL_ENABLED=false). Notifications are safely queued in database logs.";
        } else if (!senderPresent || isBlank(smtpHost)) {
            configMessage = "SMTP host or JavaMailSender is not configured (set SPRING_MAIL_HOST and SPRING_MAIL_PORT).";
        } else if (!credentialsPresent) {
            configMessage = "SMTP credentials missing (set GRANTORA_EMAIL and GRANTORA_EMAIL_PASSWORD environment variables).";
        } else {
            configMessage = String.format("SMTP active (%s:%d, from %s)", smtpHost, smtpPort,
                    !isBlank(fromAddress) ? fromAddress : smtpUsername);
        }

        List<EmailNotificationSummaryResponse.EmailLogEntryResponse> logDtos = all.stream()
                .map(l -> new EmailNotificationSummaryResponse.EmailLogEntryResponse(
                        l.getId(),
                        l.getBeneficiaryId(),
                        l.getUserId(),
                        l.getApplicationId(),
                        l.getRecipientEmail(),
                        l.getNotificationType() != null ? l.getNotificationType().name() : null,
                        l.getTriggerEvent(),
                        l.getSubject(),
                        normalizeStatusLabel(l.getStatus()),
                        l.getAttemptCount(),
                        l.getCreatedAt(),
                        l.getLastAttemptAt(),
                        l.getSentAt(),
                        l.getFailureReason()
                ))
                .toList();

        return new EmailNotificationSummaryResponse(
                mailEnabled,
                smtpConfigured,
                !isBlank(smtpHost) ? smtpHost : "Not configured",
                smtpPort,
                !isBlank(fromAddress) ? fromAddress : smtpUsername,
                configMessage,
                queued,
                sentToSmtp,
                failed,
                all.size(),
                logDtos
        );
    }

    public EmailNotificationSummaryResponse.EmailLogEntryResponse retryEmail(Long logId) {
        BeneficiaryEmailLog entry = emailLogRepository.findById(logId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Email notification log not found."));

        if (entry.getStatus() != null && entry.getStatus().isSentToSmtp()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This email was already sent to the SMTP provider.");
        }
        if (isBlank(entry.getHtmlBody()) && isBlank(entry.getPlainTextBody())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Legacy email log #" + logId + " has no stored message body to retry.");
        }

        BeneficiaryEmailLog updated = executeDelivery(entry);
        return toEntryDto(updated != null ? updated : entry);
    }

    public Map<String, Object> retryAllFailedAndQueued() {
        List<BeneficiaryEmailLog> targets = emailLogRepository.findByStatusInOrderByCreatedAtDesc(
                List.of(EmailDeliveryStatus.FAILED, EmailDeliveryStatus.QUEUED, EmailDeliveryStatus.PENDING));
        int attempted = 0;
        int sent = 0;
        int failed = 0;
        int skippedLegacy = 0;

        for (BeneficiaryEmailLog entry : targets) {
            if (isBlank(entry.getHtmlBody()) && isBlank(entry.getPlainTextBody())) {
                skippedLegacy++;
                continue;
            }
            attempted++;
            BeneficiaryEmailLog res = executeDelivery(entry);
            if (res != null && res.getStatus() != null && res.getStatus().isSentToSmtp()) {
                sent++;
            } else if (res != null && res.getStatus() == EmailDeliveryStatus.FAILED) {
                failed++;
            }
        }
        return Map.of(
                "attempted", attempted,
                "sentToSmtp", sent,
                "failed", failed,
                "skippedLegacy", skippedLegacy
        );
    }

    public EmailNotificationSummaryResponse.EmailLogEntryResponse sendAdminTestEmail(String recipientEmail, String adminEmail) {
        String target = recipientEmail != null ? recipientEmail.trim() : "";
        if (!EmailDeliveryExecutor.isValidEmailAddress(target)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Enter a valid recipient email address for the test email.");
        }
        String key = "admin_test:" + System.currentTimeMillis() + ":" + shortHash(target);
        EmailContent content = renderEmailContent(
                "Grantora Test Recipient",
                null,
                "SMTP Diagnostic Test",
                "#0284c7",
                "This is an automated diagnostic test email triggered by Grantora Administrator (" + safeText(adminEmail, "admin") + ") to verify SMTP configuration and HTML + plain-text rendering.",
                new String[][]{
                        {"Recipient", target},
                        {"Triggered By", safeText(adminEmail, "Administrator")},
                        {"SMTP Host", !isBlank(smtpHost) ? smtpHost + ":" + smtpPort : "Not configured"},
                        {"Sent Timestamp", LocalDateTime.now().format(DATE_TIME_FORMAT)}
                },
                "If you received this message, Grantora's SMTP provider connection and email templates are operational.",
                "Open Grantora Portal",
                appUrl
        );

        BeneficiaryEmailLog entry = new BeneficiaryEmailLog(
                null,
                null,
                null,
                target,
                BeneficiaryEmailType.WELCOME,
                "ADMIN_SMTP_TEST",
                "Grantora: SMTP Configuration Verification Email",
                content.plainText(),
                content.html(),
                key
        );
        entry = emailLogRepository.saveAndFlush(entry);
        BeneficiaryEmailLog result = executeDelivery(entry);
        return toEntryDto(result != null ? result : entry);
    }

    // ==========================================
    // CORE DISPATCH, POST-COMMIT & SECURITY GUARD
    // ==========================================

    private void dispatchEmail(
            Beneficiary beneficiary,
            Long applicationId,
            BeneficiaryEmailType type,
            String triggerEvent,
            String subject,
            EmailContent content,
            String idempotencyKey) {

        if (beneficiary == null) {
            log.warn("Cannot queue email [{}]: Beneficiary is null.", type);
            return;
        }
        User user = beneficiary.getUser();
        queueOrDispatchForUser(user, beneficiary.getId(), applicationId, type, triggerEvent, subject, content, idempotencyKey);
    }

    private void queueOrDispatchForUser(
            User user,
            Long beneficiaryId,
            Long applicationId,
            BeneficiaryEmailType type,
            String triggerEvent,
            String subject,
            EmailContent content,
            String idempotencyKey) {

        if (user == null) {
            log.warn("Cannot queue email [{}]: User entity is null (beneficiaryId={}).", type, beneficiaryId);
            return;
        }

        // STRICT SECURITY RULE: Beneficiary notification emails are exclusively for BENEFICIARY role!
        if (user.getRole() != Role.BENEFICIARY) {
            log.warn("Blocked attempt to send beneficiary email to non-beneficiary role: {} ({})",
                    user.getRole(), user.getEmail());
            return;
        }

        String recipientEmail = user.getEmail() != null ? user.getEmail().trim() : "";

        // Duplicate prevention via unique idempotency key
        if (emailLogRepository.existsByIdempotencyKey(idempotencyKey)) {
            log.info("Duplicate email suppressed for key: {} to {}", idempotencyKey, recipientEmail);
            return;
        }

        BeneficiaryEmailLog logEntry = new BeneficiaryEmailLog(
                beneficiaryId,
                user.getId(),
                applicationId,
                recipientEmail,
                type,
                triggerEvent,
                subject,
                content.plainText(),
                content.html(),
                idempotencyKey
        );
        logEntry = emailLogRepository.save(logEntry);

        // Inside an active DB transaction, dispatch ONLY after commit succeeds; otherwise dispatch immediately
        if (eventPublisher != null && deliveryExecutor != null && TransactionSynchronizationManager.isSynchronizationActive()) {
            eventPublisher.publishEvent(new EmailDispatchEvent(logEntry.getId(), buildRuntimeConfig()));
        } else {
            executeDelivery(logEntry);
        }
    }

    private BeneficiaryEmailLog executeDelivery(BeneficiaryEmailLog logEntry) {
        EmailDeliveryExecutor.SmtpRuntimeConfig cfg = buildRuntimeConfig();
        if (deliveryExecutor != null) {
            return deliveryExecutor.attemptDelivery(logEntry.getId(), cfg);
        }
        return EmailDeliveryExecutor.executeSmtpSend(logEntry, cfg, emailLogRepository, mailSenderProvider);
    }

    private EmailDeliveryExecutor.SmtpRuntimeConfig buildRuntimeConfig() {
        return new EmailDeliveryExecutor.SmtpRuntimeConfig(
                mailEnabled,
                validateSmtpProperties,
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

    private EmailNotificationSummaryResponse.EmailLogEntryResponse toEntryDto(BeneficiaryEmailLog l) {
        return new EmailNotificationSummaryResponse.EmailLogEntryResponse(
                l.getId(),
                l.getBeneficiaryId(),
                l.getUserId(),
                l.getApplicationId(),
                l.getRecipientEmail(),
                l.getNotificationType() != null ? l.getNotificationType().name() : null,
                l.getTriggerEvent(),
                l.getSubject(),
                normalizeStatusLabel(l.getStatus()),
                l.getAttemptCount(),
                l.getCreatedAt(),
                l.getLastAttemptAt(),
                l.getSentAt(),
                l.getFailureReason()
        );
    }

    private String normalizeStatusLabel(EmailDeliveryStatus status) {
        if (status == null) return EmailDeliveryStatus.QUEUED.name();
        if (status == EmailDeliveryStatus.PENDING) return EmailDeliveryStatus.QUEUED.name();
        if (status == EmailDeliveryStatus.SENT) return EmailDeliveryStatus.SENT_TO_SMTP.name();
        return status.name();
    }

    // ==========================================
    // RESPONSIVE HTML + PLAIN-TEXT RENDERER
    // ==========================================

    public record EmailContent(String html, String plainText) {}

    private EmailContent renderEmailContent(
            String beneficiaryName,
            Long applicationId,
            String badgeTitle,
            String badgeColor,
            String primaryMessage,
            String[][] detailRows,
            String nextStepsNote,
            String ctaText,
            String ctaUrl) {

        StringBuilder rowsHtml = new StringBuilder();
        StringBuilder rowsPlain = new StringBuilder();

        if (detailRows != null) {
            for (String[] row : detailRows) {
                if (row.length >= 2) {
                    rowsHtml.append("<tr>")
                            .append("<td style=\"padding: 10px 14px; color: #64748b; font-size: 13px; font-weight: 500; border-bottom: 1px solid #f1f5f9; width: 40%;\">")
                            .append(escapeHtml(row[0]))
                            .append("</td>")
                            .append("<td style=\"padding: 10px 14px; color: #0f172a; font-size: 13px; font-weight: 600; border-bottom: 1px solid #f1f5f9;\">")
                            .append(escapeHtml(row[1]))
                            .append("</td>")
                            .append("</tr>");

                    rowsPlain.append("- ").append(row[0]).append(": ").append(row[1]).append("\n");
                }
            }
        }

        String appIdBannerHtml = applicationId != null
                ? "<div style=\"background-color: #eff6ff; border: 1px solid #bfdbfe; border-radius: 8px; padding: 10px 14px; margin-bottom: 18px; color: #1e3a8a; font-size: 13px; font-weight: 700;\">"
                  + "Application Reference ID: APP-" + applicationId + " (#" + applicationId + ")"
                  + "</div>"
                : "";

        String template = """
                <!DOCTYPE html>
                <html lang="en">
                <head>
                    <meta charset="UTF-8">
                    <meta name="viewport" content="width=device-width, initial-scale=1.0">
                    <title>Grantora Notification</title>
                </head>
                <body style="margin: 0; padding: 0; background-color: #f8fafc; font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, Helvetica, Arial, sans-serif; -webkit-font-smoothing: antialiased;">
                    <table width="100%" border="0" cellspacing="0" cellpadding="0" style="background-color: #f8fafc; padding: 24px 10px;">
                        <tr>
                            <td align="center">
                                <table width="100%" border="0" cellspacing="0" cellpadding="0" style="max-width: 600px; background-color: #ffffff; border-radius: 12px; overflow: hidden; box-shadow: 0 4px 12px rgba(15, 23, 42, 0.08); border: 1px solid #e2e8f0;">
                                    <!-- HEADER -->
                                    <tr>
                                        <td style="background: linear-gradient(135deg, #0f172a 0%, #1e3a8a 100%); padding: 24px 28px; text-align: left;">
                                            <h1 style="margin: 0; color: #ffffff; font-size: 22px; font-weight: 800; letter-spacing: 0.5px;">GRANTORA</h1>
                                            <p style="margin: 4px 0 0; color: #93c5fd; font-size: 12px; font-weight: 400; letter-spacing: 0.2px;">Digital Subsidy &amp; Grant Administration Platform</p>
                                        </td>
                                    </tr>

                                    <!-- MAIN BODY -->
                                    <tr>
                                        <td style="padding: 28px;">
                                            <div style="display: inline-block; background-color: {BADGE_COLOR}; color: #ffffff; font-size: 12px; font-weight: 700; text-transform: uppercase; letter-spacing: 0.6px; padding: 5px 12px; border-radius: 20px; margin-bottom: 16px;">
                                                {BADGE_TITLE}
                                            </div>

                                            {APP_ID_BANNER}

                                            <h2 style="margin: 0 0 12px; color: #0f172a; font-size: 18px; font-weight: 700;">Dear {BENEFICIARY_NAME},</h2>
                                            <p style="margin: 0 0 20px; color: #334155; font-size: 14px; line-height: 1.6;">
                                                {PRIMARY_MESSAGE}
                                            </p>

                                            <!-- DETAILS TABLE -->
                                            <table width="100%" border="0" cellspacing="0" cellpadding="0" style="background-color: #f8fafc; border: 1px solid #e2e8f0; border-radius: 8px; margin-bottom: 22px; border-collapse: collapse;">
                                                {ROWS_HTML}
                                            </table>

                                            <!-- NEXT STEPS NOTE -->
                                            <div style="background-color: #f1f5f9; border-left: 4px solid #3b82f6; padding: 14px 16px; border-radius: 4px; margin-bottom: 24px;">
                                                <p style="margin: 0; color: #334155; font-size: 13px; line-height: 1.5;">
                                                    {NEXT_STEPS_NOTE}
                                                </p>
                                            </div>

                                            <!-- CTA BUTTON -->
                                            <table border="0" cellspacing="0" cellpadding="0" style="margin-top: 8px;">
                                                <tr>
                                                    <td align="center" style="border-radius: 6px; background-color: #2563eb;">
                                                        <a href="{CTA_URL}" target="_blank" style="display: inline-block; padding: 12px 24px; font-size: 14px; font-weight: 600; color: #ffffff; text-decoration: none; border-radius: 6px;">
                                                            {CTA_TEXT} &rarr;
                                                        </a>
                                                    </td>
                                                </tr>
                                            </table>
                                        </td>
                                    </tr>

                                    <!-- FOOTER -->
                                    <tr>
                                        <td style="background-color: #f8fafc; border-top: 1px solid #e2e8f0; padding: 20px 28px; text-align: center;">
                                            <p style="margin: 0 0 6px; color: #64748b; font-size: 12px;">
                                                This is an automated notification from <strong>Grantora</strong>. Please do not reply to this email.
                                            </p>
                                            <p style="margin: 0; color: #94a3b8; font-size: 11px;">
                                                Direct Subsidy &amp; Grant Tracking Platform &bull; Beneficiary Portal: {APP_URL}
                                            </p>
                                        </td>
                                    </tr>
                                </table>
                            </td>
                        </tr>
                    </table>
                </body>
                </html>
                """;

        String html = template
                .replace("{BADGE_COLOR}", badgeColor != null ? badgeColor : "#2563eb")
                .replace("{BADGE_TITLE}", escapeHtml(badgeTitle))
                .replace("{APP_ID_BANNER}", appIdBannerHtml)
                .replace("{BENEFICIARY_NAME}", escapeHtml(beneficiaryName))
                .replace("{PRIMARY_MESSAGE}", escapeHtml(primaryMessage))
                .replace("{ROWS_HTML}", rowsHtml.toString())
                .replace("{NEXT_STEPS_NOTE}", escapeHtml(nextStepsNote))
                .replace("{CTA_URL}", escapeHtml(ctaUrl))
                .replace("{CTA_TEXT}", escapeHtml(ctaText))
                .replace("{APP_URL}", escapeHtml(appUrl));

        StringBuilder plain = new StringBuilder();
        plain.append("GRANTORA - ").append(badgeTitle).append("\n");
        if (applicationId != null) {
            plain.append("Application Reference ID: APP-").append(applicationId).append(" (#").append(applicationId).append(")\n");
        }
        plain.append("\nDear ").append(beneficiaryName).append(",\n\n");
        plain.append(primaryMessage).append("\n\n");
        if (rowsPlain.length() > 0) {
            plain.append("Details:\n").append(rowsPlain).append("\n");
        }
        plain.append(nextStepsNote).append("\n\n");
        plain.append(ctaText).append(": ").append(ctaUrl).append("\n\n");
        plain.append("---\nThis is an automated notification from Grantora. Please do not reply to this email.\n");

        return new EmailContent(html, plain.toString());
    }

    private String resolveSchemeName(GrantApplication application) {
        return application.getScheme() != null && !isBlank(application.getScheme().getSchemeName())
                ? application.getScheme().getSchemeName()
                : "Grant Scheme";
    }

    private String resolveBeneficiaryName(Beneficiary beneficiary) {
        return beneficiary != null && beneficiary.getUser() != null && !isBlank(beneficiary.getUser().getFullName())
                ? beneficiary.getUser().getFullName()
                : "Beneficiary";
    }

    private String formatStageOfficerTitle(VerificationStage stage) {
        return switch (stage) {
            case FIELD -> "Field Officer";
            case DISTRICT -> "District Officer";
            case FINANCE -> "Finance Officer";
        };
    }

    private String formatStatusLabel(String rawStatus) {
        if (isBlank(rawStatus)) return "UPDATED";
        return rawStatus.trim().replace("_", " ");
    }

    private String safeText(String val, String fallback) {
        return isBlank(val) ? fallback : val.trim();
    }

    private String safeLower(String val) {
        return val == null ? "" : val.trim().toLowerCase(Locale.ROOT);
    }

    private boolean isBlank(String val) {
        return val == null || val.trim().isEmpty();
    }

    private String shortHash(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest((input != null ? input : "").getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (int i = 0; i < 8 && i < digest.length; i++) {
                hex.append(String.format("%02x", digest[i]));
            }
            return hex.toString();
        } catch (Exception e) {
            return String.valueOf(Math.abs(Objects.hashCode(input)));
        }
    }

    private String escapeHtml(String text) {
        if (text == null) {
            return "";
        }
        return text.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }
}

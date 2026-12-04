package com.grantora.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.grantora.GrantoraApplication;
import com.grantora.entity.*;
import com.grantora.repository.*;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.internet.MimeMultipart;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.io.*;
import java.math.BigDecimal;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(classes = GrantoraApplication.class)
@AutoConfigureMockMvc
@ActiveProfiles("test")
class EmailNotificationEndToEndIntegrationTest {

    private static SimpleTestSmtpServer smtpServer;

    @DynamicPropertySource
    static void configureMail(DynamicPropertyRegistry registry) throws IOException {
        smtpServer = new SimpleTestSmtpServer();
        smtpServer.start();
        registry.add("spring.mail.host", () -> "127.0.0.1");
        registry.add("spring.mail.port", () -> smtpServer.getPort());
        registry.add("spring.mail.username", () -> "smtp.user@grantora.test");
        registry.add("spring.mail.password", () -> "smtp-test-secret");
        registry.add("spring.mail.properties.mail.smtp.auth", () -> "true");
        registry.add("spring.mail.properties.mail.smtp.starttls.enable", () -> "false");
        registry.add("grantora.mail.enabled", () -> "true");
        registry.add("grantora.mail.from-address", () -> "notifications@grantora.gov.in");
        registry.add("grantora.mail.from-name", () -> "Grantora Platform");
    }

    @AfterAll
    static void stopSmtp() {
        if (smtpServer != null) {
            smtpServer.close();
        }
    }

    @Autowired private MockMvc mockMvc;
    @Autowired private UserRepository userRepository;
    @Autowired private DistrictRepository districtRepository;
    @Autowired private DistrictOfficerAssignmentRepository districtOfficerAssignmentRepository;
    @Autowired private SchemeRepository schemeRepository;
    @Autowired private BeneficiaryEmailLogRepository emailLogRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JdbcTemplate jdbcTemplate;

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final List<Long> createdUserIds = new ArrayList<>();
    private final List<Long> createdSchemeIds = new ArrayList<>();
    private final List<Long> createdAppIds = new ArrayList<>();
    private final List<Long> createdPlanIds = new ArrayList<>();
    private final List<Long> createdBatchIds = new ArrayList<>();
    private final List<Long> createdAssignmentIds = new ArrayList<>();
    private final List<Long> extraEmailLogIds = new ArrayList<>();

    @AfterEach
    void cleanupTestRecords() {
        smtpServer.setFailAuth(false);
        smtpServer.clear();

        if (!createdBatchIds.isEmpty()) {
            String in = joinIds(createdBatchIds);
            jdbcTemplate.execute("DELETE FROM disbursement_release_transactions WHERE batch_id IN (" + in + ")");
            jdbcTemplate.execute("DELETE FROM disbursement_batch_items WHERE batch_id IN (" + in + ")");
            jdbcTemplate.execute("DELETE FROM disbursement_release_batches WHERE id IN (" + in + ")");
        }
        if (!createdPlanIds.isEmpty()) {
            String in = joinIds(createdPlanIds);
            jdbcTemplate.execute("DELETE FROM disbursement_plan_audit WHERE plan_id IN (" + in + ")");
            jdbcTemplate.execute("DELETE FROM disbursement_milestones WHERE installment_id IN (SELECT id FROM disbursement_installments WHERE plan_id IN (" + in + "))");
            jdbcTemplate.execute("DELETE FROM disbursement_installments WHERE plan_id IN (" + in + ")");
            jdbcTemplate.execute("DELETE FROM disbursement_plans WHERE id IN (" + in + ")");
        }
        if (!createdAppIds.isEmpty()) {
            String in = joinIds(createdAppIds);
            jdbcTemplate.execute("DELETE FROM beneficiary_email_logs WHERE application_id IN (" + in + ")");
            jdbcTemplate.execute("DELETE FROM application_verification_history WHERE application_id IN (" + in + ")");
            jdbcTemplate.execute("DELETE FROM grant_application_status_history WHERE application_id IN (" + in + ")");
            jdbcTemplate.execute("DELETE FROM application_documents WHERE application_id IN (" + in + ")");
            jdbcTemplate.execute("DELETE FROM eligibility_evaluation_history WHERE application_id IN (" + in + ")");
            jdbcTemplate.execute("DELETE FROM in_app_notifications WHERE application_id IN (" + in + ")");
            jdbcTemplate.execute("DELETE FROM grant_applications WHERE id IN (" + in + ")");
        }
        if (!createdUserIds.isEmpty()) {
            String in = joinIds(createdUserIds);
            jdbcTemplate.execute("DELETE FROM beneficiary_email_logs WHERE user_id IN (" + in + ")");
            jdbcTemplate.execute("DELETE FROM in_app_notifications WHERE user_id IN (" + in + ")");
            jdbcTemplate.execute("DELETE FROM beneficiaries WHERE user_id IN (" + in + ")");
        }
        if (!extraEmailLogIds.isEmpty()) {
            String in = joinIds(extraEmailLogIds);
            jdbcTemplate.execute("DELETE FROM beneficiary_email_logs WHERE id IN (" + in + ")");
        }
        jdbcTemplate.execute("DELETE FROM beneficiary_email_logs WHERE trigger_event = 'ADMIN_SMTP_TEST'");
        if (!createdAssignmentIds.isEmpty()) {
            jdbcTemplate.execute("DELETE FROM district_officer_assignments WHERE id IN (" + joinIds(createdAssignmentIds) + ")");
        }
        if (!createdSchemeIds.isEmpty()) {
            String in = joinIds(createdSchemeIds);
            jdbcTemplate.execute("DELETE FROM scheme_eligibility_questions WHERE scheme_id IN (" + in + ")");
            jdbcTemplate.execute("DELETE FROM scheme_eligible_categories WHERE scheme_id IN (" + in + ")");
            jdbcTemplate.execute("DELETE FROM schemes WHERE id IN (" + in + ")");
        }
        if (!createdUserIds.isEmpty()) {
            jdbcTemplate.execute("DELETE FROM users WHERE id IN (" + joinIds(createdUserIds) + ")");
        }
        createdBatchIds.clear();
        createdPlanIds.clear();
        createdAppIds.clear();
        createdAssignmentIds.clear();
        createdSchemeIds.clear();
        createdUserIds.clear();
        extraEmailLogIds.clear();
    }

    @Test
    void allFiveEmailCategories_sentAndReceivedEndToEndOverSmtp_withRetryAndAdminMonitoring() throws Exception {
        String tag = UUID.randomUUID().toString().substring(0, 8);
        String pass = "EmailE2E@123";
        String enc = passwordEncoder.encode(pass);

        Map<String, Object> geoRow = jdbcTemplate.queryForMap(
                "SELECT d.id AS district_id, s.id AS state_id, s.name AS state_name " +
                "FROM districts d JOIN states s ON s.id = d.state_id " +
                "WHERE d.active = true ORDER BY d.id ASC LIMIT 1");
        long districtId = ((Number) geoRow.get("district_id")).longValue();
        long stateId = ((Number) geoRow.get("state_id")).longValue();
        String stateName = String.valueOf(geoRow.get("state_name"));
        District district = districtRepository.findById(districtId).orElseThrow();

        User admin = createUser("email.admin." + tag + "@grantora.test", "Email Admin", Role.ADMIN, null, null, null, enc);
        User fieldOfficer = createUser("email.field." + tag + "@grantora.test", "Field Officer", Role.OFFICER, "FIELD",
                stateName, stateId, enc);
        User districtOfficer = createUser("email.dist." + tag + "@grantora.test", "District Officer", Role.OFFICER, "DISTRICT",
                stateName, stateId, enc);
        User financeOfficer = createUser("email.fin." + tag + "@grantora.test", "Finance Officer", Role.OFFICER, "FINANCE",
                stateName, stateId, enc);

        DistrictOfficerAssignment fAssign = new DistrictOfficerAssignment();
        fAssign.setDistrict(district);
        fAssign.setOfficer(fieldOfficer);
        fAssign.setOfficerLevel("FIELD");
        fAssign.setActive(true);
        createdAssignmentIds.add(districtOfficerAssignmentRepository.save(fAssign).getId());

        DistrictOfficerAssignment dAssign = new DistrictOfficerAssignment();
        dAssign.setDistrict(district);
        dAssign.setOfficer(districtOfficer);
        dAssign.setOfficerLevel("DISTRICT");
        dAssign.setActive(true);
        createdAssignmentIds.add(districtOfficerAssignmentRepository.save(dAssign).getId());

        Scheme scheme = new Scheme();
        scheme.setSchemeName("E2E Notification Scheme " + tag);
        scheme.setDepartment("Rural Development");
        scheme.setDescription("Email verification test scheme");
        scheme.setMinimumAge(18);
        scheme.setMaximumAge(65);
        scheme.setMaximumAnnualIncome(new BigDecimal("500000.00"));
        scheme.setEligibleCategories(Set.of("GENERAL"));
        scheme.setEligibilityThreshold(new BigDecimal("70.00"));
        scheme.setAllocatedFunds(new BigDecimal("500000.00"));
        scheme.setMaximumGrantAmount(new BigDecimal("80000.00"));
        scheme.setStatus("ACTIVE");

        SchemeEligibilityQuestion q = new SchemeEligibilityQuestion();
        q.setScheme(scheme);
        q.setDisplayOrder(1);
        q.setQuestionText("Do you cultivate agricultural land in the selected district?");
        q.setQuestionType("SINGLE_CHOICE");
        q.setMaximumPoints(new BigDecimal("100.00"));
        q.setRequired(true);
        q.setAnswerOptions(List.of(
                new SchemeEligibilityQuestion.AnswerOption("yes", "Yes", new BigDecimal("100.00"), true),
                new SchemeEligibilityQuestion.AnswerOption("no", "No", BigDecimal.ZERO, false)
        ));
        scheme.setEligibilityQuestions(List.of(q));

        scheme = schemeRepository.save(scheme);
        createdSchemeIds.add(scheme.getId());
        long questionId = scheme.getEligibilityQuestions().get(0).getId();

        String adminToken = login("email.admin." + tag + "@grantora.test", pass);
        String fieldToken = login("email.field." + tag + "@grantora.test", pass);
        String distToken = login("email.dist." + tag + "@grantora.test", pass);
        String finToken = login("email.fin." + tag + "@grantora.test", pass);

        // =====================================================
        // EMAIL 1: WELCOME EMAIL UPON BENEFICIARY REGISTRATION
        // =====================================================
        String benEmail = "ben.email." + tag + "@grantora.test";
        MvcResult regRes = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "fullName", "Kavya Shetty",
                                "email", benEmail,
                                "password", pass,
                                "districtId", district.getId()
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        long benUserId = objectMapper.readTree(regRes.getResponse().getContentAsString()).get("userId").asLong();
        createdUserIds.add(benUserId);

        ReceivedMail welcomeMail = smtpServer.awaitLatestFor(benEmail, "Welcome to Grantora");
        assertNotNull(welcomeMail, "SMTP server must actually receive Welcome email");
        assertTrue(welcomeMail.plainText.contains(benEmail));
        assertTrue(welcomeMail.html.contains("GRANTORA"));

        String benToken = login(benEmail, pass);

        // Complete minimal beneficiary profile for eligibility
        mockMvc.perform(put("/api/beneficiaries/me")
                        .header("Authorization", "Bearer " + benToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "dateOfBirth", "1995-05-10",
                                "annualIncome", 120000,
                                "address", "12 MG Road",
                                "category", "GENERAL",
                                "phone", "9876543210",
                                "districtId", districtId,
                                "stateId", stateId
                        ))))
                .andExpect(status().isOk());

        // =====================================================
        // TEST ROLLBACK SAFETY: Invalid submission must NOT send email
        // =====================================================
        int countBeforeInvalid = smtpServer.receivedCount();
        mockMvc.perform(post("/api/applications")
                        .header("Authorization", "Bearer " + benToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "schemeId", scheme.getId(),
                                "applicationDetails", "Over-limit request",
                                "requestedAmount", 999999,
                                "submissionStatus", "ACTIVE"
                        ))))
                .andExpect(status().isBadRequest());
        assertEquals(countBeforeInvalid, smtpServer.receivedCount(), "Failed transaction must never emit SMTP emails");

        // =====================================================
        // EMAIL 2: APPLICATION SUBMITTED EMAIL
        // =====================================================
        MvcResult draftRes = mockMvc.perform(post("/api/applications")
                        .header("Authorization", "Bearer " + benToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "schemeId", scheme.getId(),
                                "applicationDetails", "Solar irrigation pump grant",
                                "requestedAmount", 50000,
                                "eligibilityAnswers", List.of(Map.of("questionId", questionId, "answer", "yes")),
                                "submissionStatus", "DRAFT"
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        long appId = objectMapper.readTree(draftRes.getResponse().getContentAsString()).get("id").asLong();
        createdAppIds.add(appId);

        MockMultipartFile pdfDoc = new MockMultipartFile(
                "file", "proof.pdf", "application/pdf", "%PDF-1.4 sample test pdf".getBytes(StandardCharsets.US_ASCII));
        mockMvc.perform(multipart("/api/applications/" + appId + "/documents")
                        .file(pdfDoc)
                        .header("Authorization", "Bearer " + benToken))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/applications/" + appId + "/submit")
                        .header("Authorization", "Bearer " + benToken))
                .andExpect(status().isOk());

        ReceivedMail submittedMail = smtpServer.awaitLatestFor(benEmail, "Application Submitted Successfully");
        assertNotNull(submittedMail);
        assertTrue(submittedMail.plainText.contains("APP-" + appId));
        assertTrue(submittedMail.plainText.contains(scheme.getSchemeName()));

        // Assign our specific Field Officer cleanly
        mockMvc.perform(post("/api/applications/" + appId + "/assignment")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"officerId\":" + fieldOfficer.getId() + "}"))
                .andExpect(status().isOk());

        // =====================================================
        // EMAIL 4: CORRECTION REQUIRED EMAIL
        // =====================================================
        mockMvc.perform(post("/api/applications/" + appId + "/decision")
                        .header("Authorization", "Bearer " + fieldToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "decision", "NEEDS_CORRECTION",
                                "remarks", "Upload stamped land ownership extract",
                                "identityVerified", false,
                                "addressVerified", false,
                                "documentsVerified", false,
                                "applicationDetailsVerified", false
                        ))))
                .andExpect(status().isOk());

        ReceivedMail correctionMail = smtpServer.awaitLatestFor(benEmail, "Corrections Requested");
        assertNotNull(correctionMail);
        assertTrue(correctionMail.plainText.contains("Upload stamped land ownership extract"));
        assertTrue(correctionMail.plainText.contains("Field Officer"));

        // =====================================================
        // EMAIL 3: APPLICATION STATUS UPDATES (RESUBMIT -> FIELD -> DISTRICT)
        // =====================================================
        mockMvc.perform(put("/api/applications/" + appId)
                        .header("Authorization", "Bearer " + benToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "applicationDetails", "Solar irrigation pump grant with updated extract",
                                "requestedAmount", 50000,
                                "eligibilityAnswers", List.of(Map.of("questionId", questionId, "answer", "yes")),
                                "submissionStatus", "ACTIVE"
                        ))))
                .andExpect(status().isOk());

        ReceivedMail resubmittedMail = smtpServer.awaitLatestFor(benEmail, "RESUBMITTED");
        assertNotNull(resubmittedMail, "Resubmission status update email must be received");

        mockMvc.perform(post("/api/applications/" + appId + "/decision")
                        .header("Authorization", "Bearer " + fieldToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "decision", "VERIFIED",
                                "remarks", "Verified all docs",
                                "identityVerified", true,
                                "addressVerified", true,
                                "documentsVerified", true,
                                "applicationDetailsVerified", true
                        ))))
                .andExpect(status().isOk());

        ReceivedMail fieldUpdateMail = smtpServer.awaitLatestFor(benEmail, "UNDER DISTRICT REVIEW");
        assertNotNull(fieldUpdateMail);

        mockMvc.perform(post("/api/applications/" + appId + "/assignment")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"officerId\":" + districtOfficer.getId() + "}"))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/applications/" + appId + "/decision")
                        .header("Authorization", "Bearer " + distToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "decision", "APPROVED",
                                "remarks", "District recommended",
                                "identityVerified", true,
                                "addressVerified", true,
                                "documentsVerified", true,
                                "applicationDetailsVerified", true
                        ))))
                .andExpect(status().isOk());

        ReceivedMail districtUpdateMail = smtpServer.awaitLatestFor(benEmail, "UNDER FINANCE REVIEW");
        assertNotNull(districtUpdateMail);

        // =====================================================
        // EMAIL 5A: FINAL APPROVAL EMAIL (Clarifies payment not transferred yet)
        // =====================================================
        mockMvc.perform(post("/api/applications/" + appId + "/assignment")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"officerId\":" + financeOfficer.getId() + "}"))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/applications/" + appId + "/decision")
                        .header("Authorization", "Bearer " + finToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "decision", "APPROVED",
                                "remarks", "Financially sanctioned",
                                "identityVerified", true,
                                "addressVerified", true,
                                "documentsVerified", true,
                                "applicationDetailsVerified", true
                        ))))
                .andExpect(status().isOk());

        ReceivedMail approvedMail = smtpServer.awaitLatestFor(benEmail, "Approved");
        assertNotNull(approvedMail);
        assertTrue(approvedMail.plainText.contains("NOT that funds have already been transferred"));

        // =====================================================
        // EMAIL 5B: DISBURSEMENT STAGE RELEASE EMAIL
        // =====================================================
        MvcResult planRes = mockMvc.perform(post("/api/disbursements/plans")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "applicationId", appId,
                                "notes", "3-Stage grant schedule",
                                "installments", List.of(
                                        Map.of("installmentNumber", 1, "title", "Stage 1 - Advance", "percentage", 40, "plannedReleaseDate", LocalDate.now().plusDays(1).toString()),
                                        Map.of("installmentNumber", 2, "title", "Stage 2 - Mid", "percentage", 30, "plannedReleaseDate", LocalDate.now().plusDays(15).toString()),
                                        Map.of("installmentNumber", 3, "title", "Stage 3 - Final", "percentage", 30, "plannedReleaseDate", LocalDate.now().plusDays(30).toString())
                                )
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode planNode = objectMapper.readTree(planRes.getResponse().getContentAsString());
        long planId = planNode.get("id").asLong();
        createdPlanIds.add(planId);
        long s1Id = planNode.get("installments").get(0).get("id").asLong();
        long m1Id = planNode.get("installments").get(0).get("milestones").get(0).get("id").asLong();

        mockMvc.perform(patch("/api/disbursements/milestones/" + m1Id + "/progress")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"progressPercentage\":100,\"status\":\"COMPLETED\",\"remarks\":\"Ready\"}"))
                .andExpect(status().isOk());

        MvcResult batchRes = mockMvc.perform(post("/api/disbursements/batches")
                        .header("Authorization", "Bearer " + finToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "schemeId", scheme.getId(),
                                "stageNumber", 1,
                                "title", "Email E2E Stage 1",
                                "totalBatchAmount", 20000,
                                "submitForConfirmation", true,
                                "items", List.of(Map.of("installmentId", s1Id, "allocatedAmount", 20000))
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        long batchId = objectMapper.readTree(batchRes.getResponse().getContentAsString()).get("id").asLong();
        createdBatchIds.add(batchId);

        mockMvc.perform(post("/api/disbursements/batches/" + batchId + "/confirm")
                        .header("Authorization", "Bearer " + finToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"releaseReference\":\"UTR-EMAIL-" + tag + "\",\"remarks\":\"Released Stage 1\"}"))
                .andExpect(status().isOk());

        ReceivedMail disbMail = smtpServer.awaitLatestFor(benEmail, "Stage 1 Disbursement Released");
        assertNotNull(disbMail);
        assertTrue(disbMail.plainText.contains("Plan #" + planId));
        assertTrue(disbMail.plainText.contains("UTR-EMAIL-" + tag));
        assertTrue(disbMail.plainText.contains("20000"));

        // =====================================================
        // SMTP AUTH FAILURE + SAFE RETRY + ADMIN MONITORING API
        // =====================================================
        smtpServer.setFailAuth(true);
        MvcResult failedTestRes = mockMvc.perform(post("/api/admin/email-notifications/test")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"recipientEmail\":\"retry.target." + tag + "@grantora.test\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("FAILED"))
                .andReturn();
        long failedLogId = objectMapper.readTree(failedTestRes.getResponse().getContentAsString()).get("id").asLong();
        extraEmailLogIds.add(failedLogId);

        // Fix SMTP auth and retry cleanly
        smtpServer.setFailAuth(false);
        mockMvc.perform(post("/api/admin/email-notifications/" + failedLogId + "/retry")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SENT_TO_SMTP"))
                .andExpect(jsonPath("$.attemptCount").value(2));

        assertNotNull(smtpServer.awaitLatestFor("retry.target." + tag + "@grantora.test", "SMTP Configuration Verification"));

        // Admin monitoring endpoint accessible to Admin, blocked for Beneficiary
        mockMvc.perform(get("/api/admin/email-notifications")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.smtpConfigured").value(true))
                .andExpect(jsonPath("$.sentToSmtpCount", greaterThanOrEqualTo(7)));

        mockMvc.perform(get("/api/admin/email-notifications")
                        .header("Authorization", "Bearer " + benToken))
                .andExpect(status().isForbidden());

        // Strict verification: ZERO emails ever queued or sent to Officer/Admin emails
        assertFalse(smtpServer.hasMailFor("email.admin." + tag + "@grantora.test"));
        assertFalse(smtpServer.hasMailFor("email.field." + tag + "@grantora.test"));
        assertFalse(smtpServer.hasMailFor("email.dist." + tag + "@grantora.test"));
        assertFalse(smtpServer.hasMailFor("email.fin." + tag + "@grantora.test"));
    }

    private User createUser(String email, String name, Role role, String level, String state, Long stateId, String enc) {
        User u = new User();
        u.setEmail(email);
        u.setFullName(name);
        u.setPassword(enc);
        u.setRole(role);
        u.setOfficerLevel(level);
        u.setJurisdictionState(state);
        u.setJurisdictionStateId(stateId);
        u.setActive(true);
        User saved = userRepository.save(u);
        createdUserIds.add(saved.getId());
        return saved;
    }

    private String login(String email, String password) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", email, "password", password))))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).get("token").asText();
    }

    private String joinIds(List<Long> ids) {
        return ids.stream().map(String::valueOf).collect(java.util.stream.Collectors.joining(","));
    }

    record ReceivedMail(String recipient, String subject, String plainText, String html) {}

    /**
     * Lightweight real TCP SMTP server for verifying end-to-end JavaMailSender delivery & SMTP failure handling.
     */
    static class SimpleTestSmtpServer implements Closeable {
        private ServerSocket serverSocket;
        private Thread acceptThread;
        private volatile boolean running;
        private final AtomicBoolean failAuth = new AtomicBoolean(false);
        private final List<ReceivedMail> received = new CopyOnWriteArrayList<>();

        void start() throws IOException {
            serverSocket = new ServerSocket(0);
            running = true;
            acceptThread = new Thread(() -> {
                while (running) {
                    try {
                        Socket client = serverSocket.accept();
                        new Thread(() -> handleClient(client), "test-smtp-client").start();
                    } catch (IOException ignored) {
                    }
                }
            }, "test-smtp-accept");
            acceptThread.setDaemon(true);
            acceptThread.start();
        }

        int getPort() {
            return serverSocket.getLocalPort();
        }

        void setFailAuth(boolean fail) {
            failAuth.set(fail);
        }

        void clear() {
            received.clear();
        }

        int receivedCount() {
            return received.size();
        }

        boolean hasMailFor(String email) {
            return received.stream().anyMatch(m -> email.equalsIgnoreCase(m.recipient()));
        }

        ReceivedMail awaitLatestFor(String email, String subjectFragment) {
            return received.stream()
                    .filter(m -> email.equalsIgnoreCase(m.recipient())
                            && (subjectFragment == null || m.subject().contains(subjectFragment)))
                    .reduce((a, b) -> b)
                    .orElse(null);
        }

        private void handleClient(Socket socket) {
            try (socket;
                 BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
                 PrintWriter out = new PrintWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8), true)) {

                out.println("220 localhost SimpleTestSmtpServer Ready");
                String rcpt = "";
                String line;
                boolean readingData = false;
                StringBuilder rawData = new StringBuilder();

                while ((line = in.readLine()) != null) {
                    if (readingData) {
                        if (".".equals(line)) {
                            readingData = false;
                            parseAndStore(rcpt, rawData.toString());
                            rawData.setLength(0);
                            out.println("250 2.0.0 OK");
                        } else {
                            rawData.append(line.startsWith("..") ? line.substring(1) : line).append("\r\n");
                        }
                        continue;
                    }
                    String upper = line.toUpperCase(Locale.ROOT);
                    if (upper.startsWith("EHLO")) {
                        out.println("250-localhost");
                        out.println("250 AUTH PLAIN LOGIN");
                    } else if (upper.startsWith("HELO")) {
                        out.println("250 localhost");
                    } else if (upper.startsWith("AUTH LOGIN")) {
                        if (failAuth.get()) {
                            out.println("535 5.7.8 Authentication credentials invalid");
                            continue;
                        }
                        if (line.trim().length() <= "AUTH LOGIN".length()) {
                            out.println("334 VXNlcm5hbWU6"); // Username:
                            in.readLine();
                        }
                        out.println("334 UGFzc3dvcmQ6"); // Password:
                        in.readLine();
                        out.println("235 2.7.0 Authentication successful");
                    } else if (upper.startsWith("AUTH PLAIN")) {
                        if (failAuth.get()) {
                            out.println("535 5.7.8 Authentication credentials invalid");
                        } else {
                            out.println("235 2.7.0 Authentication successful");
                        }
                    } else if (upper.startsWith("MAIL FROM:")) {
                        out.println("250 2.1.0 Ok");
                    } else if (upper.startsWith("RCPT TO:")) {
                        rcpt = line.substring(line.indexOf(':') + 1).replace("<", "").replace(">", "").trim();
                        out.println("250 2.1.5 Ok");
                    } else if (upper.equals("DATA")) {
                        out.println("354 End data with <CR><LF>.<CR><LF>");
                        readingData = true;
                    } else if (upper.equals("QUIT")) {
                        out.println("221 Bye");
                        break;
                    } else {
                        out.println("250 Ok");
                    }
                }
            } catch (Exception ignored) {
            }
        }

        private void parseAndStore(String rcpt, String rawMime) throws Exception {
            MimeMessage msg = new MimeMessage(
                    Session.getInstance(new Properties()),
                    new ByteArrayInputStream(rawMime.getBytes(StandardCharsets.UTF_8)));
            StringBuilder plain = new StringBuilder();
            StringBuilder html = new StringBuilder();
            extractParts(msg.getContent(), msg.getContentType(), plain, html);
            received.add(new ReceivedMail(rcpt, msg.getSubject() != null ? msg.getSubject() : "", plain.toString(), html.toString()));
        }

        private void extractParts(Object content, String contentType, StringBuilder plain, StringBuilder html) throws Exception {
            if (content instanceof String str) {
                if (contentType != null && contentType.toLowerCase(Locale.ROOT).contains("text/html")) {
                    html.append(str);
                } else {
                    plain.append(str);
                }
            } else if (content instanceof MimeMultipart mp) {
                for (int i = 0; i < mp.getCount(); i++) {
                    var part = mp.getBodyPart(i);
                    extractParts(part.getContent(), part.getContentType(), plain, html);
                }
            }
        }

        @Override
        public void close() {
            running = false;
            try { if (serverSocket != null) serverSocket.close(); } catch (IOException ignored) {}
        }
    }
}

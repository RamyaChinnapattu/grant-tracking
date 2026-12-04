package com.grantora.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.grantora.GrantoraApplication;
import com.grantora.entity.*;
import com.grantora.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(classes = GrantoraApplication.class)
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class BatchDisbursementIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private UserRepository userRepository;
    @Autowired private BeneficiaryRepository beneficiaryRepository;
    @Autowired private SchemeRepository schemeRepository;
    @Autowired private GrantApplicationRepository applicationRepository;
    @Autowired private PasswordEncoder passwordEncoder;

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final String suffix = UUID.randomUUID().toString().substring(0, 8);

    private String adminToken;
    private String financeKaToken;
    private String financeMhToken;
    private String fieldOfficerToken;
    private String beneficiaryToken;
    private GrantApplication approvedApplication;
    private Scheme scheme;

    @BeforeEach
    void setUp() throws Exception {
        String rawPass = "TestPass@123";
        String encoded = passwordEncoder.encode(rawPass);

        User admin = saveUser("int.admin." + suffix + "@grantora.test", "Integration Admin", Role.ADMIN, null, null, encoded);
        saveUser("int.field." + suffix + "@grantora.test", "Integration Field", Role.OFFICER, "FIELD", "Karnataka", encoded);
        saveUser("int.fin.ka." + suffix + "@grantora.test", "Integration Finance KA", Role.OFFICER, "FINANCE", "Karnataka", encoded);
        saveUser("int.fin.mh." + suffix + "@grantora.test", "Integration Finance MH", Role.OFFICER, "FINANCE", "Maharashtra", encoded);
        User benUser = saveUser("int.ben." + suffix + "@grantora.test", "Integration Beneficiary", Role.BENEFICIARY, null, null, encoded);

        Beneficiary ben = new Beneficiary();
        ben.setUser(benUser);
        ben.setState("Karnataka");
        ben.setDistrict("Udupi");
        ben = beneficiaryRepository.save(ben);

        scheme = new Scheme();
        scheme.setSchemeName("Integration Batch Grant " + suffix);
        scheme.setDepartment("Agriculture");
        scheme.setDescription("End-to-end integration test scheme");
        scheme.setAllocatedFunds(new BigDecimal("500000.00"));
        scheme.setMaximumGrantAmount(new BigDecimal("100000.00"));
        scheme.setStatus("ACTIVE");
        scheme = schemeRepository.save(scheme);

        approvedApplication = new GrantApplication();
        approvedApplication.setBeneficiary(ben);
        approvedApplication.setScheme(scheme);
        approvedApplication.setApplicationDetails("Equipment grant application");
        approvedApplication.setRequestedAmount(new BigDecimal("60000.00"));
        approvedApplication.setStatus(GrantApplicationStatus.APPROVED);
        approvedApplication = applicationRepository.save(approvedApplication);

        adminToken = loginAndGetToken("int.admin." + suffix + "@grantora.test", rawPass);
        fieldOfficerToken = loginAndGetToken("int.field." + suffix + "@grantora.test", rawPass);
        financeKaToken = loginAndGetToken("int.fin.ka." + suffix + "@grantora.test", rawPass);
        financeMhToken = loginAndGetToken("int.fin.mh." + suffix + "@grantora.test", rawPass);
        beneficiaryToken = loginAndGetToken("int.ben." + suffix + "@grantora.test", rawPass);
    }

    private User saveUser(String email, String name, Role role, String level, String state, String encodedPass) {
        User u = new User();
        u.setEmail(email);
        u.setFullName(name);
        u.setPassword(encodedPass);
        u.setRole(role);
        u.setOfficerLevel(level);
        u.setJurisdictionState(state);
        u.setActive(true);
        return userRepository.save(u);
    }

    private String loginAndGetToken(String email, String password) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", email, "password", password))))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode node = objectMapper.readTree(res.getResponse().getContentAsString());
        return node.get("token").asText();
    }

    @Test
    void fullEndToEndThreeStageHttpWorkflow_andRbacEnforcement() throws Exception {
        // 1. Admin creates 3-stage Disbursement Plan
        Map<String, Object> createPlanPayload = Map.of(
                "applicationId", approvedApplication.getId(),
                "notes", "Standard 3-stage grant plan",
                "installments", List.of(
                        Map.of("installmentNumber", 1, "title", "Stage 1 - Advance", "percentage", 40, "plannedReleaseDate", LocalDate.now().plusDays(1).toString()),
                        Map.of("installmentNumber", 2, "title", "Stage 2 - Mid", "percentage", 30, "plannedReleaseDate", LocalDate.now().plusDays(15).toString()),
                        Map.of("installmentNumber", 3, "title", "Stage 3 - Final", "percentage", 30, "plannedReleaseDate", LocalDate.now().plusDays(30).toString())
                )
        );
        MvcResult planRes = mockMvc.perform(post("/api/disbursements/plans")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(createPlanPayload)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.totalApprovedAmount").value(60000.0))
                .andReturn();

        JsonNode createdPlan = objectMapper.readTree(planRes.getResponse().getContentAsString());
        long planId = createdPlan.get("id").asLong();
        long s1Id = createdPlan.get("installments").get(0).get("id").asLong();
        long s2Id = createdPlan.get("installments").get(1).get("id").asLong();
        long s3Id = createdPlan.get("installments").get(2).get("id").asLong();
        long m1Id = createdPlan.get("installments").get(0).get("milestones").get(0).get("id").asLong();
        long m2Id = createdPlan.get("installments").get(1).get("milestones").get(0).get("id").asLong();
        long m3Id = createdPlan.get("installments").get(2).get("milestones").get(0).get("id").asLong();

        // 2. Security & RBAC checks across all actors
        mockMvc.perform(get("/api/disbursements/finance-dashboard")
                        .header("Authorization", "Bearer " + fieldOfficerToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/disbursements/finance-dashboard")
                        .header("Authorization", "Bearer " + beneficiaryToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/disbursements/plans/" + planId)
                        .header("Authorization", "Bearer " + financeMhToken))
                .andExpect(status().isForbidden());

        // Admin cannot create Finance Officer batches (403)
        Map<String, Object> s1BatchPayload = Map.of(
                "schemeId", scheme.getId(),
                "stageNumber", 1,
                "title", "KA Stage 1 Batch " + suffix,
                "totalBatchAmount", 24000,
                "paymentMethod", "DBT_PFMS",
                "remarks", "First release",
                "submitForConfirmation", true,
                "items", List.of(Map.of("installmentId", s1Id, "allocatedAmount", 24000))
        );
        mockMvc.perform(post("/api/disbursements/batches")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(s1BatchPayload)))
                .andExpect(status().isForbidden());

        // Finance Officer cannot amend Admin plan (403)
        mockMvc.perform(put("/api/disbursements/plans/" + planId + "/amend")
                        .header("Authorization", "Bearer " + financeKaToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "amendmentReason", "Unauthorized edit",
                                "installments", List.of(
                                        Map.of("installmentNumber", 1, "title", "S1", "percentage", 50),
                                        Map.of("installmentNumber", 2, "title", "S2", "percentage", 25),
                                        Map.of("installmentNumber", 3, "title", "S3", "percentage", 25)
                                )))))
                .andExpect(status().isForbidden());

        // 3. Finance KA receives plan on dashboard
        mockMvc.perform(get("/api/disbursements/finance-dashboard")
                        .header("Authorization", "Bearer " + financeKaToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.plans[*].id", hasItem((int) planId)));

        // 4. Amount tampering rejected (400)
        mockMvc.perform(post("/api/disbursements/batches")
                        .header("Authorization", "Bearer " + financeKaToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "schemeId", scheme.getId(),
                                "stageNumber", 1,
                                "totalBatchAmount", 25000,
                                "submitForConfirmation", true,
                                "items", List.of(Map.of("installmentId", s1Id, "allocatedAmount", 25000))))))
                .andExpect(status().isBadRequest());

        // 5. Incomplete condition blocks batch (400), then completing Stage 1 milestone unlocks Stage 1 batch
        mockMvc.perform(post("/api/disbursements/batches")
                        .header("Authorization", "Bearer " + financeKaToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(s1BatchPayload)))
                .andExpect(status().isBadRequest());

        mockMvc.perform(patch("/api/disbursements/milestones/" + m1Id + "/progress")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"progressPercentage\":100,\"status\":\"COMPLETED\",\"remarks\":\"Verified Stage 1\"}"))
                .andExpect(status().isOk());

        // Hold -> Reject -> Recreate -> Confirm Stage 1
        MvcResult b1Res = mockMvc.perform(post("/api/disbursements/batches")
                        .header("Authorization", "Bearer " + financeKaToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(s1BatchPayload)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING_CONFIRMATION"))
                .andReturn();
        long firstBatchId = objectMapper.readTree(b1Res.getResponse().getContentAsString()).get("id").asLong();

        mockMvc.perform(post("/api/disbursements/batches/" + firstBatchId + "/hold")
                        .header("Authorization", "Bearer " + financeKaToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Verify bank mandate\",\"remarks\":\"Hold check\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ON_HOLD"));

        mockMvc.perform(post("/api/disbursements/batches/" + firstBatchId + "/reject")
                        .header("Authorization", "Bearer " + financeKaToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Re-prepare clean batch\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"));

        // Recreate & Confirm Stage 1
        MvcResult b1RetryRes = mockMvc.perform(post("/api/disbursements/batches")
                        .header("Authorization", "Bearer " + financeKaToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(s1BatchPayload)))
                .andExpect(status().isCreated())
                .andReturn();
        long s1BatchId = objectMapper.readTree(b1RetryRes.getResponse().getContentAsString()).get("id").asLong();

        mockMvc.perform(post("/api/disbursements/batches/" + s1BatchId + "/confirm")
                        .header("Authorization", "Bearer " + financeKaToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"releaseReference\":\"PFMS-INT-S1-" + suffix + "\",\"paymentMethod\":\"DBT_PFMS\",\"remarks\":\"Stage 1 Released\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RELEASED"));

        // Duplicate confirm blocked (409)
        mockMvc.perform(post("/api/disbursements/batches/" + s1BatchId + "/confirm")
                        .header("Authorization", "Bearer " + financeKaToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"releaseReference\":\"PFMS-INT-DUP-" + suffix + "\"}"))
                .andExpect(status().isConflict());

        // 6. Stage 2 blocked until Stage 2 milestone completed -> Complete Stage 2 milestone & release
        mockMvc.perform(patch("/api/disbursements/milestones/" + m2Id + "/progress")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"progressPercentage\":100,\"status\":\"COMPLETED\",\"remarks\":\"Verified Stage 2\"}"))
                .andExpect(status().isOk());

        MvcResult b2Res = mockMvc.perform(post("/api/disbursements/batches")
                        .header("Authorization", "Bearer " + financeKaToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "schemeId", scheme.getId(),
                                "stageNumber", 2,
                                "title", "KA Stage 2 Batch " + suffix,
                                "totalBatchAmount", 18000,
                                "submitForConfirmation", true,
                                "items", List.of(Map.of("installmentId", s2Id, "allocatedAmount", 18000))))))
                .andExpect(status().isCreated())
                .andReturn();
        long s2BatchId = objectMapper.readTree(b2Res.getResponse().getContentAsString()).get("id").asLong();

        mockMvc.perform(post("/api/disbursements/batches/" + s2BatchId + "/confirm")
                        .header("Authorization", "Bearer " + financeKaToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"releaseReference\":\"PFMS-INT-S2-" + suffix + "\",\"remarks\":\"Stage 2 Released\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RELEASED"));

        // 7. Admin amends unreleased Stage 3 while protecting released Stages 1 & 2
        mockMvc.perform(put("/api/disbursements/plans/" + planId + "/amend")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "amendmentReason", "Updated Stage 3 final milestone date",
                                "notes", "Amended after Stage 2 release",
                                "installments", List.of(
                                        Map.of("installmentNumber", 1, "title", "Stage 1 - Advance", "percentage", 40, "plannedReleaseDate", LocalDate.now().plusDays(1).toString()),
                                        Map.of("installmentNumber", 2, "title", "Stage 2 - Mid", "percentage", 30, "plannedReleaseDate", LocalDate.now().plusDays(15).toString()),
                                        Map.of("installmentNumber", 3, "title", "Stage 3 - Final Audit", "percentage", 30, "plannedReleaseDate", LocalDate.now().plusDays(40).toString())
                                )))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.auditHistory[?(@.action == 'AMENDED')]").exists());

        // 8. Complete Stage 3 milestone & Final release -> Plan COMPLETED
        mockMvc.perform(patch("/api/disbursements/milestones/" + m3Id + "/progress")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"progressPercentage\":100,\"status\":\"COMPLETED\",\"remarks\":\"Verified Stage 3\"}"))
                .andExpect(status().isOk());

        MvcResult b3Res = mockMvc.perform(post("/api/disbursements/batches")
                        .header("Authorization", "Bearer " + financeKaToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "schemeId", scheme.getId(),
                                "stageNumber", 3,
                                "title", "KA Stage 3 Batch " + suffix,
                                "totalBatchAmount", 18000,
                                "submitForConfirmation", true,
                                "items", List.of(Map.of("installmentId", s3Id, "allocatedAmount", 18000))))))
                .andExpect(status().isCreated())
                .andReturn();
        long s3BatchId = objectMapper.readTree(b3Res.getResponse().getContentAsString()).get("id").asLong();

        mockMvc.perform(post("/api/disbursements/batches/" + s3BatchId + "/confirm")
                        .header("Authorization", "Bearer " + financeKaToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"releaseReference\":\"PFMS-INT-S3-" + suffix + "\",\"remarks\":\"Stage 3 Final Released\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RELEASED"));

        // 9. Admin plan view shows COMPLETED, 60000 released, all 3 RELEASED stageSummaries & releaseHistory
        MvcResult finalPlanRes = mockMvc.perform(get("/api/disbursements/plans/" + planId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.planStatus").value("COMPLETED"))
                .andExpect(jsonPath("$.totalDisbursedAmount").value(60000.0))
                .andExpect(jsonPath("$.stageSummaries", hasSize(3)))
                .andExpect(jsonPath("$.stageSummaries[*].releaseStatus", everyItem(is("RELEASED"))))
                .andReturn();

        JsonNode finalPlanJson = objectMapper.readTree(finalPlanRes.getResponse().getContentAsString());
        assertFalse(finalPlanJson.get("releaseHistory").isEmpty());
    }
}

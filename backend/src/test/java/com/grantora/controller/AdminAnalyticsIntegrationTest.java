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
import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(classes = GrantoraApplication.class)
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class AdminAnalyticsIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private UserRepository userRepository;
    @Autowired private BeneficiaryRepository beneficiaryRepository;
    @Autowired private SchemeRepository schemeRepository;
    @Autowired private GrantApplicationRepository applicationRepository;
    @Autowired private PasswordEncoder passwordEncoder;

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final String tag = UUID.randomUUID().toString().substring(0, 8);

    private String adminToken;
    private String benToken;
    private String officerToken;
    private String financeToken;
    private int currentYear;

    @BeforeEach
    void setUp() throws Exception {
        currentYear = LocalDate.now().getYear();
        String pass = "Analytics@123";
        String enc = passwordEncoder.encode(pass);

        saveUser("an.admin." + tag + "@grantora.test", "Analytics Admin", Role.ADMIN, null, enc);
        saveUser("an.field." + tag + "@grantora.test", "Analytics Field", Role.OFFICER, "FIELD", enc);
        saveUser("an.fin." + tag + "@grantora.test", "Analytics Finance", Role.OFFICER, "FINANCE", enc);
        User benUser = saveUser("an.ben." + tag + "@grantora.test", "Analytics Ben", Role.BENEFICIARY, null, enc);

        Beneficiary ben = new Beneficiary();
        ben.setUser(benUser);
        ben.setState("Karnataka");
        ben.setDistrict("Udupi");
        ben = beneficiaryRepository.save(ben);

        Scheme scheme = new Scheme();
        scheme.setSchemeName("Analytics Test Scheme " + tag);
        scheme.setDepartment("Education");
        scheme.setAllocatedFunds(new BigDecimal("100000.00"));
        scheme.setMaximumGrantAmount(new BigDecimal("50000.00"));
        scheme.setStatus("ACTIVE");
        scheme = schemeRepository.save(scheme);

        GrantApplication app = new GrantApplication();
        app.setBeneficiary(ben);
        app.setScheme(scheme);
        app.setApplicationDetails("Scholarship request");
        app.setRequestedAmount(new BigDecimal("25000.00"));
        app.setStatus(GrantApplicationStatus.APPROVED);
        app.setSubmittedAt(LocalDateTime.of(currentYear, 3, 15, 10, 0));
        applicationRepository.save(app);

        adminToken = login("an.admin." + tag + "@grantora.test", pass);
        benToken = login("an.ben." + tag + "@grantora.test", pass);
        officerToken = login("an.field." + tag + "@grantora.test", pass);
        financeToken = login("an.fin." + tag + "@grantora.test", pass);
    }

    private User saveUser(String email, String name, Role role, String level, String enc) {
        User u = new User();
        u.setEmail(email);
        u.setFullName(name);
        u.setPassword(enc);
        u.setRole(role);
        u.setOfficerLevel(level);
        u.setActive(true);
        return userRepository.save(u);
    }

    private String login(String email, String pass) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", email, "password", pass))))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).get("token").asText();
    }

    @Test
    void allAnalyticsEndpoints_enforceAdminSecurityAndReturnConsistentAggregations() throws Exception {
        String[] endpoints = {
                "/api/admin/analytics/overview?year=" + currentYear,
                "/api/admin/analytics/beneficiary-registrations?year=" + currentYear,
                "/api/admin/analytics/applications?year=" + currentYear,
                "/api/admin/analytics/application-status?year=" + currentYear,
                "/api/admin/analytics/schemes?year=" + currentYear
        };

        // Unauthenticated -> 401, non-Admin roles -> 403
        for (String ep : endpoints) {
            mockMvc.perform(get(ep)).andExpect(status().isUnauthorized());
            mockMvc.perform(get(ep).header("Authorization", "Bearer " + benToken)).andExpect(status().isForbidden());
            mockMvc.perform(get(ep).header("Authorization", "Bearer " + officerToken)).andExpect(status().isForbidden());
            mockMvc.perform(get(ep).header("Authorization", "Bearer " + financeToken)).andExpect(status().isForbidden());
        }

        // Admin -> 200 OK & consistent totals across endpoints
        MvcResult ovRes = mockMvc.perform(get("/api/admin/analytics/overview?year=" + currentYear)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalApplications.count", greaterThanOrEqualTo(1)))
                .andExpect(jsonPath("$.approvedApplications.count", greaterThanOrEqualTo(1)))
                .andReturn();
        JsonNode ov = objectMapper.readTree(ovRes.getResponse().getContentAsString());

        mockMvc.perform(get("/api/admin/analytics/beneficiary-registrations?year=" + currentYear)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.series", hasSize(12)));

        MvcResult trendRes = mockMvc.perform(get("/api/admin/analytics/applications?year=" + currentYear)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.series", hasSize(12)))
                .andExpect(jsonPath("$.totalSubmitted").value(ov.get("totalApplications").get("count").asInt()))
                .andReturn();
        assertEquals(
                ov.get("totalApplications").get("count").asLong(),
                objectMapper.readTree(trendRes.getResponse().getContentAsString()).get("totalSubmitted").asLong());

        mockMvc.perform(get("/api/admin/analytics/application-status?year=" + currentYear)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalSubmitted").value(ov.get("totalApplications").get("count").asInt()));

        mockMvc.perform(get("/api/admin/analytics/schemes?year=" + currentYear)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.schemes[*].schemeName", hasItem("Analytics Test Scheme " + tag)));
    }
}

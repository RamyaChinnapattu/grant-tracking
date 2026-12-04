package com.grantora.security;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.grantora.entity.Role;
import com.grantora.entity.State;
import com.grantora.entity.User;
import com.grantora.repository.StateRepository;
import com.grantora.repository.UserRepository;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.util.Date;
import java.util.Map;

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class AuthSecurityIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private StateRepository stateRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Value("${jwt.secret}")
    private String jwtSecret;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void publicEndpointsAndCorsPreflightAreAccessible() throws Exception {
        mockMvc.perform(get("/"))
                .andExpect(status().isOk())
                .andExpect(content().string("Grantora Backend is Running!"));

        mockMvc.perform(get("/api/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));

        mockMvc.perform(get("/api/geo/states"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(36)));

        State karnataka = stateRepository.findByCodeIgnoreCase("KA").orElseThrow();
        mockMvc.perform(get("/api/geo/states/" + karnataka.getId() + "/districts"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(31)));

        mockMvc.perform(options("/api/auth/login")
                        .header("Origin", "http://localhost:5173")
                        .header("Access-Control-Request-Method", "POST"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:5173"));
    }

    @Test
    void registrationLoginJwtAndRoleRoutingWorkEndToEnd() throws Exception {
        State karnataka = stateRepository.findByCodeIgnoreCase("KA").orElseThrow();
        MvcResult distRes = mockMvc.perform(get("/api/geo/states/" + karnataka.getId() + "/districts"))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode distList = objectMapper.readTree(distRes.getResponse().getContentAsString());
        Long udupiId = null;
        for (JsonNode d : distList) {
            if ("KA-UDUP".equals(d.get("code").asText())) {
                udupiId = d.get("id").asLong();
                break;
            }
        }
        assertNotNull(udupiId, "Udupi (KA-UDUP) must exist in Karnataka districts");

        String email = "it.beneficiary." + System.nanoTime() + "@example.com";
        Map<String, Object> registerPayload = Map.of(
                "fullName", "Integration Beneficiary",
                "email", email,
                "phone", "9876543210",
                "password", "StrongPass123!",
                "stateId", karnataka.getId(),
                "districtId", udupiId
        );

        // 1. Register new beneficiary
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(registerPayload)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.role").value("BENEFICIARY"))
                .andExpect(jsonPath("$.email").value(email));

        // 2. Duplicate registration rejected
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(registerPayload)))
                .andExpect(status().isConflict());

        // 3. Privilege escalation via public register rejected
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "fullName", "Bad Actor",
                                "email", "bad." + System.nanoTime() + "@example.com",
                                "password", "StrongPass123!",
                                "role", "ADMIN"))))
                .andExpect(status().isBadRequest());

        // 4. Wrong password rejected
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", email,
                                "password", "WrongPass999!"))))
                .andExpect(status().isUnauthorized());

        // 5. Valid beneficiary login returns JWT & DB role
        MvcResult loginRes = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", email,
                                "password", "StrongPass123!"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andExpect(jsonPath("$.role").value("BENEFICIARY"))
                .andReturn();

        String token = objectMapper.readTree(loginRes.getResponse().getContentAsString())
                .get("token").asText();

        // 6. Protected beneficiary endpoint works with valid JWT
        mockMvc.perform(get("/api/beneficiaries/me")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.districtCode").value("KA-UDUP"))
                .andExpect(jsonPath("$.state").value("Karnataka"));

        // 7. Beneficiary rejected on Admin endpoint
        mockMvc.perform(get("/api/users")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());

        // 8. Unauthenticated / invalid / expired token rejected
        mockMvc.perform(get("/api/users"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/users")
                        .header("Authorization", "Bearer invalid.jwt.token"))
                .andExpect(status().isUnauthorized());

        String expiredToken = Jwts.builder()
                .subject(email)
                .issuedAt(new Date(System.currentTimeMillis() - 7200000L))
                .expiration(new Date(System.currentTimeMillis() - 3600000L))
                .signWith(Keys.hmacShaKeyFor(Decoders.BASE64.decode(jwtSecret)))
                .compact();

        mockMvc.perform(get("/api/users")
                        .header("Authorization", "Bearer " + expiredToken))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void adminAndOfficerLoginAndProtectedEndpointsWorkWithBcrypt() throws Exception {
        // Verify Spring Security BCryptPasswordEncoder supports $2y$12$ hashes present in MySQL
        BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();
        String phpStyleHash = encoder.encode("AdminPass123!").replaceFirst("^\\$2a\\$", "\\$2y\\$");
        assertTrue(passwordEncoder.matches("AdminPass123!", phpStyleHash));

        String adminEmail = "it.admin." + System.nanoTime() + "@grantora.local";
        User admin = new User();
        admin.setFullName("IT Admin");
        admin.setEmail(adminEmail);
        admin.setPassword(phpStyleHash);
        admin.setRole(Role.ADMIN);
        admin.setActive(true);
        userRepository.saveAndFlush(admin);

        MvcResult adminLogin = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", adminEmail,
                                "password", "AdminPass123!",
                                "role", "ADMIN"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("ADMIN"))
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andReturn();

        String adminToken = objectMapper.readTree(adminLogin.getResponse().getContentAsString())
                .get("token").asText();

        mockMvc.perform(get("/api/users")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/geo/admin/states")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(36)));

        // Officer login & role-level authority
        String officerEmail = "it.field." + System.nanoTime() + "@grantora.local";
        User fieldOfficer = new User();
        fieldOfficer.setFullName("IT Field Officer");
        fieldOfficer.setEmail(officerEmail);
        fieldOfficer.setPassword(passwordEncoder.encode("OfficerPass123!"));
        fieldOfficer.setRole(Role.OFFICER);
        fieldOfficer.setOfficerLevel("FIELD");
        fieldOfficer.setJurisdictionState("Karnataka");
        fieldOfficer.setJurisdictionDistrict("Udupi");
        fieldOfficer.setActive(true);
        userRepository.saveAndFlush(fieldOfficer);

        MvcResult officerLogin = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", officerEmail,
                                "password", "OfficerPass123!",
                                "role", "FIELD_OFFICER"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("OFFICER"))
                .andExpect(jsonPath("$.officerLevel").value("FIELD"))
                .andReturn();

        String officerToken = objectMapper.readTree(officerLogin.getResponse().getContentAsString())
                .get("token").asText();

        mockMvc.perform(get("/api/applications/verification/assigned")
                        .header("Authorization", "Bearer " + officerToken))
                .andExpect(status().isOk());

        // Officer cannot access Admin endpoints
        mockMvc.perform(get("/api/users")
                        .header("Authorization", "Bearer " + officerToken))
                .andExpect(status().isForbidden());
    }
}

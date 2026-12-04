package com.grantora.service;

import com.grantora.controller.AdminAnalyticsController;
import com.grantora.dto.*;
import com.grantora.entity.*;
import com.grantora.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class AdminAnalyticsServiceTest {

    private BeneficiaryRepository beneficiaryRepository;
    private GrantApplicationRepository applicationRepository;
    private UserRepository userRepository;
    private AdminAnalyticsService analyticsService;

    private User adminUser;
    private User beneficiaryUser;
    private User financeOfficer;

    @BeforeEach
    void setUp() {
        beneficiaryRepository = mock(BeneficiaryRepository.class);
        applicationRepository = mock(GrantApplicationRepository.class);
        userRepository = mock(UserRepository.class);

        analyticsService = new AdminAnalyticsService(
                beneficiaryRepository,
                applicationRepository,
                userRepository);

        adminUser = new User();
        adminUser.setId(1L);
        adminUser.setEmail("admin@grantora.gov");
        adminUser.setRole(Role.ADMIN);

        beneficiaryUser = new User();
        beneficiaryUser.setId(2L);
        beneficiaryUser.setEmail("ben@grantora.gov");
        beneficiaryUser.setRole(Role.BENEFICIARY);

        financeOfficer = new User();
        financeOfficer.setId(3L);
        financeOfficer.setEmail("finance@grantora.gov");
        financeOfficer.setRole(Role.OFFICER);
        financeOfficer.setOfficerLevel("FINANCE");

        when(userRepository.findByEmail("admin@grantora.gov")).thenReturn(Optional.of(adminUser));
        when(userRepository.findByEmail("ben@grantora.gov")).thenReturn(Optional.of(beneficiaryUser));
        when(userRepository.findByEmail("finance@grantora.gov")).thenReturn(Optional.of(financeOfficer));
    }

    @Test
    void monthlyBeneficiaryRegistrations_fillsMissingMonthsWithZeroAndSumsYear() {
        List<Object[]> rows = List.of(
                new Object[]{2026, 2, 3L},
                new Object[]{2026, 11, 7L}
        );
        when(beneficiaryRepository.aggregateRegistrationsByMonth(
                eq(LocalDate.of(2026, 1, 1).atStartOfDay()),
                eq(LocalDate.of(2027, 1, 1).atStartOfDay())))
                .thenReturn(rows);

        var res = analyticsService.getBeneficiaryRegistrations("admin@grantora.gov", 2026, "MONTHLY", null, null);

        assertEquals(2026, res.year());
        assertEquals(10L, res.totalRegistrations());
        assertEquals(12, res.series().size());
        assertEquals("Jan", res.series().get(0).label());
        assertEquals(0L, res.series().get(0).count());
        assertEquals("Feb", res.series().get(1).label());
        assertEquals(3L, res.series().get(1).count());
        assertEquals("Nov", res.series().get(10).label());
        assertEquals(7L, res.series().get(10).count());
        assertEquals("Dec", res.series().get(11).label());
        assertEquals(0L, res.series().get(11).count());
    }

    @Test
    void monthlyApplicationTrendsAndYearlyView_aggregateCorrectly() {
        List<Object[]> monthlyRows = List.of(
                new Object[]{2026, 3, 5L},
                new Object[]{2026, 12, 9L}
        );
        when(applicationRepository.aggregateSubmissionsByMonth(
                eq(LocalDate.of(2026, 1, 1).atStartOfDay()),
                eq(LocalDate.of(2027, 1, 1).atStartOfDay())))
                .thenReturn(monthlyRows);

        var monthly = analyticsService.getApplicationTrends("admin@grantora.gov", 2026, "MONTHLY", null, null);
        assertEquals(14L, monthly.totalSubmitted());
        assertEquals(12, monthly.series().size());
        assertEquals(5L, monthly.series().get(2).count());
        assertEquals(9L, monthly.series().get(11).count());
        assertEquals(0L, monthly.series().get(0).count());

        // Yearly view across all years (year = null)
        when(applicationRepository.aggregateSubmissionsByMonth(isNull(), isNull()))
                .thenReturn(List.of(
                        new Object[]{2025, 6, 4L},
                        new Object[]{2025, 9, 6L},
                        new Object[]{2026, 1, 15L}
                ));
        var yearly = analyticsService.getApplicationTrends("admin@grantora.gov", null, "YEARLY", null, null);
        assertEquals(25L, yearly.totalSubmitted());
        assertEquals(2, yearly.series().size());
        assertEquals("2025", yearly.series().get(0).label());
        assertEquals(10L, yearly.series().get(0).count());
        assertEquals("2026", yearly.series().get(1).label());
        assertEquals(15L, yearly.series().get(1).count());
    }

    @Test
    void statusDistribution_mapsRealBackendStatusesAccurately() {
        when(applicationRepository.aggregateStatusDistribution(any(), any())).thenReturn(List.of(
                new Object[]{GrantApplicationStatus.SUBMITTED, 2L},
                new Object[]{GrantApplicationStatus.FIELD_VERIFICATION, 3L},
                new Object[]{GrantApplicationStatus.DISTRICT_REVIEW, 1L},
                new Object[]{GrantApplicationStatus.APPROVED, 4L},
                new Object[]{GrantApplicationStatus.REJECTED, 2L},
                new Object[]{GrantApplicationStatus.NEEDS_CORRECTION, 3L}
        ));
        when(applicationRepository.countByStatus(GrantApplicationStatus.DRAFT)).thenReturn(5L);

        ApplicationStatusAnalyticsResponse res = analyticsService.getApplicationStatusDistribution(
                "admin@grantora.gov", 2026, "MONTHLY", null, null);

        assertEquals(15L, res.totalSubmitted());
        assertEquals(5L, res.draftCount());

        Map<String, Long> byKey = new HashMap<>();
        res.categories().forEach(c -> byKey.put(c.key(), c.count()));
        assertEquals(6L, byKey.get("PENDING"));
        assertEquals(4L, byKey.get("APPROVED"));
        assertEquals(2L, byKey.get("REJECTED"));
        assertEquals(3L, byKey.get("CORRECTION_REQUIRED"));
    }

    @Test
    void schemeAnalytics_computesCountsAndApprovalRatesWithoutNaN() {
        when(applicationRepository.aggregateSchemePerformance(eq(AdminAnalyticsService.PENDING_STATUSES), any(), any()))
                .thenReturn(List.of(
                        new Object[]{10L, "Agri Pump Grant", "Agriculture", "ACTIVE", 8L, 6L, 1L, 1L, 0L},
                        new Object[]{11L, "Unused Scheme", "Health", "ACTIVE", 0L, 0L, 0L, 0L, 0L}
                ));

        SchemeAnalyticsResponse res = analyticsService.getSchemeAnalytics(
                "admin@grantora.gov", 2026, "MONTHLY", null, null);

        assertEquals(2L, res.totalSchemes());
        assertEquals(8L, res.totalApplications());
        assertEquals(6L, res.totalApproved());
        assertEquals(75.0, res.schemes().get(0).approvalRate());
        assertEquals(0.0, res.schemes().get(1).approvalRate());
    }

    @Test
    void overview_computesRealDeltasOnlyWhenPriorBaselineExists_andHandlesEmptyDb() {
        LocalDateTime s2026 = LocalDate.of(2026, 1, 1).atStartOfDay();
        LocalDateTime e2026 = LocalDate.of(2027, 1, 1).atStartOfDay();
        LocalDateTime s2025 = LocalDate.of(2025, 1, 1).atStartOfDay();

        when(beneficiaryRepository.countRegisteredInRange(s2026, e2026)).thenReturn(15L);
        when(beneficiaryRepository.countRegisteredInRange(s2025, s2026)).thenReturn(10L); // +50.0%
        when(userRepository.countByRoleInRange(Role.BENEFICIARY, s2026, e2026)).thenReturn(15L);

        when(applicationRepository.aggregateStatusDistribution(s2026, e2026)).thenReturn(List.of(
                new Object[]{GrantApplicationStatus.APPROVED, 6L},
                new Object[]{GrantApplicationStatus.READY_FOR_VERIFICATION, 4L}
        ));
        when(applicationRepository.aggregateStatusDistribution(s2025, s2026)).thenReturn(List.of()); // 0 prior -> changeAvailable = false

        AdminAnalyticsOverviewResponse ov = analyticsService.getOverview(
                "admin@grantora.gov", 2026, "MONTHLY", null, null);

        assertEquals(15L, ov.totalBeneficiaries().count());
        assertTrue(ov.totalBeneficiaries().changeAvailable());
        assertEquals(50.0, ov.totalBeneficiaries().percentageChange());

        assertEquals(10L, ov.totalApplications().count());
        assertFalse(ov.totalApplications().changeAvailable());
        assertNull(ov.totalApplications().percentageChange());

        // Empty DB scenario
        when(beneficiaryRepository.countRegisteredInRange(any(), any())).thenReturn(0L);
        when(applicationRepository.aggregateStatusDistribution(any(), any())).thenReturn(List.of());
        when(beneficiaryRepository.aggregateRegistrationsByMonth(any(), any())).thenReturn(List.of());
        AdminAnalyticsOverviewResponse emptyOv = analyticsService.getOverview(
                "admin@grantora.gov", 2024, "MONTHLY", null, null);
        assertEquals(0L, emptyOv.totalBeneficiaries().count());
        assertEquals(0L, emptyOv.totalApplications().count());
    }

    @Test
    void securityAndValidation_rejectsNonAdminsAndBadParameters() {
        assertEquals(HttpStatus.FORBIDDEN, assertThrows(ResponseStatusException.class,
                () -> analyticsService.getOverview("ben@grantora.gov", 2026, "MONTHLY", null, null)).getStatusCode());
        assertEquals(HttpStatus.FORBIDDEN, assertThrows(ResponseStatusException.class,
                () -> analyticsService.getSchemeAnalytics("finance@grantora.gov", 2026, "MONTHLY", null, null)).getStatusCode());

        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ResponseStatusException.class,
                () -> analyticsService.getOverview("admin@grantora.gov", 1800, "MONTHLY", null, null)).getStatusCode());
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ResponseStatusException.class,
                () -> analyticsService.getOverview("admin@grantora.gov", 2026, "WEEKLY", null, null)).getStatusCode());
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ResponseStatusException.class,
                () -> analyticsService.getOverview("admin@grantora.gov", 2026, "MONTHLY",
                        LocalDate.of(2026, 5, 10), LocalDate.of(2026, 5, 1))).getStatusCode());

        PreAuthorize pre = AdminAnalyticsController.class.getAnnotation(PreAuthorize.class);
        assertNotNull(pre);
        assertEquals("hasRole('ADMIN')", pre.value());
    }
}

package com.grantora.controller;

import com.grantora.dto.*;
import com.grantora.service.AdminAnalyticsService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;

@RestController
@RequestMapping("/api/admin/analytics")
@PreAuthorize("hasRole('ADMIN')")
public class AdminAnalyticsController {

    private final AdminAnalyticsService analyticsService;

    public AdminAnalyticsController(AdminAnalyticsService analyticsService) {
        this.analyticsService = analyticsService;
    }

    @GetMapping("/overview")
    public AdminAnalyticsOverviewResponse getOverview(
            Authentication authentication,
            @RequestParam(required = false) Integer year,
            @RequestParam(required = false, defaultValue = "MONTHLY") String viewMode,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return analyticsService.getOverview(authentication.getName(), year, viewMode, from, to);
    }

    @GetMapping("/beneficiary-registrations")
    public PeriodCountPoint.BeneficiaryRegistrationAnalyticsResponse getBeneficiaryRegistrations(
            Authentication authentication,
            @RequestParam(required = false) Integer year,
            @RequestParam(required = false, defaultValue = "MONTHLY") String viewMode,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return analyticsService.getBeneficiaryRegistrations(authentication.getName(), year, viewMode, from, to);
    }

    @GetMapping("/applications")
    public PeriodCountPoint.ApplicationTrendAnalyticsResponse getApplicationTrends(
            Authentication authentication,
            @RequestParam(required = false) Integer year,
            @RequestParam(required = false, defaultValue = "MONTHLY") String viewMode,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return analyticsService.getApplicationTrends(authentication.getName(), year, viewMode, from, to);
    }

    @GetMapping("/application-status")
    public ApplicationStatusAnalyticsResponse getApplicationStatus(
            Authentication authentication,
            @RequestParam(required = false) Integer year,
            @RequestParam(required = false, defaultValue = "MONTHLY") String viewMode,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return analyticsService.getApplicationStatusDistribution(authentication.getName(), year, viewMode, from, to);
    }

    @GetMapping("/schemes")
    public SchemeAnalyticsResponse getSchemeAnalytics(
            Authentication authentication,
            @RequestParam(required = false) Integer year,
            @RequestParam(required = false, defaultValue = "MONTHLY") String viewMode,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return analyticsService.getSchemeAnalytics(authentication.getName(), year, viewMode, from, to);
    }
}

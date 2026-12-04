package com.grantora.dto;

import java.time.LocalDate;
import java.util.List;

public record AdminAnalyticsOverviewResponse(
        Integer selectedYear,
        String viewMode,
        LocalDate fromDate,
        LocalDate toDate,
        List<Integer> availableYears,
        MetricSummary totalBeneficiaries,
        MetricSummary totalApplications,
        MetricSummary approvedApplications,
        MetricSummary pendingApplications,
        long rejectedApplicationsCount,
        long correctionRequiredCount,
        long withdrawnApplicationsCount,
        long draftApplicationsCount,
        long registeredBeneficiaryAccountsCount
) {
    public record MetricSummary(
            long count,
            Long previousPeriodCount,
            Double percentageChange,
            boolean changeAvailable,
            String comparisonLabel
    ) {}
}

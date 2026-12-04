package com.grantora.dto;

import java.time.LocalDate;
import java.util.List;

public record PeriodCountPoint(
        String periodKey,
        String label,
        int year,
        Integer month,
        long count
) {
    public record BeneficiaryRegistrationAnalyticsResponse(
            Integer year,
            String viewMode,
            LocalDate fromDate,
            LocalDate toDate,
            long totalRegistrations,
            List<PeriodCountPoint> series
    ) {}

    public record ApplicationTrendAnalyticsResponse(
            Integer year,
            String viewMode,
            LocalDate fromDate,
            LocalDate toDate,
            long totalSubmitted,
            List<PeriodCountPoint> series
    ) {}
}

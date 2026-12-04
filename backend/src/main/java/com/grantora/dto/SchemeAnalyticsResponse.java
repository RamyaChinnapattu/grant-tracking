package com.grantora.dto;

import java.time.LocalDate;
import java.util.List;

public record SchemeAnalyticsResponse(
        Integer year,
        LocalDate fromDate,
        LocalDate toDate,
        long totalSchemes,
        long totalApplications,
        long totalApproved,
        List<SchemeStatRow> schemes
) {
    public record SchemeStatRow(
            Long schemeId,
            String schemeName,
            String department,
            String schemeStatus,
            long applicationCount,
            long approvedCount,
            long pendingCount,
            long correctionRequiredCount,
            long rejectedCount,
            double approvalRate
    ) {}
}

package com.grantora.dto;

import java.time.LocalDate;
import java.util.List;

public record ApplicationStatusAnalyticsResponse(
        Integer year,
        LocalDate fromDate,
        LocalDate toDate,
        long totalSubmitted,
        long draftCount,
        List<StatusCategoryCount> categories,
        List<RawStatusCount> rawStatuses
) {
    public record StatusCategoryCount(
            String key,
            String label,
            long count,
            double percentage,
            List<String> includedStatuses
    ) {}

    public record RawStatusCount(
            String status,
            long count,
            double percentage
    ) {}
}

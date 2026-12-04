package com.grantora.service;

import com.grantora.dto.*;
import com.grantora.entity.*;
import com.grantora.repository.*;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.Month;
import java.time.format.TextStyle;
import java.time.temporal.ChronoUnit;
import java.util.*;

@Service
@Transactional(readOnly = true)
public class AdminAnalyticsService {

    public static final List<GrantApplicationStatus> PENDING_STATUSES = List.of(
            GrantApplicationStatus.SUBMITTED,
            GrantApplicationStatus.READY_FOR_VERIFICATION,
            GrantApplicationStatus.UNDER_VERIFICATION,
            GrantApplicationStatus.FIELD_VERIFICATION,
            GrantApplicationStatus.DISTRICT_REVIEW,
            GrantApplicationStatus.FINANCE_REVIEW,
            GrantApplicationStatus.UNDER_REVIEW
    );

    private final BeneficiaryRepository beneficiaryRepository;
    private final GrantApplicationRepository applicationRepository;
    private final UserRepository userRepository;

    public AdminAnalyticsService(
            BeneficiaryRepository beneficiaryRepository,
            GrantApplicationRepository applicationRepository,
            UserRepository userRepository) {
        this.beneficiaryRepository = beneficiaryRepository;
        this.applicationRepository = applicationRepository;
        this.userRepository = userRepository;
    }

    public AdminAnalyticsOverviewResponse getOverview(
            String actorEmail, Integer year, String viewMode, LocalDate fromDate, LocalDate toDate) {
        requireAdmin(actorEmail);
        FilterWindow window = resolveWindow(year, viewMode, fromDate, toDate);

        long currentBeneficiaries = beneficiaryRepository.countRegisteredInRange(window.start(), window.end());
        long currentRegisteredAccounts = userRepository.countByRoleInRange(Role.BENEFICIARY, window.start(), window.end());

        Map<GrantApplicationStatus, Long> statusCounts = toStatusCountMap(
                applicationRepository.aggregateStatusDistribution(window.start(), window.end()));

        long currentTotalApps = statusCounts.values().stream().mapToLong(Long::longValue).sum();
        long currentApproved = statusCounts.getOrDefault(GrantApplicationStatus.APPROVED, 0L);
        long currentPending = PENDING_STATUSES.stream().mapToLong(s -> statusCounts.getOrDefault(s, 0L)).sum();
        long currentRejected = statusCounts.getOrDefault(GrantApplicationStatus.REJECTED, 0L);
        long currentCorrection = statusCounts.getOrDefault(GrantApplicationStatus.NEEDS_CORRECTION, 0L);
        long currentWithdrawn = statusCounts.getOrDefault(GrantApplicationStatus.WITHDRAWN, 0L);
        long draftCount = applicationRepository.countByStatus(GrantApplicationStatus.DRAFT);

        Long prevBeneficiaries = null;
        Long prevTotalApps = null;
        Long prevApproved = null;
        Long prevPending = null;

        if (window.hasComparison()) {
            prevBeneficiaries = beneficiaryRepository.countRegisteredInRange(window.prevStart(), window.prevEnd());
            Map<GrantApplicationStatus, Long> prevMap = toStatusCountMap(
                    applicationRepository.aggregateStatusDistribution(window.prevStart(), window.prevEnd()));
            prevTotalApps = prevMap.values().stream().mapToLong(Long::longValue).sum();
            prevApproved = prevMap.getOrDefault(GrantApplicationStatus.APPROVED, 0L);
            prevPending = PENDING_STATUSES.stream().mapToLong(s -> prevMap.getOrDefault(s, 0L)).sum();
        }

        return new AdminAnalyticsOverviewResponse(
                window.effectiveYear(),
                window.viewMode(),
                fromDate,
                toDate,
                collectAvailableYears(),
                buildMetric(currentBeneficiaries, prevBeneficiaries, window.comparisonLabel()),
                buildMetric(currentTotalApps, prevTotalApps, window.comparisonLabel()),
                buildMetric(currentApproved, prevApproved, window.comparisonLabel()),
                buildMetric(currentPending, prevPending, window.comparisonLabel()),
                currentRejected,
                currentCorrection,
                currentWithdrawn,
                draftCount,
                currentRegisteredAccounts
        );
    }

    public PeriodCountPoint.BeneficiaryRegistrationAnalyticsResponse getBeneficiaryRegistrations(
            String actorEmail, Integer year, String viewMode, LocalDate fromDate, LocalDate toDate) {
        requireAdmin(actorEmail);
        FilterWindow window = resolveWindow(year, viewMode, fromDate, toDate);

        List<Object[]> rows = beneficiaryRepository.aggregateRegistrationsByMonth(window.start(), window.end());
        List<PeriodCountPoint> series = buildSeries(rows, window);
        long total = series.stream().mapToLong(PeriodCountPoint::count).sum();

        return new PeriodCountPoint.BeneficiaryRegistrationAnalyticsResponse(
                window.effectiveYear(),
                window.viewMode(),
                fromDate,
                toDate,
                total,
                series
        );
    }

    public PeriodCountPoint.ApplicationTrendAnalyticsResponse getApplicationTrends(
            String actorEmail, Integer year, String viewMode, LocalDate fromDate, LocalDate toDate) {
        requireAdmin(actorEmail);
        FilterWindow window = resolveWindow(year, viewMode, fromDate, toDate);

        List<Object[]> rows = applicationRepository.aggregateSubmissionsByMonth(window.start(), window.end());
        List<PeriodCountPoint> series = buildSeries(rows, window);
        long total = series.stream().mapToLong(PeriodCountPoint::count).sum();

        return new PeriodCountPoint.ApplicationTrendAnalyticsResponse(
                window.effectiveYear(),
                window.viewMode(),
                fromDate,
                toDate,
                total,
                series
        );
    }

    public ApplicationStatusAnalyticsResponse getApplicationStatusDistribution(
            String actorEmail, Integer year, String viewMode, LocalDate fromDate, LocalDate toDate) {
        requireAdmin(actorEmail);
        FilterWindow window = resolveWindow(year, viewMode, fromDate, toDate);

        Map<GrantApplicationStatus, Long> statusCounts = toStatusCountMap(
                applicationRepository.aggregateStatusDistribution(window.start(), window.end()));
        long totalSubmitted = statusCounts.values().stream().mapToLong(Long::longValue).sum();
        long draftCount = applicationRepository.countByStatus(GrantApplicationStatus.DRAFT);

        long pendingCount = PENDING_STATUSES.stream().mapToLong(s -> statusCounts.getOrDefault(s, 0L)).sum();
        long approvedCount = statusCounts.getOrDefault(GrantApplicationStatus.APPROVED, 0L);
        long rejectedCount = statusCounts.getOrDefault(GrantApplicationStatus.REJECTED, 0L);
        long correctionCount = statusCounts.getOrDefault(GrantApplicationStatus.NEEDS_CORRECTION, 0L);
        long withdrawnCount = statusCounts.getOrDefault(GrantApplicationStatus.WITHDRAWN, 0L);

        List<ApplicationStatusAnalyticsResponse.StatusCategoryCount> categories = new ArrayList<>();
        categories.add(new ApplicationStatusAnalyticsResponse.StatusCategoryCount(
                "PENDING", "Pending", pendingCount, percent(pendingCount, totalSubmitted),
                PENDING_STATUSES.stream().map(Enum::name).toList()));
        categories.add(new ApplicationStatusAnalyticsResponse.StatusCategoryCount(
                "APPROVED", "Approved", approvedCount, percent(approvedCount, totalSubmitted),
                List.of(GrantApplicationStatus.APPROVED.name())));
        categories.add(new ApplicationStatusAnalyticsResponse.StatusCategoryCount(
                "REJECTED", "Rejected", rejectedCount, percent(rejectedCount, totalSubmitted),
                List.of(GrantApplicationStatus.REJECTED.name())));
        categories.add(new ApplicationStatusAnalyticsResponse.StatusCategoryCount(
                "CORRECTION_REQUIRED", "Correction Required", correctionCount, percent(correctionCount, totalSubmitted),
                List.of(GrantApplicationStatus.NEEDS_CORRECTION.name())));
        if (withdrawnCount > 0) {
            categories.add(new ApplicationStatusAnalyticsResponse.StatusCategoryCount(
                    "WITHDRAWN", "Withdrawn", withdrawnCount, percent(withdrawnCount, totalSubmitted),
                    List.of(GrantApplicationStatus.WITHDRAWN.name())));
        }

        List<ApplicationStatusAnalyticsResponse.RawStatusCount> rawList = statusCounts.entrySet().stream()
                .filter(e -> e.getValue() > 0)
                .sorted(Map.Entry.<GrantApplicationStatus, Long>comparingByValue().reversed())
                .map(e -> new ApplicationStatusAnalyticsResponse.RawStatusCount(
                        e.getKey().name(), e.getValue(), percent(e.getValue(), totalSubmitted)))
                .toList();

        return new ApplicationStatusAnalyticsResponse(
                window.effectiveYear(),
                fromDate,
                toDate,
                totalSubmitted,
                draftCount,
                categories,
                rawList
        );
    }

    public SchemeAnalyticsResponse getSchemeAnalytics(
            String actorEmail, Integer year, String viewMode, LocalDate fromDate, LocalDate toDate) {
        requireAdmin(actorEmail);
        FilterWindow window = resolveWindow(year, viewMode, fromDate, toDate);

        List<Object[]> rows = applicationRepository.aggregateSchemePerformance(
                PENDING_STATUSES, window.start(), window.end());

        List<SchemeAnalyticsResponse.SchemeStatRow> schemes = new ArrayList<>();
        long totalApps = 0;
        long totalApproved = 0;

        for (Object[] r : rows) {
            Long schemeId = toLong(r[0]);
            String schemeName = r[1] != null ? r[1].toString() : "Unnamed Scheme";
            String department = r[2] != null ? r[2].toString() : "—";
            String status = r[3] != null ? r[3].toString() : "DRAFT";
            long appCount = toLong(r[4]);
            long approved = toLong(r[5]);
            long rejected = toLong(r[6]);
            long pending = toLong(r[7]);
            long correction = toLong(r[8]);

            totalApps += appCount;
            totalApproved += approved;

            schemes.add(new SchemeAnalyticsResponse.SchemeStatRow(
                    schemeId,
                    schemeName,
                    department,
                    status,
                    appCount,
                    approved,
                    pending,
                    correction,
                    rejected,
                    percent(approved, appCount)
            ));
        }

        return new SchemeAnalyticsResponse(
                window.effectiveYear(),
                fromDate,
                toDate,
                schemes.size(),
                totalApps,
                totalApproved,
                schemes
        );
    }

    private void requireAdmin(String email) {
        if (email == null || email.isBlank()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentication required.");
        }
        User actor = userRepository.findByEmail(email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found."));
        if (actor.getRole() != Role.ADMIN) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Admin access is required for analytics.");
        }
    }

    private FilterWindow resolveWindow(Integer year, String viewMode, LocalDate fromDate, LocalDate toDate) {
        String normalizedView = (viewMode == null || viewMode.isBlank())
                ? "MONTHLY"
                : viewMode.trim().toUpperCase(Locale.ROOT);
        if (!"MONTHLY".equals(normalizedView) && !"YEARLY".equals(normalizedView)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "viewMode must be MONTHLY or YEARLY.");
        }

        if (year != null && (year < 2000 || year > 2100)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Year filter must be between 2000 and 2100.");
        }

        if (fromDate != null && toDate != null && fromDate.isAfter(toDate)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Start date must be on or before end date.");
        }

        if (fromDate != null || toDate != null) {
            LocalDateTime start = fromDate != null ? fromDate.atStartOfDay() : null;
            LocalDateTime end = toDate != null ? toDate.plusDays(1).atStartOfDay() : null;
            LocalDateTime prevStart = null;
            LocalDateTime prevEnd = null;
            String compLabel = null;
            if (fromDate != null && toDate != null) {
                long spanDays = ChronoUnit.DAYS.between(fromDate, toDate) + 1;
                prevStart = fromDate.minusDays(spanDays).atStartOfDay();
                prevEnd = fromDate.atStartOfDay();
                compLabel = "vs previous " + spanDays + " day" + (spanDays == 1 ? "" : "s");
            }
            return new FilterWindow(year, normalizedView, start, end, prevStart, prevEnd, compLabel);
        }

        if ("YEARLY".equals(normalizedView) && year == null) {
            return new FilterWindow(null, "YEARLY", null, null, null, null, null);
        }

        int resolvedYear = year != null ? year : LocalDate.now().getYear();
        LocalDateTime start = LocalDate.of(resolvedYear, 1, 1).atStartOfDay();
        LocalDateTime end = LocalDate.of(resolvedYear + 1, 1, 1).atStartOfDay();
        LocalDateTime prevStart = LocalDate.of(resolvedYear - 1, 1, 1).atStartOfDay();
        return new FilterWindow(resolvedYear, normalizedView, start, end, prevStart, start, "vs " + (resolvedYear - 1));
    }

    private List<Integer> collectAvailableYears() {
        TreeSet<Integer> years = new TreeSet<>(Comparator.reverseOrder());
        years.add(LocalDate.now().getYear());
        List<Integer> regYears = beneficiaryRepository.findDistinctRegistrationYears();
        if (regYears != null) years.addAll(regYears);
        List<Integer> appYears = applicationRepository.findDistinctSubmissionYears();
        if (appYears != null) years.addAll(appYears);
        return new ArrayList<>(years);
    }

    private List<PeriodCountPoint> buildSeries(List<Object[]> rows, FilterWindow window) {
        if ("YEARLY".equals(window.viewMode())) {
            Map<Integer, Long> byYear = new TreeMap<>();
            if (rows != null) {
                for (Object[] r : rows) {
                    int y = toInt(r[0]);
                    long c = toLong(r[2]);
                    if (y > 0) {
                        byYear.merge(y, c, Long::sum);
                    }
                }
            }
            if (byYear.isEmpty()) {
                int fallbackYear = window.effectiveYear() != null ? window.effectiveYear() : LocalDate.now().getYear();
                byYear.put(fallbackYear, 0L);
            }
            return byYear.entrySet().stream()
                    .map(e -> new PeriodCountPoint(
                            String.valueOf(e.getKey()),
                            String.valueOf(e.getKey()),
                            e.getKey(),
                            null,
                            e.getValue()))
                    .toList();
        }

        // MONTHLY view: always emit Jan..Dec (1..12) with 0 for months without records
        int targetYear = window.effectiveYear() != null ? window.effectiveYear() : LocalDate.now().getYear();
        Map<Integer, Long> byMonth = new HashMap<>();
        if (rows != null) {
            for (Object[] r : rows) {
                int y = toInt(r[0]);
                int m = toInt(r[1]);
                long c = toLong(r[2]);
                if (m >= 1 && m <= 12 && (window.effectiveYear() == null || y == targetYear)) {
                    byMonth.merge(m, c, Long::sum);
                }
            }
        }

        List<PeriodCountPoint> result = new ArrayList<>(12);
        for (int month = 1; month <= 12; month++) {
            String shortLabel = Month.of(month).getDisplayName(TextStyle.SHORT, Locale.ENGLISH);
            String key = String.format("%d-%02d", targetYear, month);
            result.add(new PeriodCountPoint(key, shortLabel, targetYear, month, byMonth.getOrDefault(month, 0L)));
        }
        return result;
    }

    private AdminAnalyticsOverviewResponse.MetricSummary buildMetric(
            long current, Long previous, String comparisonLabel) {
        if (previous == null || previous <= 0) {
            return new AdminAnalyticsOverviewResponse.MetricSummary(
                    current, previous, null, false, comparisonLabel);
        }
        double pct = BigDecimal.valueOf((current - previous) * 100.0 / previous)
                .setScale(1, RoundingMode.HALF_UP)
                .doubleValue();
        return new AdminAnalyticsOverviewResponse.MetricSummary(
                current, previous, pct, true, comparisonLabel);
    }

    private Map<GrantApplicationStatus, Long> toStatusCountMap(List<Object[]> rows) {
        Map<GrantApplicationStatus, Long> map = new EnumMap<>(GrantApplicationStatus.class);
        if (rows != null) {
            for (Object[] row : rows) {
                if (row[0] instanceof GrantApplicationStatus status) {
                    map.put(status, toLong(row[1]));
                }
            }
        }
        return map;
    }

    private double percent(long numerator, long denominator) {
        if (denominator <= 0 || numerator <= 0) return 0.0;
        return BigDecimal.valueOf(numerator * 100.0 / denominator)
                .setScale(1, RoundingMode.HALF_UP)
                .doubleValue();
    }

    private long toLong(Object val) {
        return val instanceof Number num ? num.longValue() : 0L;
    }

    private int toInt(Object val) {
        return val instanceof Number num ? num.intValue() : 0;
    }

    private record FilterWindow(
            Integer effectiveYear,
            String viewMode,
            LocalDateTime start,
            LocalDateTime end,
            LocalDateTime prevStart,
            LocalDateTime prevEnd,
            String comparisonLabel
    ) {
        boolean hasComparison() {
            return prevStart != null && prevEnd != null;
        }
    }
}

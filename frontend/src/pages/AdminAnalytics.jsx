import { useCallback, useEffect, useMemo, useState } from "react";
import {
  BarChart3,
  CheckCircle2,
  ClipboardList,
  Clock,
  FolderKanban,
  RefreshCw,
  TrendingDown,
  TrendingUp,
  Users,
  X,
} from "lucide-react";
import {
  getAnalyticsOverview,
  getApplicationStatusAnalytics,
  getApplicationTrendAnalytics,
  getBeneficiaryRegistrationAnalytics,
  getSchemeAnalytics,
} from "../services/adminAnalyticsService";
import {
  AlertBanner,
  DonutChart,
  EmptyState,
  KpiCard,
  PageHeader,
  ProgressMeter,
  SkeletonKpiRow,
  StatusBadge,
} from "../components/ui/SaaSPrimitives";
import {
  FINTECH_CHART_COLORS,
  buildSeriesChartGeometry,
} from "../utils/fintechCharts";
import "../styles/DashboardHome.css";
import "../styles/AdminAnalytics.css";

const STATUS_CATEGORY_COLORS = {
  PENDING: FINTECH_CHART_COLORS.amber,
  APPROVED: FINTECH_CHART_COLORS.emerald,
  REJECTED: FINTECH_CHART_COLORS.rose,
  CORRECTION_REQUIRED: "#EA580C",
  WITHDRAWN: FINTECH_CHART_COLORS.slate,
};

function renderDeltaBadge(metric) {
  if (!metric || !metric.changeAvailable || metric.percentageChange == null) {
    return (
      <span className="admin-analytics__delta admin-analytics__delta--flat">
        No prior baseline
      </span>
    );
  }
  const pct = Number(metric.percentageChange);
  if (pct > 0) {
    return (
      <span className="admin-analytics__delta admin-analytics__delta--up">
        <TrendingUp size={12} /> +{pct}% {metric.comparisonLabel || ""}
      </span>
    );
  }
  if (pct < 0) {
    return (
      <span className="admin-analytics__delta admin-analytics__delta--down">
        <TrendingDown size={12} /> {pct}% {metric.comparisonLabel || ""}
      </span>
    );
  }
  return (
    <span className="admin-analytics__delta admin-analytics__delta--flat">
      0% {metric.comparisonLabel || ""}
    </span>
  );
}

function InteractiveSeriesChart({
  series = [],
  mode = "BAR",
  color = FINTECH_CHART_COLORS.indigo,
  legendLabel = "Count",
  emptyTitle = "No records for this period",
  emptyDescription = "Adjust the year or date range filter to inspect other periods.",
}) {
  const [hoveredIdx, setHoveredIdx] = useState(null);
  const geo = useMemo(() => buildSeriesChartGeometry(series), [series]);

  if (!series || series.length === 0) {
    return <EmptyState icon={BarChart3} title={emptyTitle} description={emptyDescription} />;
  }

  const hovered = hoveredIdx !== null && geo.bars[hoveredIdx] ? geo.bars[hoveredIdx] : null;
  const totalCount = series.reduce((sum, item) => sum + (Number(item?.count) || 0), 0);

  return (
    <div className="admin-analytics__chart-wrap">
      {hovered && (
        <div
          className="admin-analytics__tooltip"
          style={{
            left: `${(hovered.centerX / geo.width) * 100}%`,
            top: `${Math.max(12, (hovered.y / geo.height) * 100)}%`,
          }}
        >
          <strong>
            {hovered.label} {hovered.year && hovered.label !== String(hovered.year) ? hovered.year : ""}
          </strong>
          <div>
            {legendLabel}: <strong>{hovered.count.toLocaleString("en-IN")}</strong>
          </div>
        </div>
      )}

      <svg
        viewBox={`0 0 ${geo.width} ${geo.height}`}
        className="admin-analytics__svg"
        role="img"
        aria-label={legendLabel}
      >
        <defs>
          <linearGradient id={`grad-${mode}-${color.replace("#", "")}`} x1="0" y1="0" x2="0" y2="1">
            <stop offset="0%" stopColor={color} stopOpacity="0.28" />
            <stop offset="100%" stopColor={color} stopOpacity="0.02" />
          </linearGradient>
        </defs>

        {/* Horizontal gridlines & Y ticks */}
        {geo.ticks.map((tick) => {
          const yPos = geo.baselineY - (geo.yMax > 0 ? (tick / geo.yMax) * geo.innerH : 0);
          return (
            <g key={`tick-${tick}-${yPos}`}>
              <line
                x1={geo.padding.left}
                y1={yPos}
                x2={geo.width - geo.padding.right}
                y2={yPos}
                stroke="#E2E8F0"
                strokeDasharray={tick === 0 ? undefined : "3 3"}
                strokeWidth="1"
              />
              <text
                x={geo.padding.left - 8}
                y={yPos + 4}
                textAnchor="end"
                fill="#64748B"
                fontSize="10.5"
                fontWeight="600"
              >
                {tick}
              </text>
            </g>
          );
        })}

        {mode === "TREND" && geo.areaPath && (
          <>
            <path d={geo.areaPath} fill={`url(#grad-${mode}-${color.replace("#", "")})`} />
            <polyline
              fill="none"
              stroke={color}
              strokeWidth="2.6"
              strokeLinejoin="round"
              strokeLinecap="round"
              points={geo.polylinePoints}
            />
          </>
        )}

        {geo.bars.map((bar, idx) => {
          const isHovered = hoveredIdx === idx;
          return (
            <g
              key={bar.periodKey || `${bar.label}-${idx}`}
              style={{ cursor: "pointer" }}
              onMouseEnter={() => setHoveredIdx(idx)}
              onMouseLeave={() => setHoveredIdx(null)}
            >
              {/* Invisible hover column for easy pointer targeting even on zero values */}
              <rect
                x={bar.centerX - 18}
                y={geo.padding.top}
                width={36}
                height={geo.innerH + 22}
                fill="transparent"
              />

              {mode === "BAR" ? (
                <>
                  <rect
                    x={bar.x}
                    y={bar.count === 0 ? geo.baselineY - 2 : bar.y}
                    width={bar.barW}
                    height={bar.count === 0 ? 2 : Math.max(2, bar.barH)}
                    rx={bar.count === 0 ? 1 : 4}
                    fill={bar.count === 0 ? "#CBD5E1" : color}
                    opacity={hoveredIdx !== null && !isHovered ? 0.55 : 1}
                  />
                  {(isHovered || bar.count > 0) && (
                    <text
                      x={bar.centerX}
                      y={Math.max(12, (bar.count === 0 ? geo.baselineY - 6 : bar.y - 6))}
                      textAnchor="middle"
                      fill={isHovered ? "#0F172A" : "#475569"}
                      fontSize="10"
                      fontWeight="700"
                    >
                      {bar.count}
                    </text>
                  )}
                </>
              ) : (
                <>
                  {isHovered && (
                    <line
                      x1={bar.centerX}
                      y1={geo.padding.top}
                      x2={bar.centerX}
                      y2={geo.baselineY}
                      stroke="#CBD5E1"
                      strokeDasharray="2 2"
                    />
                  )}
                  <circle
                    cx={bar.centerX}
                    cy={bar.y}
                    r={isHovered ? 5.5 : bar.count > 0 ? 4 : 2.8}
                    fill={bar.count === 0 && !isHovered ? "#CBD5E1" : "#FFFFFF"}
                    stroke={bar.count === 0 && !isHovered ? "#94A3B8" : color}
                    strokeWidth={isHovered ? 3 : 2.4}
                  />
                  {(isHovered || bar.count > 0) && (
                    <text
                      x={bar.centerX}
                      y={Math.max(12, bar.y - 9)}
                      textAnchor="middle"
                      fill={isHovered ? "#0F172A" : "#475569"}
                      fontSize="10"
                      fontWeight="700"
                    >
                      {bar.count}
                    </text>
                  )}
                </>
              )}

              <text
                x={bar.centerX}
                y={geo.baselineY + 18}
                textAnchor="middle"
                fill={isHovered ? "#0F172A" : "#64748B"}
                fontSize="11"
                fontWeight={isHovered ? "700" : "600"}
              >
                {bar.label}
              </text>
            </g>
          );
        })}
      </svg>

      {totalCount === 0 && (
        <div style={{ textAlign: "center", fontSize: "0.8rem", color: "#64748b", marginTop: "4px" }}>
          Zero records matched the active period filter.
        </div>
      )}
    </div>
  );
}

export default function AdminAnalytics() {
  const currentYear = new Date().getFullYear();

  const [viewMode, setViewMode] = useState("MONTHLY"); // "MONTHLY" | "YEARLY"
  const [selectedYear, setSelectedYear] = useState(String(currentYear));
  const [fromDate, setFromDate] = useState("");
  const [toDate, setToDate] = useState("");

  const [loading, setLoading] = useState(true);
  const [refreshing, setRefreshing] = useState(false);
  const [error, setError] = useState("");

  const [overview, setOverview] = useState(null);
  const [regData, setRegData] = useState(null);
  const [trendData, setTrendData] = useState(null);
  const [statusData, setStatusData] = useState(null);
  const [schemeData, setSchemeData] = useState(null);

  const activeParams = useMemo(() => {
    const params = { viewMode };
    if (selectedYear && selectedYear !== "ALL") {
      params.year = Number(selectedYear);
    }
    if (fromDate) params.from = fromDate;
    if (toDate) params.to = toDate;
    return params;
  }, [viewMode, selectedYear, fromDate, toDate]);

  const loadAnalytics = useCallback(
    async (isManual = false) => {
      if (fromDate && toDate && fromDate > toDate) {
        setError("Start date must be on or before end date.");
        return;
      }
      if (isManual) setRefreshing(true);
      else setLoading(true);
      setError("");

      try {
        const [ovRes, regRes, appRes, stRes, schRes] = await Promise.all([
          getAnalyticsOverview(activeParams),
          getBeneficiaryRegistrationAnalytics(activeParams),
          getApplicationTrendAnalytics(activeParams),
          getApplicationStatusAnalytics(activeParams),
          getSchemeAnalytics(activeParams),
        ]);
        setOverview(ovRes.data || null);
        setRegData(regRes.data || null);
        setTrendData(appRes.data || null);
        setStatusData(stRes.data || null);
        setSchemeData(schRes.data || null);
      } catch (err) {
        setError(
          err.response?.data?.message ||
            "Unable to load analytics data. Please verify permissions and try again."
        );
      } finally {
        setLoading(false);
        setRefreshing(false);
      }
    },
    [activeParams, fromDate, toDate]
  );

  useEffect(() => {
    loadAnalytics(false);
  }, [loadAnalytics]);

  const availableYears = useMemo(() => {
    const years = overview?.availableYears || [currentYear];
    if (!years.includes(currentYear)) {
      return [currentYear, ...years];
    }
    return years;
  }, [overview, currentYear]);

  const statusSegments = useMemo(() => {
    return (statusData?.categories || []).map((cat) => ({
      label: cat.label,
      value: cat.count,
      color: STATUS_CATEGORY_COLORS[cat.key] || FINTECH_CHART_COLORS.slate,
      hint: `${cat.percentage}%`,
    }));
  }, [statusData]);

  const topSchemes = useMemo(
    () => (schemeData?.schemes || []).slice(0, 6),
    [schemeData]
  );

  const maxSchemeApps = useMemo(
    () => Math.max(1, ...topSchemes.map((s) => Number(s.applicationCount || 0))),
    [topSchemes]
  );

  const handleViewModeSwitch = (nextMode) => {
    setViewMode(nextMode);
    if (nextMode === "MONTHLY" && selectedYear === "ALL") {
      setSelectedYear(String(currentYear));
    } else if (nextMode === "YEARLY") {
      setSelectedYear("ALL");
    }
  };

  const resetFilters = () => {
    setViewMode("MONTHLY");
    setSelectedYear(String(currentYear));
    setFromDate("");
    setToDate("");
  };

  const periodLabel =
    fromDate || toDate
      ? `${fromDate || "Start"} to ${toDate || "Today"}`
      : viewMode === "YEARLY" && selectedYear === "ALL"
        ? "All Years"
        : `Year ${selectedYear}`;

  return (
    <div className="saas-page admin-analytics">
      <PageHeader
        eyebrow="Platform Intelligence"
        title="Data Analytics"
        subtitle="Real-time beneficiary registrations, application pipeline trends, status distribution, and scheme approval performance."
        actions={
          <button
            type="button"
            className="saas-btn saas-btn--secondary"
            onClick={() => loadAnalytics(true)}
            disabled={loading || refreshing}
          >
            <RefreshCw size={15} className={loading || refreshing ? "spin" : ""} />
            {refreshing ? "Refreshing..." : "Refresh Analytics"}
          </button>
        }
      />

      {/* Filters Toolbar */}
      <section className="admin-analytics__filter-bar" aria-label="Analytics Filters">
        <div className="admin-analytics__filter-group">
          <div className="admin-analytics__field">
            <span>Granularity</span>
            <div className="admin-analytics__view-toggle" role="group" aria-label="View Mode">
              <button
                type="button"
                className={`admin-analytics__view-btn${viewMode === "MONTHLY" ? " is-active" : ""}`}
                onClick={() => handleViewModeSwitch("MONTHLY")}
              >
                Monthly
              </button>
              <button
                type="button"
                className={`admin-analytics__view-btn${viewMode === "YEARLY" ? " is-active" : ""}`}
                onClick={() => handleViewModeSwitch("YEARLY")}
              >
                Yearly
              </button>
            </div>
          </div>

          <label className="admin-analytics__field">
            Year
            <select
              aria-label="Select Year"
              value={selectedYear}
              onChange={(e) => setSelectedYear(e.target.value)}
            >
              {viewMode === "YEARLY" && <option value="ALL">All Years</option>}
              {availableYears.map((yr) => (
                <option key={yr} value={String(yr)}>
                  {yr}
                </option>
              ))}
            </select>
          </label>

          <label className="admin-analytics__field">
            From Date (optional)
            <input
              type="date"
              aria-label="From Date"
              value={fromDate}
              onChange={(e) => setFromDate(e.target.value)}
            />
          </label>

          <label className="admin-analytics__field">
            To Date (optional)
            <input
              type="date"
              aria-label="To Date"
              value={toDate}
              onChange={(e) => setToDate(e.target.value)}
            />
          </label>
        </div>

        {(fromDate || toDate || viewMode !== "MONTHLY" || selectedYear !== String(currentYear)) && (
          <button
            type="button"
            className="saas-btn saas-btn--secondary saas-btn--sm"
            onClick={resetFilters}
          >
            <X size={14} /> Reset Filters
          </button>
        )}
      </section>

      <AlertBanner
        type="error"
        message={error}
        onClose={() => setError("")}
        action={
          error && (
            <button
              type="button"
              className="saas-btn saas-btn--sm saas-btn--secondary"
              onClick={() => loadAnalytics(true)}
            >
              Retry
            </button>
          )
        }
      />

      {/* Row 1: Summary Overview KPI Cards */}
      {loading && !overview ? (
        <SkeletonKpiRow count={4} />
      ) : (
        <section className="saas-kpi-grid" aria-label="Overview Summary">
          <KpiCard
            tone="indigo"
            icon={Users}
            label="Total Beneficiaries"
            value={Number(overview?.totalBeneficiaries?.count ?? 0).toLocaleString("en-IN")}
            meta={`Profiles registered · ${periodLabel}`}
            badge={renderDeltaBadge(overview?.totalBeneficiaries)}
          />
          <KpiCard
            tone="blue"
            icon={ClipboardList}
            label="Total Applications"
            value={Number(overview?.totalApplications?.count ?? 0).toLocaleString("en-IN")}
            meta={
              overview?.draftApplicationsCount > 0
                ? `Submitted (${overview.draftApplicationsCount} unsubmitted draft${overview.draftApplicationsCount === 1 ? "" : "s"})`
                : `Submitted · ${periodLabel}`
            }
            badge={renderDeltaBadge(overview?.totalApplications)}
          />
          <KpiCard
            tone="emerald"
            icon={CheckCircle2}
            label="Approved Applications"
            value={Number(overview?.approvedApplications?.count ?? 0).toLocaleString("en-IN")}
            meta={`Final approval · ${periodLabel}`}
            badge={renderDeltaBadge(overview?.approvedApplications)}
          />
          <KpiCard
            tone="amber"
            icon={Clock}
            label="Pending Applications"
            value={Number(overview?.pendingApplications?.count ?? 0).toLocaleString("en-IN")}
            meta={`Active verification stages · ${periodLabel}`}
            badge={renderDeltaBadge(overview?.pendingApplications)}
          />
        </section>
      )}

      {/* Row 2: Monthly Beneficiary Registrations & Application Status Distribution */}
      {loading && !regData ? (
        <section className="admin-analytics__grid">
          <div className="admin-analytics__skeleton-card">
            <div className="saas-skeleton" style={{ height: 18, width: "45%" }} />
            <div className="saas-skeleton" style={{ height: 210, width: "100%" }} />
          </div>
          <div className="admin-analytics__skeleton-card">
            <div className="saas-skeleton" style={{ height: 18, width: "45%" }} />
            <div className="saas-skeleton" style={{ height: 210, width: "100%" }} />
          </div>
        </section>
      ) : (
        <section className="admin-analytics__grid">
          <article className="admin-analytics__card">
            <div className="admin-analytics__card-head">
              <div>
                <h2>
                  {viewMode === "YEARLY" ? "Yearly Beneficiary Registrations" : "Monthly Beneficiary Registrations"}
                </h2>
                <p>Newly registered beneficiary profiles based on account creation timestamp ({periodLabel}).</p>
              </div>
              <span className="admin-analytics__stat-pill">
                Total: {Number(regData?.totalRegistrations ?? 0).toLocaleString("en-IN")}
              </span>
            </div>

            <InteractiveSeriesChart
              series={regData?.series || []}
              mode="BAR"
              color={FINTECH_CHART_COLORS.indigo}
              legendLabel="Beneficiary Registrations"
            />

            <div className="admin-analytics__legend">
              <span className="admin-analytics__legend-item">
                <i className="admin-analytics__legend-dot" style={{ background: FINTECH_CHART_COLORS.indigo }} />
                New Beneficiaries
              </span>
              <span className="admin-analytics__legend-item">
                <i className="admin-analytics__legend-dot" style={{ background: "#CBD5E1" }} />
                Zero Registrations
              </span>
            </div>
          </article>

          <article className="admin-analytics__card">
            <div className="admin-analytics__card-head">
              <div>
                <h2>Application Status Distribution</h2>
                <p>Submitted applications grouped by current backend workflow stage ({periodLabel}).</p>
              </div>
              <span className="admin-analytics__stat-pill">
                {Number(statusData?.totalSubmitted ?? 0).toLocaleString("en-IN")} Submitted
              </span>
            </div>

            <DonutChart
              segments={statusSegments}
              centerLabel="Submitted"
              centerValue={String(statusData?.totalSubmitted ?? 0)}
              emptyText="No submitted applications match the selected period."
            />

            {(statusData?.rawStatuses || []).length > 0 && (
              <div className="admin-analytics__raw-pills" aria-label="Exact Database Status Counts">
                {statusData.rawStatuses.map((raw) => (
                  <span key={raw.status} className="admin-analytics__raw-pill">
                    {raw.status.replaceAll("_", " ")}: <strong>{raw.count}</strong> ({raw.percentage}%)
                  </span>
                ))}
              </div>
            )}
          </article>
        </section>
      )}

      {/* Row 3: Monthly Application Trend & Scheme Performance */}
      {loading && !trendData ? (
        <section className="admin-analytics__grid">
          <div className="admin-analytics__skeleton-card">
            <div className="saas-skeleton" style={{ height: 18, width: "45%" }} />
            <div className="saas-skeleton" style={{ height: 210, width: "100%" }} />
          </div>
          <div className="admin-analytics__skeleton-card">
            <div className="saas-skeleton" style={{ height: 18, width: "45%" }} />
            <div className="saas-skeleton" style={{ height: 210, width: "100%" }} />
          </div>
        </section>
      ) : (
        <section className="admin-analytics__grid">
          <article className="admin-analytics__card">
            <div className="admin-analytics__card-head">
              <div>
                <h2>
                  {viewMode === "YEARLY" ? "Yearly Application Trend" : "Monthly Application Trend"}
                </h2>
                <p>Applications submitted by month/year using recorded submission timestamps ({periodLabel}).</p>
              </div>
              <span className="admin-analytics__stat-pill">
                Submitted: {Number(trendData?.totalSubmitted ?? 0).toLocaleString("en-IN")}
              </span>
            </div>

            <InteractiveSeriesChart
              series={trendData?.series || []}
              mode="TREND"
              color={FINTECH_CHART_COLORS.blue}
              legendLabel="Submitted Applications"
            />

            <div className="admin-analytics__legend">
              <span className="admin-analytics__legend-item">
                <i className="admin-analytics__legend-dot" style={{ background: FINTECH_CHART_COLORS.blue }} />
                Submitted Applications
              </span>
            </div>
          </article>

          <article className="admin-analytics__card">
            <div className="admin-analytics__card-head">
              <div>
                <h2>Scheme Performance</h2>
                <p>Most applied-for schemes comparing total applications and approvals ({periodLabel}).</p>
              </div>
              <span className="admin-analytics__stat-pill">
                {schemeData?.totalSchemes ?? 0} Schemes
              </span>
            </div>

            {topSchemes.length === 0 ? (
              <EmptyState
                icon={FolderKanban}
                title="No Schemes Configured"
                description="Create grant schemes to track application volume and approval rates."
              />
            ) : (
              <>
                <div className="admin-analytics__scheme-bars">
                  {topSchemes.map((s) => (
                    <div key={s.schemeId} className="admin-analytics__scheme-bar-row">
                      <div className="admin-analytics__scheme-bar-head">
                        <strong>{s.schemeName}</strong>
                        <span>
                          {s.applicationCount} apps · {s.approvedCount} approved ({s.approvalRate}%)
                        </span>
                      </div>
                      <div className="admin-analytics__dual-track">
                        <div className="admin-analytics__track" title={`Total Applications: ${s.applicationCount}`}>
                          <div
                            className="admin-analytics__fill"
                            style={{
                              width: `${(s.applicationCount / maxSchemeApps) * 100}%`,
                              background: FINTECH_CHART_COLORS.blue,
                            }}
                          />
                        </div>
                        <div className="admin-analytics__track" title={`Approved Applications: ${s.approvedCount}`}>
                          <div
                            className="admin-analytics__fill"
                            style={{
                              width: `${(s.approvedCount / maxSchemeApps) * 100}%`,
                              background: FINTECH_CHART_COLORS.emerald,
                            }}
                          />
                        </div>
                      </div>
                    </div>
                  ))}
                </div>
                <div className="admin-analytics__legend">
                  <span className="admin-analytics__legend-item">
                    <i className="admin-analytics__legend-dot" style={{ background: FINTECH_CHART_COLORS.blue }} />
                    Total Applications
                  </span>
                  <span className="admin-analytics__legend-item">
                    <i className="admin-analytics__legend-dot" style={{ background: FINTECH_CHART_COLORS.emerald }} />
                    Approved Applications
                  </span>
                </div>
              </>
            )}
          </article>
        </section>
      )}

      {/* Bottom Row: Scheme-wise Application Statistics Table */}
      <section className="admin-analytics__card">
        <div className="admin-analytics__card-head">
          <div>
            <h2>Scheme-Wise Application Statistics</h2>
            <p>Complete breakdown of submitted applications, approval outcomes, and approval rate per scheme ({periodLabel}).</p>
          </div>
          <span className="admin-analytics__stat-pill">
            {schemeData?.totalApproved ?? 0} / {schemeData?.totalApplications ?? 0} Approved
          </span>
        </div>

        {(schemeData?.schemes || []).length === 0 ? (
          <EmptyState
            icon={FolderKanban}
            title="No Scheme Statistics Available"
            description="No grant schemes or submitted applications match the current filters."
          />
        ) : (
          <div className="admin-analytics__table-wrap">
            <table className="admin-analytics__table">
              <thead>
                <tr>
                  <th>Scheme Name</th>
                  <th>Department</th>
                  <th>Status</th>
                  <th>Applications</th>
                  <th>Approved</th>
                  <th>Pending</th>
                  <th>Correction Req.</th>
                  <th>Rejected</th>
                  <th style={{ minWidth: "160px" }}>Approval Rate</th>
                </tr>
              </thead>
              <tbody>
                {schemeData.schemes.map((row) => (
                  <tr key={row.schemeId}>
                    <td>
                      <strong>{row.schemeName}</strong>
                    </td>
                    <td>{row.department}</td>
                    <td>
                      <StatusBadge status={row.schemeStatus} />
                    </td>
                    <td>
                      <strong>{row.applicationCount}</strong>
                    </td>
                    <td style={{ color: "#15803d", fontWeight: 700 }}>{row.approvedCount}</td>
                    <td style={{ color: "#b45309", fontWeight: 600 }}>{row.pendingCount}</td>
                    <td style={{ color: "#ea580c", fontWeight: 600 }}>{row.correctionRequiredCount}</td>
                    <td style={{ color: "#b91c1c", fontWeight: 600 }}>{row.rejectedCount}</td>
                    <td>
                      <ProgressMeter
                        value={row.approvedCount}
                        max={row.applicationCount}
                        percentDecimals={1}
                        tone="emerald"
                      />
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </section>
    </div>
  );
}

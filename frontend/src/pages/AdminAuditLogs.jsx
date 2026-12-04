import { useEffect, useState, useMemo } from "react";
import { Link } from "react-router-dom";
import {
  AlertCircle,
  CheckCircle2,
  Clock,
  ExternalLink,
  History,
  Mail,
  RefreshCw,
  RotateCcw,
  Search,
  Send,
  X,
} from "lucide-react";
import {
  getAuditLogs,
  getAdminEmailNotifications,
  retryAdminEmailNotification,
  retryAllFailedEmails,
  sendAdminTestEmail,
} from "../services/auditService";
import { AlertBanner, PageHeader } from "../components/ui/SaaSPrimitives";
import "../styles/DashboardHome.css";
import "../styles/AdminDashboardHome.css";

function formatDateTime(dt) {
  if (!dt) return "—";
  try {
    const d = new Date(dt);
    return isNaN(d.getTime())
      ? "—"
      : `${d.toLocaleDateString("en-IN", {
          year: "numeric",
          month: "short",
          day: "numeric",
        })}, ${d.toLocaleTimeString("en-IN", {
          hour: "2-digit",
          minute: "2-digit",
        })}`;
  } catch {
    return "—";
  }
}

function AdminAuditLogs() {
  const [activeTab, setActiveTab] = useState("audit"); // "audit" | "emails"
  const [logs, setLogs] = useState([]);
  const [emailSummary, setEmailSummary] = useState(null);
  const [loading, setLoading] = useState(true);
  const [refreshing, setRefreshing] = useState(false);
  const [error, setError] = useState("");
  const [successNotice, setSuccessNotice] = useState("");
  const [searchQuery, setSearchQuery] = useState("");
  const [actionFilter, setActionFilter] = useState("");

  // Email log filters & actions
  const [emailSearch, setEmailSearch] = useState("");
  const [emailStatusFilter, setEmailStatusFilter] = useState("ALL");
  const [emailTypeFilter, setEmailTypeFilter] = useState("ALL");
  const [retryingId, setRetryingId] = useState(null);
  const [bulkRetrying, setBulkRetrying] = useState(false);
  const [testRecipient, setTestRecipient] = useState("");
  const [sendingTest, setSendingTest] = useState(false);

  const loadData = async (isManual = false) => {
    if (isManual) setRefreshing(true);
    else setLoading(true);
    setError("");

    try {
      const [auditRes, emailRes] = await Promise.all([
        getAuditLogs(),
        getAdminEmailNotifications().catch(() => ({ data: null })),
      ]);
      setLogs(auditRes.data || []);
      if (emailRes?.data) {
        setEmailSummary(emailRes.data);
      }
    } catch (err) {
      setError(
        err.response?.data?.message ||
          "Unable to load administrative audit logs."
      );
    } finally {
      setLoading(false);
      setRefreshing(false);
    }
  };

  useEffect(() => {
    loadData();
  }, []);

  const handleRetryEmail = async (logId) => {
    setRetryingId(logId);
    setError("");
    setSuccessNotice("");
    try {
      const { data } = await retryAdminEmailNotification(logId);
      setSuccessNotice(
        data.status === "SENT_TO_SMTP"
          ? `Email #${logId} sent to SMTP provider successfully.`
          : `Email #${logId} retry finished with status: ${data.status}${data.failureReason ? ` (${data.failureReason})` : ""}`
      );
      await loadData(true);
    } catch (err) {
      setError(err.response?.data?.message || "Failed to retry email delivery.");
    } finally {
      setRetryingId(null);
    }
  };

  const handleRetryAllFailed = async () => {
    setBulkRetrying(true);
    setError("");
    setSuccessNotice("");
    try {
      const { data } = await retryAllFailedEmails();
      setSuccessNotice(
        `Retry completed: ${data.attempted || 0} attempted, ${data.sentToSmtp || 0} sent to SMTP provider, ${data.failed || 0} failed${data.skippedLegacy ? `, ${data.skippedLegacy} legacy logs without body skipped` : ""}.`
      );
      await loadData(true);
    } catch (err) {
      setError(err.response?.data?.message || "Failed to run batch email retry.");
    } finally {
      setBulkRetrying(false);
    }
  };

  const handleSendTestEmail = async (e) => {
    e.preventDefault();
    if (!testRecipient.trim()) return;
    setSendingTest(true);
    setError("");
    setSuccessNotice("");
    try {
      const { data } = await sendAdminTestEmail(testRecipient.trim());
      setSuccessNotice(
        data.status === "SENT_TO_SMTP"
          ? `Test email accepted by SMTP provider for ${data.recipientEmail}.`
          : `Test email logged as ${data.status}${data.failureReason ? `: ${data.failureReason}` : ""}`
      );
      setTestRecipient("");
      await loadData(true);
    } catch (err) {
      setError(err.response?.data?.message || "Failed to dispatch test email.");
    } finally {
      setSendingTest(false);
    }
  };

  const filteredEmailLogs = useMemo(() => {
    const items = emailSummary?.logs || [];
    return items.filter((item) => {
      if (emailStatusFilter !== "ALL" && item.status !== emailStatusFilter) {
        return false;
      }
      if (emailTypeFilter !== "ALL" && item.notificationType !== emailTypeFilter) {
        return false;
      }
      if (emailSearch.trim()) {
        const q = emailSearch.toLowerCase().trim();
        const matchRecipient = (item.recipientEmail || "").toLowerCase().includes(q);
        const matchSubject = (item.subject || "").toLowerCase().includes(q);
        const matchTrigger = (item.triggerEvent || "").toLowerCase().includes(q);
        const matchApp = String(item.applicationId || "").includes(q);
        if (!matchRecipient && !matchSubject && !matchTrigger && !matchApp) {
          return false;
        }
      }
      return true;
    });
  }, [emailSummary, emailStatusFilter, emailTypeFilter, emailSearch]);

  const auditEvents = useMemo(() => {
    return logs.filter((event) => {
      if (actionFilter) {
        if (actionFilter === "FINANCIAL") {
          if (event.category !== "FINANCIAL") return false;
        } else if (actionFilter === "COMPLIANCE") {
          if (event.category !== "COMPLIANCE") return false;
        } else if (actionFilter === "ADMIN_MANAGEMENT") {
          if (event.category !== "ADMIN_MANAGEMENT") return false;
        } else if (actionFilter === "SCHEME") {
          if (event.category !== "SCHEME") return false;
        } else if (actionFilter === "FIELD_VERIFICATION") {
          if (event.action !== "FIELD_VERIFICATION" && event.action !== "VERIFIED") return false;
        } else if (actionFilter === "DISTRICT_REVIEW") {
          if (event.action !== "DISTRICT_REVIEW" && !(event.category === "VERIFICATION" && event.action === "APPROVED" && event.actorRole === "DISTRICT")) return false;
        } else if (actionFilter === "FINANCE_REVIEW") {
          if (event.action !== "FINANCE_REVIEW" && !(event.category === "VERIFICATION" && event.action === "APPROVED" && (event.actorRole === "FINANCE" || event.actorRole === "ADMIN"))) return false;
        } else if (event.action !== actionFilter) {
          return false;
        }
      }

      if (searchQuery.trim()) {
        const q = searchQuery.toLowerCase().trim();
        const idMatch = String(event.applicationId || event.targetId || "").includes(q);
        const actorMatch = (event.actorName || "").toLowerCase().includes(q) ||
          (event.actorEmail || "").toLowerCase().includes(q);
        const schemeMatch = (event.schemeName || "").toLowerCase().includes(q);
        const citizenMatch = (event.beneficiaryName || "").toLowerCase().includes(q);
        const remarksMatch = (event.remarks || "").toLowerCase().includes(q);
        const targetMatch = (event.targetEntity || "").toLowerCase().includes(q);
        const actionMatch = (event.action || "").toLowerCase().includes(q);
        const categoryMatch = (event.category || "").toLowerCase().includes(q);

        if (!idMatch && !actorMatch && !schemeMatch && !citizenMatch && !remarksMatch && !targetMatch && !actionMatch && !categoryMatch) {
          return false;
        }
      }

      return true;
    });
  }, [logs, actionFilter, searchQuery]);

  return (
    <div className="saas-page">
      <PageHeader
        eyebrow="Compliance & Governance"
        title="Administrative Audit Trail"
        subtitle="Immutable audit history of citizen applications, officer verification decisions, financial disbursements, compliance reviews, and administrative actions."
        actions={
          <div style={{ display: "flex", gap: "8px", flexWrap: "wrap" }}>
            <button
              type="button"
              className={`saas-btn ${activeTab === "audit" ? "saas-btn--primary" : "saas-btn--secondary"}`}
              onClick={() => setActiveTab("audit")}
            >
              <History size={15} /> Audit Trail ({auditEvents.length})
            </button>
            <button
              type="button"
              className={`saas-btn ${activeTab === "emails" ? "saas-btn--primary" : "saas-btn--secondary"}`}
              onClick={() => setActiveTab("emails")}
            >
              <Mail size={15} /> Email Notifications ({emailSummary?.totalCount || 0})
              {emailSummary?.failedCount > 0 && (
                <span className="dash-badge dash-badge--danger" style={{ marginLeft: "4px" }}>
                  {emailSummary.failedCount} failed
                </span>
              )}
            </button>
            <button
              className="saas-btn saas-btn--secondary"
              type="button"
              onClick={() => loadData(true)}
              disabled={loading || refreshing}
            >
              <RefreshCw
                size={15}
                className={loading || refreshing ? "spin" : ""}
              />
              {refreshing ? "Refreshing..." : "Sync Logs"}
            </button>
          </div>
        }
      />

      <AlertBanner
        type="error"
        message={error}
        onClose={() => setError("")}
        action={
          error && (
            <button
              type="button"
              className="saas-btn saas-btn--sm saas-btn--secondary"
              onClick={() => loadData(true)}
            >
              Try again
            </button>
          )
        }
      />

      <AlertBanner
        type="success"
        message={successNotice}
        onClose={() => setSuccessNotice("")}
      />

      {activeTab === "audit" ? (
        <>
      {/* Filter Toolbar */}
      <div className="admin-dash-toolbar">
        <div className="admin-dash-toolbar__search-group">
          <Search size={16} className="admin-dash-toolbar__search-icon" />
          <input
            type="text"
            className="admin-dash-toolbar__input"
            placeholder="Search by Actor, Email, Application, Scheme, Citizen, Action, or Details..."
            value={searchQuery}
            onChange={(e) => setSearchQuery(e.target.value)}
          />
        </div>

        <div className="admin-dash-toolbar__filters">
          <select
            className="admin-dash-toolbar__select"
            value={actionFilter}
            onChange={(e) => setActionFilter(e.target.value)}
          >
            <option value="">All Actions ({auditEvents.length})</option>
            <option value="SUBMIT">Citizen Submissions</option>
            <option value="FIELD_VERIFICATION">Field Review Decisions</option>
            <option value="DISTRICT_REVIEW">District Review Decisions</option>
            <option value="FINANCE_REVIEW">Finance Approvals</option>
            <option value="NEEDS_CORRECTION">Correction Requests</option>
            <option value="ESCALATED">Workflow Escalations</option>
            <option value="REJECT">Rejections</option>
            <option value="WITHDRAWN">Withdrawals</option>
            <option value="FINANCIAL">Financial Plans &amp; Disbursements</option>
            <option value="COMPLIANCE">Compliance Reviews &amp; Milestones</option>
            <option value="ADMIN_MANAGEMENT">Administrative User Management</option>
            <option value="SCHEME">Scheme &amp; Budget Management</option>
          </select>

          {(searchQuery || actionFilter) && (
            <button
              type="button"
              className="admin-dash-btn admin-dash-btn--outline admin-dash-btn--small"
              onClick={() => {
                setSearchQuery("");
                setActionFilter("");
              }}
            >
              <X size={14} />
              Reset
            </button>
          )}
        </div>
      </div>

      {/* Audit Events List */}
      <div className="audit-list">
        {loading ? (
          <div className="dash-empty-card">
            <RefreshCw size={24} className="is-spinning" />
            <h4>Loading Audit History...</h4>
          </div>
        ) : auditEvents.length === 0 ? (
          <div className="dash-empty-card">
            <History size={32} />
            <h4>No Audit Events Recorded</h4>
            <p>
              No administrative actions match your current search or filter criteria.
            </p>
          </div>
        ) : (
          auditEvents.map((ev) => (
            <div key={ev.id} className="audit-item">
              <div className="audit-item__icon">
                <History size={18} />
              </div>
              <div className="audit-item__body">
                <div className="audit-item__header">
                  <div style={{ display: "flex", alignItems: "center", gap: "8px", flexWrap: "wrap" }}>
                    <span className="audit-item__title">
                      Action: {ev.action}
                    </span>
                    {ev.applicationId && (
                      <Link
                        to="/admin/applications"
                        state={{ selectedApplicationId: ev.applicationId }}
                        className="dash-badge dash-badge--neutral"
                        style={{ textDecoration: "none" }}
                      >
                        App #{ev.applicationId}
                        <ExternalLink size={11} style={{ marginLeft: "4px" }} />
                      </Link>
                    )}
                    {ev.targetEntity && !ev.applicationId && (
                      <span className="dash-badge dash-badge--neutral">
                        {ev.targetEntity}
                      </span>
                    )}
                    {ev.toStatus && (
                      <span
                        className="dash-badge dash-badge--info"
                        style={{ fontSize: "0.72rem" }}
                      >
                        {ev.fromStatus ? `${ev.fromStatus} ➔ ` : ""}
                        {ev.toStatus}
                      </span>
                    )}
                    {ev.category && (
                      <span
                        className="dash-badge dash-badge--neutral"
                        style={{ fontSize: "0.68rem", opacity: 0.8 }}
                      >
                        {ev.category}
                      </span>
                    )}
                  </div>
                  <span className="audit-item__time">
                    {formatDateTime(ev.timestamp)}
                  </span>
                </div>

                <p className="audit-item__desc">
                  <strong>Authorized Actor:</strong> {ev.actorName || ev.actorEmail || "System"} ({ev.actorRole || "SYSTEM"})
                  {ev.beneficiaryName ? ` • Beneficiary: ${ev.beneficiaryName}` : ""}
                  {ev.schemeName ? ` • Scheme: ${ev.schemeName}` : ""}
                  {ev.targetEntity && ev.applicationId ? ` • Target: ${ev.targetEntity}` : ""}
                </p>

                {ev.remarks && (
                  <div className="audit-item__remarks">
                    &ldquo;{ev.remarks}&rdquo;
                  </div>
                )}
              </div>
            </div>
          ))
        )}
      </div>
        </>
      ) : (
        <div style={{ display: "grid", gap: "16px" }}>
          {/* SMTP Configuration Status */}
          {emailSummary && (
            <div
              style={{
                display: "flex",
                justifyContent: "space-between",
                alignItems: "center",
                flexWrap: "wrap",
                gap: "12px",
                padding: "14px 18px",
                borderRadius: "10px",
                background: emailSummary.smtpConfigured ? "#f0fdf4" : "#fffbeb",
                border: `1px solid ${emailSummary.smtpConfigured ? "#bbf7d0" : "#fde68a"}`,
                color: emailSummary.smtpConfigured ? "#166534" : "#92400e",
              }}
            >
              <div style={{ display: "flex", alignItems: "center", gap: "10px" }}>
                {emailSummary.smtpConfigured ? <CheckCircle2 size={20} /> : <AlertCircle size={20} />}
                <div>
                  <strong>{emailSummary.smtpConfigured ? "SMTP Delivery Active" : "SMTP Attention Required"}:</strong>{" "}
                  <span>{emailSummary.configurationMessage}</span>
                </div>
              </div>
              <form
                onSubmit={handleSendTestEmail}
                style={{ display: "flex", gap: "8px", alignItems: "center", flexWrap: "wrap" }}
              >
                <input
                  type="email"
                  required
                  placeholder="Test recipient email..."
                  value={testRecipient}
                  onChange={(e) => setTestRecipient(e.target.value)}
                  style={{
                    padding: "7px 10px",
                    borderRadius: "6px",
                    border: "1px solid #cbd5e1",
                    fontSize: "0.85rem",
                    minWidth: "220px",
                  }}
                />
                <button
                  type="submit"
                  className="saas-btn saas-btn--primary saas-btn--sm"
                  disabled={sendingTest}
                >
                  <Send size={14} /> {sendingTest ? "Sending..." : "Send Test Email"}
                </button>
              </form>
            </div>
          )}

          {/* Email Delivery KPIs */}
          <div
            style={{
              display: "grid",
              gridTemplateColumns: "repeat(auto-fit, minmax(180px, 1fr))",
              gap: "12px",
            }}
          >
            <div className="dash-stat-card" style={{ padding: "14px 16px", background: "#fff", borderRadius: "10px", border: "1px solid #e2e8f0" }}>
              <div style={{ fontSize: "0.78rem", color: "#64748b", fontWeight: 600 }}>Queued</div>
              <div style={{ fontSize: "1.5rem", fontWeight: 800, color: "#1d4ed8", marginTop: "4px" }}>
                {emailSummary?.queuedCount ?? 0}
              </div>
              <div style={{ fontSize: "0.74rem", color: "#64748b" }}>Awaiting SMTP dispatch</div>
            </div>
            <div className="dash-stat-card" style={{ padding: "14px 16px", background: "#fff", borderRadius: "10px", border: "1px solid #e2e8f0" }}>
              <div style={{ fontSize: "0.78rem", color: "#64748b", fontWeight: 600 }}>Sent to SMTP Provider</div>
              <div style={{ fontSize: "1.5rem", fontWeight: 800, color: "#15803d", marginTop: "4px" }}>
                {emailSummary?.sentToSmtpCount ?? 0}
              </div>
              <div style={{ fontSize: "0.74rem", color: "#64748b" }}>Accepted by SMTP server</div>
            </div>
            <div className="dash-stat-card" style={{ padding: "14px 16px", background: "#fff", borderRadius: "10px", border: "1px solid #e2e8f0" }}>
              <div style={{ fontSize: "0.78rem", color: "#64748b", fontWeight: 600 }}>Failed</div>
              <div style={{ fontSize: "1.5rem", fontWeight: 800, color: "#b91c1c", marginTop: "4px" }}>
                {emailSummary?.failedCount ?? 0}
              </div>
              <div style={{ fontSize: "0.74rem", color: "#64748b" }}>Requires retry or SMTP fix</div>
            </div>
            <div className="dash-stat-card" style={{ padding: "14px 16px", background: "#fff", borderRadius: "10px", border: "1px solid #e2e8f0" }}>
              <div style={{ fontSize: "0.78rem", color: "#64748b", fontWeight: 600 }}>Total Notifications Logged</div>
              <div style={{ fontSize: "1.5rem", fontWeight: 800, color: "#0f172a", marginTop: "4px" }}>
                {emailSummary?.totalCount ?? 0}
              </div>
              <div style={{ fontSize: "0.74rem", color: "#64748b" }}>Idempotent beneficiary log</div>
            </div>
          </div>

          {/* Email Filters & Bulk Retry */}
          <div className="admin-dash-toolbar">
            <div className="admin-dash-toolbar__search-group">
              <Search size={16} className="admin-dash-toolbar__search-icon" />
              <input
                type="text"
                className="admin-dash-toolbar__input"
                placeholder="Search by Recipient Email, Application ID, Trigger Event, or Subject..."
                value={emailSearch}
                onChange={(e) => setEmailSearch(e.target.value)}
              />
            </div>

            <div className="admin-dash-toolbar__filters">
              <select
                className="admin-dash-toolbar__select"
                value={emailStatusFilter}
                onChange={(e) => setEmailStatusFilter(e.target.value)}
              >
                <option value="ALL">All Statuses</option>
                <option value="QUEUED">Queued</option>
                <option value="SENT_TO_SMTP">Sent to SMTP Provider</option>
                <option value="FAILED">Failed</option>
              </select>

              <select
                className="admin-dash-toolbar__select"
                value={emailTypeFilter}
                onChange={(e) => setEmailTypeFilter(e.target.value)}
              >
                <option value="ALL">All Notification Types</option>
                <option value="WELCOME">Welcome Email</option>
                <option value="APPLICATION_SUBMITTED">Application Submitted</option>
                <option value="STATUS_UPDATE">Status Update</option>
                <option value="CORRECTION_REQUIRED">Correction Required</option>
                <option value="FINAL_DECISION">Final Decision</option>
                <option value="DISBURSEMENT_COMPLIANCE">Disbursement &amp; Compliance</option>
              </select>

              <button
                type="button"
                className="saas-btn saas-btn--secondary saas-btn--sm"
                disabled={bulkRetrying}
                onClick={handleRetryAllFailed}
              >
                <RotateCcw size={14} /> {bulkRetrying ? "Retrying..." : "Retry Failed / Queued"}
              </button>
            </div>
          </div>

          {/* Email Logs List */}
          <div className="audit-list">
            {filteredEmailLogs.length === 0 ? (
              <div className="dash-empty-card">
                <Mail size={32} />
                <h4>No Email Notification Logs Match</h4>
                <p>Automated beneficiary emails appear here when triggered.</p>
              </div>
            ) : (
              filteredEmailLogs.map((logItem) => (
                <div key={logItem.id} className="audit-item">
                  <div className="audit-item__icon">
                    {logItem.status === "SENT_TO_SMTP" ? (
                      <CheckCircle2 size={18} color="#15803d" />
                    ) : logItem.status === "FAILED" ? (
                      <AlertCircle size={18} color="#b91c1c" />
                    ) : (
                      <Clock size={18} color="#1d4ed8" />
                    )}
                  </div>
                  <div className="audit-item__body">
                    <div className="audit-item__header">
                      <div style={{ display: "flex", alignItems: "center", gap: "8px", flexWrap: "wrap" }}>
                        <span className="audit-item__title">{logItem.subject}</span>
                        <span
                          className={`dash-badge ${
                            logItem.status === "SENT_TO_SMTP"
                              ? "dash-badge--success"
                              : logItem.status === "FAILED"
                                ? "dash-badge--danger"
                                : "dash-badge--info"
                          }`}
                          style={{ fontSize: "0.72rem" }}
                        >
                          {logItem.status === "SENT_TO_SMTP"
                            ? "Sent to SMTP Provider"
                            : logItem.status === "FAILED"
                              ? "Failed"
                              : "Queued"}
                        </span>
                        <span className="dash-badge dash-badge--neutral" style={{ fontSize: "0.7rem" }}>
                          {logItem.notificationType}
                        </span>
                        {logItem.applicationId && (
                          <Link
                            to="/admin/applications"
                            state={{ selectedApplicationId: logItem.applicationId }}
                            className="dash-badge dash-badge--neutral"
                            style={{ textDecoration: "none" }}
                          >
                            App #{logItem.applicationId}
                            <ExternalLink size={11} style={{ marginLeft: "4px" }} />
                          </Link>
                        )}
                      </div>
                      <span className="audit-item__time">
                        {formatDateTime(logItem.sentAt || logItem.lastAttemptAt || logItem.createdAt)}
                      </span>
                    </div>

                    <p className="audit-item__desc">
                      <strong>Recipient:</strong> {logItem.recipientEmail || "—"}
                      {logItem.triggerEvent ? ` • Trigger: ${logItem.triggerEvent}` : ""}
                      {` • Attempts: ${logItem.attemptCount || 0}`}
                    </p>

                    {logItem.failureReason && (
                      <div
                        className="audit-item__remarks"
                        style={{
                          color: logItem.status === "FAILED" ? "#b91c1c" : "#92400e",
                          borderColor: logItem.status === "FAILED" ? "#fecaca" : "#fde68a",
                          background: logItem.status === "FAILED" ? "#fef2f2" : "#fffbeb",
                        }}
                      >
                        {logItem.failureReason}
                      </div>
                    )}

                    {logItem.status !== "SENT_TO_SMTP" && (
                      <div style={{ marginTop: "8px" }}>
                        <button
                          type="button"
                          className="saas-btn saas-btn--secondary saas-btn--sm"
                          disabled={retryingId === logItem.id}
                          onClick={() => handleRetryEmail(logItem.id)}
                        >
                          <RotateCcw size={13} /> {retryingId === logItem.id ? "Retrying..." : "Retry Delivery"}
                        </button>
                      </div>
                    )}
                  </div>
                </div>
              ))
            )}
          </div>
        </div>
      )}
    </div>
  );
}

export default AdminAuditLogs;

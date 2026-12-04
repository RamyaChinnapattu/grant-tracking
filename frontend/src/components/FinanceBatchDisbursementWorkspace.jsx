import { useCallback, useEffect, useMemo, useState } from "react";
import {
  AlertCircle,
  ArrowRight,
  Calendar,
  CheckCircle2,
  CircleDollarSign,
  Clock,
  Download,
  Eye,
  FileText,
  History,
  Layers,
  PauseCircle,
  PlayCircle,
  Plus,
  RefreshCw,
  Search,
  Send,
  ShieldAlert,
  ShieldCheck,
  Users,
  X,
  XCircle,
} from "lucide-react";
import {
  confirmReleaseBatch,
  createReleaseBatch,
  downloadComplianceDocument,
  downloadPlanApplicationDocument,
  getFinanceDashboard,
  holdReleaseBatch,
  rejectReleaseBatch,
  resumeReleaseBatch,
  submitReleaseBatch,
} from "../services/disbursementService";

const STATUS_META = {
  PLANNED: { label: "PLANNED", bg: "#f1f5f9", color: "#475569", border: "#cbd5e1" },
  READY_FOR_RELEASE: { label: "READY FOR RELEASE", bg: "#dbeafe", color: "#1d4ed8", border: "#93c5fd" },
  PENDING_CONFIRMATION: { label: "PENDING CONFIRMATION", bg: "#fef3c7", color: "#b45309", border: "#fcd34d" },
  RELEASED: { label: "RELEASED", bg: "#dcfce7", color: "#15803d", border: "#86efac" },
  ON_HOLD: { label: "ON HOLD", bg: "#ffedd5", color: "#c2410c", border: "#fdba74" },
  REJECTED: { label: "REJECTED", bg: "#fee2e2", color: "#b91c1c", border: "#fca5a5" },
};

function formatCurrency(amount) {
  if (amount == null || isNaN(Number(amount))) return "₹0";
  return `₹${Number(amount).toLocaleString("en-IN", { maximumFractionDigits: 2 })}`;
}

function formatDate(dt) {
  if (!dt) return "—";
  try {
    const d = new Date(dt);
    return isNaN(d.getTime())
      ? String(dt)
      : d.toLocaleDateString("en-IN", { year: "numeric", month: "short", day: "numeric" });
  } catch {
    return String(dt);
  }
}

function formatDateTime(dt) {
  if (!dt) return "—";
  try {
    const d = new Date(dt);
    return isNaN(d.getTime())
      ? String(dt)
      : d.toLocaleString("en-IN", { year: "numeric", month: "short", day: "numeric", hour: "2-digit", minute: "2-digit" });
  } catch {
    return String(dt);
  }
}

function StageStatusBadge({ status }) {
  const meta = STATUS_META[status] || STATUS_META.PLANNED;
  return (
    <span
      style={{
        display: "inline-flex",
        alignItems: "center",
        padding: "0.2rem 0.55rem",
        borderRadius: "999px",
        fontSize: "0.72rem",
        fontWeight: 700,
        letterSpacing: "0.02em",
        background: meta.bg,
        color: meta.color,
        border: `1px solid ${meta.border}`,
        whiteSpace: "nowrap",
      }}
    >
      {meta.label}
    </span>
  );
}

export default function FinanceBatchDisbursementWorkspace({ onDataChanged }) {
  const [dashboard, setDashboard] = useState(null);
  const [loading, setLoading] = useState(true);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [successMsg, setSuccessMsg] = useState("");

  const [subTab, setSubTab] = useState("plans"); // 'plans' | 'batches' | 'history'
  const [search, setSearch] = useState("");
  const [statusFilter, setStatusFilter] = useState("ALL");

  // Modals
  const [selectedPlan, setSelectedPlan] = useState(null);
  const [selectedBatch, setSelectedBatch] = useState(null);
  const [showCreateBatchModal, setShowCreateBatchModal] = useState(false);

  // Batch creation state
  const [batchSchemeId, setBatchSchemeId] = useState("");
  const [batchStageNumber, setBatchStageNumber] = useState(1);
  const [selectedInstallmentIds, setSelectedInstallmentIds] = useState([]);
  const [createBatchForm, setCreateBatchForm] = useState({
    title: "",
    plannedReleaseDate: "",
    releaseReference: "",
    paymentMethod: "DBT_PFMS",
    remarks: "",
    submitForConfirmation: true,
  });

  // Batch decision form
  const [decisionForm, setDecisionForm] = useState({
    releaseReference: "",
    paymentMethod: "DBT_PFMS",
    remarks: "",
    reason: "",
  });

  const loadDashboard = useCallback(async () => {
    setLoading(true);
    setError("");
    try {
      const res = await getFinanceDashboard();
      setDashboard(res.data);
      if (selectedPlan) {
        const refreshedPlan = (res.data?.plans || []).find((p) => p.id === selectedPlan.id);
        if (refreshedPlan) setSelectedPlan(refreshedPlan);
      }
      if (selectedBatch) {
        const refreshedBatch = (res.data?.batches || []).find((b) => b.id === selectedBatch.id);
        if (refreshedBatch) setSelectedBatch(refreshedBatch);
      }
    } catch (err) {
      setError(err.response?.data?.message || "Unable to load Finance Officer disbursement workspace.");
    } finally {
      setLoading(false);
    }
  }, [selectedPlan?.id, selectedBatch?.id]);

  useEffect(() => {
    loadDashboard();
  }, [loadDashboard]);

  const plans = dashboard?.plans || [];
  const batches = dashboard?.batches || [];
  const candidates = dashboard?.eligibleCandidates || [];
  const releaseHistory = dashboard?.releaseHistory || [];

  const readyUnlockedCandidates = useMemo(
    () =>
      candidates.filter(
        (c) => c.stageStatus === "READY_FOR_RELEASE" && !c.lockedInActiveBatch && c.conditionsMet
      ),
    [candidates]
  );

  const candidateSchemes = useMemo(() => {
    const map = new Map();
    readyUnlockedCandidates.forEach((c) => {
      if (c.schemeId && !map.has(String(c.schemeId))) {
        map.set(String(c.schemeId), c.schemeName);
      }
    });
    return Array.from(map.entries()).map(([id, name]) => ({ id, name }));
  }, [readyUnlockedCandidates]);

  const matchingCandidatesForBuilder = useMemo(
    () =>
      readyUnlockedCandidates.filter(
        (c) =>
          (!batchSchemeId || String(c.schemeId) === String(batchSchemeId)) &&
          Number(c.stageNumber) === Number(batchStageNumber)
      ),
    [readyUnlockedCandidates, batchSchemeId, batchStageNumber]
  );

  const selectedCandidateItems = useMemo(
    () =>
      matchingCandidatesForBuilder.filter((c) =>
        selectedInstallmentIds.includes(c.installmentId)
      ),
    [matchingCandidatesForBuilder, selectedInstallmentIds]
  );

  const selectedBatchTotal = useMemo(
    () =>
      selectedCandidateItems.reduce(
        (sum, item) => sum + (Number(item.plannedAmount) || 0),
        0
      ),
    [selectedCandidateItems]
  );

  const filteredPlans = useMemo(() => {
    const term = search.trim().toLowerCase();
    return plans.filter((p) => {
      const matchSearch =
        !term ||
        String(p.id).includes(term) ||
        String(p.applicationId).includes(term) ||
        (p.schemeName || "").toLowerCase().includes(term) ||
        (p.beneficiaryName || "").toLowerCase().includes(term);
      if (!matchSearch) return false;
      if (statusFilter === "ALL") return true;
      return (p.stageSummaries || []).some((s) => s.releaseStatus === statusFilter);
    });
  }, [plans, search, statusFilter]);

  const filteredBatches = useMemo(() => {
    const term = search.trim().toLowerCase();
    return batches.filter((b) => {
      const matchSearch =
        !term ||
        (b.batchCode || "").toLowerCase().includes(term) ||
        (b.schemeName || "").toLowerCase().includes(term) ||
        (b.releaseReference || "").toLowerCase().includes(term);
      if (!matchSearch) return false;
      return statusFilter === "ALL" || b.status === statusFilter;
    });
  }, [batches, search, statusFilter]);

  const openDocument = async (doc) => {
    try {
      let response;
      if (doc.sourceType === "COMPLIANCE") {
        response = await downloadComplianceDocument(doc.documentId);
      } else {
        const match = (doc.downloadUrl || "").match(/\/plans\/(\d+)\/application-documents\/(\d+)/);
        if (!match) return;
        response = await downloadPlanApplicationDocument(match[1], match[2]);
      }
      const url = window.URL.createObjectURL(new Blob([response.data]));
      const link = document.createElement("a");
      link.href = url;
      link.download = (doc.title || "supporting-document").replace(/[^a-zA-Z0-9._-]/g, "_");
      document.body.appendChild(link);
      link.click();
      link.remove();
      window.URL.revokeObjectURL(url);
    } catch (err) {
      setError(err.response?.data?.message || "Unable to download supporting document.");
    }
  };

  const openQuickPrepareForStage = (plan, stage) => {
    setBatchSchemeId(String(plan.schemeId));
    setBatchStageNumber(Number(stage.stageNumber));
    setSelectedInstallmentIds([stage.installmentId]);
    setCreateBatchForm({
      title: `${plan.schemeName} — Stage ${stage.stageNumber} Batch`,
      plannedReleaseDate: stage.plannedReleaseDate || "",
      releaseReference: "",
      paymentMethod: "DBT_PFMS",
      remarks: "",
      submitForConfirmation: true,
    });
    setShowCreateBatchModal(true);
  };

  const handleCreateBatchSubmit = async (e) => {
    e.preventDefault();
    if (!batchSchemeId || selectedCandidateItems.length === 0) {
      setError("Select a scheme, stage, and at least one eligible beneficiary stage allocation.");
      return;
    }
    setBusy(true);
    setError("");
    setSuccessMsg("");
    try {
      const payload = {
        schemeId: Number(batchSchemeId),
        stageNumber: Number(batchStageNumber),
        title: createBatchForm.title.trim() || undefined,
        plannedReleaseDate: createBatchForm.plannedReleaseDate || null,
        totalBatchAmount: Number(selectedBatchTotal.toFixed(2)),
        releaseReference: createBatchForm.releaseReference.trim() || null,
        paymentMethod: createBatchForm.paymentMethod,
        remarks: createBatchForm.remarks.trim() || null,
        submitForConfirmation: Boolean(createBatchForm.submitForConfirmation),
        items: selectedCandidateItems.map((item) => ({
          installmentId: item.installmentId,
          allocatedAmount: Number(item.plannedAmount),
        })),
      };
      const res = await createReleaseBatch(payload);
      setSuccessMsg(
        `Release batch ${res.data.batchCode} created (${res.data.status.replaceAll("_", " ")}) for ${formatCurrency(res.data.totalBatchAmount)}.`
      );
      setShowCreateBatchModal(false);
      setSelectedInstallmentIds([]);
      setSelectedBatch(res.data);
      setDecisionForm({
        releaseReference: res.data.releaseReference || "",
        paymentMethod: res.data.paymentMethod || "DBT_PFMS",
        remarks: res.data.remarks || "",
        reason: "",
      });
      await loadDashboard();
      if (onDataChanged) onDataChanged();
    } catch (err) {
      setError(err.response?.data?.message || "Failed to prepare stage release batch.");
    } finally {
      setBusy(false);
    }
  };

  const runBatchAction = async (actionFn, successLabel) => {
    if (!selectedBatch) return;
    setBusy(true);
    setError("");
    setSuccessMsg("");
    try {
      const res = await actionFn(selectedBatch.id, {
        releaseReference: decisionForm.releaseReference.trim() || null,
        paymentMethod: decisionForm.paymentMethod,
        remarks: decisionForm.remarks.trim() || null,
        reason: decisionForm.reason.trim() || null,
      });
      setSelectedBatch(res.data);
      setSuccessMsg(successLabel(res.data));
      await loadDashboard();
      if (onDataChanged) onDataChanged();
    } catch (err) {
      setError(err.response?.data?.message || "Failed to update release batch.");
    } finally {
      setBusy(false);
    }
  };

  return (
    <div style={{ display: "grid", gap: "1.25rem" }}>
      {/* Financial Governance & Instruction Banner */}
      <div
        style={{
          display: "flex",
          gap: "0.75rem",
          alignItems: "flex-start",
          padding: "0.9rem 1.1rem",
          borderRadius: "10px",
          background: "#eff6ff",
          border: "1px solid #bfdbfe",
          color: "#1e3a8a",
          fontSize: "0.86rem",
        }}
      >
        <ShieldCheck size={20} style={{ flexShrink: 0, marginTop: "2px" }} />
        <div>
          <strong>Authorized Treasury Release Instruction Controls:</strong> All Admin-defined grant totals, stage
          allocations, and planned dates are locked. Confirming a stage release validates prior-stage completion and
          compliance conditions, and records an authorized release instruction reference (no live banking gateway settlement).
        </div>
      </div>

      {error && (
        <div className="officer-alert officer-alert--error" role="alert">
          <AlertCircle size={18} /> <span>{error}</span>
          <button
            type="button"
            onClick={() => setError("")}
            style={{ marginLeft: "auto", background: "none", border: "none", cursor: "pointer" }}
          >
            <X size={16} />
          </button>
        </div>
      )}
      {successMsg && (
        <div className="officer-alert officer-alert--success" role="status">
          <CheckCircle2 size={18} /> <span>{successMsg}</span>
          <button
            type="button"
            onClick={() => setSuccessMsg("")}
            style={{ marginLeft: "auto", background: "none", border: "none", cursor: "pointer" }}
          >
            <X size={16} />
          </button>
        </div>
      )}

      {/* Summary KPI Cards */}
      <section className="officer-dash__kpis">
        <div className="officer-dash__kpi-card">
          <div className="officer-dash__kpi-icon officer-dash__kpi-icon--blue">
            <Layers size={22} />
          </div>
          <div className="officer-dash__kpi-data">
            <span className="officer-dash__kpi-label">Total Planned Amount</span>
            <strong className="officer-dash__kpi-value">
              {formatCurrency(dashboard?.totalPlannedAmount)}
            </strong>
            <span className="officer-dash__kpi-sub">
              {dashboard?.totalPlansCount || 0} plans · {dashboard?.totalBeneficiariesCount || 0} beneficiaries
            </span>
          </div>
        </div>

        <div className="officer-dash__kpi-card">
          <div className="officer-dash__kpi-icon officer-dash__kpi-icon--emerald">
            <CheckCircle2 size={22} />
          </div>
          <div className="officer-dash__kpi-data">
            <span className="officer-dash__kpi-label">Total Released</span>
            <strong className="officer-dash__kpi-value">
              {formatCurrency(dashboard?.totalReleasedAmount)}
            </strong>
            <span className="officer-dash__kpi-sub">Authorized stage instructions</span>
          </div>
        </div>

        <div className="officer-dash__kpi-card">
          <div className="officer-dash__kpi-icon officer-dash__kpi-icon--violet">
            <CircleDollarSign size={22} />
          </div>
          <div className="officer-dash__kpi-data">
            <span className="officer-dash__kpi-label">Remaining Amount</span>
            <strong className="officer-dash__kpi-value">
              {formatCurrency(dashboard?.remainingAmount)}
            </strong>
            <span className="officer-dash__kpi-sub">Scheduled across upcoming stages</span>
          </div>
        </div>

        <div className="officer-dash__kpi-card">
          <div className="officer-dash__kpi-icon officer-dash__kpi-icon--amber">
            <Clock size={22} />
          </div>
          <div className="officer-dash__kpi-data">
            <span className="officer-dash__kpi-label">Pending Release Batches</span>
            <strong className="officer-dash__kpi-value">
              {dashboard?.pendingReleaseBatchesCount || 0}
            </strong>
            <span className="officer-dash__kpi-sub">
              {dashboard?.readyStagesCount || 0} stages ready to batch
            </span>
          </div>
        </div>
      </section>

      {/* Sub-tabs & Action Toolbar */}
      <div
        style={{
          display: "flex",
          justifyContent: "space-between",
          alignItems: "center",
          flexWrap: "wrap",
          gap: "0.75rem",
        }}
      >
        <div style={{ display: "flex", gap: "0.5rem", flexWrap: "wrap" }}>
          <button
            type="button"
            className={`mgmt-btn ${subTab === "plans" ? "primary" : "secondary"}`}
            onClick={() => setSubTab("plans")}
          >
            <Layers size={16} /> Disbursement Plans ({plans.length})
          </button>
          <button
            type="button"
            className={`mgmt-btn ${subTab === "batches" ? "primary" : "secondary"}`}
            onClick={() => setSubTab("batches")}
          >
            <Users size={16} /> Release Batches ({batches.length})
          </button>
          <button
            type="button"
            className={`mgmt-btn ${subTab === "history" ? "primary" : "secondary"}`}
            onClick={() => setSubTab("history")}
          >
            <History size={16} /> Release History ({releaseHistory.length})
          </button>
        </div>

        <div style={{ display: "flex", gap: "0.5rem", flexWrap: "wrap" }}>
          <button
            type="button"
            className="mgmt-btn secondary"
            onClick={loadDashboard}
            disabled={loading || busy}
          >
            <RefreshCw size={15} className={loading ? "is-spinning" : ""} /> Refresh
          </button>
          <button
            type="button"
            className="mgmt-btn primary"
            onClick={() => {
              const first = readyUnlockedCandidates[0];
              setBatchSchemeId(first ? String(first.schemeId) : "");
              setBatchStageNumber(first ? Number(first.stageNumber) : 1);
              setSelectedInstallmentIds(first ? [first.installmentId] : []);
              setCreateBatchForm({
                title: "",
                plannedReleaseDate: first?.plannedReleaseDate || "",
                releaseReference: "",
                paymentMethod: "DBT_PFMS",
                remarks: "",
                submitForConfirmation: true,
              });
              setShowCreateBatchModal(true);
            }}
          >
            <Plus size={16} /> Prepare Stage Release Batch ({readyUnlockedCandidates.length} Ready)
          </button>
        </div>
      </div>

      {/* Filters */}
      <div className="officer-dash__filters">
        <div className="officer-search-box">
          <Search size={16} className="officer-search-icon" />
          <input
            type="text"
            placeholder="Search plans, batches, schemes, beneficiaries, or release references…"
            value={search}
            onChange={(e) => setSearch(e.target.value)}
          />
        </div>
        <select
          value={statusFilter}
          onChange={(e) => setStatusFilter(e.target.value)}
          style={{
            padding: "0.5rem 0.75rem",
            borderRadius: "8px",
            border: "1px solid #cbd5e1",
            background: "#fff",
            fontSize: "0.875rem",
          }}
        >
          <option value="ALL">All Release Statuses</option>
          {Object.keys(STATUS_META).map((st) => (
            <option key={st} value={st}>
              {STATUS_META[st].label}
            </option>
          ))}
        </select>
      </div>

      {/* TAB 1: ADMIN DISBURSEMENT PLANS + 3-STAGE TRACKER */}
      {subTab === "plans" && (
        <div className="officer-card" style={{ padding: "1.25rem" }}>
          <div style={{ marginBottom: "1rem" }}>
            <h2 style={{ margin: 0, fontSize: "1.1rem" }}>Approved Disbursement Plans (Three-Stage Schedule)</h2>
            <p style={{ margin: "4px 0 0", fontSize: "0.84rem", color: "#64748b" }}>
              Connected directly to Admin Disbursement Plans. Open a plan to inspect Stage 1 → Stage 2 → Stage 3
              progress, supporting documents, conditions, and execute batch releases.
            </p>
          </div>

          {loading && !dashboard ? (
            <p style={{ color: "#64748b" }}>Loading disbursement plans…</p>
          ) : filteredPlans.length === 0 ? (
            <div style={{ textAlign: "center", padding: "2rem", color: "#64748b" }}>
              No approved disbursement plans found in your jurisdiction.
            </div>
          ) : (
            <div className="mgmt-table-wrap">
              <table className="mgmt-table">
                <thead>
                  <tr>
                    <th>Plan / App</th>
                    <th>Beneficiary &amp; Scheme</th>
                    <th>Approved Total</th>
                    <th>Stage 1</th>
                    <th>Stage 2</th>
                    <th>Stage 3</th>
                    <th>Released / Remaining</th>
                    <th>Actions</th>
                  </tr>
                </thead>
                <tbody>
                  {filteredPlans.map((plan) => {
                    const s1 = (plan.stageSummaries || []).find((s) => s.stageNumber === 1);
                    const s2 = (plan.stageSummaries || []).find((s) => s.stageNumber === 2);
                    const s3 = (plan.stageSummaries || []).find((s) => s.stageNumber === 3);
                    return (
                      <tr key={plan.id}>
                        <td>
                          <strong>Plan #{plan.id}</strong>
                          <div style={{ fontSize: "0.78rem", color: "#64748b" }}>
                            App #{plan.applicationId} · {plan.planStatus}
                          </div>
                        </td>
                        <td>
                          <strong>{plan.beneficiaryName}</strong>
                          <div style={{ fontSize: "0.78rem", color: "#64748b" }}>{plan.schemeName}</div>
                          <div style={{ fontSize: "0.74rem", color: "#94a3b8" }}>
                            {[plan.beneficiaryDistrict, plan.beneficiaryState].filter(Boolean).join(", ")}
                          </div>
                        </td>
                        <td>
                          <strong>{formatCurrency(plan.totalApprovedAmount)}</strong>
                        </td>
                        {[s1, s2, s3].map((stage, idx) => (
                          <td key={idx}>
                            {stage ? (
                              <div style={{ display: "grid", gap: "4px" }}>
                                <strong style={{ fontSize: "0.84rem" }}>
                                  {formatCurrency(stage.plannedAmount)}
                                </strong>
                                <StageStatusBadge status={stage.releaseStatus} />
                                <span style={{ fontSize: "0.73rem", color: "#64748b" }}>
                                  Plan: {formatDate(stage.plannedReleaseDate)}
                                </span>
                              </div>
                            ) : (
                              <span style={{ color: "#94a3b8" }}>—</span>
                            )}
                          </td>
                        ))}
                        <td>
                          <div style={{ fontWeight: 700, color: "#15803d" }}>
                            {formatCurrency(plan.totalDisbursedAmount)}
                          </div>
                          <div style={{ fontSize: "0.78rem", color: "#64748b" }}>
                            Rem: {formatCurrency(plan.remainingAmount)}
                          </div>
                        </td>
                        <td>
                          <button
                            type="button"
                            className="mgmt-btn primary"
                            style={{ padding: "0.35rem 0.7rem", fontSize: "0.8rem" }}
                            onClick={() => setSelectedPlan(plan)}
                          >
                            <Eye size={14} /> Open 3-Stage Plan
                          </button>
                        </td>
                      </tr>
                    );
                  })}
                </tbody>
              </table>
            </div>
          )}
        </div>
      )}

      {/* TAB 2: RELEASE BATCHES TABLE */}
      {subTab === "batches" && (
        <div className="officer-card" style={{ padding: "1.25rem" }}>
          <div style={{ marginBottom: "1rem" }}>
            <h2 style={{ margin: 0, fontSize: "1.1rem" }}>Batch-Level Fund Release Queue</h2>
            <p style={{ margin: "4px 0 0", fontSize: "0.84rem", color: "#64748b" }}>
              Review beneficiary allocations, inspect supporting documents, confirm release references, or hold/reject batches.
            </p>
          </div>

          {filteredBatches.length === 0 ? (
            <div style={{ textAlign: "center", padding: "2rem", color: "#64748b" }}>
              No stage release batches prepared yet. Click "Prepare Stage Release Batch" or open a plan to start.
            </div>
          ) : (
            <div className="mgmt-table-wrap">
              <table className="mgmt-table">
                <thead>
                  <tr>
                    <th>Batch Code</th>
                    <th>Scheme &amp; Stage</th>
                    <th>Beneficiaries</th>
                    <th>Batch Amount</th>
                    <th>Released Amount</th>
                    <th>Status</th>
                    <th>Release Ref / Date</th>
                    <th>Action</th>
                  </tr>
                </thead>
                <tbody>
                  {filteredBatches.map((batch) => (
                    <tr key={batch.id}>
                      <td>
                        <strong>{batch.batchCode}</strong>
                        <div style={{ fontSize: "0.75rem", color: "#64748b" }}>
                          {formatDateTime(batch.createdAt)}
                        </div>
                      </td>
                      <td>
                        <strong>Stage {batch.stageNumber}</strong> · {batch.schemeName}
                        <div style={{ fontSize: "0.76rem", color: "#64748b" }}>{batch.title}</div>
                      </td>
                      <td>{batch.beneficiaryCount}</td>
                      <td>
                        <strong>{formatCurrency(batch.totalBatchAmount)}</strong>
                      </td>
                      <td style={{ color: "#15803d", fontWeight: 700 }}>
                        {formatCurrency(batch.releasedAmount)}
                      </td>
                      <td>
                        <StageStatusBadge status={batch.status} />
                      </td>
                      <td>
                        <div style={{ fontSize: "0.8rem" }}>{batch.releaseReference || "—"}</div>
                        <div style={{ fontSize: "0.74rem", color: "#64748b" }}>
                          {batch.actualReleaseDate ? formatDateTime(batch.actualReleaseDate) : `Planned: ${formatDate(batch.plannedReleaseDate)}`}
                        </div>
                      </td>
                      <td>
                        <button
                          type="button"
                          className="mgmt-btn secondary"
                          style={{ padding: "0.35rem 0.7rem", fontSize: "0.8rem" }}
                          onClick={() => {
                            setSelectedBatch(batch);
                            setDecisionForm({
                              releaseReference: batch.releaseReference || "",
                              paymentMethod: batch.paymentMethod || "DBT_PFMS",
                              remarks: batch.remarks || "",
                              reason: batch.decisionReason || "",
                            });
                          }}
                        >
                          <Eye size={14} /> Review Batch
                        </button>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </div>
      )}

      {/* TAB 3: RELEASE HISTORY */}
      {subTab === "history" && (
        <div className="officer-card" style={{ padding: "1.25rem" }}>
          <div style={{ marginBottom: "1rem" }}>
            <h2 style={{ margin: 0, fontSize: "1.1rem" }}>Immutable Batch Release &amp; Decision History</h2>
            <p style={{ margin: "4px 0 0", fontSize: "0.84rem", color: "#64748b" }}>
              Complete audit log of every stage batch preparation, confirmation, hold, and rejection.
            </p>
          </div>
          {releaseHistory.length === 0 ? (
            <div style={{ textAlign: "center", padding: "2rem", color: "#64748b" }}>
              No release transactions recorded yet.
            </div>
          ) : (
            <div className="mgmt-table-wrap">
              <table className="mgmt-table">
                <thead>
                  <tr>
                    <th>Timestamp</th>
                    <th>Batch / Plan</th>
                    <th>Stage</th>
                    <th>Action &amp; Transition</th>
                    <th>Amount</th>
                    <th>Reference</th>
                    <th>Officer</th>
                    <th>Remarks</th>
                  </tr>
                </thead>
                <tbody>
                  {releaseHistory.map((tx) => (
                    <tr key={tx.id}>
                      <td style={{ whiteSpace: "nowrap", fontSize: "0.8rem" }}>{formatDateTime(tx.occurredAt)}</td>
                      <td>
                        <strong>{tx.batchCode}</strong>
                        <div style={{ fontSize: "0.75rem", color: "#64748b" }}>
                          {tx.planId ? `Plan #${tx.planId}` : ""} · {tx.schemeName}
                        </div>
                      </td>
                      <td>Stage {tx.stageNumber}</td>
                      <td>
                        <strong>{tx.action}</strong>
                        <div style={{ fontSize: "0.74rem", color: "#64748b" }}>
                          {tx.fromStatus ? `${tx.fromStatus} → ` : ""}
                          {tx.toStatus}
                        </div>
                      </td>
                      <td><strong>{formatCurrency(tx.amount)}</strong></td>
                      <td style={{ fontSize: "0.8rem" }}>{tx.releaseReference || "—"}</td>
                      <td style={{ fontSize: "0.8rem" }}>{tx.actorName}</td>
                      <td style={{ fontSize: "0.8rem", maxWidth: "260px" }}>{tx.remarks || "—"}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </div>
      )}

      {/* MODAL: PLAN DETAILS & THREE-STAGE PROGRESS TRACKER */}
      {selectedPlan && (
        <div className="mgmt-modal-overlay" onClick={() => setSelectedPlan(null)}>
          <div
            className="mgmt-modal large"
            style={{ maxWidth: "1020px", width: "95vw", maxHeight: "90vh", overflowY: "auto" }}
            onClick={(e) => e.stopPropagation()}
            role="dialog"
          >
            <div className="mgmt-modal__header">
              <div>
                <h2 style={{ margin: 0 }}>
                  Plan #{selectedPlan.id} · {selectedPlan.schemeName}
                </h2>
                <p style={{ margin: "4px 0 0", fontSize: "0.82rem", color: "#64748b" }}>
                  Application #{selectedPlan.applicationId} · Beneficiary: {selectedPlan.beneficiaryName} (
                  {[selectedPlan.beneficiaryDistrict, selectedPlan.beneficiaryState].filter(Boolean).join(", ")})
                </p>
              </div>
              <button
                type="button"
                onClick={() => setSelectedPlan(null)}
                style={{ background: "none", border: "none", cursor: "pointer" }}
              >
                <X size={20} />
              </button>
            </div>

            <div className="mgmt-modal__body" style={{ display: "grid", gap: "1.25rem" }}>
              {/* Plan Summary Bar */}
              <div
                style={{
                  display: "grid",
                  gridTemplateColumns: "repeat(auto-fit, minmax(170px, 1fr))",
                  gap: "0.75rem",
                  background: "#f8fafc",
                  padding: "0.9rem 1rem",
                  borderRadius: "8px",
                  border: "1px solid #e2e8f0",
                }}
              >
                <div>
                  <span style={{ fontSize: "0.74rem", color: "#64748b" }}>Admin Approved Total</span>
                  <div style={{ fontWeight: 700, fontSize: "1.05rem" }}>
                    {formatCurrency(selectedPlan.totalApprovedAmount)}
                  </div>
                </div>
                <div>
                  <span style={{ fontSize: "0.74rem", color: "#64748b" }}>Released Amount</span>
                  <div style={{ fontWeight: 700, fontSize: "1.05rem", color: "#15803d" }}>
                    {formatCurrency(selectedPlan.totalDisbursedAmount)}
                  </div>
                </div>
                <div>
                  <span style={{ fontSize: "0.74rem", color: "#64748b" }}>Remaining Amount</span>
                  <div style={{ fontWeight: 700, fontSize: "1.05rem", color: "#1d4ed8" }}>
                    {formatCurrency(selectedPlan.remainingAmount)}
                  </div>
                </div>
                <div>
                  <span style={{ fontSize: "0.74rem", color: "#64748b" }}>Plan Status</span>
                  <div style={{ fontWeight: 700 }}>{selectedPlan.planStatus}</div>
                </div>
              </div>

              {selectedPlan.notes && (
                <div style={{ fontSize: "0.84rem", color: "#334155", background: "#f8fafc", padding: "0.7rem 0.9rem", borderRadius: "6px" }}>
                  <strong>Admin Conditions / Notes:</strong> {selectedPlan.notes}
                </div>
              )}

              {/* Three-Stage Progress Tracker: Stage 1 -> Stage 2 -> Stage 3 */}
              <div>
                <h3 style={{ margin: "0 0 0.75rem", fontSize: "1rem" }}>
                  Three-Stage Release Tracker (Stage 1 → Stage 2 → Stage 3)
                </h3>
                <div
                  style={{
                    display: "grid",
                    gridTemplateColumns: "repeat(auto-fit, minmax(260px, 1fr))",
                    gap: "0.9rem",
                  }}
                >
                  {(selectedPlan.stageSummaries || []).map((stage) => {
                    const candidate = candidates.find((c) => c.installmentId === stage.installmentId);
                    const linkedBatch = stage.batchId
                      ? batches.find((b) => b.id === stage.batchId)
                      : null;

                    return (
                      <div
                        key={stage.installmentId}
                        style={{
                          border: "1px solid #cbd5e1",
                          borderRadius: "10px",
                          padding: "0.95rem",
                          background: stage.releaseStatus === "RELEASED" ? "#f0fdf4" : "#ffffff",
                          display: "grid",
                          gap: "0.55rem",
                        }}
                      >
                        <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", gap: "0.5rem" }}>
                          <strong>Stage {stage.stageNumber}</strong>
                          <StageStatusBadge status={stage.releaseStatus} />
                        </div>
                        <div style={{ fontSize: "0.86rem", fontWeight: 600, color: "#0f172a" }}>
                          {stage.title}
                        </div>
                        <div style={{ display: "grid", gridTemplateColumns: "1fr 1fr", gap: "0.4rem", fontSize: "0.8rem" }}>
                          <div>
                            <span style={{ color: "#64748b" }}>Planned:</span>{" "}
                            <strong>{formatCurrency(stage.plannedAmount)}</strong>
                          </div>
                          <div>
                            <span style={{ color: "#64748b" }}>Released:</span>{" "}
                            <strong style={{ color: "#15803d" }}>{formatCurrency(stage.releasedAmount)}</strong>
                          </div>
                          <div>
                            <span style={{ color: "#64748b" }}>Planned Date:</span>{" "}
                            {formatDate(stage.plannedReleaseDate)}
                          </div>
                          <div>
                            <span style={{ color: "#64748b" }}>Actual Release:</span>{" "}
                            {formatDate(stage.actualReleaseDate)}
                          </div>
                          <div>
                            <span style={{ color: "#64748b" }}>Beneficiaries:</span> 1
                          </div>
                          <div>
                            <span style={{ color: "#64748b" }}>Ref:</span> {stage.releaseReference || "—"}
                          </div>
                        </div>

                        {stage.financeRemarks && (
                          <div style={{ fontSize: "0.78rem", color: "#334155", background: "#f8fafc", padding: "0.4rem 0.55rem", borderRadius: "4px" }}>
                            <strong>Remarks:</strong> {stage.financeRemarks}
                          </div>
                        )}

                        {stage.blockingReasons?.length > 0 && stage.releaseStatus !== "RELEASED" && (
                          <div style={{ fontSize: "0.77rem", color: "#b45309", background: "#fffbeb", border: "1px solid #fde68a", padding: "0.45rem 0.6rem", borderRadius: "6px" }}>
                            <strong>Release Conditions Pending:</strong>
                            <ul style={{ margin: "4px 0 0", paddingLeft: "16px" }}>
                              {stage.blockingReasons.map((r, i) => (
                                <li key={i}>{r}</li>
                              ))}
                            </ul>
                          </div>
                        )}

                        {candidate?.supportingDocuments?.length > 0 && (
                          <div style={{ display: "flex", flexWrap: "wrap", gap: "4px" }}>
                            {candidate.supportingDocuments.map((doc, idx) => (
                              <button
                                key={`${doc.sourceType}-${doc.documentId}-${idx}`}
                                type="button"
                                className="mgmt-btn secondary"
                                style={{ padding: "0.2rem 0.45rem", fontSize: "0.72rem" }}
                                onClick={() => openDocument(doc)}
                              >
                                <Download size={12} /> {doc.title}
                              </button>
                            ))}
                          </div>
                        )}

                        <div style={{ marginTop: "0.25rem", display: "flex", gap: "0.5rem", flexWrap: "wrap" }}>
                          {linkedBatch ? (
                            <button
                              type="button"
                              className="mgmt-btn secondary"
                              style={{ padding: "0.35rem 0.65rem", fontSize: "0.78rem", width: "100%" }}
                              onClick={() => {
                                setSelectedBatch(linkedBatch);
                                setDecisionForm({
                                  releaseReference: linkedBatch.releaseReference || "",
                                  paymentMethod: linkedBatch.paymentMethod || "DBT_PFMS",
                                  remarks: linkedBatch.remarks || "",
                                  reason: linkedBatch.decisionReason || "",
                                });
                              }}
                            >
                              <Eye size={13} /> Open Batch ({linkedBatch.batchCode})
                            </button>
                          ) : stage.releaseStatus === "READY_FOR_RELEASE" && stage.conditionsMet ? (
                            <button
                              type="button"
                              className="mgmt-btn primary"
                              style={{ padding: "0.35rem 0.65rem", fontSize: "0.78rem", width: "100%" }}
                              onClick={() => openQuickPrepareForStage(selectedPlan, stage)}
                            >
                              <ArrowRight size={13} /> Prepare Stage {stage.stageNumber} Release Batch
                            </button>
                          ) : (
                            <span style={{ fontSize: "0.75rem", color: "#64748b" }}>
                              {stage.releaseStatus === "RELEASED"
                                ? `Confirmed by ${stage.releasedByName || "Finance Officer"}`
                                : "Locked until stage conditions are verified"}
                            </span>
                          )}
                        </div>
                      </div>
                    );
                  })}
                </div>
              </div>

              {/* Plan Release History & Audit Trail */}
              {(selectedPlan.releaseHistory?.length > 0 || selectedPlan.auditHistory?.length > 0) && (
                <div>
                  <h3 style={{ margin: "0 0 0.5rem", fontSize: "0.95rem" }}>
                    Release &amp; Amendment History
                  </h3>
                  <div className="mgmt-table-wrap">
                    <table className="mgmt-table">
                      <thead>
                        <tr>
                          <th>Timestamp</th>
                          <th>Event / Action</th>
                          <th>Actor</th>
                          <th>Details / Remarks</th>
                        </tr>
                      </thead>
                      <tbody>
                        {(selectedPlan.releaseHistory || []).map((tx) => (
                          <tr key={`tx-${tx.id}`}>
                            <td style={{ fontSize: "0.78rem" }}>{formatDateTime(tx.occurredAt)}</td>
                            <td>
                              <strong>Stage {tx.stageNumber} · {tx.action}</strong>
                            </td>
                            <td style={{ fontSize: "0.8rem" }}>{tx.actorName}</td>
                            <td style={{ fontSize: "0.8rem" }}>
                              {formatCurrency(tx.amount)}
                              {tx.releaseReference ? ` · Ref: ${tx.releaseReference}` : ""}
                              {tx.remarks ? ` — ${tx.remarks}` : ""}
                            </td>
                          </tr>
                        ))}
                        {(selectedPlan.auditHistory || []).map((a) => (
                          <tr key={`aud-${a.id}`}>
                            <td style={{ fontSize: "0.78rem" }}>{formatDateTime(a.occurredAt)}</td>
                            <td><strong>{a.action}</strong></td>
                            <td style={{ fontSize: "0.8rem" }}>{a.actorName}</td>
                            <td style={{ fontSize: "0.8rem" }}>{a.details}</td>
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  </div>
                </div>
              )}
            </div>

            <div className="mgmt-modal__footer">
              <button type="button" className="mgmt-btn secondary" onClick={() => setSelectedPlan(null)}>
                Close
              </button>
            </div>
          </div>
        </div>
      )}

      {/* MODAL: PREPARE STAGE RELEASE BATCH */}
      {showCreateBatchModal && (
        <div className="mgmt-modal-overlay" onClick={() => !busy && setShowCreateBatchModal(false)}>
          <div
            className="mgmt-modal large"
            style={{ maxWidth: "820px", width: "95vw", maxHeight: "90vh", overflowY: "auto" }}
            onClick={(e) => e.stopPropagation()}
            role="dialog"
          >
            <div className="mgmt-modal__header">
              <h2>Prepare Stage Batch Release</h2>
              <button
                type="button"
                onClick={() => !busy && setShowCreateBatchModal(false)}
                style={{ background: "none", border: "none", cursor: "pointer" }}
              >
                <X size={20} />
              </button>
            </div>

            <form onSubmit={handleCreateBatchSubmit}>
              <div className="mgmt-modal__body" style={{ display: "grid", gap: "1rem" }}>
                <div style={{ display: "grid", gridTemplateColumns: "2fr 1fr", gap: "0.75rem" }}>
                  <div className="mgmt-form-group" style={{ marginBottom: 0 }}>
                    <label>Scheme *</label>
                    <select
                      required
                      value={batchSchemeId}
                      onChange={(e) => {
                        setBatchSchemeId(e.target.value);
                        setSelectedInstallmentIds([]);
                      }}
                    >
                      <option value="">-- Select scheme with ready stages --</option>
                      {candidateSchemes.map((s) => (
                        <option key={s.id} value={s.id}>
                          {s.name}
                        </option>
                      ))}
                    </select>
                  </div>

                  <div className="mgmt-form-group" style={{ marginBottom: 0 }}>
                    <label>Release Stage *</label>
                    <select
                      value={batchStageNumber}
                      onChange={(e) => {
                        setBatchStageNumber(Number(e.target.value));
                        setSelectedInstallmentIds([]);
                      }}
                    >
                      <option value={1}>Stage 1 – First Release</option>
                      <option value={2}>Stage 2 – Second Release</option>
                      <option value={3}>Stage 3 – Final Release</option>
                    </select>
                  </div>
                </div>

                {/* Eligible Beneficiaries Selection Table */}
                <div>
                  <label style={{ display: "block", fontWeight: 600, fontSize: "0.85rem", marginBottom: "0.4rem" }}>
                    Eligible Beneficiaries for Stage {batchStageNumber} ({matchingCandidatesForBuilder.length})
                  </label>
                  {matchingCandidatesForBuilder.length === 0 ? (
                    <div style={{ padding: "1rem", background: "#f8fafc", borderRadius: "8px", fontSize: "0.84rem", color: "#64748b" }}>
                      No unlocked READY_FOR_RELEASE beneficiaries found for this scheme and stage. Ensure prior
                      stages are released and milestone/compliance conditions are verified.
                    </div>
                  ) : (
                    <div className="mgmt-table-wrap">
                      <table className="mgmt-table">
                        <thead>
                          <tr>
                            <th>Select</th>
                            <th>Plan / App</th>
                            <th>Beneficiary</th>
                            <th>Admin Stage Allocation</th>
                            <th>Planned Date</th>
                            <th>Supporting Docs</th>
                          </tr>
                        </thead>
                        <tbody>
                          {matchingCandidatesForBuilder.map((c) => {
                            const checked = selectedInstallmentIds.includes(c.installmentId);
                            return (
                              <tr key={c.installmentId}>
                                <td>
                                  <input
                                    type="checkbox"
                                    checked={checked}
                                    onChange={(e) => {
                                      setSelectedInstallmentIds((prev) =>
                                        e.target.checked
                                          ? [...prev, c.installmentId]
                                          : prev.filter((id) => id !== c.installmentId)
                                      );
                                    }}
                                  />
                                </td>
                                <td>
                                  <strong>Plan #{c.planId}</strong>
                                  <div style={{ fontSize: "0.75rem", color: "#64748b" }}>App #{c.applicationId}</div>
                                </td>
                                <td>
                                  <strong>{c.beneficiaryName}</strong>
                                  <div style={{ fontSize: "0.75rem", color: "#64748b" }}>
                                    {[c.beneficiaryDistrict, c.beneficiaryState].filter(Boolean).join(", ")}
                                  </div>
                                </td>
                                <td>
                                  <strong>{formatCurrency(c.plannedAmount)}</strong>
                                  <div style={{ fontSize: "0.72rem", color: "#64748b" }}>Locked to Admin plan</div>
                                </td>
                                <td>{formatDate(c.plannedReleaseDate)}</td>
                                <td>
                                  {c.supportingDocuments?.length > 0 ? (
                                    <div style={{ display: "flex", flexWrap: "wrap", gap: "4px" }}>
                                      {c.supportingDocuments.map((doc, idx) => (
                                        <button
                                          key={idx}
                                          type="button"
                                          className="mgmt-btn secondary"
                                          style={{ padding: "0.18rem 0.45rem", fontSize: "0.72rem" }}
                                          onClick={() => openDocument(doc)}
                                        >
                                          <Download size={11} /> {doc.title}
                                        </button>
                                      ))}
                                    </div>
                                  ) : (
                                    <span style={{ fontSize: "0.76rem", color: "#94a3b8" }}>None attached</span>
                                  )}
                                </td>
                              </tr>
                            );
                          })}
                        </tbody>
                      </table>
                    </div>
                  )}
                </div>

                {/* Reconciliation Card */}
                <div
                  style={{
                    background: "#f0fdf4",
                    border: "1px solid #bbf7d0",
                    borderRadius: "8px",
                    padding: "0.75rem 1rem",
                    display: "flex",
                    justifyContent: "space-between",
                    alignItems: "center",
                  }}
                >
                  <div>
                    <strong>Total Batch Amount ({selectedCandidateItems.length} beneficiaries):</strong>
                    <div style={{ fontSize: "0.78rem", color: "#166534" }}>
                      Validated against Admin-approved Stage {batchStageNumber} allocations
                    </div>
                  </div>
                  <strong style={{ fontSize: "1.2rem", color: "#15803d" }}>
                    {formatCurrency(selectedBatchTotal)}
                  </strong>
                </div>

                <div style={{ display: "grid", gridTemplateColumns: "1fr 1fr", gap: "0.75rem" }}>
                  <div className="mgmt-form-group" style={{ marginBottom: 0 }}>
                    <label>Batch Title</label>
                    <input
                      type="text"
                      placeholder={`Stage ${batchStageNumber} Release Batch`}
                      value={createBatchForm.title}
                      onChange={(e) => setCreateBatchForm({ ...createBatchForm, title: e.target.value })}
                    />
                  </div>
                  <div className="mgmt-form-group" style={{ marginBottom: 0 }}>
                    <label>Release Method</label>
                    <select
                      value={createBatchForm.paymentMethod}
                      onChange={(e) => setCreateBatchForm({ ...createBatchForm, paymentMethod: e.target.value })}
                    >
                      <option value="DBT_PFMS">Direct Benefit Transfer (DBT / PFMS)</option>
                      <option value="BANK_TRANSFER">NEFT / RTGS Treasury Instruction</option>
                      <option value="CHEQUE">Treasury Cheque</option>
                    </select>
                  </div>
                </div>

                <div className="mgmt-form-group" style={{ marginBottom: 0 }}>
                  <label>Release Notes / Remarks</label>
                  <textarea
                    rows="2"
                    placeholder="Batch verification and authorization remarks…"
                    value={createBatchForm.remarks}
                    onChange={(e) => setCreateBatchForm({ ...createBatchForm, remarks: e.target.value })}
                  />
                </div>

                <label style={{ display: "flex", alignItems: "center", gap: "0.5rem", fontSize: "0.85rem" }}>
                  <input
                    type="checkbox"
                    checked={createBatchForm.submitForConfirmation}
                    onChange={(e) =>
                      setCreateBatchForm({ ...createBatchForm, submitForConfirmation: e.target.checked })
                    }
                    style={{ width: "auto" }}
                  />
                  Submit immediately to PENDING_CONFIRMATION for final release reference entry
                </label>
              </div>

              <div className="mgmt-modal__footer">
                <button
                  type="button"
                  className="mgmt-btn secondary"
                  disabled={busy}
                  onClick={() => setShowCreateBatchModal(false)}
                >
                  Cancel
                </button>
                <button
                  type="submit"
                  className="mgmt-btn primary"
                  disabled={busy || selectedCandidateItems.length === 0}
                >
                  {busy ? "Preparing…" : "Prepare Release Batch"}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      {/* MODAL: BATCH REVIEW & RELEASE CONFIRMATION */}
      {selectedBatch && (
        <div className="mgmt-modal-overlay" onClick={() => !busy && setSelectedBatch(null)}>
          <div
            className="mgmt-modal large"
            style={{ maxWidth: "920px", width: "95vw", maxHeight: "90vh", overflowY: "auto" }}
            onClick={(e) => e.stopPropagation()}
            role="dialog"
          >
            <div className="mgmt-modal__header">
              <div>
                <div style={{ display: "flex", alignItems: "center", gap: "0.6rem", flexWrap: "wrap" }}>
                  <h2 style={{ margin: 0 }}>{selectedBatch.batchCode}</h2>
                  <StageStatusBadge status={selectedBatch.status} />
                </div>
                <p style={{ margin: "4px 0 0", fontSize: "0.82rem", color: "#64748b" }}>
                  Stage {selectedBatch.stageNumber} · {selectedBatch.schemeName} · {selectedBatch.beneficiaryCount}{" "}
                  beneficiar{selectedBatch.beneficiaryCount === 1 ? "y" : "ies"}
                </p>
              </div>
              <button
                type="button"
                onClick={() => !busy && setSelectedBatch(null)}
                style={{ background: "none", border: "none", cursor: "pointer" }}
              >
                <X size={20} />
              </button>
            </div>

            <div className="mgmt-modal__body" style={{ display: "grid", gap: "1rem" }}>
              <div
                style={{
                  display: "grid",
                  gridTemplateColumns: "repeat(auto-fit, minmax(170px, 1fr))",
                  gap: "0.75rem",
                  background: "#f8fafc",
                  padding: "0.9rem",
                  borderRadius: "8px",
                  border: "1px solid #e2e8f0",
                }}
              >
                <div>
                  <span style={{ fontSize: "0.74rem", color: "#64748b" }}>Total Batch Amount</span>
                  <div style={{ fontWeight: 700, fontSize: "1.05rem" }}>
                    {formatCurrency(selectedBatch.totalBatchAmount)}
                  </div>
                </div>
                <div>
                  <span style={{ fontSize: "0.74rem", color: "#64748b" }}>Released Amount</span>
                  <div style={{ fontWeight: 700, fontSize: "1.05rem", color: "#15803d" }}>
                    {formatCurrency(selectedBatch.releasedAmount)}
                  </div>
                </div>
                <div>
                  <span style={{ fontSize: "0.74rem", color: "#64748b" }}>Release Reference</span>
                  <div style={{ fontWeight: 600 }}>{selectedBatch.releaseReference || "Not yet recorded"}</div>
                </div>
                <div>
                  <span style={{ fontSize: "0.74rem", color: "#64748b" }}>Confirmed By / Date</span>
                  <div style={{ fontSize: "0.82rem" }}>
                    {selectedBatch.confirmedByName
                      ? `${selectedBatch.confirmedByName} (${formatDateTime(selectedBatch.actualReleaseDate)})`
                      : "Pending"}
                  </div>
                </div>
              </div>

              {selectedBatch.releaseInstructionNote && (
                <div style={{ fontSize: "0.82rem", color: "#166534", background: "#f0fdf4", border: "1px solid #bbf7d0", padding: "0.65rem 0.85rem", borderRadius: "6px" }}>
                  <strong>Instruction Status:</strong> {selectedBatch.releaseInstructionNote}
                </div>
              )}

              {selectedBatch.decisionReason && (
                <div style={{ fontSize: "0.84rem", color: "#9a3412", background: "#ffedd5", border: "1px solid #fdba74", padding: "0.65rem 0.85rem", borderRadius: "6px" }}>
                  <strong>Hold / Rejection Reason:</strong> {selectedBatch.decisionReason}
                </div>
              )}

              {/* Beneficiaries in Batch */}
              <div>
                <h3 style={{ margin: "0 0 0.5rem", fontSize: "0.95rem" }}>
                  Beneficiaries Included in Stage {selectedBatch.stageNumber} Batch
                </h3>
                <div className="mgmt-table-wrap">
                  <table className="mgmt-table">
                    <thead>
                      <tr>
                        <th>Plan / App</th>
                        <th>Beneficiary</th>
                        <th>Stage Allocation</th>
                        <th>Supporting Documents</th>
                        <th>Item Status</th>
                      </tr>
                    </thead>
                    <tbody>
                      {(selectedBatch.items || []).map((item) => (
                        <tr key={item.id}>
                          <td>
                            <strong>Plan #{item.planId}</strong>
                            <div style={{ fontSize: "0.74rem", color: "#64748b" }}>App #{item.applicationId}</div>
                          </td>
                          <td>
                            <strong>{item.beneficiaryName}</strong>
                            <div style={{ fontSize: "0.74rem", color: "#64748b" }}>
                              {[item.beneficiaryDistrict, item.beneficiaryState].filter(Boolean).join(", ")}
                            </div>
                          </td>
                          <td>
                            <strong>{formatCurrency(item.allocatedAmount)}</strong>
                          </td>
                          <td>
                            {item.supportingDocuments?.length > 0 ? (
                              <div style={{ display: "flex", flexWrap: "wrap", gap: "4px" }}>
                                {item.supportingDocuments.map((doc, idx) => (
                                  <button
                                    key={idx}
                                    type="button"
                                    className="mgmt-btn secondary"
                                    style={{ padding: "0.2rem 0.45rem", fontSize: "0.72rem" }}
                                    onClick={() => openDocument(doc)}
                                  >
                                    <Download size={11} /> {doc.title}
                                  </button>
                                ))}
                              </div>
                            ) : (
                              <span style={{ fontSize: "0.76rem", color: "#94a3b8" }}>None attached</span>
                            )}
                          </td>
                          <td>
                            <StageStatusBadge status={item.itemStatus} />
                          </td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
              </div>

              {/* Action Controls for Active Batches */}
              {selectedBatch.status !== "RELEASED" && selectedBatch.status !== "REJECTED" && (
                <div style={{ background: "#f8fafc", border: "1px solid #cbd5e1", borderRadius: "8px", padding: "1rem", display: "grid", gap: "0.75rem" }}>
                  <h4 style={{ margin: 0, fontSize: "0.92rem" }}>Finance Officer Batch Release Action</h4>
                  <div style={{ display: "grid", gridTemplateColumns: "1fr 1fr", gap: "0.75rem" }}>
                    <div className="mgmt-form-group" style={{ marginBottom: 0 }}>
                      <label>Transaction / Release Reference (Required to Confirm) *</label>
                      <input
                        type="text"
                        placeholder="e.g. PFMS-REL-2026-001"
                        value={decisionForm.releaseReference}
                        onChange={(e) => setDecisionForm({ ...decisionForm, releaseReference: e.target.value })}
                      />
                    </div>
                    <div className="mgmt-form-group" style={{ marginBottom: 0 }}>
                      <label>Release Method</label>
                      <select
                        value={decisionForm.paymentMethod}
                        onChange={(e) => setDecisionForm({ ...decisionForm, paymentMethod: e.target.value })}
                      >
                        <option value="DBT_PFMS">Direct Benefit Transfer (DBT / PFMS)</option>
                        <option value="BANK_TRANSFER">NEFT / RTGS Treasury Instruction</option>
                        <option value="CHEQUE">Treasury Cheque</option>
                      </select>
                    </div>
                  </div>
                  <div className="mgmt-form-group" style={{ marginBottom: 0 }}>
                    <label>Finance Officer Remarks</label>
                    <input
                      type="text"
                      placeholder="Authorization notes or verification remarks…"
                      value={decisionForm.remarks}
                      onChange={(e) => setDecisionForm({ ...decisionForm, remarks: e.target.value })}
                    />
                  </div>
                  <div className="mgmt-form-group" style={{ marginBottom: 0 }}>
                    <label>Hold / Rejection Reason (Required for Hold or Reject)</label>
                    <input
                      type="text"
                      placeholder="Specify reason if putting batch ON_HOLD or REJECTED…"
                      value={decisionForm.reason}
                      onChange={(e) => setDecisionForm({ ...decisionForm, reason: e.target.value })}
                    />
                  </div>

                  <div style={{ display: "flex", gap: "0.6rem", flexWrap: "wrap" }}>
                    {selectedBatch.status === "READY_FOR_RELEASE" && (
                      <button
                        type="button"
                        className="mgmt-btn primary"
                        disabled={busy}
                        onClick={() =>
                          runBatchAction(
                            submitReleaseBatch,
                            (b) => `Batch ${b.batchCode} submitted for confirmation (PENDING_CONFIRMATION).`
                          )
                        }
                      >
                        <Send size={15} /> Submit for Confirmation
                      </button>
                    )}

                    {(selectedBatch.status === "READY_FOR_RELEASE" ||
                      selectedBatch.status === "PENDING_CONFIRMATION") && (
                      <button
                        type="button"
                        className="mgmt-btn success"
                        disabled={busy || !decisionForm.releaseReference.trim()}
                        onClick={() =>
                          runBatchAction(
                            confirmReleaseBatch,
                            (b) =>
                              `Batch ${b.batchCode} release instruction confirmed (${formatCurrency(b.releasedAmount)}, Ref: ${b.releaseReference}).`
                          )
                        }
                      >
                        <CheckCircle2 size={15} /> Confirm Release Instruction
                      </button>
                    )}

                    {selectedBatch.status === "ON_HOLD" && (
                      <button
                        type="button"
                        className="mgmt-btn primary"
                        disabled={busy}
                        onClick={() =>
                          runBatchAction(
                            resumeReleaseBatch,
                            (b) => `Batch ${b.batchCode} resumed to READY_FOR_RELEASE.`
                          )
                        }
                      >
                        <PlayCircle size={15} /> Resume Batch
                      </button>
                    )}

                    {selectedBatch.status !== "ON_HOLD" && (
                      <button
                        type="button"
                        className="mgmt-btn secondary"
                        disabled={busy || !decisionForm.reason.trim()}
                        onClick={() =>
                          runBatchAction(
                            holdReleaseBatch,
                            (b) => `Batch ${b.batchCode} placed ON_HOLD.`
                          )
                        }
                      >
                        <PauseCircle size={15} /> Put On Hold
                      </button>
                    )}

                    <button
                      type="button"
                      className="mgmt-btn danger"
                      disabled={busy || !decisionForm.reason.trim()}
                      onClick={() =>
                        runBatchAction(
                          rejectReleaseBatch,
                          (b) => `Batch ${b.batchCode} rejected and unlocked.`
                        )
                      }
                    >
                      <XCircle size={15} /> Reject Batch
                    </button>
                  </div>
                </div>
              )}

              {/* Batch Transaction Log */}
              {selectedBatch.transactions?.length > 0 && (
                <div>
                  <h4 style={{ margin: "0 0 0.45rem", fontSize: "0.9rem" }}>Batch Transaction Audit</h4>
                  <div className="mgmt-table-wrap">
                    <table className="mgmt-table">
                      <thead>
                        <tr>
                          <th>Time</th>
                          <th>Action</th>
                          <th>Transition</th>
                          <th>Ref</th>
                          <th>Actor</th>
                          <th>Remarks</th>
                        </tr>
                      </thead>
                      <tbody>
                        {selectedBatch.transactions.map((tx) => (
                          <tr key={tx.id}>
                            <td style={{ fontSize: "0.78rem" }}>{formatDateTime(tx.occurredAt)}</td>
                            <td><strong>{tx.action}</strong></td>
                            <td style={{ fontSize: "0.78rem" }}>
                              {tx.fromStatus ? `${tx.fromStatus} → ` : ""}{tx.toStatus}
                            </td>
                            <td style={{ fontSize: "0.78rem" }}>{tx.releaseReference || "—"}</td>
                            <td style={{ fontSize: "0.78rem" }}>{tx.actorName}</td>
                            <td style={{ fontSize: "0.78rem" }}>{tx.remarks || "—"}</td>
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  </div>
                </div>
              )}
            </div>

            <div className="mgmt-modal__footer">
              <button
                type="button"
                className="mgmt-btn secondary"
                disabled={busy}
                onClick={() => setSelectedBatch(null)}
              >
                Close
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}

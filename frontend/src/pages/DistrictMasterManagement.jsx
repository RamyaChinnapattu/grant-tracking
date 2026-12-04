import { useCallback, useEffect, useMemo, useState } from "react";
import { Link } from "react-router-dom";
import {
  AlertTriangle,
  Building2,
  CheckCircle2,
  Edit3,
  Globe2,
  MapPin,
  Plus,
  RefreshCw,
  Search,
  ShieldCheck,
  Upload,
  UserPlus,
  Users,
  X,
} from "lucide-react";
import {
  assignOfficerToDistrict,
  createDistrict,
  getAdminDistricts,
  getAdminStates,
  importGeoCsv,
  importGeoFile,
  removeOfficerFromDistrict,
  toggleDistrictStatus,
  updateDistrict,
} from "../services/geoService";
import { getUsers } from "../services/userService";
import {
  autoRouteUnassignedApplications,
  getUnassignedVerificationQueue,
} from "../services/grantApplicationService";
import { AlertBanner, PageHeader } from "../components/ui/SaaSPrimitives";
import "../styles/AdminDashboard.css";

function messageFrom(err, fallback) {
  return err?.response?.data?.message || err?.response?.data?.error || err?.message || fallback;
}

export default function DistrictMasterManagement() {
  const [states, setStates] = useState([]);
  const [districts, setDistricts] = useState([]);
  const [officers, setOfficers] = useState([]);
  const [unassignedApps, setUnassignedApps] = useState([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");

  // Filters
  const [selectedStateId, setSelectedStateId] = useState("");
  const [stateTypeFilter, setStateTypeFilter] = useState("ALL");
  const [statusFilter, setStatusFilter] = useState("ALL");
  const [coverageFilter, setCoverageFilter] = useState("ALL");
  const [searchQuery, setSearchQuery] = useState("");

  // Add / Edit District Modal
  const [showDistrictModal, setShowDistrictModal] = useState(false);
  const [editingDistrict, setEditingDistrict] = useState(null);
  const [districtForm, setDistrictForm] = useState({
    stateId: "",
    name: "",
    code: "",
    lgdCode: "",
    aliasesText: "",
    active: true,
  });
  const [districtSaving, setDistrictSaving] = useState(false);

  // Assign Officer Modal
  const [assignModalDistrict, setAssignModalDistrict] = useState(null);
  const [assignLevel, setAssignLevel] = useState("FIELD");
  const [assignOfficerId, setAssignOfficerId] = useState("");
  const [assignSaving, setAssignSaving] = useState(false);

  // Import Modal
  const [showImportModal, setShowImportModal] = useState(false);
  const [importFile, setImportFile] = useState(null);
  const [importCsvText, setImportCsvText] = useState("");
  const [importing, setImporting] = useState(false);
  const [importSummary, setImportSummary] = useState(null);

  const loadAll = useCallback(async () => {
    setLoading(true);
    setError("");
    try {
      const [statesRes, districtsRes, usersRes, unassignedRes] = await Promise.all([
        getAdminStates(),
        getAdminDistricts(),
        getUsers().catch(() => ({ data: [] })),
        getUnassignedVerificationQueue().catch(() => ({ data: [] })),
      ]);
      setStates(Array.isArray(statesRes.data) ? statesRes.data : []);
      setDistricts(Array.isArray(districtsRes.data) ? districtsRes.data : []);
      setOfficers(
        (Array.isArray(usersRes.data) ? usersRes.data : []).filter(
          (u) => u.role === "OFFICER" && u.active !== false
        )
      );
      setUnassignedApps(Array.isArray(unassignedRes.data) ? unassignedRes.data : []);
    } catch (err) {
      setError(messageFrom(err, "Unable to load geographical master data."));
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    loadAll();
  }, [loadAll]);

  const filteredStates = useMemo(() => {
    if (stateTypeFilter === "ALL") return states;
    return states.filter((s) => s.type === stateTypeFilter);
  }, [states, stateTypeFilter]);

  const filteredDistricts = useMemo(() => {
    const q = searchQuery.trim().toLowerCase();
    return districts.filter((d) => {
      if (selectedStateId && String(d.stateId) !== String(selectedStateId)) {
        return false;
      }
      if (stateTypeFilter !== "ALL") {
        const st = states.find((s) => s.id === d.stateId);
        if (st && st.type !== stateTypeFilter) return false;
      }
      if (statusFilter === "ACTIVE" && !d.active) return false;
      if (statusFilter === "INACTIVE" && d.active) return false;

      if (coverageFilter === "MISSING_FIELD" && (d.assignedFieldOfficers?.length || 0) > 0) {
        return false;
      }
      if (coverageFilter === "MISSING_DISTRICT" && (d.assignedDistrictOfficers?.length || 0) > 0) {
        return false;
      }
      if (
        coverageFilter === "MISSING_ANY" &&
        (d.assignedFieldOfficers?.length || 0) > 0 &&
        (d.assignedDistrictOfficers?.length || 0) > 0
      ) {
        return false;
      }

      if (q) {
        return (
          (d.name || "").toLowerCase().includes(q) ||
          (d.code || "").toLowerCase().includes(q) ||
          (d.lgdCode || "").toLowerCase().includes(q) ||
          (d.stateName || "").toLowerCase().includes(q) ||
          (d.stateCode || "").toLowerCase().includes(q)
        );
      }
      return true;
    });
  }, [districts, states, selectedStateId, stateTypeFilter, statusFilter, coverageFilter, searchQuery]);

  const stats = useMemo(() => {
    const stateCount = states.filter((s) => s.type === "STATE").length;
    const utCount = states.filter((s) => s.type === "UNION_TERRITORY").length;
    const activeDistricts = districts.filter((d) => d.active).length;
    const assignedFieldCount = districts.filter(
      (d) => (d.assignedFieldOfficers?.length || 0) > 0
    ).length;
    const assignedDistrictCount = districts.filter(
      (d) => (d.assignedDistrictOfficers?.length || 0) > 0
    ).length;
    return {
      totalStatesAndUTs: states.length,
      stateCount,
      utCount,
      totalDistricts: districts.length,
      activeDistricts,
      assignedFieldCount,
      assignedDistrictCount,
      unassignedQueueCount: unassignedApps.length,
    };
  }, [states, districts, unassignedApps]);

  const openCreateModal = () => {
    setEditingDistrict(null);
    setDistrictForm({
      stateId: selectedStateId || (states[0]?.id ? String(states[0].id) : ""),
      name: "",
      code: "",
      lgdCode: "",
      aliasesText: "",
      active: true,
    });
    setShowDistrictModal(true);
  };

  const openEditModal = (district) => {
    setEditingDistrict(district);
    setDistrictForm({
      stateId: String(district.stateId),
      name: district.name || "",
      code: district.code || "",
      lgdCode: district.lgdCode || "",
      aliasesText: (district.aliases || []).join(", "),
      active: district.active !== false,
    });
    setShowDistrictModal(true);
  };

  const handleSaveDistrict = async (e) => {
    e.preventDefault();
    setDistrictSaving(true);
    setError("");
    setNotice("");

    const aliases = districtForm.aliasesText
      .split(",")
      .map((s) => s.trim())
      .filter(Boolean);

    const payload = {
      stateId: Number(districtForm.stateId),
      name: districtForm.name.trim(),
      code: districtForm.code.trim() || null,
      lgdCode: districtForm.lgdCode.trim() || null,
      active: districtForm.active,
      aliases,
    };

    try {
      if (editingDistrict) {
        const res = await updateDistrict(editingDistrict.id, payload);
        setNotice(`Updated district ${res.data.name} (${res.data.code}).`);
      } else {
        const res = await createDistrict(payload);
        setNotice(`Created district ${res.data.name} with code ${res.data.code}.`);
      }
      setShowDistrictModal(false);
      await loadAll();
    } catch (err) {
      setError(messageFrom(err, "Unable to save district."));
    } finally {
      setDistrictSaving(false);
    }
  };

  const handleToggleActive = async (district) => {
    setError("");
    setNotice("");
    try {
      const next = !district.active;
      await toggleDistrictStatus(district.id, next);
      setNotice(
        `${district.name} (${district.code}) is now ${next ? "Active" : "Inactive"}.`
      );
      await loadAll();
    } catch (err) {
      setError(messageFrom(err, "Unable to update district status."));
    }
  };

  const openAssignModal = (district, level = "FIELD") => {
    setAssignModalDistrict(district);
    setAssignLevel(level);
    setAssignOfficerId("");
  };

  const eligibleOfficersForModal = useMemo(() => {
    return officers.filter((o) => o.officerLevel === assignLevel);
  }, [officers, assignLevel]);

  const handleAssignOfficer = async (e) => {
    e.preventDefault();
    if (!assignModalDistrict || !assignOfficerId) return;
    setAssignSaving(true);
    setError("");
    setNotice("");
    try {
      await assignOfficerToDistrict(
        assignModalDistrict.id,
        Number(assignOfficerId),
        assignLevel
      );
      const routedRes = await autoRouteUnassignedApplications(assignModalDistrict.id).catch(
        () => ({ data: [] })
      );
      const routedCount = Array.isArray(routedRes.data) ? routedRes.data.length : 0;
      setNotice(
        `Assigned ${assignLevel} officer to ${assignModalDistrict.name} (${assignModalDistrict.code}).` +
          (routedCount > 0 ? ` Auto-routed ${routedCount} queued application(s).` : "")
      );
      setAssignModalDistrict(null);
      await loadAll();
    } catch (err) {
      setError(messageFrom(err, "Unable to assign officer to district."));
    } finally {
      setAssignSaving(false);
    }
  };

  const handleRemoveOfficer = async (district, officerId, officerLevel) => {
    if (
      !window.confirm(
        `Remove ${officerLevel} officer assignment from ${district.name} (${district.code})?`
      )
    ) {
      return;
    }
    setError("");
    setNotice("");
    try {
      await removeOfficerFromDistrict(district.id, officerId, officerLevel);
      setNotice(`Removed ${officerLevel} officer from ${district.name}.`);
      await loadAll();
    } catch (err) {
      setError(messageFrom(err, "Unable to remove officer assignment."));
    }
  };

  const handleAutoRouteAll = async () => {
    setError("");
    setNotice("");
    try {
      const res = await autoRouteUnassignedApplications(
        selectedStateId ? null : null
      );
      const routed = Array.isArray(res.data) ? res.data.length : 0;
      setNotice(
        routed > 0
          ? `Successfully auto-routed ${routed} unassigned application(s) to matching district officers.`
          : "No unassigned applications currently have an active matching officer."
      );
      await loadAll();
    } catch (err) {
      setError(messageFrom(err, "Unable to auto-route unassigned applications."));
    }
  };

  const handleImportSubmit = async (e) => {
    e.preventDefault();
    setImporting(true);
    setError("");
    setImportSummary(null);
    try {
      let res;
      if (importFile) {
        res = await importGeoFile(importFile);
      } else if (importCsvText.trim()) {
        res = await importGeoCsv(importCsvText);
      } else {
        throw new Error("Upload a JSON/CSV file or paste CSV rows.");
      }
      setImportSummary(res.data);
      setNotice(
        `Import complete: ${res.data.totalStates} states/UTs, ${res.data.totalDistricts} districts.`
      );
      await loadAll();
    } catch (err) {
      setError(messageFrom(err, "Geographical data import failed."));
    } finally {
      setImporting(false);
    }
  };

  return (
    <div className="admin-dashboard saas-page">
      <PageHeader
        eyebrow="Geographical Master Data (LGD)"
        title="State & District Master Management"
        subtitle="Manage all 28 States, 8 Union Territories, official LGD districts, unique district codes, officer assignments, and unassigned routing queues."
        actions={
          <div style={{ display: "flex", gap: "10px", flexWrap: "wrap" }}>
            <button
              type="button"
              className="admin-dash-btn admin-dash-btn--outline"
              onClick={loadAll}
              disabled={loading}
            >
              <RefreshCw size={15} />
              Refresh
            </button>
            <button
              type="button"
              className="admin-dash-btn admin-dash-btn--outline"
              onClick={() => {
                setImportSummary(null);
                setImportFile(null);
                setImportCsvText("");
                setShowImportModal(true);
              }}
            >
              <Upload size={15} />
              Import Master Data
            </button>
            <button
              type="button"
              className="admin-dash-btn admin-dash-btn--primary"
              onClick={openCreateModal}
            >
              <Plus size={15} />
              Add District
            </button>
          </div>
        }
      />

      {error && <AlertBanner variant="error">{error}</AlertBanner>}
      {notice && <AlertBanner variant="success">{notice}</AlertBanner>}

      {/* KPI Summary */}
      <div className="admin-dashboard__stats-grid" style={{ marginBottom: "20px" }}>
        <div className="admin-dashboard__stat-card">
          <div className="admin-dashboard__stat-icon" style={{ background: "#eef2ff", color: "#4f46e5" }}>
            <Globe2 size={20} />
          </div>
          <div>
            <p className="admin-dashboard__stat-label">States & UTs</p>
            <h3 className="admin-dashboard__stat-value">{stats.totalStatesAndUTs}</h3>
            <span style={{ fontSize: "0.78rem", color: "var(--color-text-muted)" }}>
              {stats.stateCount} States · {stats.utCount} UTs
            </span>
          </div>
        </div>

        <div className="admin-dashboard__stat-card">
          <div className="admin-dashboard__stat-icon" style={{ background: "#ecfdf5", color: "#059669" }}>
            <MapPin size={20} />
          </div>
          <div>
            <p className="admin-dashboard__stat-label">Master Districts</p>
            <h3 className="admin-dashboard__stat-value">{stats.totalDistricts}</h3>
            <span style={{ fontSize: "0.78rem", color: "var(--color-text-muted)" }}>
              {stats.activeDistricts} active
            </span>
          </div>
        </div>

        <div className="admin-dashboard__stat-card">
          <div className="admin-dashboard__stat-icon" style={{ background: "#f0f9ff", color: "#0284c7" }}>
            <ShieldCheck size={20} />
          </div>
          <div>
            <p className="admin-dashboard__stat-label">Officer Coverage</p>
            <h3 className="admin-dashboard__stat-value">
              {stats.assignedFieldCount} / {stats.assignedDistrictCount}
            </h3>
            <span style={{ fontSize: "0.78rem", color: "var(--color-text-muted)" }}>
              Districts w/ Field · District Officer
            </span>
          </div>
        </div>

        <div className="admin-dashboard__stat-card">
          <div
            className="admin-dashboard__stat-icon"
            style={{
              background: stats.unassignedQueueCount > 0 ? "#fef3c7" : "#f3f4f6",
              color: stats.unassignedQueueCount > 0 ? "#d97706" : "#6b7280",
            }}
          >
            <AlertTriangle size={20} />
          </div>
          <div>
            <p className="admin-dashboard__stat-label">Unassigned Queue</p>
            <h3 className="admin-dashboard__stat-value">{stats.unassignedQueueCount}</h3>
            <div style={{ display: "flex", gap: "8px", alignItems: "center", marginTop: "2px" }}>
              <Link
                to="/admin/verification"
                style={{ fontSize: "0.78rem", color: "var(--color-primary)", fontWeight: 600 }}
              >
                Manage Queue
              </Link>
              {stats.unassignedQueueCount > 0 && (
                <button
                  type="button"
                  onClick={handleAutoRouteAll}
                  style={{
                    fontSize: "0.74rem",
                    padding: "2px 8px",
                    borderRadius: "4px",
                    border: "1px solid var(--color-primary)",
                    background: "transparent",
                    color: "var(--color-primary)",
                    cursor: "pointer",
                    fontWeight: 600,
                  }}
                >
                  Auto-Route
                </button>
              )}
            </div>
          </div>
        </div>
      </div>

      {/* Filters Toolbar */}
      <div
        className="admin-dashboard__toolbar"
        style={{
          display: "grid",
          gridTemplateColumns: "minmax(220px, 1.5fr) repeat(4, minmax(150px, 1fr))",
          gap: "10px",
          marginBottom: "18px",
        }}
      >
        <div className="admin-dashboard__search" style={{ position: "relative" }}>
          <Search
            size={15}
            style={{
              position: "absolute",
              left: "12px",
              top: "50%",
              transform: "translateY(-50%)",
              color: "var(--color-text-muted)",
            }}
          />
          <input
            type="text"
            className="admin-form-input"
            style={{ paddingLeft: "36px" }}
            placeholder="Search district, code (KA-DAKS), LGD, state..."
            value={searchQuery}
            onChange={(e) => setSearchQuery(e.target.value)}
          />
        </div>

        <select
          className="admin-form-select"
          value={stateTypeFilter}
          onChange={(e) => {
            setStateTypeFilter(e.target.value);
            setSelectedStateId("");
          }}
        >
          <option value="ALL">All Regions ({states.length})</option>
          <option value="STATE">States ({stats.stateCount})</option>
          <option value="UNION_TERRITORY">Union Territories ({stats.utCount})</option>
        </select>

        <select
          className="admin-form-select"
          value={selectedStateId}
          onChange={(e) => setSelectedStateId(e.target.value)}
        >
          <option value="">All States / UTs</option>
          {filteredStates.map((s) => (
            <option key={s.id} value={s.id}>
              {s.name} ({s.code}) · {s.districtCount}
            </option>
          ))}
        </select>

        <select
          className="admin-form-select"
          value={statusFilter}
          onChange={(e) => setStatusFilter(e.target.value)}
        >
          <option value="ALL">All Statuses</option>
          <option value="ACTIVE">Active Only</option>
          <option value="INACTIVE">Inactive Only</option>
        </select>

        <select
          className="admin-form-select"
          value={coverageFilter}
          onChange={(e) => setCoverageFilter(e.target.value)}
        >
          <option value="ALL">All Officer Coverage</option>
          <option value="MISSING_FIELD">Missing Field Officer</option>
          <option value="MISSING_DISTRICT">Missing District Officer</option>
          <option value="MISSING_ANY">Missing Any Officer</option>
        </select>
      </div>

      {/* Results count */}
      <div
        style={{
          display: "flex",
          justifyContent: "space-between",
          alignItems: "center",
          marginBottom: "10px",
          fontSize: "0.85rem",
          color: "var(--color-text-muted)",
        }}
      >
        <span>
          Showing <strong>{filteredDistricts.length}</strong> of{" "}
          <strong>{districts.length}</strong> districts
        </span>
        {selectedStateId && (
          <button
            type="button"
            className="admin-dashboard__secondary-button"
            onClick={() => setSelectedStateId("")}
          >
            Clear State Filter
          </button>
        )}
      </div>

      {/* Districts Table */}
      <div className="admin-dashboard__table-wrap">
        <table className="admin-dashboard__table">
          <thead>
            <tr>
              <th>District Code</th>
              <th>District Name</th>
              <th>State / UT</th>
              <th>Status</th>
              <th>Field Officers</th>
              <th>District Officers</th>
              <th>Actions</th>
            </tr>
          </thead>
          <tbody>
            {loading ? (
              <tr>
                <td colSpan={7} className="admin-dashboard__table-message">
                  Loading geographical master data...
                </td>
              </tr>
            ) : filteredDistricts.length === 0 ? (
              <tr>
                <td colSpan={7} className="admin-dashboard__table-message">
                  No districts match the selected filters.
                </td>
              </tr>
            ) : (
              filteredDistricts.map((d) => (
                <tr key={d.id}>
                  <td>
                    <code
                      style={{
                        fontWeight: 700,
                        padding: "3px 8px",
                        borderRadius: "6px",
                        background: "var(--color-surface-low)",
                        border: "1px solid var(--color-outline-variant)",
                      }}
                    >
                      {d.code}
                    </code>
                  </td>
                  <td>
                    <div style={{ fontWeight: 600 }}>{d.name}</div>
                    {d.lgdCode && (
                      <div style={{ fontSize: "0.75rem", color: "var(--color-text-muted)" }}>
                        LGD: {d.lgdCode}
                      </div>
                    )}
                  </td>
                  <td>
                    <div>{d.stateName}</div>
                    <div style={{ fontSize: "0.75rem", color: "var(--color-text-muted)" }}>
                      {d.stateCode}
                    </div>
                  </td>
                  <td>
                    <span
                      className={`dash-badge ${
                        d.active ? "dash-badge--success" : "dash-badge--muted"
                      }`}
                    >
                      {d.active ? "Active" : "Inactive"}
                    </span>
                  </td>
                  <td>
                    <div style={{ display: "flex", flexWrap: "wrap", gap: "6px", alignItems: "center" }}>
                      {(d.assignedFieldOfficers || []).map((o) => (
                        <span
                          key={`${d.id}-field-${o.officerId}`}
                          style={{
                            display: "inline-flex",
                            alignItems: "center",
                            gap: "4px",
                            padding: "2px 8px",
                            borderRadius: "999px",
                            fontSize: "0.76rem",
                            background: "#eef2ff",
                            color: "#3730a3",
                          }}
                        >
                          {o.fullName}
                          <button
                            type="button"
                            title="Remove Field Officer"
                            onClick={() => handleRemoveOfficer(d, o.officerId, "FIELD")}
                            style={{
                              border: "none",
                              background: "transparent",
                              color: "inherit",
                              cursor: "pointer",
                              padding: 0,
                              lineHeight: 1,
                            }}
                          >
                            ×
                          </button>
                        </span>
                      ))}
                      <button
                        type="button"
                        className="admin-dashboard__secondary-button"
                        style={{ padding: "2px 8px", fontSize: "0.75rem" }}
                        onClick={() => openAssignModal(d, "FIELD")}
                        disabled={!d.active}
                      >
                        + Field
                      </button>
                    </div>
                  </td>
                  <td>
                    <div style={{ display: "flex", flexWrap: "wrap", gap: "6px", alignItems: "center" }}>
                      {(d.assignedDistrictOfficers || []).map((o) => (
                        <span
                          key={`${d.id}-dist-${o.officerId}`}
                          style={{
                            display: "inline-flex",
                            alignItems: "center",
                            gap: "4px",
                            padding: "2px 8px",
                            borderRadius: "999px",
                            fontSize: "0.76rem",
                            background: "#ecfdf5",
                            color: "#065f46",
                          }}
                        >
                          {o.fullName}
                          <button
                            type="button"
                            title="Remove District Officer"
                            onClick={() => handleRemoveOfficer(d, o.officerId, "DISTRICT")}
                            style={{
                              border: "none",
                              background: "transparent",
                              color: "inherit",
                              cursor: "pointer",
                              padding: 0,
                              lineHeight: 1,
                            }}
                          >
                            ×
                          </button>
                        </span>
                      ))}
                      <button
                        type="button"
                        className="admin-dashboard__secondary-button"
                        style={{ padding: "2px 8px", fontSize: "0.75rem" }}
                        onClick={() => openAssignModal(d, "DISTRICT")}
                        disabled={!d.active}
                      >
                        + District
                      </button>
                    </div>
                  </td>
                  <td>
                    <div className="admin-dashboard__actions">
                      <button
                        type="button"
                        className="admin-dashboard__secondary-button"
                        onClick={() => openEditModal(d)}
                      >
                        <Edit3 size={13} style={{ marginRight: "4px" }} />
                        Edit
                      </button>
                      <button
                        type="button"
                        className="admin-dashboard__secondary-button"
                        onClick={() => handleToggleActive(d)}
                      >
                        {d.active ? "Deactivate" : "Activate"}
                      </button>
                    </div>
                  </td>
                </tr>
              ))
            )}
          </tbody>
        </table>
      </div>

      {/* ADD / EDIT DISTRICT MODAL */}
      {showDistrictModal && (
        <div
          className="admin-modal-overlay"
          role="dialog"
          aria-modal="true"
          onClick={() => setShowDistrictModal(false)}
        >
          <div className="admin-modal" onClick={(e) => e.stopPropagation()}>
            <div className="admin-modal__header">
              <h3>{editingDistrict ? "Edit District" : "Add New District"}</h3>
              <button
                type="button"
                className="admin-modal__close-btn"
                onClick={() => setShowDistrictModal(false)}
              >
                <X size={18} />
              </button>
            </div>
            <form onSubmit={handleSaveDistrict}>
              <div className="admin-modal__body">
                <div className="admin-form-grid">
                  <div className="admin-form-group">
                    <label className="admin-form-label">State / Union Territory *</label>
                    <select
                      className="admin-form-select"
                      value={districtForm.stateId}
                      onChange={(e) =>
                        setDistrictForm({ ...districtForm, stateId: e.target.value })
                      }
                      required
                    >
                      <option value="">Select State / UT</option>
                      {states.map((s) => (
                        <option key={s.id} value={s.id}>
                          {s.name} ({s.code})
                        </option>
                      ))}
                    </select>
                  </div>

                  <div className="admin-form-group">
                    <label className="admin-form-label">Official District Name *</label>
                    <input
                      type="text"
                      className="admin-form-input"
                      placeholder="e.g. Dakshina Kannada"
                      value={districtForm.name}
                      onChange={(e) =>
                        setDistrictForm({ ...districtForm, name: e.target.value })
                      }
                      required
                    />
                  </div>

                  <div className="admin-form-group">
                    <label className="admin-form-label">
                      District Code{" "}
                      <span style={{ fontWeight: 400, color: "var(--color-text-muted)" }}>
                        (Optional — auto-generated as STATE-DIST)
                      </span>
                    </label>
                    <input
                      type="text"
                      className="admin-form-input"
                      placeholder="e.g. KA-DAKS"
                      value={districtForm.code}
                      onChange={(e) =>
                        setDistrictForm({
                          ...districtForm,
                          code: e.target.value.toUpperCase(),
                        })
                      }
                    />
                  </div>

                  <div className="admin-form-group">
                    <label className="admin-form-label">LGD Code (Optional)</label>
                    <input
                      type="text"
                      className="admin-form-input"
                      placeholder="Official LGD numeric code"
                      value={districtForm.lgdCode}
                      onChange={(e) =>
                        setDistrictForm({ ...districtForm, lgdCode: e.target.value })
                      }
                    />
                  </div>

                  <div className="admin-form-group" style={{ gridColumn: "1 / -1" }}>
                    <label className="admin-form-label">
                      Search / Migration Aliases (comma-separated)
                    </label>
                    <input
                      type="text"
                      className="admin-form-input"
                      placeholder="e.g. Mangalore, South Canara"
                      value={districtForm.aliasesText}
                      onChange={(e) =>
                        setDistrictForm({ ...districtForm, aliasesText: e.target.value })
                      }
                    />
                  </div>

                  <div className="admin-form-group">
                    <label style={{ display: "flex", alignItems: "center", gap: "8px", cursor: "pointer" }}>
                      <input
                        type="checkbox"
                        checked={districtForm.active}
                        onChange={(e) =>
                          setDistrictForm({ ...districtForm, active: e.target.checked })
                        }
                      />
                      Active District
                    </label>
                  </div>
                </div>
              </div>
              <div className="admin-modal__footer">
                <button
                  type="button"
                  className="admin-dash-btn admin-dash-btn--outline"
                  onClick={() => setShowDistrictModal(false)}
                >
                  Cancel
                </button>
                <button
                  type="submit"
                  className="admin-dash-btn admin-dash-btn--primary"
                  disabled={districtSaving}
                >
                  {districtSaving ? "Saving..." : editingDistrict ? "Save Changes" : "Create District"}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      {/* ASSIGN OFFICER MODAL */}
      {assignModalDistrict && (
        <div
          className="admin-modal-overlay"
          role="dialog"
          aria-modal="true"
          onClick={() => setAssignModalDistrict(null)}
        >
          <div className="admin-modal" onClick={(e) => e.stopPropagation()}>
            <div className="admin-modal__header">
              <h3>
                Assign Officer — {assignModalDistrict.name} ({assignModalDistrict.code})
              </h3>
              <button
                type="button"
                className="admin-modal__close-btn"
                onClick={() => setAssignModalDistrict(null)}
              >
                <X size={18} />
              </button>
            </div>
            <form onSubmit={handleAssignOfficer}>
              <div className="admin-modal__body">
                <div className="admin-form-grid">
                  <div className="admin-form-group">
                    <label className="admin-form-label">Officer Level *</label>
                    <select
                      className="admin-form-select"
                      value={assignLevel}
                      onChange={(e) => {
                        setAssignLevel(e.target.value);
                        setAssignOfficerId("");
                      }}
                    >
                      <option value="FIELD">Field Officer (Stage 1)</option>
                      <option value="DISTRICT">District Officer (Stage 2)</option>
                    </select>
                  </div>

                  <div className="admin-form-group">
                    <label className="admin-form-label">Select Active Officer *</label>
                    <select
                      className="admin-form-select"
                      value={assignOfficerId}
                      onChange={(e) => setAssignOfficerId(e.target.value)}
                      required
                    >
                      <option value="">Choose an active {assignLevel} officer</option>
                      {eligibleOfficersForModal.map((o) => (
                        <option key={o.id} value={o.id}>
                          {o.fullName} ({o.email}) — {o.jurisdictionState || "No State"}
                          {o.jurisdictionDistrict ? ` / ${o.jurisdictionDistrict}` : ""}
                        </option>
                      ))}
                    </select>
                  </div>
                </div>
              </div>
              <div className="admin-modal__footer">
                <button
                  type="button"
                  className="admin-dash-btn admin-dash-btn--outline"
                  onClick={() => setAssignModalDistrict(null)}
                >
                  Cancel
                </button>
                <button
                  type="submit"
                  className="admin-dash-btn admin-dash-btn--primary"
                  disabled={assignSaving || !assignOfficerId}
                >
                  {assignSaving ? "Assigning..." : "Assign Officer"}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      {/* IMPORT GEOGRAPHICAL MASTER DATA MODAL */}
      {showImportModal && (
        <div
          className="admin-modal-overlay"
          role="dialog"
          aria-modal="true"
          onClick={() => setShowImportModal(false)}
        >
          <div className="admin-modal" onClick={(e) => e.stopPropagation()}>
            <div className="admin-modal__header">
              <h3>Import Geographical Master Data (LGD JSON / CSV)</h3>
              <button
                type="button"
                className="admin-modal__close-btn"
                onClick={() => setShowImportModal(false)}
              >
                <X size={18} />
              </button>
            </div>
            <form onSubmit={handleImportSubmit}>
              <div className="admin-modal__body">
                <p style={{ fontSize: "0.86rem", color: "var(--color-text-muted)", marginTop: 0 }}>
                  Safely imports new states and districts without duplicating existing records or
                  overwriting existing district codes.
                </p>

                <div className="admin-form-group" style={{ marginBottom: "14px" }}>
                  <label className="admin-form-label">Upload JSON or CSV File</label>
                  <input
                    type="file"
                    accept=".json,.csv"
                    className="admin-form-input"
                    onChange={(e) => setImportFile(e.target.files?.[0] || null)}
                  />
                </div>

                <div className="admin-form-group">
                  <label className="admin-form-label">
                    Or Paste CSV Rows (state_code,state_name,state_type,district_name,district_code,lgd_code,active)
                  </label>
                  <textarea
                    rows={5}
                    className="admin-form-input"
                    style={{ height: "auto", fontFamily: "monospace", fontSize: "0.82rem" }}
                    placeholder={"state_code,state_name,state_type,district_name,district_code,lgd_code,active\nKA,Karnataka,STATE,Udupi,KA-UDUP,,true"}
                    value={importCsvText}
                    onChange={(e) => setImportCsvText(e.target.value)}
                  />
                </div>

                {importSummary && (
                  <div
                    style={{
                      marginTop: "14px",
                      padding: "12px",
                      borderRadius: "8px",
                      background: "var(--color-surface-low)",
                      border: "1px solid var(--color-outline-variant)",
                      fontSize: "0.84rem",
                    }}
                  >
                    <strong>Import Summary</strong>
                    <div>
                      States/UTs: {importSummary.totalStates} (+{importSummary.statesCreated} created,{" "}
                      {importSummary.statesUpdated} updated)
                    </div>
                    <div>
                      Districts: {importSummary.totalDistricts} (+{importSummary.districtsCreated} created,{" "}
                      {importSummary.districtsUpdated} updated, {importSummary.districtsSkippedExisting} skipped)
                    </div>
                    {importSummary.warnings?.length > 0 && (
                      <div style={{ marginTop: "6px", color: "#b45309" }}>
                        Warnings: {importSummary.warnings.join(" | ")}
                      </div>
                    )}
                  </div>
                )}
              </div>
              <div className="admin-modal__footer">
                <button
                  type="button"
                  className="admin-dash-btn admin-dash-btn--outline"
                  onClick={() => setShowImportModal(false)}
                >
                  Close
                </button>
                <button
                  type="submit"
                  className="admin-dash-btn admin-dash-btn--primary"
                  disabled={importing}
                >
                  {importing ? "Importing..." : "Run Safe Import"}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}
    </div>
  );
}

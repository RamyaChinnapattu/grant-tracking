import api from "./api";

function cleanParams(params = {}) {
  const out = {};
  if (params.year !== undefined && params.year !== null && params.year !== "" && params.year !== "ALL") {
    out.year = Number(params.year);
  }
  if (params.viewMode) {
    out.viewMode = params.viewMode;
  }
  if (params.from) {
    out.from = params.from;
  }
  if (params.to) {
    out.to = params.to;
  }
  return out;
}

export function getAnalyticsOverview(params = {}) {
  return api.get("/admin/analytics/overview", { params: cleanParams(params) });
}

export function getBeneficiaryRegistrationAnalytics(params = {}) {
  return api.get("/admin/analytics/beneficiary-registrations", { params: cleanParams(params) });
}

export function getApplicationTrendAnalytics(params = {}) {
  return api.get("/admin/analytics/applications", { params: cleanParams(params) });
}

export function getApplicationStatusAnalytics(params = {}) {
  return api.get("/admin/analytics/application-status", { params: cleanParams(params) });
}

export function getSchemeAnalytics(params = {}) {
  return api.get("/admin/analytics/schemes", { params: cleanParams(params) });
}

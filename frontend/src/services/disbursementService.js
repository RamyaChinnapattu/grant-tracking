import api from "./api";

export async function createDisbursementPlan(planData) {
  return api.post("/disbursements/plans", planData);
}

export async function getDisbursementPlans(paged = false, page = 0, size = 20) {
  const params = paged ? { paged: true, page, size } : {};
  return api.get("/disbursements/plans", { params });
}

export async function getMyDisbursementPlans() {
  return api.get("/disbursements/plans/mine");
}

export async function deactivateDisbursementPlan(id) {
  return api.patch(`/disbursements/plans/${id}/deactivate`);
}

export async function getDisbursementPlanById(id) {
  return api.get(`/disbursements/plans/${id}`);
}

export async function getDisbursementPlanByApplicationId(applicationId) {
  return api.get(`/disbursements/plans/by-application/${applicationId}`);
}

export async function getEligibleApplications() {
  return api.get("/disbursements/eligible-applications");
}

export async function getAllMilestones() {
  return api.get("/disbursements/milestones");
}

export async function updateMilestoneProgress(milestoneId, progressData) {
  return api.patch(`/disbursements/milestones/${milestoneId}/progress`, progressData);
}

export async function getAllCompliances() {
  return api.get("/disbursements/compliances");
}

export async function getCompliancesByMilestone(milestoneId) {
  return api.get(`/disbursements/milestones/${milestoneId}/compliances`);
}

export async function downloadComplianceDocument(complianceId) {
  return api.get(`/disbursements/compliance/${complianceId}/document`, {
    responseType: "blob",
  });
}

export async function disburseInstallment(installmentId, disburseData) {
  return api.post(`/disbursements/installments/${installmentId}/disburse`, disburseData);
}

export async function getFundUtilization() {
  return api.get("/disbursements/fund-utilization");
}

export async function getRegionalAnalytics() {
  return api.get("/disbursements/regional-analytics");
}

export async function getReminderConfig() {
  return api.get("/disbursements/reminders/config");
}

export async function updateReminderConfig(configData) {
  return api.put("/disbursements/reminders/config", configData);
}

export async function amendDisbursementPlan(planId, amendData) {
  return api.put(`/disbursements/plans/${planId}/amend`, amendData);
}

export async function getFinanceDashboard() {
  return api.get("/disbursements/finance-dashboard");
}

export async function getReleaseBatches() {
  return api.get("/disbursements/batches");
}

export async function getReleaseBatchById(batchId) {
  return api.get(`/disbursements/batches/${batchId}`);
}

export async function createReleaseBatch(batchData) {
  return api.post("/disbursements/batches", batchData);
}

export async function submitReleaseBatch(batchId, decisionData = {}) {
  return api.post(`/disbursements/batches/${batchId}/submit`, decisionData);
}

export async function confirmReleaseBatch(batchId, decisionData) {
  return api.post(`/disbursements/batches/${batchId}/confirm`, decisionData);
}

export async function holdReleaseBatch(batchId, decisionData) {
  return api.post(`/disbursements/batches/${batchId}/hold`, decisionData);
}

export async function resumeReleaseBatch(batchId, decisionData = {}) {
  return api.post(`/disbursements/batches/${batchId}/resume`, decisionData);
}

export async function rejectReleaseBatch(batchId, decisionData) {
  return api.post(`/disbursements/batches/${batchId}/reject`, decisionData);
}

export async function getPlanDocuments(planId) {
  return api.get(`/disbursements/plans/${planId}/documents`);
}

export async function downloadPlanApplicationDocument(planId, documentId) {
  return api.get(`/disbursements/plans/${planId}/application-documents/${documentId}`, {
    responseType: "blob",
  });
}

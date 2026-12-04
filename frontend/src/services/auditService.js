import api from "./api";

export const getAuditLogs = () => {
  return api.get("/audit/logs");
};

export const getAdminEmailNotifications = () => {
  return api.get("/admin/email-notifications");
};

export const retryAdminEmailNotification = (logId) => {
  return api.post(`/admin/email-notifications/${logId}/retry`);
};

export const retryAllFailedEmails = () => {
  return api.post("/admin/email-notifications/retry-failed");
};

export const sendAdminTestEmail = (recipientEmail) => {
  return api.post("/admin/email-notifications/test", { recipientEmail });
};

export default {
  getAuditLogs,
  getAdminEmailNotifications,
  retryAdminEmailNotification,
  retryAllFailedEmails,
  sendAdminTestEmail,
};

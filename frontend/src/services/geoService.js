import api from "./api";

const GEO_URL = "/geo";

export const getStates = () => api.get(`${GEO_URL}/states`);

export const getDistrictsByState = (stateId) =>
  api.get(`${GEO_URL}/states/${stateId}/districts`);

export const getAdminStates = () => api.get(`${GEO_URL}/admin/states`);

export const getAdminDistricts = (params = {}) =>
  api.get(`${GEO_URL}/admin/districts`, { params });

export const createDistrict = (data) =>
  api.post(`${GEO_URL}/admin/districts`, data);

export const updateDistrict = (id, data) =>
  api.put(`${GEO_URL}/admin/districts/${id}`, data);

export const toggleDistrictStatus = (id, active) =>
  api.patch(`${GEO_URL}/admin/districts/${id}/status`, { active });

export const assignOfficerToDistrict = (districtId, officerId, officerLevel) =>
  api.post(`${GEO_URL}/admin/districts/${districtId}/officers`, {
    officerId,
    officerLevel,
  });

export const removeOfficerFromDistrict = (districtId, officerId, officerLevel) =>
  api.delete(`${GEO_URL}/admin/districts/${districtId}/officers/${officerId}`, {
    params: { officerLevel },
  });

export const importGeoJson = (payload) =>
  api.post(`${GEO_URL}/admin/import`, payload);

export const importGeoFile = (file) => {
  const formData = new FormData();
  formData.append("file", file);
  return api.post(`${GEO_URL}/admin/import-file`, formData, {
    headers: { "Content-Type": "multipart/form-data" },
  });
};

export const importGeoCsv = (csv) =>
  api.post(`${GEO_URL}/admin/import-csv`, { csv });

export const linkExistingGeoRecords = () =>
  api.post(`${GEO_URL}/admin/link-existing`);

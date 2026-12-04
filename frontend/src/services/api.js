import axios from "axios";
import { clearAuthSession, parseJwtPayload } from "../utils/authSession";

const API_BASE_URL =
  import.meta.env.VITE_API_BASE_URL || "http://localhost:8080/api";

const PUBLIC_AUTH_PATHS = ["/auth/login", "/auth/register"];
const PUBLIC_GEO_PATHS = ["/geo/states"];

const api = axios.create({
  baseURL: API_BASE_URL,
  headers: {
    "Content-Type": "application/json",
  },
});

function isPublicAuthRequest(url = "") {
  return PUBLIC_AUTH_PATHS.some((path) => url.includes(path));
}

function isPublicGeoRequest(url = "") {
  return PUBLIC_GEO_PATHS.some((path) => url.includes(path));
}

api.interceptors.request.use((config) => {
  const url = config.url || "";
  if (isPublicAuthRequest(url) || isPublicGeoRequest(url)) {
    if (config.headers && "Authorization" in config.headers) {
      delete config.headers.Authorization;
    }
    return config;
  }

  const token = localStorage.getItem("token");
  if (token) {
    const payload = parseJwtPayload(token);
    if (!payload) {
      clearAuthSession();
    } else {
      config.headers.Authorization = `Bearer ${token}`;
    }
  }

  return config;
});

let isRedirecting = false;

api.interceptors.response.use(
  (response) => {
    isRedirecting = false;
    return response;
  },
  (error) => {
    const status = error.response?.status;
    const currentPath = window.location.pathname;

    // Handle genuine HTTP 401 Unauthorized for expired or invalidated tokens
    if (status === 401) {
      const url = error.config?.url || "";
      const isPublicAuthPage =
        currentPath === "/login" || currentPath === "/register";

      if (!isPublicAuthRequest(url) && !isPublicAuthPage && !isRedirecting) {
        isRedirecting = true;
        clearAuthSession();
        window.location.href = "/login";
      }
    }

    return Promise.reject(error);
  }
);

export default api;

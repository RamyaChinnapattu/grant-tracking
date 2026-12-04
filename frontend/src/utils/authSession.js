const AUTH_STORAGE_KEYS = [
  "token",
  "userId",
  "fullName",
  "email",
  "role",
  "officerLevel",
  "jurisdictionState",
  "jurisdictionDistrict",
];

function decodeBase64Url(segment) {
  const normalized = segment.replace(/-/g, "+").replace(/_/g, "/");
  const padded = normalized.padEnd(normalized.length + ((4 - (normalized.length % 4)) % 4), "=");
  if (typeof atob === "function") {
    return atob(padded);
  }
  return Buffer.from(padded, "base64").toString("utf8");
}

export function parseJwtPayload(token) {
  if (!token || typeof token !== "string") return null;
  const parts = token.split(".");
  if (parts.length !== 3) return null;
  try {
    const json = decodeBase64Url(parts[1]);
    const payload = JSON.parse(json);
    if (!payload || typeof payload !== "object") return null;
    if (typeof payload.exp === "number" && payload.exp * 1000 <= Date.now()) {
      return null;
    }
    return payload;
  } catch {
    return null;
  }
}

export function clearAuthSession(storage = typeof localStorage !== "undefined" ? localStorage : null) {
  if (!storage) return;
  for (const key of AUTH_STORAGE_KEYS) {
    storage.removeItem(key);
  }
}

export function getDashboardHomePath(role, officerLevel = "") {
  const normalizedRole = String(role || "").trim().toUpperCase();
  const normalizedLevel = String(officerLevel || "").trim().toUpperCase();

  switch (normalizedRole) {
    case "ADMIN":
      return "/admin-dashboard";
    case "BENEFICIARY":
      return "/beneficiary-dashboard";
    case "OFFICER":
      if (normalizedLevel === "FIELD") return "/field-officer-dashboard";
      if (normalizedLevel === "DISTRICT") return "/district-officer-dashboard";
      if (normalizedLevel === "FINANCE") return "/finance-officer-dashboard";
      return "/officer-dashboard";
    default:
      return "/login";
  }
}

export function getAuthenticatedSession(
  storage = typeof localStorage !== "undefined" ? localStorage : null
) {
  if (!storage) return null;
  const token = storage.getItem("token");
  if (!token) return null;

  const payload = parseJwtPayload(token);
  const jwtRole = payload?.role ? String(payload.role).trim().toUpperCase() : "";
  const jwtOfficerLevel = payload?.officerLevel
    ? String(payload.officerLevel).trim().toUpperCase()
    : "";

  if (!jwtRole) {
    clearAuthSession(storage);
    return null;
  }

  const storedRole = (storage.getItem("role") || "").trim().toUpperCase();
  if (storedRole && storedRole !== jwtRole) {
    clearAuthSession(storage);
    return null;
  }

  if (jwtRole === "OFFICER") {
    const storedLevel = (storage.getItem("officerLevel") || "").trim().toUpperCase();
    if (storedLevel && jwtOfficerLevel && storedLevel !== jwtOfficerLevel) {
      clearAuthSession(storage);
      return null;
    }
  }

  return {
    token,
    role: jwtRole,
    officerLevel: jwtOfficerLevel,
  };
}

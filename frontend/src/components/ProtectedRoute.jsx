import { Navigate, Outlet } from "react-router-dom";
import { getAuthenticatedSession, getDashboardHomePath } from "../utils/authSession";

function ProtectedRoute({ allowedRoles, allowedOfficerLevels }) {
  const session = getAuthenticatedSession();

  if (!session) {
    return <Navigate to="/login" replace />;
  }

  if (allowedRoles && !allowedRoles.includes(session.role)) {
    return <Navigate to={getDashboardHomePath(session.role, session.officerLevel)} replace />;
  }

  if (
    allowedOfficerLevels &&
    session.role === "OFFICER" &&
    !allowedOfficerLevels.includes(session.officerLevel)
  ) {
    return <Navigate to={getDashboardHomePath(session.role, session.officerLevel)} replace />;
  }

  return <Outlet />;
}

export default ProtectedRoute;
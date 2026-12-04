import {
  BadgeCheck,
  BarChart3,
  Bell,
  CircleDollarSign,
  ClipboardList,
  FileBarChart2,
  FileClock,
  FilePlus2,
  FolderKanban,
  LayoutDashboard,
  MapPin,
  Settings2,
  UserRound,
  UsersRound,
} from "lucide-react";

const officerNavByLevel = {
  FIELD: [
    { label: "Dashboard", path: "/field-officer-dashboard", icon: LayoutDashboard, section: "Overview" },
    {
      label: "My Applications",
      path: "/officer/applications",
      icon: ClipboardList,
      section: "Review & Verification",
    },
    {
      label: "Review & Verification",
      path: "/officer/review-verification?tab=compliance",
      icon: BadgeCheck,
      section: "Review & Verification",
    },
    {
      label: "Expenditure Reports",
      path: "/officer/review-verification?tab=expenditure",
      icon: FileBarChart2,
      section: "Review & Verification",
    },
    {
      label: "Verification History",
      path: "/officer/history",
      icon: FileClock,
      section: "Review & Verification",
    },
    { label: "Notifications", path: "/officer/notifications", icon: Bell, section: "Account" },
    { label: "Profile", path: "/officer/profile", icon: UserRound, section: "Account" },
  ],
  DISTRICT: [
    { label: "Dashboard", path: "/district-officer-dashboard", icon: LayoutDashboard, section: "Overview" },
    {
      label: "District Review Queue",
      path: "/officer/applications",
      icon: ClipboardList,
      section: "Review & Verification",
    },
    {
      label: "Review & Verification",
      path: "/officer/review-verification?tab=compliance",
      icon: BadgeCheck,
      section: "Review & Verification",
    },
    {
      label: "Expenditure Reports",
      path: "/officer/review-verification?tab=expenditure",
      icon: FileBarChart2,
      section: "Review & Verification",
    },
    {
      label: "Verification History",
      path: "/officer/history",
      icon: FileClock,
      section: "Review & Verification",
    },
    { label: "Notifications", path: "/officer/notifications", icon: Bell, section: "Account" },
    { label: "Profile", path: "/officer/profile", icon: UserRound, section: "Account" },
  ],
  FINANCE: [
    { label: "Dashboard", path: "/finance-officer-dashboard", icon: LayoutDashboard, section: "Overview" },
    {
      label: "Finance Review Queue",
      path: "/officer/applications",
      icon: ClipboardList,
      section: "Review & Verification",
    },
    {
      label: "Expenditure Reports",
      path: "/officer/review-verification?tab=expenditure",
      icon: FileBarChart2,
      section: "Review & Verification",
    },
    {
      label: "Three-Stage Batch Releases",
      path: "/officer/review-verification?tab=releases",
      icon: CircleDollarSign,
      section: "Grants & Finance",
    },
    {
      label: "Verification History",
      path: "/officer/history",
      icon: FileClock,
      section: "Grants & Finance",
    },
    { label: "Notifications", path: "/officer/notifications", icon: Bell, section: "Account" },
    { label: "Profile", path: "/officer/profile", icon: UserRound, section: "Account" },
  ],
};

export const dashboardNavigation = {
  ADMIN: [
    { label: "Dashboard", path: "/admin-dashboard", icon: LayoutDashboard, section: "Overview" },
    { label: "Scheme Management", path: "/admin/schemes", icon: FolderKanban, section: "Programs & Users" },
    {
      label: "Beneficiary & Officer Management",
      path: "/admin/beneficiaries",
      icon: UsersRound,
      section: "Programs & Users",
    },
    {
      label: "District Master",
      path: "/admin/districts",
      icon: MapPin,
      section: "Programs & Users",
    },
    {
      label: "Applications & Verification",
      path: "/admin/applications",
      icon: ClipboardList,
      section: "Grants & Finance",
    },
    {
      label: "Grant Management",
      path: "/admin/grant-management",
      icon: CircleDollarSign,
      section: "Grants & Finance",
    },
    {
      label: "Analytics",
      path: "/admin/analytics",
      icon: BarChart3,
      section: "Grants & Finance",
    },
    { label: "Audit Logs", path: "/admin/audit-logs", icon: FileClock, section: "Governance" },
    { label: "Workflow Settings", path: "/admin/workflow-settings", icon: Settings2, section: "Governance" },
  ],
  BENEFICIARY: [
    {
      label: "Dashboard",
      path: "/beneficiary-dashboard",
      icon: LayoutDashboard,
      section: "Overview",
    },
    { label: "Browse Schemes", path: "/beneficiary/schemes", icon: FolderKanban, section: "Applications" },
    {
      label: "My Applications",
      path: "/beneficiary/applications",
      icon: ClipboardList,
      section: "Applications",
    },
    {
      label: "Apply for Grant",
      path: "/beneficiary/apply",
      icon: FilePlus2,
      section: "Applications",
    },
    { label: "My Grant", path: "/beneficiary/my-grant", icon: CircleDollarSign, section: "Grants & Finance" },
    { label: "My Profile", path: "/beneficiary/profile", icon: UserRound, section: "Account" },
    {
      label: "Notifications",
      path: "/beneficiary/notifications",
      icon: Bell,
      section: "Account",
    },
  ],
  OFFICER: officerNavByLevel.FIELD,
};

export function getRoleNavigation(role, officerLevel = "") {
  if (role === "OFFICER") {
    const normalizedLevel = (officerLevel || "").toUpperCase();
    return officerNavByLevel[normalizedLevel] || officerNavByLevel.FIELD;
  }
  return dashboardNavigation[role] || [];
}

export const roleLabels = {
  ADMIN: "Administrator",
  BENEFICIARY: "Beneficiary",
  OFFICER: "Officer",
};

export function getDisplayRoleLabel(role, officerLevel = "") {
  if (role === "OFFICER") {
    const level = (officerLevel || "").toUpperCase();
    if (level === "FIELD") return "Field Officer";
    if (level === "DISTRICT") return "District Officer";
    if (level === "FINANCE") return "Finance Officer";
  }
  return roleLabels[role] || "Portal";
}

export const dashboardHomePaths = {
  ADMIN: "/admin-dashboard",
  BENEFICIARY: "/beneficiary-dashboard",
  OFFICER: "/officer-dashboard",
};

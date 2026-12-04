import { useState } from "react";
import { useNavigate, Link } from "react-router-dom";
import api from "../services/api";
import { getDashboardHomePath } from "../utils/authSession";
import "../styles/Login.css";

const ROLE_OPTIONS = [
  { value: "ADMIN", label: "Administrator (ADMIN)" },
  { value: "BENEFICIARY", label: "Beneficiary (BENEFICIARY)" },
  { value: "FIELD_OFFICER", label: "Field Officer (FIELD_OFFICER)" },
  { value: "DISTRICT_OFFICER", label: "District Officer (DISTRICT_OFFICER)" },
  { value: "FINANCE_OFFICER", label: "Finance Officer (FINANCE_OFFICER)" },
];

function extractErrorMessage(err, fallback) {
  if (!err?.response) {
    return "Unable to reach the authentication server. Please verify the backend is running.";
  }
  const data = err.response.data;
  if (data?.errors && typeof data.errors === "object") {
    const firstFieldError = Object.values(data.errors)[0];
    if (firstFieldError) return String(firstFieldError);
  }
  return data?.message || data?.error || fallback;
}

function Login() {
  const navigate = useNavigate();

  const [formData, setFormData] = useState({
    role: "",
    email: "",
    password: "",
  });

  const [error, setError] = useState("");
  const [loading, setLoading] = useState(false);

  const handleChange = (e) => {
    setError("");
    setFormData({
      ...formData,
      [e.target.name]: e.target.value,
    });
  };

  const handleSubmit = async (e) => {
    e.preventDefault();
    setError("");

    const trimmedEmail = formData.email.trim();
    if (!trimmedEmail || !formData.password) {
      setError("Please enter your email address and password.");
      return;
    }

    setLoading(true);

    try {
      const payload = {
        email: trimmedEmail,
        password: formData.password,
      };
      if (formData.role) {
        payload.role = formData.role;
      }

      const response = await api.post("/auth/login", payload);
      const user = response.data;

      localStorage.setItem("token", user.token);
      localStorage.setItem("userId", user.userId);
      localStorage.setItem("fullName", user.fullName);
      localStorage.setItem("email", user.email);
      localStorage.setItem("role", user.role);
      if (user.officerLevel) {
        localStorage.setItem("officerLevel", user.officerLevel);
      } else {
        localStorage.removeItem("officerLevel");
      }
      if (user.jurisdictionState) {
        localStorage.setItem("jurisdictionState", user.jurisdictionState);
      } else {
        localStorage.removeItem("jurisdictionState");
      }
      if (user.jurisdictionDistrict) {
        localStorage.setItem("jurisdictionDistrict", user.jurisdictionDistrict);
      } else {
        localStorage.removeItem("jurisdictionDistrict");
      }

      // Always navigate based on the authoritative role returned from the backend database
      const targetPath = getDashboardHomePath(user.role, user.officerLevel);
      if (targetPath === "/login") {
        setError("Unknown user role returned by server.");
        return;
      }
      navigate(targetPath, { replace: true });
    } catch (err) {
      setError(
        extractErrorMessage(
          err,
          "Invalid email, password, or role selection. Please try again."
        )
      );
    } finally {
      setLoading(false);
    }
  };

  return (
    <div className="login-container">
      <Link to="/" className="auth-brand">
        <span className="auth-brand__mark" aria-hidden="true">G</span>
        <span>Grantora</span>
      </Link>
      <form className="login-form" onSubmit={handleSubmit}>
        <h1>Welcome back</h1>
        <p className="auth-subtitle">Sign in to your Grantora government grant portal</p>

        {error && <div className="error-message" role="alert">{error}</div>}

        <label htmlFor="login-role">Role (Optional — verified by account)</label>
        <select
          id="login-role"
          name="role"
          value={formData.role}
          onChange={handleChange}
        >
          <option value="">Auto-detect from my account</option>
          {ROLE_OPTIONS.map((option) => (
            <option key={option.value} value={option.value}>
              {option.label}
            </option>
          ))}
        </select>

        <label htmlFor="login-email">Email Address</label>
        <input
          id="login-email"
          type="email"
          name="email"
          placeholder="Enter your email address"
          value={formData.email}
          onChange={handleChange}
          required
        />

        <label htmlFor="login-password">Password</label>
        <input
          id="login-password"
          type="password"
          name="password"
          placeholder="Enter your password"
          value={formData.password}
          onChange={handleChange}
          required
        />

        <button type="submit" disabled={loading}>
          {loading ? "Signing in..." : "Sign In"}
        </button>

        <p>
          Don't have an account? <Link to="/register">Register</Link>
        </p>
      </form>
    </div>
  );
}

export default Login;

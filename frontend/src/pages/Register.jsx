import { useCallback, useEffect, useState } from "react";
import { Link, useNavigate } from "react-router-dom";
import api from "../services/api";
import { getDistrictsByState, getStates } from "../services/geoService";
import "../styles/Login.css";

function extractRegisterError(err) {
  if (!err?.response) {
    return "Unable to reach the registration server. Please verify the backend is running.";
  }
  const data = err.response.data;
  if (data?.errors && typeof data.errors === "object") {
    const firstFieldError = Object.values(data.errors)[0];
    if (firstFieldError) return String(firstFieldError);
  }
  return data?.message || data?.error || "Registration failed. Please check your details.";
}

function Register() {
  const navigate = useNavigate();

  const [formData, setFormData] = useState({
    fullName: "",
    email: "",
    phone: "",
    password: "",
    stateId: "",
    districtId: "",
  });

  const [states, setStates] = useState([]);
  const [districts, setDistricts] = useState([]);
  const [loadingStates, setLoadingStates] = useState(true);
  const [loadingDistricts, setLoadingDistricts] = useState(false);
  const [geoLoadError, setGeoLoadError] = useState(false);

  const [error, setError] = useState("");
  const [success, setSuccess] = useState("");
  const [loading, setLoading] = useState(false);

  const loadStates = useCallback(async () => {
    try {
      setLoadingStates(true);
      setGeoLoadError(false);
      const res = await getStates();
      setStates(Array.isArray(res.data) ? res.data : []);
    } catch {
      setGeoLoadError(true);
      setError("Unable to load states directory. Please ensure the backend server is running and retry.");
    } finally {
      setLoadingStates(false);
    }
  }, []);

  useEffect(() => {
    loadStates();
  }, [loadStates]);

  const handleStateChange = async (e) => {
    const selectedStateId = e.target.value;
    setError("");
    setFormData((prev) => ({
      ...prev,
      stateId: selectedStateId,
      districtId: "",
    }));
    setDistricts([]);

    if (!selectedStateId) {
      return;
    }

    try {
      setLoadingDistricts(true);
      const res = await getDistrictsByState(selectedStateId);
      setDistricts(Array.isArray(res.data) ? res.data : []);
    } catch {
      setError("Unable to load districts for the selected state.");
    } finally {
      setLoadingDistricts(false);
    }
  };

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
    setSuccess("");

    const trimmedName = formData.fullName.trim();
    const trimmedEmail = formData.email.trim();
    const trimmedPhone = formData.phone.trim();

    if (trimmedName.length < 2 || trimmedName.length > 100) {
      setError("Full name must be between 2 and 100 characters.");
      return;
    }
    if (!trimmedEmail) {
      setError("Email address is required.");
      return;
    }
    if (trimmedPhone && !/^[0-9+()\-\s]{7,15}$/.test(trimmedPhone)) {
      setError("Phone number must be 7 to 15 characters (digits, +, -, (), spaces).");
      return;
    }
    if (formData.password.length < 8) {
      setError("Password must be at least 8 characters long.");
      return;
    }
    if (!formData.stateId || !formData.districtId) {
      setError("Please select your State/UT and District.");
      return;
    }

    setLoading(true);

    try {
      await api.post("/auth/register", {
        fullName: trimmedName,
        email: trimmedEmail,
        phone: trimmedPhone,
        password: formData.password,
        stateId: Number(formData.stateId),
        districtId: Number(formData.districtId),
      });

      setSuccess("Registration successful! Redirecting to login...");

      setTimeout(() => {
        navigate("/login");
      }, 1200);
    } catch (err) {
      setError(extractRegisterError(err));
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
        <h1>Create Account</h1>
        <p className="auth-subtitle">Register for a Grantora beneficiary account</p>

        {error && (
          <div className="error-message" role="alert">
            {error}
            {geoLoadError && (
              <button
                type="button"
                onClick={loadStates}
                style={{
                  marginLeft: "8px",
                  textDecoration: "underline",
                  background: "none",
                  border: "none",
                  color: "inherit",
                  cursor: "pointer",
                  fontWeight: 600,
                }}
              >
                Retry
              </button>
            )}
          </div>
        )}
        {success && <div className="success-message" role="status">{success}</div>}

        <label htmlFor="reg-fullName">Full Name</label>
        <input
          id="reg-fullName"
          type="text"
          name="fullName"
          placeholder="Enter your full name"
          value={formData.fullName}
          onChange={handleChange}
          minLength={2}
          required
        />

        <label htmlFor="reg-email">Email</label>
        <input
          id="reg-email"
          type="email"
          name="email"
          placeholder="Enter your email"
          value={formData.email}
          onChange={handleChange}
          required
        />

        <label htmlFor="reg-phone">Phone</label>
        <input
          id="reg-phone"
          type="tel"
          name="phone"
          placeholder="Enter your phone number"
          value={formData.phone}
          onChange={handleChange}
          required
        />

        <label htmlFor="reg-state">State / Union Territory</label>
        <select
          id="reg-state"
          name="stateId"
          value={formData.stateId}
          onChange={handleStateChange}
          disabled={loadingStates}
          required
        >
          <option value="">
            {loadingStates ? "Loading states..." : "Select State / Union Territory"}
          </option>
          {states.map((state) => (
            <option key={state.id} value={state.id}>
              {state.name} ({state.code})
            </option>
          ))}
        </select>

        <label htmlFor="reg-district">District</label>
        <select
          id="reg-district"
          name="districtId"
          value={formData.districtId}
          onChange={handleChange}
          disabled={!formData.stateId || loadingDistricts}
          required
        >
          <option value="">
            {!formData.stateId
              ? "Select a state first"
              : loadingDistricts
                ? "Loading districts..."
                : "Select District"}
          </option>
          {districts.map((district) => (
            <option key={district.id} value={district.id}>
              {district.name} ({district.code})
            </option>
          ))}
        </select>

        <label htmlFor="reg-password">Password</label>
        <input
          id="reg-password"
          type="password"
          name="password"
          placeholder="Create a password (min 8 characters)"
          value={formData.password}
          onChange={handleChange}
          minLength={8}
          required
        />

        <button type="submit" disabled={loading}>
          {loading ? "Registering..." : "Register"}
        </button>

        <p>
          Already have an account? <Link to="/login">Login</Link>
        </p>
      </form>
    </div>
  );
}

export default Register;

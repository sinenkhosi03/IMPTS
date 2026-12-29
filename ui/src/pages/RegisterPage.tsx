import { Eye, EyeOff, LockKeyhole, Mail, UserRound } from "lucide-react";
import { type FormEvent, useEffect, useState } from "react";
import { Link, useNavigate } from "react-router-dom";
import { useAuth } from "../context/AuthContext";
import { errorMessage } from "../services/api";
import "./RegisterPage.css";

export default function RegisterPage() {
  const navigate = useNavigate();
  const { user, register } = useAuth();
  const [showPassword, setShowPassword] = useState(false);
  const [showConfirmPassword, setShowConfirmPassword] = useState(false);
  const [error, setError] = useState("");
  const [submitting, setSubmitting] = useState(false);

  useEffect(() => {
    if (user) {
      navigate("/today", { replace: true });
    }
  }, [user, navigate]);

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();

    const form = new FormData(event.currentTarget);
    const fullName = String(form.get("fullName") ?? "");
    const email = String(form.get("email") ?? "");
    const password = String(form.get("password") ?? "");
    const confirmPassword = String(form.get("confirmPassword") ?? "");

    if (password !== confirmPassword) {
      setError("The two passwords don't match. Please type the same password in both boxes.");
      return;
    }

    try {
      setError("");
      setSubmitting(true);
      await register(fullName, email, password);
      // The new account is not signed in — send them to sign in with it.
      navigate("/login", { replace: true, state: { registeredEmail: email.trim() } });
    } catch (err) {
      setError(errorMessage(err, "We couldn't create your account. Please try again."));
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <main className="register-page">
      <section className="register-visual">
        <div className="register-visual-shade" />

        <Link to="/" className="register-brand">
          <div className="register-mark">
            <span />
            <span />
          </div>
          <div>
            <strong>IMTPS</strong>
            <small>Intelligent Task Prioritisation System</small>
          </div>
        </Link>

        <div className="register-message">
          <span>Start with balance</span>
          <h1>Build a routine around the life you actually live.</h1>
          <p>
            Bring your academic work, family time, health and leisure into one
            plan, then let IMTPS help you decide what deserves attention next.
          </p>
        </div>

        <p className="register-quote">
          Plan smarter. Prioritise better. Live a more balanced life.
        </p>
      </section>

      <section className="register-panel">
        <div className="register-form-wrap">
          <div className="register-heading">
            <span className="register-kicker">Join IMTPS</span>
            <h2>Create your account.</h2>
            <p>A few details and you're ready to start planning.</p>
          </div>

          <form className="register-form" onSubmit={handleSubmit}>
            <label className="register-field">
              <span>Full name</span>
              <div className="register-input-wrap">
                <UserRound size={18} />
                <input
                  type="text"
                  name="fullName"
                  placeholder="e.g. Lawrence Mavimbela"
                  autoComplete="name"
                  required
                />
              </div>
            </label>

            <label className="register-field">
              <span>Email</span>
              <div className="register-input-wrap">
                <Mail size={18} />
                <input
                  type="email"
                  name="email"
                  placeholder="you@uct.ac.za"
                  autoComplete="email"
                  required
                />
              </div>
            </label>

            <label className="register-field">
              <span>Password</span>
              <div className="register-input-wrap">
                <LockKeyhole size={18} />
                <input
                  type={showPassword ? "text" : "password"}
                  name="password"
                  placeholder="Create a password"
                  autoComplete="new-password"
                  minLength={6}
                  required
                />
                <button
                  type="button"
                  className="register-password-toggle"
                  onClick={() => setShowPassword((current) => !current)}
                  aria-label={showPassword ? "Hide password" : "Show password"}
                >
                  {showPassword ? <EyeOff size={18} /> : <Eye size={18} />}
                </button>
              </div>
            </label>

            <label className="register-field">
              <span>Confirm password</span>
              <div className="register-input-wrap">
                <LockKeyhole size={18} />
                <input
                  type={showConfirmPassword ? "text" : "password"}
                  name="confirmPassword"
                  placeholder="Enter your password again"
                  autoComplete="new-password"
                  minLength={6}
                  required
                />
                <button
                  type="button"
                  className="register-password-toggle"
                  onClick={() => setShowConfirmPassword((current) => !current)}
                  aria-label={showConfirmPassword ? "Hide password" : "Show password"}
                >
                  {showConfirmPassword ? <EyeOff size={18} /> : <Eye size={18} />}
                </button>
              </div>
            </label>

            {error && <p className="register-error" role="alert">{error}</p>}

            <button className="register-submit" type="submit" disabled={submitting}>
              {submitting ? "Creating account…" : "Create Account"}
            </button>
          </form>

          <p className="register-signin">
            Already have an account? <Link to="/login">Sign in</Link>
          </p>

          <p className="register-note">
            Your tasks, notes and preferences stay connected to your account.
          </p>
        </div>
      </section>
    </main>
  );
}

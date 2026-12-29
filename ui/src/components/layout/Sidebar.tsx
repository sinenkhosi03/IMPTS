import {
  BarChart3,
  CalendarDays,
  Crosshair,
  FileText,
  LayoutDashboard,
  BookOpen,
  ListTodo,
  LogOut,
  Settings,
} from "lucide-react";
import { NavLink, useNavigate } from "react-router-dom";
import { useAuth } from "../../context/AuthContext";
import { useFocusSession } from "../../state/FocusSessionContext";
import "./Sidebar.css";

const items = [
  { to: "/today", label: "Today", icon: LayoutDashboard },
  { to: "/tasks", label: "Tasks", icon: ListTodo },
  { to: "/schedule", label: "Schedule", icon: CalendarDays },
  { to: "/focus", label: "Focus", icon: Crosshair },
  { to: "/notes", label: "Notes", icon: FileText },
  { to: "/insights", label: "Insights", icon: BarChart3 },
  { to: "/strategies", label: "About Strategies", icon: BookOpen },
  { to: "/settings", label: "Settings", icon: Settings },
];

/** Turns "Lawrence Mavimbela" into "LM"; falls back to the first two letters of the email. */
function initialsFor(fullName: string, email: string) {
  const fromName = fullName
    .trim()
    .split(/\s+/)
    .filter(Boolean)
    .map((part) => part[0])
    .join("")
    .slice(0, 2)
    .toUpperCase();

  return fromName || email.slice(0, 2).toUpperCase();
}

export default function Sidebar() {
  const navigate = useNavigate();
  const { user, logout } = useAuth();
  const focus = useFocusSession();
  const focusBadge = focus.task
    ? `${String(Math.floor(focus.secondsLeft / 60)).padStart(2, "0")}:${String(focus.secondsLeft % 60).padStart(2, "0")}`
    : null;

  function handleSignOut() {
    logout();
    navigate("/login");
  }

  return (
    <aside className="sidebar">
      <div className="sidebar-brand">
        <div className="sidebar-mark"><span /><span /></div>
        <div className="sidebar-brand-copy">
          <strong>IMTPS</strong>
          <small>Plan smarter</small>
        </div>
      </div>

      <nav className="sidebar-nav">
        {items.map(({ to, label, icon: Icon }) => (
          <NavLink
            key={to}
            to={to}
            className={({ isActive }) =>
              `sidebar-link ${isActive ? "active" : ""}`
            }
          >
            <Icon size={19} />
            <span>{label}</span>
            {to === "/focus" && focusBadge && (
              <small
                className={`sidebar-focus-badge ${focus.running ? "running" : ""}`}
                title={focus.running ? "Focus session running" : "Focus session paused"}
              >
                {focusBadge}
              </small>
            )}
          </NavLink>
        ))}
      </nav>

      <div className="sidebar-user">
        <div className="sidebar-avatar">
          {user ? initialsFor(user.fullName, user.email) : "?"}
        </div>
        <div className="sidebar-user-copy">
          <strong>{user?.fullName ?? "Signed out"}</strong>
          <small>{user?.email ?? ""}</small>
        </div>
        <button
          className="sidebar-logout"
          onClick={handleSignOut}
          aria-label="Sign out"
        >
          <LogOut size={17} />
        </button>
      </div>
    </aside>
  );
}

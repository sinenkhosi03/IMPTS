import {
  Bell,
  CalendarClock,
  Check,
  ChevronRight,
  Lock,
  Moon,
  Palette,
  Save,
  Sun,
  UserRound,
} from "lucide-react";
import { type FormEvent, useEffect, useRef, useState } from "react";
import { useNavigate } from "react-router-dom";
import { useAuth } from "../context/AuthContext";
import {
  accountApi,
  errorMessage,
  type FocusLeaveBehaviour,
  type LongTaskMode,
  type Settings,
} from "../services/api";
import { applyCategoryColors, useAppData } from "../state/AppDataContext";
import "./SettingsPage.css";

type Theme = "light" | "dark";
type SettingsSection = "profile" | "scheduling" | "appearance" | "notifications" | "account";

/** Editable copy of the server-side planning settings. */
type PlanningDraft = {
  strategyId: string;
  focusCategory: string;
  dayStart: string;
  dayEnd: string;
  /** "" means "start from now". */
  scheduleStart: string;
  longTaskMode: LongTaskMode;
  focusOnLeave: FocusLeaveBehaviour;
  categoryColors: Record<string, string>;
};

/** The app's original palette, used by "Reset colours". */
const DEFAULT_COLORS: Record<string, string> = {
  ACADEMIC: "#648cff",
  FAMILY: "#ef8b57",
  HEALTH: "#2cc5a4",
  LEISURE: "#9a72f5",
};

const themes: { id: Theme; label: string; icon: typeof Sun }[] = [
  { id: "light", label: "Light", icon: Sun },
  { id: "dark", label: "Dark", icon: Moon },
];

function titleCase(value: string) {
  return value.charAt(0) + value.slice(1).toLowerCase();
}

function toDraft(settings: Settings): PlanningDraft {
  return {
    strategyId: settings.strategyId,
    focusCategory: settings.focusCategory,
    dayStart: settings.dayStart.slice(0, 5),
    dayEnd: settings.dayEnd.slice(0, 5),
    scheduleStart: settings.scheduleStart ? settings.scheduleStart.slice(0, 16) : "",
    longTaskMode: settings.longTaskMode,
    focusOnLeave: settings.focusOnLeave,
    categoryColors: { ...settings.categoryColors },
  };
}

function sameDraft(a: PlanningDraft, b: PlanningDraft) {
  return JSON.stringify(a) === JSON.stringify(b);
}

export default function SettingsPage() {
  const { strategies, meta, settings, saveSettings, loading, error } = useAppData();
  const { user, logout, updateUser } = useAuth();
  const navigate = useNavigate();

  const [activeSection, setActiveSection] = useState<SettingsSection>("profile");
  const [theme, setTheme] = useState<Theme>(
    () => (localStorage.getItem("impts-theme") as Theme) || "dark",
  );

  // Planning + availability (saved to the server with the header button).
  const [draft, setDraft] = useState<PlanningDraft | null>(null);
  const [saving, setSaving] = useState(false);
  const [saved, setSaved] = useState(false);
  const [saveError, setSaveError] = useState("");

  // Account forms (each saves on its own).
  const [nameStatus, setNameStatus] = useState<{ error?: string; ok?: string }>({});
  const [savingName, setSavingName] = useState(false);
  const [passwordStatus, setPasswordStatus] = useState<{ error?: string; ok?: string }>({});
  const [savingPassword, setSavingPassword] = useState(false);

  // Seed the draft once the server settings arrive (and after each save).
  useEffect(() => {
    if (settings) setDraft(toDraft(settings));
  }, [settings]);

  const savedColorsRef = useRef<Record<string, string> | undefined>(settings?.categoryColors);
  useEffect(() => {
    savedColorsRef.current = settings?.categoryColors;
  }, [settings?.categoryColors]);

  // Preview colour choices live; put the saved ones back if the page is left unsaved.
  useEffect(() => {
    if (draft) applyCategoryColors(draft.categoryColors);
  }, [draft]);
  useEffect(() => () => applyCategoryColors(savedColorsRef.current), []);

  useEffect(() => {
    document.documentElement.dataset.theme = theme;
    localStorage.setItem("impts-theme", theme);
  }, [theme]);

  const planningChanged = Boolean(draft && settings && !sameDraft(draft, toDraft(settings)));
  const selectedStrategy = strategies.find((item) => item.id === draft?.strategyId);

  function updateDraft(changes: Partial<PlanningDraft>) {
    setSaved(false);
    setDraft((current) => (current ? { ...current, ...changes } : current));
  }

  function handleSignOut() {
    logout();
    navigate("/login");
  }

  async function saveAll() {
    if (draft && planningChanged) {
      if (draft.dayStart >= draft.dayEnd) {
        setSaveError("Your available hours must start before they end (e.g. 08:00 to 20:00).");
        setActiveSection("scheduling");
        return;
      }

      try {
        setSaveError("");
        setSaving(true);
        // The server rebuilds the schedule with these settings.
        await saveSettings({
          strategyId: draft.strategyId,
          focusCategory: draft.focusCategory,
          dayStart: draft.dayStart,
          dayEnd: draft.dayEnd,
          scheduleStart: draft.scheduleStart || null,
          longTaskMode: draft.longTaskMode,
          focusOnLeave: draft.focusOnLeave,
          categoryColors: draft.categoryColors,
        });
      } catch (err) {
        setSaveError(errorMessage(err, "We couldn't save your settings. Please try again."));
        return;
      } finally {
        setSaving(false);
      }
    }

    setSaved(true);
    window.setTimeout(() => setSaved(false), 1800);
  }

  async function changeName(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const fullName = String(new FormData(event.currentTarget).get("fullName") ?? "");

    try {
      setNameStatus({});
      setSavingName(true);
      const updated = await accountApi.updateName(fullName);
      updateUser(updated);
      setNameStatus({ ok: "Your name has been updated." });
    } catch (err) {
      setNameStatus({ error: errorMessage(err, "We couldn't update your name. Please try again.") });
    } finally {
      setSavingName(false);
    }
  }

  async function changePassword(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const formElement = event.currentTarget;
    const form = new FormData(formElement);
    const currentPassword = String(form.get("currentPassword") ?? "");
    const newPassword = String(form.get("newPassword") ?? "");
    const confirmPassword = String(form.get("confirmPassword") ?? "");

    if (newPassword !== confirmPassword) {
      setPasswordStatus({ error: "The new passwords don't match. Please type the same password in both boxes." });
      return;
    }

    try {
      setPasswordStatus({});
      setSavingPassword(true);
      await accountApi.changePassword(currentPassword, newPassword);
      formElement.reset();
      setPasswordStatus({ ok: "Your password has been changed. Use it next time you sign in." });
    } catch (err) {
      setPasswordStatus({ error: errorMessage(err, "We couldn't change your password. Please try again.") });
    } finally {
      setSavingPassword(false);
    }
  }

  const navItems: { id: SettingsSection; label: string; icon: typeof Sun }[] = [
    { id: "profile", label: "Profile", icon: UserRound },
    { id: "scheduling", label: "Scheduling", icon: CalendarClock },
    { id: "appearance", label: "Appearance", icon: Palette },
    { id: "notifications", label: "Notifications", icon: Bell },
    { id: "account", label: "Account", icon: Lock },
  ];

  return (
    <div className="settings-page">
      <header className="settings-header">
        <div>
          <span className="settings-eyebrow">Make IMTPS yours</span>
          <h1>Settings</h1>
          <p>Manage your profile, availability and planning preferences.</p>
        </div>
        <button className="settings-save" onClick={saveAll} disabled={saving || !draft}>
          {saved ? <Check size={17} /> : <Save size={17} />}
          {saving ? "Saving..." : saved ? "Saved" : "Save changes"}
        </button>
      </header>

      {(saveError || error) && (
        <p className="settings-message error" role="alert">{saveError || error}</p>
      )}

      <div className="settings-layout">
        <aside className="settings-nav">
          {navItems.map(({ id, label, icon: Icon }) => (
            <button
              key={id}
              className={activeSection === id ? "active" : ""}
              onClick={() => setActiveSection(id)}
            >
              <Icon size={17} />{label}<ChevronRight size={15} />
            </button>
          ))}
        </aside>

        <main className="settings-content">
          {activeSection === "profile" && (
            <>
              <section className="settings-card">
                <div className="settings-card-heading">
                  <div>
                    <span>Profile</span>
                    <h2>Your details</h2>
                  </div>
                  <UserRound size={20} />
                </div>

                <div className="profile-row">
                  <div className="profile-avatar">
                    {user ? user.fullName.charAt(0).toUpperCase() : "?"}
                  </div>
                  <div>
                    <strong>{user?.fullName ?? "Not signed in"}</strong>
                    <span>{user?.email ?? "Sign in to see your profile."}</span>
                  </div>
                </div>

                <form className="settings-form-grid settings-inline-form" onSubmit={changeName}>
                  <label>
                    <span>Display name</span>
                    <input
                      name="fullName"
                      key={user?.fullName}
                      defaultValue={user?.fullName ?? ""}
                      autoComplete="name"
                      required
                    />
                  </label>
                  <button className="settings-secondary" type="submit" disabled={savingName}>
                    {savingName ? "Saving..." : "Update name"}
                  </button>
                </form>
                {nameStatus.error && <p className="settings-message error" role="alert">{nameStatus.error}</p>}
                {nameStatus.ok && <p className="settings-message ok" role="status">{nameStatus.ok}</p>}
              </section>

              <section className="settings-card">
                <div className="settings-card-heading">
                  <div>
                    <span>Planning</span>
                    <h2>Default preferences</h2>
                  </div>
                </div>

                <div className="settings-form-grid">
                  <label>
                    <span>Scheduling strategy</span>
                    <select
                      value={draft?.strategyId ?? ""}
                      disabled={loading || !draft}
                      onChange={(event) => updateDraft({ strategyId: event.target.value })}
                    >
                      {strategies.map(({ id, name }) => (
                        <option key={id} value={id}>
                          {name}
                        </option>
                      ))}
                    </select>
                  </label>
                  <label>
                    <span>Focus category</span>
                    <select
                      value={draft?.focusCategory ?? ""}
                      disabled={loading || !draft || !selectedStrategy?.usesFocusCategory}
                      onChange={(event) => updateDraft({ focusCategory: event.target.value })}
                    >
                      {(meta?.categories ?? []).map((category) => (
                        <option key={category} value={category}>
                          {titleCase(category)}
                        </option>
                      ))}
                    </select>
                    {selectedStrategy && !selectedStrategy.usesFocusCategory && (
                      <small>{selectedStrategy.name} doesn't use a focus category.</small>
                    )}
                  </label>
                  <label>
                    <span>When you leave Focus mid-session</span>
                    <select
                      value={draft?.focusOnLeave ?? "pause"}
                      disabled={!draft}
                      onChange={(event) => updateDraft({ focusOnLeave: event.target.value as FocusLeaveBehaviour })}
                    >
                      <option value="pause">Pause the timer</option>
                      <option value="keep">Keep the timer running</option>
                    </select>
                    <small>Either way, your session is still there when you come back.</small>
                  </label>
                </div>
                <p className="settings-hint">
                  Saving a new strategy or focus category rebuilds your schedule.
                </p>
              </section>
            </>
          )}

          {activeSection === "scheduling" && (
            <section className="settings-card">
              <div className="settings-card-heading">
                <div>
                  <span>Scheduling</span>
                  <h2>Availability</h2>
                </div>
                <CalendarClock size={20} />
              </div>

              <div className="settings-form-grid">
                <label>
                  <span>Available from</span>
                  <input
                    type="time"
                    value={draft?.dayStart ?? ""}
                    disabled={!draft}
                    onChange={(event) => updateDraft({ dayStart: event.target.value })}
                    required
                  />
                </label>
                <label>
                  <span>Available until</span>
                  <input
                    type="time"
                    value={draft?.dayEnd ?? ""}
                    disabled={!draft}
                    onChange={(event) => updateDraft({ dayEnd: event.target.value })}
                    required
                  />
                </label>
                <label className="settings-span-2">
                  <span>Tasks longer than your available hours in a day</span>
                  <select
                    value={draft?.longTaskMode ?? "split"}
                    disabled={!draft}
                    onChange={(event) => updateDraft({ longTaskMode: event.target.value as LongTaskMode })}
                  >
                    <option value="split">Split them across days</option>
                    <option value="limit">Don't allow them (limit tasks to one day)</option>
                  </select>
                  <small>
                    {draft?.longTaskMode === "limit"
                      ? "A task can't be longer than your available hours. Tasks you add to a specific day on the Schedule page are the exception."
                      : "A long task is scheduled in parts, filling your available hours each day until it's done."}
                  </small>
                </label>
                <label className="settings-span-2">
                  <span>Start scheduling from</span>
                  <div className="settings-input-row">
                    <input
                      type="datetime-local"
                      value={draft?.scheduleStart ?? ""}
                      disabled={!draft}
                      onChange={(event) => updateDraft({ scheduleStart: event.target.value })}
                    />
                    <button
                      type="button"
                      className="settings-secondary"
                      disabled={!draft?.scheduleStart}
                      onClick={() => updateDraft({ scheduleStart: "" })}
                    >
                      Use "now"
                    </button>
                  </div>
                  <small>
                    {draft?.scheduleStart
                      ? "Tasks won't be placed before this moment. Once it has passed, scheduling starts from the current time."
                      : "Tasks are scheduled from the current time whenever your plan is rebuilt."}
                  </small>
                </label>
              </div>
              <p className="settings-hint">
                Tasks are only placed inside your available hours each day. Saving
                these settings rebuilds your schedule.
              </p>
            </section>
          )}

          {activeSection === "appearance" && (
            <section className="settings-card">
              <div className="settings-card-heading">
                <div>
                  <span>Appearance</span>
                  <h2>Choose your theme</h2>
                </div>
                <Palette size={20} />
              </div>

              <div className="theme-options">
                {themes.map(({ id, label, icon: Icon }) => (
                  <button
                    key={id}
                    className={theme === id ? "active" : ""}
                    onClick={() => setTheme(id)}
                  >
                    <span><Icon size={21} /></span>
                    <strong>{label}</strong>
                    <small>
                      {id === "light" && "Bright and clean"}
                      {id === "dark" && "Easy on the eyes"}
                    </small>
                    {theme === id && <Check className="theme-check" size={16} />}
                  </button>
                ))}
              </div>
            </section>
          )}

          {activeSection === "appearance" && draft && (
            <section className="settings-card">
              <div className="settings-card-heading">
                <div>
                  <span>Categories</span>
                  <h2>Category colours</h2>
                </div>
                <button
                  type="button"
                  className="settings-secondary"
                  onClick={() => updateDraft({ categoryColors: { ...DEFAULT_COLORS } })}
                >
                  Reset colours
                </button>
              </div>

              <div className="category-color-grid">
                {(meta?.categories ?? Object.keys(draft.categoryColors)).map((category) => (
                  <label key={category} className="category-color-option">
                    <input
                      type="color"
                      value={draft.categoryColors[category] ?? DEFAULT_COLORS[category] ?? "#648cff"}
                      onChange={(event) =>
                        updateDraft({
                          categoryColors: { ...draft.categoryColors, [category]: event.target.value },
                        })
                      }
                      aria-label={`Colour for ${titleCase(category)}`}
                    />
                    <span>{titleCase(category)}</span>
                    <small>{(draft.categoryColors[category] ?? "").toUpperCase()}</small>
                  </label>
                ))}
              </div>
              <p className="settings-hint">
                Used for tasks, your schedule and insights. Changes preview straight away — press Save changes to keep them.
              </p>
            </section>
          )}

          {activeSection === "notifications" && (
            <section className="settings-card compact-settings">
              <div>
                <strong>Daily planning reminder</strong>
                <span>Remind me to review my plan at the start of the day.</span>
              </div>
              <label className="settings-switch">
                <input type="checkbox" defaultChecked />
                <span />
              </label>
            </section>
          )}

          {activeSection === "account" && (
            <>
              <section className="settings-card">
                <div className="settings-card-heading">
                  <div>
                    <span>Account</span>
                    <h2>Change password</h2>
                  </div>
                  <Lock size={20} />
                </div>

                <form className="settings-form-grid" onSubmit={changePassword}>
                  <label className="settings-span-2">
                    <span>Current password</span>
                    <input name="currentPassword" type="password" autoComplete="current-password" required />
                  </label>
                  <label>
                    <span>New password</span>
                    <input name="newPassword" type="password" autoComplete="new-password" minLength={6} required />
                  </label>
                  <label>
                    <span>Confirm new password</span>
                    <input name="confirmPassword" type="password" autoComplete="new-password" minLength={6} required />
                  </label>
                  <div className="settings-span-2">
                    <button className="settings-secondary" type="submit" disabled={savingPassword}>
                      {savingPassword ? "Changing..." : "Change password"}
                    </button>
                  </div>
                </form>
                {passwordStatus.error && (
                  <p className="settings-message error" role="alert">{passwordStatus.error}</p>
                )}
                {passwordStatus.ok && (
                  <p className="settings-message ok" role="status">{passwordStatus.ok}</p>
                )}
              </section>

              <section className="settings-card">
                <div className="profile-row">
                  <div>
                    <strong>Sign out</strong>
                    <span>End your session on this device.</span>
                  </div>
                  <button className="settings-save" onClick={handleSignOut}>
                    Sign out
                  </button>
                </div>
              </section>
            </>
          )}
        </main>
      </div>
    </div>
  );
}

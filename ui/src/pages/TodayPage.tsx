import {
  ArrowRight,
  CalendarClock,
  Clock3,
  Crosshair,
  GraduationCap,
  ListChecks,
} from "lucide-react";
import { useEffect, useState } from "react";
import { useNavigate } from "react-router-dom";
import TaskFormModal from "../components/tasks/TaskFormModal";
import { useAuth } from "../context/AuthContext";
import { errorMessage, scheduleApi, toDateKey, type ScheduledItem } from "../services/api";
import { useAppData } from "../state/AppDataContext";
import "./TodayPage.css";

function displayTime(value: string) {
  const timePart = value.includes("T") ? value.split("T")[1] : value;
  return timePart.slice(0, 5);
}

function displayCategory(value: string) {
  return value.charAt(0).toUpperCase() + value.slice(1).toLowerCase();
}

/** "Good morning" before 12:00, "Good afternoon" until 17:00, then "Good evening". */
function greetingFor(date: Date) {
  const hour = date.getHours();
  if (hour < 12) return "Good morning";
  if (hour < 17) return "Good afternoon";
  return "Good evening";
}

/**
 * Today's plan is read from the user's saved schedule (filtered to today), so it
 * always matches the Schedule page. Completed tasks are no longer on the
 * schedule; progress counts them from their completion time instead.
 */
export default function TodayPage() {
  const navigate = useNavigate();
  const {
    tasks,
    meta,
    selection,
    selectedStrategy,
    setFocusCategory,
    scheduleVersion,
    loading: appLoading,
    error: appError,
  } = useAppData();

  const [showFocusPicker, setShowFocusPicker] = useState(false);
  const [showAddTask, setShowAddTask] = useState(false);
  const [items, setItems] = useState<ScheduledItem[]>([]);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState("");

  const [focusError, setFocusError] = useState("");
  const [loadedAt, setLoadedAt] = useState(0);
  const { user } = useAuth();
  const firstName = user?.fullName.trim().split(/\s+/)[0] ?? "";

  // Re-check the clock every minute so the greeting changes if the page stays open.
  const [clock, setClock] = useState(() => new Date());
  useEffect(() => {
    const timer = window.setInterval(() => setClock(new Date()), 60_000);
    return () => window.clearInterval(timer);
  }, []);

  useEffect(() => {
    if (appLoading) return;

    let cancelled = false;

    async function loadTodaySchedule() {
      try {
        setLoading(true);
        setError("");
        const data = await scheduleApi.current(toDateKey(new Date()));
        if (!cancelled) {
          setItems(data.items);
          setLoadedAt(Date.now());
        }
      } catch (err) {
        if (!cancelled) {
          setError(errorMessage(err, "We couldn't load today's schedule. Please try again."));
          setItems([]);
        }
      } finally {
        if (!cancelled) setLoading(false);
      }
    }

    loadTodaySchedule();

    return () => {
      cancelled = true;
    };
  }, [scheduleVersion, appLoading]);

  // Only open tasks are on the saved schedule; anything still upcoming today is
  // "remaining", and the first one that hasn't finished yet is the recommendation.
  const remaining = items;
  const recommendedTask = items.find((item) => new Date(item.endTime).getTime() > loadedAt) ?? items[0];
  const todayKey = toDateKey(new Date());
  const completedToday = tasks.filter(
    (task) => task.status === "DONE" && task.completedAt?.startsWith(todayKey),
  ).length;
  const remainingToday = remaining.length;
  const totalToday = completedToday + remainingToday;
  const progressPercent = totalToday === 0 ? 0 : Math.round((completedToday / totalToday) * 100);

  async function changeFocus(category: string) {
    try {
      setFocusError("");
      await setFocusCategory(category);
      setShowFocusPicker(false);
    } catch (err) {
      setFocusError(errorMessage(err, "We couldn't change your focus category. Please try again."));
    }
  }

  const todayLabel = clock.toLocaleDateString("en-ZA", {
    weekday: "long",
    day: "numeric",
    month: "long",
  });

  const showError = appError || error || focusError;

  return (
    <div className="today-page">
      <header className="today-header">
        <div>
          <span className="today-date">{todayLabel}</span>
          <h1>
            {greetingFor(clock)}{firstName && ` ${firstName}`} <span aria-hidden="true">👋</span>
          </h1>
          <p>Small steps today, big results tomorrow.</p>
        </div>
        <button className="today-add-task" onClick={() => setShowAddTask(true)}>+ Add Task</button>
      </header>

      <section className="today-dashboard">
        <article className="dashboard-card next-task-card">
          <div className="card-heading">
            <div>
              <span>Next recommended task</span>
              <h3>
                {appLoading || loading
                  ? "Loading..."
                  : recommendedTask
                    ? recommendedTask.task.title
                    : "No task scheduled"}
              </h3>
            </div>
            <GraduationCap size={21} />
          </div>

          {recommendedTask && (
            <>
              <span className={`category-pill ${recommendedTask.task.category.toLowerCase()}`}>
                {displayCategory(recommendedTask.task.category)}
              </span>

              <div className="task-meta">
                <span>
                  <Clock3 size={15} />
                  {displayTime(recommendedTask.startTime)} – {displayTime(recommendedTask.endTime)}
                </span>
                <span>{recommendedTask.task.durationMinutes} min</span>
              </div>
            </>
          )}

          <p>
            {showError
              ? showError
              : recommendedTask
                ? "Based on your selected strategy, this is the task IMTPS recommends you work on next."
                : "Nothing is scheduled for the rest of today."}
          </p>

          {recommendedTask && (
            <button
              className="start-focus"
              onClick={() =>
                navigate("/focus", {
                  state: {
                    task: recommendedTask.task,
                    startTime: recommendedTask.startTime,
                    endTime: recommendedTask.endTime,
                  },
                })
              }
            >
              Start Focus <ArrowRight size={17} />
            </button>
          )}
        </article>

        <article className="dashboard-card progress-card">
          <div className="card-heading">
            <div>
              <span>Today's progress</span>
              <h3>You're moving.</h3>
            </div>
            <ListChecks size={21} />
          </div>

          <div className="progress-ring">
            <div>
              <strong>{completedToday}/{totalToday}</strong>
              <span>completed</span>
            </div>
          </div>

          <div className="progress-caption">
            <span>{progressPercent}% of today's tasks</span>
            <strong>{remainingToday} remaining</strong>
          </div>
        </article>

        <article className="dashboard-card focus-card">
          <div className="card-heading">
            <div>
              <span>Current focus</span>
              <h3>
                {selectedStrategy?.usesFocusCategory
                  ? displayCategory(selection.focusCategory)
                  : "Not used by this strategy"}
              </h3>
            </div>
            <Crosshair size={21} />
          </div>

          <div className="focus-symbol">
            <GraduationCap size={42} />
          </div>

          <p>
            {selectedStrategy?.usesFocusCategory
              ? `${displayCategory(selection.focusCategory)} is the focus category for your current plan.`
              : `${selectedStrategy?.name ?? "This strategy"} does not use a focus category.`}
          </p>
          <button
            className="secondary-action"
            onClick={() => setShowFocusPicker(true)}
            disabled={!selectedStrategy?.usesFocusCategory}
          >
            Change Focus
          </button>
        </article>

        <article className="dashboard-card schedule-card">
          <div className="card-heading">
            <div>
              <span>Today's schedule</span>
              <h3>Your day at a glance</h3>
              {selectedStrategy && <small>Currently using: {selectedStrategy.name}</small>}
            </div>
            <CalendarClock size={21} />
          </div>

          <div className="schedule-list">
            {(appLoading || loading) && <p>Loading today's schedule...</p>}

            {!appLoading && !loading && remaining.map((item) => (
              <div className="schedule-row" key={`${item.startTime}-${item.task.id}`}>
                <time>{displayTime(item.startTime)}</time>
                <span className={`schedule-dot ${item.task.category.toLowerCase()}`} />
                <strong>{item.task.title}</strong>
              </div>
            ))}

            {!appLoading && !loading && remaining.length === 0 && (
              <p>Nothing scheduled for today.</p>
            )}
          </div>

          <button className="schedule-link" onClick={() => navigate("/schedule")}>
            View full schedule <ArrowRight size={16} />
          </button>
        </article>
      </section>

      {showAddTask && <TaskFormModal onClose={() => setShowAddTask(false)} />}

      {showFocusPicker && meta && (
        <div className="task-modal-backdrop" onMouseDown={() => setShowFocusPicker(false)}>
          <div className="task-modal" onMouseDown={(event) => event.stopPropagation()}>
            <div className="task-modal-heading">
              <div>
                <span>Current focus</span>
                <h2>Change focus category</h2>
              </div>
              <button onClick={() => setShowFocusPicker(false)}>×</button>
            </div>

            <div className="task-form">
              <label>
                <span>Focus category</span>
                <select
                  defaultValue={selection.focusCategory}
                  onChange={(event) => changeFocus(event.target.value)}
                >
                  {meta.categories.map((category) => (
                    <option key={category} value={category}>
                      {displayCategory(category)}
                    </option>
                  ))}
                </select>
              </label>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}

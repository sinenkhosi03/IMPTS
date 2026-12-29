import {
  CalendarDays,
  CirclePlus,
  ChevronLeft,
  ChevronRight,
  Clock3,
  Scale,
  Target,
  TimerReset,
  type LucideIcon,
} from "lucide-react";
import { useEffect, useRef, useState } from "react";
import StatusSelect from "../components/tasks/StatusSelect";
import TaskFormModal from "../components/tasks/TaskFormModal";
import {
  errorMessage,
  scheduleApi,
  toDateKey,
  type ScheduledItem,
} from "../services/api";
import { useAppData } from "../state/AppDataContext";
import "./SchedulePage.css";

/** Presentation-only mapping; all strategy data comes from the backend catalogue. */
const strategyIcons: Record<string, LucideIcon> = {
  deadline: Clock3,
  focus: Target,
  slack: TimerReset,
  balance: Scale,
};

function timeOnly(value: string) {
  return value.includes("T") ? value.split("T")[1].slice(0, 5) : value.slice(0, 5);
}

type ScheduleView = "day" | "week" | "month";

const VIEWS: { id: ScheduleView; label: string }[] = [
  { id: "day", label: "Day" },
  { id: "week", label: "Week" },
  { id: "month", label: "Month" },
];

const WEEKDAYS = ["Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"];

function addDays(date: Date, days: number) {
  const next = new Date(date);
  next.setDate(next.getDate() + days);
  return next;
}

/** Weeks start on Monday. */
function startOfWeek(date: Date) {
  const offset = (date.getDay() + 6) % 7;
  return new Date(date.getFullYear(), date.getMonth(), date.getDate() - offset);
}

/** First and last day covered by a view. */
function viewRange(view: ScheduleView, date: Date): [Date, Date] {
  if (view === "day") return [date, date];
  if (view === "week") {
    const start = startOfWeek(date);
    return [start, addDays(start, 6)];
  }
  return [
    new Date(date.getFullYear(), date.getMonth(), 1),
    new Date(date.getFullYear(), date.getMonth() + 1, 0),
  ];
}

/** Moves by one day / week / month. Month steps keep the day where possible (31 Jan → 28 Feb). */
function shift(view: ScheduleView, date: Date, direction: number) {
  if (view === "day") return addDays(date, direction);
  if (view === "week") return addDays(date, 7 * direction);
  const lastOfTarget = new Date(date.getFullYear(), date.getMonth() + direction + 1, 0).getDate();
  return new Date(date.getFullYear(), date.getMonth() + direction, Math.min(date.getDate(), lastOfTarget));
}

function rangeLabel(view: ScheduleView, date: Date) {
  if (view === "day") {
    return date.toLocaleDateString("en-ZA", { weekday: "short", day: "numeric", month: "short", year: "numeric" });
  }
  if (view === "month") {
    return date.toLocaleDateString("en-ZA", { month: "long", year: "numeric" });
  }
  const [start, end] = viewRange("week", date);
  const sameMonth = start.getMonth() === end.getMonth();
  const startText = start.toLocaleDateString("en-ZA", sameMonth ? { day: "numeric" } : { day: "numeric", month: "short" });
  const endText = end.toLocaleDateString("en-ZA", { day: "numeric", month: "short", year: "numeric" });
  return `${startText} – ${endText}`;
}

function categoryLabel(value: string) {
  return value.charAt(0) + value.slice(1).toLowerCase();
}

export default function SchedulePage() {
  const {
    strategies,
    meta,
    selection,
    selectedStrategy,
    setStrategyId,
    setFocusCategory,
    completeTask,
    scheduleVersion,
    loading: appLoading,
    error: appError,
  } = useAppData();

  const dateInputRef = useRef<HTMLInputElement>(null);
  const [selectedDate, setSelectedDate] = useState(() => new Date());
  const [view, setView] = useState<ScheduleView>("day");
  const [schedule, setSchedule] = useState<ScheduledItem[]>([]);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState("");

  const [actionError, setActionError] = useState("");
  const [completingId, setCompletingId] = useState<string | null>(null);
  const [savingStrategy, setSavingStrategy] = useState(false);
  const [savingFocus, setSavingFocus] = useState(false);
  const [showAddTask, setShowAddTask] = useState(false);

  const [rangeStart, rangeEnd] = viewRange(view, selectedDate);
  const fromKey = toDateKey(rangeStart);
  const toKey = toDateKey(rangeEnd);

  // Reads the SAVED schedule for the visible day, week or month. Changing the
  // date or view only filters what's already planned — the server reschedules
  // only when a task is added or edited (or planning settings change), which
  // bumps scheduleVersion.
  useEffect(() => {
    if (appLoading) return;

    let cancelled = false;

    async function loadRange() {
      try {
        setLoading(true);
        setError("");
        const data = await scheduleApi.range(fromKey, toKey);
        if (!cancelled) setSchedule(data.items);
      } catch (err) {
        if (!cancelled) {
          setError(errorMessage(err, "We couldn't load your schedule. Please try again."));
          setSchedule([]);
        }
      } finally {
        if (!cancelled) setLoading(false);
      }
    }

    loadRange();

    return () => {
      cancelled = true;
    };
  }, [fromKey, toKey, scheduleVersion, appLoading]);

  /** Opens the day view on a given date (from a week column or month cell). */
  function openDay(date: Date) {
    setSelectedDate(date);
    setView("day");
  }

  /** Slots grouped by the day they start on. */
  const itemsByDay = new Map<string, ScheduledItem[]>();
  for (const item of schedule) {
    const key = item.startTime.slice(0, 10);
    itemsByDay.set(key, [...(itemsByDay.get(key) ?? []), item]);
  }

  async function markComplete(item: ScheduledItem) {
    try {
      setActionError("");
      setCompletingId(item.task.id);
      // Removes only this task's slot; everything else keeps its time.
      await completeTask(item.task.id);
    } catch (err) {
      setActionError(errorMessage(err, "We couldn't mark this task as done. Please try again."));
    } finally {
      setCompletingId(null);
    }
  }

  async function chooseStrategy(id: string) {
    if (id === selection.strategyId) return;
    try {
      setActionError("");
      setSavingStrategy(true);
      await setStrategyId(id);
    } catch (err) {
      setActionError(errorMessage(err, "We couldn't switch strategy. Please try again."));
    } finally {
      setSavingStrategy(false);
    }
  }

  async function chooseFocus(category: string) {
    if (category === selection.focusCategory) return;
    try {
      setActionError("");
      setSavingFocus(true);
      await setFocusCategory(category);
    } catch (err) {
      setActionError(errorMessage(err, "We couldn't change your focus category. Please try again."));
    } finally {
      setSavingFocus(false);
    }
  }

  function weekdayLabel(date: Date) {
    return date.toLocaleDateString("en-ZA", { weekday: "long" });
  }

  const categoryCounts = (meta?.categories ?? []).map((category) => ({
    category,
    // A task split across days counts once.
    count: new Set(
      schedule.filter((item) => item.task.category === category).map((item) => item.task.id),
    ).size,
  }));

  function taskCountLabel(count: number) {
    return `${count} ${count === 1 ? "task" : "tasks"}`;
  }

  const showError = appError || error || actionError;
  const selectedKey = toDateKey(selectedDate);
  const isToday = selectedKey === toDateKey(new Date());
  const todayKey = toDateKey(new Date());
  const isPastDay = selectedKey < todayKey;
  const unit = view === "day" ? "day" : view === "week" ? "week" : "month";
  const rangeIncludesToday = fromKey <= todayKey && todayKey <= toKey;

  return (
    <div className="schedule-page">
      <header className="schedule-header">
        <div>
          <span className="schedule-eyebrow">Your personalised plan</span>
          <h1>Schedule</h1>
          <p>
            Browse your saved plan by day, week or month. It's rebuilt only when
            you add or edit a task, or change your planning settings.
          </p>
        </div>

        <div className="schedule-header-controls">
          <div className="schedule-view-toggle" role="tablist" aria-label="Schedule view">
            {VIEWS.map(({ id, label }) => (
              <button
                key={id}
                type="button"
                role="tab"
                aria-selected={view === id}
                className={view === id ? "active" : ""}
                onClick={() => setView(id)}
              >
                {label}
              </button>
            ))}
          </div>

          <div className="schedule-date-nav">
            <button aria-label={`Previous ${unit}`} onClick={() => setSelectedDate((current) => shift(view, current, -1))}>
              <ChevronLeft size={18} />
            </button>
            <div className="schedule-date-display">
              <button
                type="button"
                className="schedule-calendar-button"
                aria-label="Choose date"
                onClick={() => {
                  const input = dateInputRef.current;
                  if (!input) return;

                  try {
                    input.showPicker();
                  } catch {
                    input.focus();
                  }
                }}
              >
                <CalendarDays size={17} />
              </button>
              <span>{rangeLabel(view, selectedDate)}</span>
              <input
                ref={dateInputRef}
                className="schedule-date-picker"
                type="date"
                value={selectedKey}
                tabIndex={-1}
                onChange={(event) => {
                  const [year, month, day] = event.target.value.split("-").map(Number);

                  if (year && month && day) {
                    setSelectedDate(new Date(year, month - 1, day));
                  }
                }}
                aria-label="Select schedule date"
              />
            </div>
            <button aria-label={`Next ${unit}`} onClick={() => setSelectedDate((current) => shift(view, current, 1))}>
              <ChevronRight size={18} />
            </button>
            {!(view === "day" ? isToday : rangeIncludesToday) && (
              <button
                type="button"
                className="schedule-today-button"
                onClick={() => setSelectedDate(new Date())}
              >
                Today
              </button>
            )}
          </div>
        </div>
      </header>

      <section className="schedule-strategies">
        {strategies.map(({ id, name }) => {
          const Icon = strategyIcons[id] ?? Target;

          return (
            <button
              key={id}
              className={selection.strategyId === id ? "active" : ""}
              onClick={() => chooseStrategy(id)}
              disabled={savingStrategy}
              aria-pressed={selection.strategyId === id}
            >
              <Icon size={18} />
              <span>{name}</span>
            </button>
          );
        })}
      </section>

      {/* The backend decides which strategies read a focus category. */}
      {selectedStrategy?.usesFocusCategory && meta && (
        <section className="schedule-focus-selector" aria-labelledby="focus-category-label">
          <div className="schedule-focus-copy">
            <span id="focus-category-label">Focus category</span>
            <small>{selectedStrategy.name} gives this area of your life priority.</small>
          </div>
          <div className="schedule-focus-options" role="radiogroup" aria-labelledby="focus-category-label">
            {meta.categories.map((category) => {
              const active = selection.focusCategory === category;
              return (
                <button
                  key={category}
                  type="button"
                  role="radio"
                  aria-checked={active}
                  disabled={savingFocus}
                  className={`schedule-focus-chip ${category.toLowerCase()} ${active ? "active" : ""}`}
                  onClick={() => chooseFocus(category)}
                >
                  <span className="schedule-focus-swatch" aria-hidden="true" />
                  {categoryLabel(category)}
                </button>
              );
            })}
          </div>
        </section>
      )}

      {/* Week and month need the full width; the summary cards move underneath. */}
      <section className={`schedule-layout ${view === "day" ? "" : "wide"}`}>
        <article className="day-plan">
          <div className="day-plan-heading">
            <div>
              <span>
                {view === "day" && weekdayLabel(selectedDate)}
                {view === "week" && `Week of ${rangeStart.toLocaleDateString("en-ZA", { day: "numeric", month: "long" })}`}
                {view === "month" && rangeStart.toLocaleDateString("en-ZA", { year: "numeric" })}
              </span>
              <h2>
                {view === "day" ? "Your day" : view === "week" ? "Your week" : rangeLabel("month", selectedDate).split(" ")[0]}
              </h2>
            </div>
            <div className="day-plan-actions">
              <span className="strategy-label">{selectedStrategy?.name ?? ""}</span>
              {view === "day" && (
                <button
                  type="button"
                  className="day-add-task"
                  onClick={() => setShowAddTask(true)}
                  disabled={isPastDay}
                  title={isPastDay ? "You can't add tasks to a day that has passed" : "Add a task to the end of this day"}
                >
                  <CirclePlus size={16} />
                  Add task
                </button>
              )}
            </div>
          </div>

          {(appLoading || loading) && <p className="schedule-status">Loading schedule...</p>}
          {!appLoading && !loading && showError && <p className="schedule-status">{showError}</p>}

          {!appLoading && !loading && !showError && view === "week" && (
            <div className="week-grid">
              {Array.from({ length: 7 }, (_, index) => {
                const day = addDays(rangeStart, index);
                const key = toDateKey(day);
                const dayItems = itemsByDay.get(key) ?? [];

                return (
                  <section key={key} className={`week-day ${key === todayKey ? "today" : ""}`}>
                    <button type="button" className="week-day-heading" onClick={() => openDay(day)} title="Open this day">
                      <span>{WEEKDAYS[index]}</span>
                      <strong>{day.getDate()}</strong>
                    </button>
                    <div className="week-day-items">
                      {dayItems.length === 0 && <p className="week-empty">Free</p>}
                      {dayItems.map((item) => (
                        <button
                          type="button"
                          key={`${item.task.id}-${item.startTime}`}
                          className={`week-item ${item.task.category.toLowerCase()} ${item.task.status === "IN_PROGRESS" ? "in-progress" : ""}`}
                          onClick={() => openDay(day)}
                          title={`${item.task.title} · ${timeOnly(item.startTime)}–${timeOnly(item.endTime)}`}
                        >
                          <span>
                            {timeOnly(item.startTime)} – {timeOnly(item.endTime)}
                          </span>
                          <strong>{item.task.title}</strong>
                          {(item.parts ?? 1) > 1 && <small>Part {item.part} of {item.parts}</small>}
                          {item.deadlineClash && <small className="late">After deadline</small>}
                        </button>
                      ))}
                    </div>
                  </section>
                );
              })}
            </div>
          )}

          {!appLoading && !loading && !showError && view === "month" && (
            <div className="month-grid" role="grid">
              {WEEKDAYS.map((label) => (
                <span key={label} className="month-weekday" role="columnheader">{label}</span>
              ))}
              {(() => {
                const gridStart = startOfWeek(rangeStart);
                const weeks = Math.ceil(((rangeEnd.getTime() - gridStart.getTime()) / 86_400_000 + 1) / 7);
                return Array.from({ length: weeks * 7 }, (_, index) => {
                  const day = addDays(gridStart, index);
                  const key = toDateKey(day);
                  const dayItems = itemsByDay.get(key) ?? [];
                  const inMonth = day.getMonth() === rangeStart.getMonth();
                  const shown = dayItems.slice(0, 3);

                  return (
                    <button
                      type="button"
                      role="gridcell"
                      key={key}
                      className={`month-cell ${inMonth ? "" : "outside"} ${key === todayKey ? "today" : ""}`}
                      onClick={() => openDay(day)}
                      aria-label={`${day.toLocaleDateString("en-ZA", { weekday: "long", day: "numeric", month: "long" })}: ${dayItems.length} scheduled`}
                    >
                      <span className="month-day-number">{day.getDate()}</span>
                      {shown.map((item) => (
                        <span
                          key={`${item.task.id}-${item.startTime}`}
                          className={`month-chip ${item.task.category.toLowerCase()}`}
                        >
                          {item.task.title}
                        </span>
                      ))}
                      {dayItems.length > shown.length && (
                        <small className="month-more">+{dayItems.length - shown.length} more</small>
                      )}
                    </button>
                  );
                });
              })()}
            </div>
          )}

          {view === "day" && (
          <div className="timeline">
            {!appLoading && !loading && !showError && schedule.length === 0 && (
              <p>Nothing is scheduled for this day.</p>
            )}

            {!appLoading && !loading && !showError && schedule.map((item) => {
              const category = categoryLabel(item.task.category);
              const start = timeOnly(item.startTime);
              const end = timeOnly(item.endTime);

              return (
                <div className="timeline-item" key={`${item.task.id}-${item.startTime}`}>
                  <div className="timeline-time">
                    <strong>{start}</strong>
                    <span>{end}</span>
                  </div>
                  <div className="timeline-line">
                    <span className={`timeline-dot ${category.toLowerCase()}`} />
                  </div>
                  <div className={`schedule-event ${category.toLowerCase()} ${item.deadlineClash ? "late" : ""}`}>
                    <button
                      type="button"
                      className="schedule-event-check"
                      onClick={() => markComplete(item)}
                      disabled={completingId === item.task.id}
                      aria-label={`Mark ${item.task.title} as completed`}
                      title="Mark as done"
                    />
                    <div className="schedule-event-body">
                      <span>
                        {category}
                        {(item.parts ?? 1) > 1 && ` · Part ${item.part} of ${item.parts}`}
                        {item.task.pinnedDate && " · Added to this day"}
                      </span>
                      <h3>{item.task.title}</h3>
                      {item.deadlineClash && <small>Finishes after its deadline</small>}
                    </div>
                    <StatusSelect task={item.task} onError={setActionError} />
                    <span className="schedule-event-time">{start} – {end}</span>
                  </div>
                </div>
              );
            })}
          </div>
          )}
        </article>

        <aside className="schedule-summary">
          <div className="summary-card">
            <span>Selected strategy</span>
            <div className="summary-strategy-icon">
              {(() => {
                const Icon = strategyIcons[selection.strategyId] ?? Target;
                return <Icon size={25} />;
              })()}
            </div>
            <h3>{selectedStrategy?.name ?? ""}</h3>
            <p>{selectedStrategy?.description ?? ""}</p>
          </div>

          <div className="summary-card">
            <span>
              {view === "day"
                ? isToday ? "Today's balance" : "This day's balance"
                : view === "week" ? "This week's balance" : "This month's balance"}
            </span>
            <div className="balance-list">
              {categoryCounts.map(({ category, count }) => (
                <div key={category}>
                  <strong>{categoryLabel(category)}</strong>
                  <span>{taskCountLabel(count)}</span>
                </div>
              ))}
            </div>
          </div>
        </aside>
      </section>

      {showAddTask && (
        <TaskFormModal pinnedDate={selectedKey} onClose={() => setShowAddTask(false)} />
      )}
    </div>
  );
}

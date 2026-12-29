import {
  CalendarClock,
  CheckCircle2,
  Clock3,
  Scale,
  Target,
  TrendingUp,
} from "lucide-react";
import { useEffect, useState } from "react";
import { errorMessage, scheduleApi } from "../services/api";
import { useAppData } from "../state/AppDataContext";
import "./InsightsPage.css";

/**
 * Every figure on this page is derived from real task data, or from a schedule
 * the backend generated with the user's current strategy.
 *
 * Deliberately absent: weekly completion history, focus-session totals and
 * strategy-usage breakdowns. The backend records no completion history, no
 * focus sessions and no strategy history, so there is nothing real to show for
 * them — they were previously hardcoded sample numbers.
 */

function titleCase(value: string) {
  return value.charAt(0) + value.slice(1).toLowerCase();
}

function formatMinutes(totalMinutes: number) {
  const hours = Math.floor(totalMinutes / 60);
  const minutes = totalMinutes % 60;
  return hours > 0 ? `${hours}h ${minutes}m` : `${minutes}m`;
}

export default function InsightsPage() {
  const { tasks, meta, selection, selectedStrategy, scheduleVersion, loading, error } = useAppData();
  const [deadlineClashes, setDeadlineClashes] = useState<number | null>(null);
  const [scheduleError, setScheduleError] = useState("");

  // Clash count comes from the saved schedule, so it matches what the Schedule page shows.
  useEffect(() => {
    if (loading) return;

    let cancelled = false;

    async function loadScheduleHealth() {
      try {
        setScheduleError("");
        const data = await scheduleApi.current();
        if (!cancelled) setDeadlineClashes(data.deadlineClashes);
      } catch (err) {
        if (!cancelled) {
          setScheduleError(errorMessage(err, "We couldn't analyse your schedule."));
          setDeadlineClashes(null);
        }
      }
    }

    loadScheduleHealth();

    return () => {
      cancelled = true;
    };
  }, [scheduleVersion, loading]);

  const taskCount = tasks.length;
  const completedTaskCount = tasks.filter((task) => task.status === "DONE").length;
  const completionRate = taskCount === 0 ? 0 : Math.round((completedTaskCount / taskCount) * 100);
  const totalPlannedMinutes = tasks.reduce((total, task) => total + task.durationMinutes, 0);

  const categoryBreakdown = (meta?.categories ?? []).map((category) => {
    const minutes = tasks
      .filter((task) => task.category === category)
      .reduce((total, task) => total + task.durationMinutes, 0);

    return {
      name: titleCase(category),
      className: category.toLowerCase(),
      minutes,
      percent: totalPlannedMinutes === 0 ? 0 : Math.round((minutes / totalPlannedMinutes) * 100),
    };
  });

  const mostActive = categoryBreakdown.reduce(
    (highest, item) => (item.minutes > (highest?.minutes ?? -1) ? item : highest),
    categoryBreakdown[0] ?? null,
  );

  const showError = error || scheduleError;

  // Slices come from the real breakdown, in the user's chosen category colours.
  const plannedCategories = categoryBreakdown.filter((item) => item.minutes > 0);
  const donutSlices = plannedCategories.map((item, index) => {
    const before = plannedCategories.slice(0, index).reduce((sum, other) => sum + other.minutes, 0);
    const from = (before / Math.max(totalPlannedMinutes, 1)) * 100;
    const to = ((before + item.minutes) / Math.max(totalPlannedMinutes, 1)) * 100;
    return `var(--cat-${item.className}) ${from}% ${to}%`;
  });
  const donutBackground = donutSlices.length
    ? `conic-gradient(${donutSlices.join(", ")})`
    : "conic-gradient(var(--border) 0 100%)";

  return (
    <div className="insights-page">
      <header className="insights-header">
        <div>
          <span className="insights-eyebrow">Understand your habits</span>
          <h1>Insights</h1>
          <p>See how your time, tasks and life categories are working together.</p>
        </div>
        <div className="insights-period">All tasks</div>
      </header>

      {loading && <section className="metric-grid"><p>Loading insights...</p></section>}
      {!loading && showError && <section className="metric-grid"><p>{showError}</p></section>}

      {!loading && !showError && taskCount === 0 && (
        <section className="metric-grid">
          <p>No tasks yet — add some tasks to see insights here.</p>
        </section>
      )}

      {!loading && !showError && taskCount > 0 && (
        <>
          <section className="metric-grid">
            <article className="metric-card">
              <div className="metric-icon"><CheckCircle2 size={20} /></div>
              <span>Tasks completed</span>
              <strong>{completedTaskCount}</strong>
              <small>of {taskCount} tasks</small>
            </article>

            <article className="metric-card">
              <div className="metric-icon"><Clock3 size={20} /></div>
              <span>Planned time</span>
              <strong>{formatMinutes(totalPlannedMinutes)}</strong>
              <small>across {taskCount} tasks</small>
            </article>

            <article className="metric-card">
              <div className="metric-icon"><TrendingUp size={20} /></div>
              <span>Completion rate</span>
              <strong>{completionRate}%</strong>
              <small>of all your tasks</small>
            </article>

            <article className="metric-card">
              <div className="metric-icon"><Target size={20} /></div>
              <span>Most planned</span>
              <strong>{mostActive?.name ?? "—"}</strong>
              <small>{mostActive?.percent ?? 0}% of planned time</small>
            </article>
          </section>

          <section className="insights-grid">
            <article className="insight-card balance-card">
              <div className="insight-heading">
                <div>
                  <span>Life balance</span>
                  <h2>Time by category</h2>
                </div>
                <Scale size={20} />
              </div>

              <div className="balance-donut" style={{ background: donutBackground }}>
                <div>
                  <strong>{formatMinutes(totalPlannedMinutes)}</strong>
                  <span>planned</span>
                </div>
              </div>

              <div className="category-legend">
                {categoryBreakdown.map((item) => (
                  <div key={item.name}>
                    <span className={`legend-dot ${item.className}`} />
                    <strong>{item.name}</strong>
                    <span>{item.percent}%</span>
                  </div>
                ))}
              </div>
            </article>

            <article className="insight-card strategy-insight">
              <div className="insight-heading">
                <div>
                  <span>Current plan</span>
                  <h2>How you're planning</h2>
                </div>
                <Target size={20} />
              </div>

              <div className="observation">
                <span className="observation-mark">01</span>
                <p>
                  You're using <strong>{selectedStrategy?.name ?? "no strategy"}</strong>.{" "}
                  {selectedStrategy?.description}
                </p>
              </div>

              {selectedStrategy?.usesFocusCategory && (
                <div className="observation">
                  <span className="observation-mark">02</span>
                  <p>
                    It is weighted toward your <strong>{titleCase(selection.focusCategory)}</strong>{" "}
                    tasks.
                  </p>
                </div>
              )}
            </article>

            <article className="insight-card observation-card">
              <div className="insight-heading">
                <div>
                  <span>Schedule health</span>
                  <h2>Deadline pressure</h2>
                </div>
                <CalendarClock size={20} />
              </div>

              <div className="observation">
                <span className="observation-mark">!</span>
                <p>
                  {deadlineClashes === null
                    ? "Analysing your current schedule..."
                    : deadlineClashes === 0
                      ? "Every task in your current plan finishes before its deadline."
                      : `${deadlineClashes} ${deadlineClashes === 1 ? "task is" : "tasks are"} scheduled to finish after ${deadlineClashes === 1 ? "its" : "their"} deadline under this strategy.`}
                </p>
              </div>
            </article>
          </section>
        </>
      )}
    </div>
  );
}

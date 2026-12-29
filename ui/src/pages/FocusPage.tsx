import {
  Check,
  Clock3,
  GraduationCap,
  Pause,
  Play,
  RotateCcw,
  Square,
} from "lucide-react";
import { useEffect, useMemo, useRef, useState } from "react";
import { useLocation, useNavigate } from "react-router-dom";
import { errorMessage, scheduleApi, type ScheduledItem, type Task } from "../services/api";
import { useAppData } from "../state/AppDataContext";
import { useFocusSession } from "../state/FocusSessionContext";
import "./FocusPage.css";

type FocusLocationState = {
  task?: Task;
};

function displayCategory(value: string) {
  return value.charAt(0).toUpperCase() + value.slice(1).toLowerCase();
}

function formatDuration(totalSeconds: number) {
  const hours = Math.floor(totalSeconds / 3600);
  const minutes = Math.floor((totalSeconds % 3600) / 60);
  const seconds = totalSeconds % 60;

  return [hours, minutes, seconds]
    .map((value) => String(value).padStart(2, "0"))
    .join(":");
}

/**
 * The timer itself lives in FocusSessionContext, so leaving this page doesn't
 * lose it. What happens to a *running* timer when you leave is the account's
 * "When you leave Focus" setting: pause (default) or keep running.
 */
export default function FocusPage() {
  const location = useLocation();
  const navigate = useNavigate();
  const { tasks, loading, error, settings, completeTask, scheduleVersion } = useAppData();
  const focus = useFocusSession();

  const [nextTask, setNextTask] = useState<ScheduledItem | null>(null);
  const [actionError, setActionError] = useState("");
  const [justCompleted, setJustCompleted] = useState<string | null>(null);

  const selectedTask = focus.task;
  const pauseOnLeave = (settings?.focusOnLeave ?? "pause") === "pause";

  // Only unfinished tasks are worth focusing on.
  const availableTasks = useMemo(
    () => tasks.filter((task) => task.status !== "DONE"),
    [tasks],
  );

  // --- leaving the page -----------------------------------------------------
  // Refs so the unmount cleanup sees the latest values, not the first render's.
  const pauseRef = useRef(focus.pause);
  const pauseOnLeaveRef = useRef(pauseOnLeave);
  useEffect(() => {
    pauseRef.current = focus.pause;
    pauseOnLeaveRef.current = pauseOnLeave;
  });

  useEffect(() => {
    // Closing or refreshing the browser tab also counts as leaving.
    function onPageHide() {
      if (pauseOnLeaveRef.current) pauseRef.current();
    }
    window.addEventListener("pagehide", onPageHide);
    return () => {
      window.removeEventListener("pagehide", onPageHide);
      if (pauseOnLeaveRef.current) pauseRef.current();
    };
  }, []);

  // --- picking a task ---------------------------------------------------------
  async function chooseTask(task: Task | undefined) {
    setActionError("");
    setJustCompleted(null);
    if (!task) return;
    if (task.id === selectedTask?.id) return;

    if (selectedTask && focus.elapsedSeconds > 0) {
      const ok = window.confirm(
        `Switch to "${task.title}"? Your session on "${selectedTask.title}" will be reset.`,
      );
      if (!ok) return;
    }

    try {
      await focus.begin(task);
    } catch (err) {
      setActionError(errorMessage(err, "We couldn't mark this task as in progress."));
    }
  }

  // "Start Focus" from the Today page hands us a task.
  const routeTask = (location.state as FocusLocationState | null)?.task;
  const handledRouteTask = useRef(false);
  useEffect(() => {
    if (handledRouteTask.current || !routeTask || loading) return;
    handledRouteTask.current = true;
    const fresh = tasks.find((task) => task.id === routeTask.id);
    if (fresh && fresh.status !== "DONE") chooseTask(fresh);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [routeTask, loading, tasks]);

  // --- "Next up" from the saved schedule --------------------------------------
  const selectedId = selectedTask?.id;
  useEffect(() => {
    let cancelled = false;

    scheduleApi
      .current()
      .then((data) => {
        if (cancelled) return;
        const items = data.items.filter((item) => item.task.id !== selectedId);
        const now = Date.now();
        setNextTask(items.find((item) => new Date(item.endTime).getTime() > now) ?? items[0] ?? null);
      })
      .catch(() => {
        if (!cancelled) setNextTask(null);
      });

    return () => {
      cancelled = true;
    };
  }, [selectedId, scheduleVersion]);

  async function finishTask() {
    if (!selectedTask) return;
    focus.pause();
    setActionError("");

    try {
      const title = selectedTask.title;
      // Removes only this task from the schedule; the session then ends.
      await completeTask(selectedTask.id);
      setJustCompleted(title);
    } catch (err) {
      setActionError(errorMessage(err, "We couldn't mark this task as complete. Please try again."));
    }
  }

  const { totalSeconds, secondsLeft, running } = focus;
  const minutes = Math.floor(secondsLeft / 60);
  const seconds = secondsLeft % 60;
  const progress = selectedTask ? ((totalSeconds - secondsLeft) / totalSeconds) * 100 : 0;
  const categoryClass = selectedTask?.category.toLowerCase() ?? "";

  return (
    <div className="focus-page">
      <header className="focus-header">
        <div>
          <span className="focus-eyebrow">Distraction-free session</span>
          <h1>Focus Mode</h1>
          <p>One task. One session. Give it your attention.</p>
        </div>
        <button className="focus-exit" onClick={() => navigate("/today")}>
          <Square size={15} />
          Exit Focus
        </button>
      </header>

      <section className="focus-workspace">
        <article className="focus-timer-card">
          <div className={`focus-category ${categoryClass}`}>
            <GraduationCap size={17} />
            {selectedTask ? displayCategory(selectedTask.category) : "No task selected"}
          </div>

          <label className="focus-task-picker">
            <span>Select task</span>
            <select
              value={selectedTask?.id ?? ""}
              onChange={(event) =>
                chooseTask(availableTasks.find((task) => task.id === event.target.value))
              }
            >
              <option value="">Select a task</option>
              {availableTasks.map((task) => (
                <option key={task.id} value={task.id}>
                  {task.title}
                </option>
              ))}
            </select>
          </label>
          {error && <p className="focus-task-description">{error}</p>}
          {loading && <p className="focus-task-description">Loading tasks…</p>}

          <span className="focus-current-label">Current task</span>
          <h2>
            {selectedTask?.title ?? (justCompleted ? `"${justCompleted}" is done` : "Choose a task to start focusing")}
          </h2>
          <p className="focus-task-description">
            {selectedTask
              ? selectedTask.description ||
                (pauseOnLeave
                  ? "Leave this page any time — your timer pauses and picks up where you left off."
                  : "Leave this page any time — your timer keeps running in the background.")
              : justCompleted
                ? "Nice work. Pick another task when you're ready."
                : "Selecting a task marks it as in progress."}
          </p>

          <div
            className="focus-ring"
            style={{
              background: `conic-gradient(var(--primary) ${progress}%, var(--border) ${progress}% 100%)`,
            }}
          >
            <div className="focus-ring-inner">
              <span>{running ? "Time remaining" : selectedTask && focus.elapsedSeconds > 0 ? "Paused" : "Time remaining"}</span>
              <strong>
                {String(selectedTask ? minutes : 0).padStart(2, "0")}:
                {String(selectedTask ? seconds : 0).padStart(2, "0")}
              </strong>
              <small>of {formatDuration(selectedTask ? totalSeconds : 0)}</small>
            </div>
          </div>

          <div className="focus-controls">
            <button
              className="focus-reset"
              onClick={focus.reset}
              disabled={!selectedTask}
              aria-label="Reset timer"
            >
              <RotateCcw size={19} />
            </button>

            <button
              className="focus-play"
              onClick={running ? focus.pause : focus.start}
              disabled={!selectedTask || secondsLeft === 0}
            >
              {running ? <Pause size={22} /> : <Play size={22} />}
              {running ? "Pause" : focus.elapsedSeconds > 0 ? "Resume" : "Start"}
            </button>

            <button
              className="focus-reset"
              onClick={focus.pause}
              disabled={!running}
              aria-label="Pause timer"
            >
              <Square size={18} />
            </button>
          </div>

          <button
            className={`focus-complete ${justCompleted && !selectedTask ? "done" : ""}`}
            onClick={finishTask}
            disabled={!selectedTask}
          >
            <Check size={18} />
            {justCompleted && !selectedTask ? "Task Completed" : "Mark Complete"}
          </button>
          {actionError && <p className="focus-task-description" role="alert">{actionError}</p>}
        </article>

        <aside className="focus-side">
          <article className="focus-info-card">
            <span>Session</span>
            <h3>{selectedTask ? `${selectedTask.durationMinutes} minutes` : "No active session"}</h3>
            <div className="focus-stat">
              <Clock3 size={17} />
              <div>
                <strong>{Math.round(progress)}%</strong>
                <small>session progress</small>
              </div>
            </div>
          </article>

          <article className="focus-info-card next-up-card">
            <span>Next up</span>
            <div className="next-up-icon">
              <GraduationCap size={21} />
            </div>
            {nextTask ? (
              <>
                <h3>{nextTask.task.title}</h3>
                <p>
                  {nextTask.startTime.slice(11, 16)} – {nextTask.endTime.slice(11, 16)}
                  {" · "}{nextTask.task.durationMinutes} min
                </p>
              </>
            ) : (
              <>
                <h3>No task next</h3>
                <p>Your current schedule has no task after this one.</p>
              </>
            )}
          </article>

          <article className="focus-message">
            <strong>Stay with the task in front of you.</strong>
            <p>The rest of your plan will still be here when you're done.</p>
          </article>
        </aside>
      </section>
    </div>
  );
}

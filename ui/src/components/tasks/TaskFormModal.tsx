import { useState, type FormEvent } from "react";
import { errorMessage, type Task } from "../../services/api";
import { useAppData } from "../../state/AppDataContext";
import "../../pages/TasksPage.css";

type TaskFormModalProps = {
  /** When given, the form edits this task; otherwise it creates a new one. */
  task?: Task;
  /**
   * "YYYY-MM-DD": create the task on this day (Schedule page). It is placed after
   * that day's last task, whatever the strategy or available hours say.
   */
  pinnedDate?: string;
  onClose: () => void;
};

function readableDate(key: string) {
  const [year, month, day] = key.split("-").map(Number);
  return new Date(year, month - 1, day).toLocaleDateString("en-ZA", {
    weekday: "long",
    day: "numeric",
    month: "long",
  });
}

function titleCase(value: string) {
  return value
    .toLowerCase()
    .split("_")
    .map((word) => word.charAt(0).toUpperCase() + word.slice(1))
    .join(" ");
}

/** "2026-09-19T14:30:00" → { date: "2026-09-19", time: "14:30" } */
function splitDeadline(deadline: string) {
  const [date = "", time = ""] = deadline.split("T");
  return { date, time: time.slice(0, 5) };
}

/**
 * Creates or edits a task through the shared context, so every page sees the
 * change immediately. Saving either one makes the server rebuild the schedule.
 *
 * Duration is free-form (hours + minutes) with no upper limit. Validation lives
 * on the backend; its message is shown as-is.
 */
export default function TaskFormModal({ task, pinnedDate, onClose }: TaskFormModalProps) {
  const { meta, createTask, updateTask } = useAppData();
  const [error, setError] = useState("");
  const [saving, setSaving] = useState(false);

  const isEditing = Boolean(task);
  const categories = meta?.categories ?? [];
  const weights = meta?.weights ?? [];
  const defaultWeight = weights[1]?.name ?? weights[0]?.name ?? "";
  // A task added to a chosen day defaults to being due at the end of that day.
  const deadlineParts = task
    ? splitDeadline(task.deadline)
    : pinnedDate
      ? { date: pinnedDate, time: "23:59" }
      : { date: "", time: "" };
  const existingPin = task?.pinnedDate ?? null;
  const initialMinutes = task?.durationMinutes ?? 60;

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();

    const form = new FormData(event.currentTarget);
    const deadline = String(form.get("deadline"));
    const time = String(form.get("time"));
    const hours = Number(form.get("hours") || 0);
    const minutes = Number(form.get("minutes") || 0);
    const durationMinutes = Math.round(hours * 60 + minutes);

    if (!Number.isFinite(durationMinutes) || durationMinutes <= 0) {
      setError("Please enter how long the task will take — at least 1 minute.");
      return;
    }

    const fields = {
      title: String(form.get("title") ?? ""),
      description: String(form.get("description") ?? ""),
      category: String(form.get("category")),
      deadline: `${deadline}T${time}:00`,
      durationMinutes,
      importance: String(form.get("importance")),
      effort: String(form.get("effort")),
      // New task from the Schedule page: pin to that day. Editing a pinned task:
      // keep the pin unless the user unticks "Keep on …".
      pinnedDate: task
        ? (existingPin && form.get("keepPinned") ? existingPin : null)
        : pinnedDate ?? null,
    };

    try {
      setError("");
      setSaving(true);

      if (task) {
        await updateTask({ ...task, ...fields });
      } else {
        await createTask(fields);
      }

      onClose();
    } catch (err) {
      setError(errorMessage(err, isEditing ? "We couldn't save your changes." : "We couldn't add this task."));
    } finally {
      setSaving(false);
    }
  }

  return (
    <div className="task-modal-backdrop" onMouseDown={onClose}>
      <div
        className="task-modal"
        role="dialog"
        aria-modal="true"
        aria-labelledby="task-form-title"
        onMouseDown={(event) => event.stopPropagation()}
      >
        <div className="task-modal-heading">
          <div>
            <span>{isEditing ? "Edit task" : pinnedDate ? "Add to this day" : "New task"}</span>
            <h2 id="task-form-title">
              {isEditing
                ? "Update this task"
                : pinnedDate
                  ? readableDate(pinnedDate)
                  : "Add something to your day"}
            </h2>
          </div>
          <button onClick={onClose} aria-label="Close">×</button>
        </div>

        {error && <div className="tasks-empty" role="alert"><p>{error}</p></div>}

        {/* Wait for the option lists: an uncontrolled <select> rendered before its
            options arrive silently falls back to the first option (e.g. "Low"). */}
        {!meta ? (
          <div className="tasks-empty"><p>Loading form...</p></div>
        ) : (
        <form className="task-form" onSubmit={submit}>
          {pinnedDate && !isEditing && (
            <p className="task-form-note">
              This task goes straight after the last task on this day, even if that
              runs past your available hours. Nothing else on your schedule moves.
            </p>
          )}
          <label>
            <span>Task name</span>
            <input
              name="title"
              placeholder="e.g. Study for INF3014F"
              defaultValue={task?.title ?? ""}
              autoFocus
              required
            />
          </label>

          <label>
            <span>Description <small>optional</small></span>
            <textarea
              name="description"
              placeholder="Add a few details..."
              rows={3}
              defaultValue={task?.description ?? ""}
            />
          </label>

          <div className="task-form-row">
            <label>
              <span>Category</span>
              <select name="category" defaultValue={task?.category ?? categories[0] ?? ""} required>
                {categories.map((category) => (
                  <option key={category} value={category}>
                    {titleCase(category)}
                  </option>
                ))}
              </select>
            </label>
            <label>
              <span>Deadline</span>
              <input name="deadline" type="date" defaultValue={deadlineParts.date} required />
            </label>
          </div>

          <div className="task-form-row">
            <label>
              <span>Time</span>
              <input name="time" type="time" defaultValue={deadlineParts.time} required />
            </label>
            <fieldset className="task-duration-field">
              <legend>Duration</legend>
              <div className="task-duration-inputs">
                <label>
                  <input
                    name="hours"
                    type="number"
                    min={0}
                    step={1}
                    inputMode="numeric"
                    defaultValue={Math.floor(initialMinutes / 60)}
                    aria-label="Hours"
                  />
                  <small>hours</small>
                </label>
                <label>
                  <input
                    name="minutes"
                    type="number"
                    min={0}
                    step={1}
                    inputMode="numeric"
                    defaultValue={initialMinutes % 60}
                    aria-label="Minutes"
                  />
                  <small>min</small>
                </label>
              </div>
            </fieldset>
          </div>

          <div className="task-form-row">
            <label>
              <span>Importance</span>
              <select name="importance" defaultValue={task?.importance ?? defaultWeight} required>
                {weights.map(({ name }) => (
                  <option key={name} value={name}>
                    {titleCase(name)}
                  </option>
                ))}
              </select>
            </label>
            <label>
              <span>Effort</span>
              <select name="effort" defaultValue={task?.effort ?? defaultWeight} required>
                {weights.map(({ name }) => (
                  <option key={name} value={name}>
                    {titleCase(name)}
                  </option>
                ))}
              </select>
            </label>
          </div>

          {existingPin && (
            <label className="task-form-check">
              <input type="checkbox" name="keepPinned" defaultChecked />
              <span>
                Keep on {readableDate(existingPin)}
                <small> Untick to let your strategy schedule it instead.</small>
              </span>
            </label>
          )}

          <div className="task-form-actions">
            <button type="button" onClick={onClose}>Cancel</button>
            <button type="submit" disabled={saving}>
              {saving
                ? isEditing ? "Saving..." : "Adding..."
                : isEditing ? "Save Changes" : "Add Task"}
            </button>
          </div>
        </form>
        )}
      </div>
    </div>
  );
}

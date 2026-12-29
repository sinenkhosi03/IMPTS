import { ChevronDown } from "lucide-react";
import { useState } from "react";
import { errorMessage, type Task, type TaskStatus } from "../../services/api";
import { useAppData } from "../../state/AppDataContext";

/** Display order, whatever order the backend enum happens to list them in. */
const ORDER = ["TO_DO", "IN_PROGRESS", "DONE"];

const LABELS: Record<string, string> = {
  TO_DO: "To do",
  IN_PROGRESS: "In progress",
  DONE: "Done",
};

type StatusSelectProps = {
  task: Task;
  /** Called with a user-facing message if the change fails. */
  onError?: (message: string) => void;
};

/**
 * A status pill that is also a dropdown. Choosing "Done" takes the task off the
 * schedule (other tasks keep their times); moving a done task back re-plans it;
 * To do ↔ In progress moves nothing.
 */
export default function StatusSelect({ task, onError }: StatusSelectProps) {
  const { meta, setTaskStatus } = useAppData();
  const [saving, setSaving] = useState(false);

  const statuses = [...(meta?.statuses ?? ORDER)].sort(
    (a, b) => ORDER.indexOf(a) - ORDER.indexOf(b),
  );

  async function change(status: TaskStatus) {
    if (status === task.status) return;
    try {
      setSaving(true);
      await setTaskStatus(task.id, status);
    } catch (err) {
      onError?.(errorMessage(err, "We couldn't change the status. Please try again."));
    } finally {
      setSaving(false);
    }
  }

  return (
    <span className={`status-select status-${task.status.toLowerCase().replace("_", "-")}`}>
      <select
        value={task.status}
        disabled={saving}
        onChange={(event) => change(event.target.value)}
        aria-label={`Status of ${task.title}`}
      >
        {statuses.map((status) => (
          <option key={status} value={status}>
            {LABELS[status] ?? status}
          </option>
        ))}
      </select>
      <ChevronDown size={13} aria-hidden="true" />
    </span>
  );
}

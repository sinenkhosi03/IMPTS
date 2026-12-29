import {
  CalendarDays,
  ChevronDown,
  CirclePlus,
  Clock3,
  Pencil,
  Trash2,
  Search,
  SlidersHorizontal,
} from "lucide-react";
import { useMemo, useState } from "react";
import StatusSelect from "../components/tasks/StatusSelect";
import TaskFormModal from "../components/tasks/TaskFormModal";
import { useAppData } from "../state/AppDataContext";
import { errorMessage, type Task } from "../services/api";
import "./TasksPage.css";

/** Turns a backend enum value such as IN_PROGRESS into "In Progress" for display. */
function titleCase(value: string) {
  return value
    .toLowerCase()
    .split("_")
    .map((word) => word.charAt(0).toUpperCase() + word.slice(1))
    .join(" ");
}

/** Splits an ISO deadline into date and time parts for the row layout. */
function splitDeadline(deadline: string) {
  const normalised = deadline.replace(/\//g, "-").replace(" ", "T");
  const [date = deadline, time = ""] = normalised.split("T");
  return { date, time: time.slice(0, 5) };
}

export default function TasksPage() {
  const { tasks, meta, loading, error, completeTask, reopenTask, deleteTask } = useAppData();

  const [query, setQuery] = useState("");
  const [category, setCategory] = useState("All");
  const [status, setStatus] = useState("All");
  const [showForm, setShowForm] = useState(false);
  const [editingTask, setEditingTask] = useState<Task | null>(null);
  const [busyId, setBusyId] = useState<string | null>(null);
  const [actionError, setActionError] = useState("");

  const categories = ["All", ...(meta?.categories ?? [])];
  const statuses = meta?.statuses ?? [];

  const filteredTasks = useMemo(() => {
    return tasks.filter((task) => {
      const search = query.toLowerCase();
      const matchesSearch =
        task.title.toLowerCase().includes(search) ||
        (task.description ?? "").toLowerCase().includes(search);
      const matchesCategory = category === "All" || task.category === category;
      const matchesStatus = status === "All" || task.status === status;
      return matchesSearch && matchesCategory && matchesStatus;
    }).sort((a, b) => a.deadline.localeCompare(b.deadline));
  }, [tasks, query, category, status]);

  /**
   * Completing a task removes only it from the saved schedule (other tasks keep
   * their times); reopening it gives it a slot again.
   */
  async function toggleComplete(task: Task) {
    try {
      setActionError("");
      setBusyId(task.id);
      if (task.status === "DONE") {
        await reopenTask(task.id);
      } else {
        await completeTask(task.id);
      }
    } catch (err) {
      setActionError(errorMessage(err, "We couldn't update this task. Please try again."));
    } finally {
      setBusyId(null);
    }
  }

  async function removeTask(task: Task) {
    if (!window.confirm(`Delete "${task.title}"? This can't be undone.`)) return;
    try {
      setActionError("");
      await deleteTask(task.id);
    } catch (err) {
      setActionError(errorMessage(err, "We couldn't delete this task. Please try again."));
    }
  }

  function formatDuration(minutes: number) {
    const hours = Math.floor(minutes / 60);
    const rest = minutes % 60;
    if (hours === 0) return `${rest} min`;
    return rest === 0 ? `${hours} h` : `${hours} h ${rest} min`;
  }

  return (
    <div className="tasks-page">
      <header className="tasks-header">
        <div>
          <span className="tasks-eyebrow">Your task space</span>
          <h1>Tasks</h1>
          <p>Create, organise and keep track of what needs your attention.</p>
        </div>
        <button className="tasks-add-button" onClick={() => setShowForm(true)}>
          <CirclePlus size={18} />
          Add Task
        </button>
      </header>

      <section className="tasks-toolbar">
        <label className="tasks-search">
          <Search size={18} />
          <input
            value={query}
            onChange={(event) => setQuery(event.target.value)}
            placeholder="Search tasks..."
          />
        </label>

        <label className="tasks-select">
          <SlidersHorizontal size={16} />
          <select value={status} onChange={(event) => setStatus(event.target.value)}>
            <option value="All">All statuses</option>
            {statuses.map((item) => (
              <option key={item} value={item}>
                {titleCase(item)}
              </option>
            ))}
          </select>
          <ChevronDown size={15} />
        </label>
      </section>

      <div className="category-tabs">
        {categories.map((item) => (
          <button
            key={item}
            className={`category-tab ${category === item ? "active" : ""} ${
              item !== "All" ? item.toLowerCase() : ""
            }`}
            onClick={() => setCategory(item)}
          >
            {item === "All" ? "All" : titleCase(item)}
          </button>
        ))}
      </div>

      {(error || actionError) && (
        <div className="tasks-empty">
          <p>{error || actionError}</p>
        </div>
      )}
      {loading && (
        <div className="tasks-empty">
          <p>Loading tasks...</p>
        </div>
      )}

      <section className="task-list">
        <div className="task-list-heading">
          <span>{filteredTasks.length} tasks</span>
          <span>Sorted by deadline</span>
        </div>

        {filteredTasks.map((task) => {
          const { date, time } = splitDeadline(task.deadline);
          const isDone = task.status === "DONE";

          return (
            <article className={`task-row ${isDone ? "completed" : ""}`} key={task.id}>
              <button
                className="task-check"
                onClick={() => toggleComplete(task)}
                disabled={busyId === task.id}
                aria-pressed={isDone}
                aria-label={isDone ? `Mark ${task.title} as not done` : `Mark ${task.title} as completed`}
              >
                {isDone && "✓"}
              </button>

              <div className="task-main">
                <div className="task-title-line">
                  <h3>{task.title}</h3>
                  <span className={`task-category ${task.category.toLowerCase()}`}>
                    {titleCase(task.category)}
                  </span>
                  {task.pinnedDate && (
                    <span className="task-pinned" title="Added to this day from the Schedule page">
                      On {task.pinnedDate}
                    </span>
                  )}
                </div>
                <p>{task.description}</p>
              </div>

              <div className="task-date">
                <CalendarDays size={15} />
                <div>
                  <strong>{date}</strong>
                  <span>{time}</span>
                </div>
              </div>

              <div className="task-duration">
                <Clock3 size={15} />
                <span>{formatDuration(task.durationMinutes)}</span>
              </div>

              <span className={`importance ${task.importance.toLowerCase()}`}>
                {titleCase(task.importance)}
              </span>

              <StatusSelect task={task} onError={setActionError} />

              <div className="task-actions">
                <button
                  className="task-menu"
                  aria-label={`Edit ${task.title}`}
                  title="Edit task"
                  onClick={() => setEditingTask(task)}
                >
                  <Pencil size={17} />
                </button>
                <button
                  className="task-menu task-delete-button"
                  aria-label={`Delete ${task.title}`}
                  title="Delete task"
                  onClick={() => removeTask(task)}
                >
                  <Trash2 size={18} />
                </button>
              </div>
            </article>
          );
        })}

        {!loading && filteredTasks.length === 0 && (
          <div className="tasks-empty">
            <Search size={28} />
            <h3>No tasks found</h3>
            <p>
              {tasks.length === 0
                ? "Add your first task to get started."
                : "Try another search or filter."}
            </p>
          </div>
        )}
      </section>

      {showForm && <TaskFormModal onClose={() => setShowForm(false)} />}
      {editingTask && (
        <TaskFormModal task={editingTask} onClose={() => setEditingTask(null)} />
      )}
    </div>
  );
}

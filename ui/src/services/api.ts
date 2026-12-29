/**
 * The only module in the frontend that talks to the API.
 *
 * Every page and component goes through the exported `*Api` objects (usually via
 * the AppData context) rather than calling `fetch` itself, so the base URL,
 * error shape and response types are defined once. `request()` also attaches
 * the signed-in user's bearer token to every call, so authentication is
 * transparent to callers.
 */

export type Category = string;
export type Weight = string;
export type TaskStatus = string;

export type Task = {
  id: string;
  title: string;
  description: string;
  category: Category;
  deadline: string;
  durationMinutes: number;
  importance: Weight;
  effort: Weight;
  status: TaskStatus;
  /** When the task was marked done, or null while it's still open. */
  completedAt: string | null;
  /**
   * "YYYY-MM-DD" when the task was added to a specific day from the Schedule
   * page; it then always sits after that day's last task. Null otherwise.
   */
  pinnedDate: string | null;
};

export type TaskInput = Omit<Task, "id" | "status" | "completedAt" | "pinnedDate"> & {
  status?: TaskStatus;
  pinnedDate?: string | null;
};

export type LongTaskMode = "split" | "limit";
export type FocusLeaveBehaviour = "pause" | "keep";

export type User = {
  id: string;
  fullName: string;
  email: string;
};

export type AuthResponse = {
  user: User;
  token: string;
};

export type RegisterResponse = {
  user: User;
  message: string;
};

/** Planning preferences the server uses to (re)build the saved schedule. */
export type Settings = {
  strategyId: string;
  focusCategory: Category;
  /** "HH:mm" — start of the daily availability window. */
  dayStart: string;
  /** "HH:mm" — end of the daily availability window. */
  dayEnd: string;
  /** "YYYY-MM-DDTHH:mm", or null to start scheduling from "now". */
  scheduleStart: string | null;
  /** Tasks longer than one day's hours: split across days, or not allowed. */
  longTaskMode: LongTaskMode;
  /** What happens to a running focus timer when the user leaves the Focus page. */
  focusOnLeave: FocusLeaveBehaviour;
  /** Category name → "#rrggbb". */
  categoryColors: Record<string, string>;
};

export type Note = {
  id: string;
  title: string;
  body: string;
  tag: string;
  createdAt: string;
  updatedAt: string | null;
};

export type NoteInput = Pick<Note, "title" | "body" | "tag">;

export type ScheduledItem = {
  task: Task;
  startTime: string;
  endTime: string;
  deadlineClash: boolean;
  /** For a long task split across days: which part this slot is (1-based)… */
  part?: number;
  /** …out of how many. 1 for a normal task. */
  parts?: number;
};

/** The user's saved schedule, optionally filtered to one date or a date range. */
export type CurrentScheduleResponse = {
  strategy: string;
  strategyId: string;
  focusCategory: Category;
  items: ScheduledItem[];
  /** Minutes and clashes for the returned (filtered) items only. */
  totalScheduledMinutes: number;
  deadlineClashes: number;
  dayStart: string;
  dayEnd: string;
  generatedAt: string;
  /** Number of items in the whole saved schedule, not just the filtered range. */
  totalItems: number;
};

/** Mirrors what each backend strategy reports about itself via GET /api/strategies. */
export type StrategyInfo = {
  id: string;
  name: string;
  description: string;
  howItWorks: string[];
  bestFor: string;
  usesFocusCategory: boolean;
  /** 3-5 things this strategy does well. */
  strengths: string[];
  /** 3-5 things this strategy sacrifices to get those strengths. */
  limitations: string[];
  /** One sentence: "Prioritises X — at the cost of Y." */
  tradeOff: string;
};

/** The backend enum vocabularies, so dropdown options aren't retyped in the UI. */
export type Meta = {
  categories: Category[];
  weights: { name: Weight; weight: number }[];
  statuses: TaskStatus[];
};

const API_URL = "http://localhost:8080/api";
const TOKEN_KEY = "imtps.token";

/**
 * "You've been signed out" — dispatched whenever a request comes back 401, so
 * AuthContext can clear its state and the router can bounce back to /login,
 * without every page needing to know how auth works.
 */
export const UNAUTHORIZED_EVENT = "imtps:unauthorized";

export function getToken(): string | null {
  return localStorage.getItem(TOKEN_KEY);
}

export function setToken(token: string) {
  localStorage.setItem(TOKEN_KEY, token);
}

export function clearToken() {
  localStorage.removeItem(TOKEN_KEY);
}

/** Shown when the browser can't reach the backend at all (it throws "Failed to fetch"). */
const SERVER_UNREACHABLE =
  "We couldn't reach the IMTPS server. Please check that it's running and that you're online, then try again.";

/** Fallbacks for when the server replies with an error but no readable message. */
function fallbackMessage(status: number) {
  if (status === 400) return "Some of the details you entered aren't valid. Please check them and try again.";
  if (status === 401) return "Your session has expired. Please sign in again.";
  if (status === 403) return "You don't have permission to do that.";
  if (status === 404) return "We couldn't find what you were looking for. It may have been deleted.";
  if (status === 409) return "That conflicts with something that already exists.";
  if (status >= 500) return "Something went wrong on our side. Please try again in a moment.";
  return "Something went wrong. Please try again.";
}

/**
 * Error thrown by every API call. `message` is always a plain-language sentence
 * that is safe to show to the user as-is.
 */
export class ApiError extends Error {
  readonly status: number;

  constructor(status: number, message: string) {
    super(message);
    this.name = "ApiError";
    this.status = status;
  }
}

/** Turns anything thrown by an API call into a message a user can understand. */
export function errorMessage(err: unknown, fallback = "Something went wrong. Please try again.") {
  if (err instanceof ApiError) return err.message;
  if (err instanceof TypeError) return SERVER_UNREACHABLE;
  return fallback;
}

/** Endpoints where a 401 means "wrong credentials", not "your session ended". */
const CREDENTIAL_ENDPOINTS = ["/auth/login", "/auth/register"];

async function request<T>(path: string, options?: RequestInit): Promise<T> {
  const token = getToken();

  let response: Response;
  try {
    response = await fetch(`${API_URL}${path}`, {
      ...options,
      headers: {
        "Content-Type": "application/json",
        ...(token ? { Authorization: `Bearer ${token}` } : {}),
        ...options?.headers,
      },
    });
  } catch {
    // fetch only rejects when no response arrived at all (server down, offline, CORS).
    throw new ApiError(0, SERVER_UNREACHABLE);
  }

  if (response.status === 401 && !CREDENTIAL_ENDPOINTS.includes(path)) {
    clearToken();
    window.dispatchEvent(new Event(UNAUTHORIZED_EVENT));
  }

  if (!response.ok) {
    const body = await response.json().catch(() => null);
    const serverMessage = typeof body?.error === "string" ? body.error.trim() : "";
    throw new ApiError(response.status, serverMessage || fallbackMessage(response.status));
  }

  if (response.status === 204) return undefined as T;
  return response.json();
}

export const authApi = {
  /** Creates the account only — it does not sign the user in. */
  register: (fullName: string, email: string, password: string) =>
    request<RegisterResponse>("/auth/register", {
      method: "POST",
      body: JSON.stringify({ fullName, email, password }),
    }),
  login: (email: string, password: string) =>
    request<AuthResponse>("/auth/login", {
      method: "POST",
      body: JSON.stringify({ email, password }),
    }),
  me: () => request<User>("/auth/me"),
  logout: () => request<{ loggedOut: boolean }>("/auth/logout", { method: "POST" }),
};

export const accountApi = {
  updateName: (fullName: string) =>
    request<User>("/account/profile", { method: "PUT", body: JSON.stringify({ fullName }) }),
  changePassword: (currentPassword: string, newPassword: string) =>
    request<{ changed: boolean }>("/account/password", {
      method: "PUT",
      body: JSON.stringify({ currentPassword, newPassword }),
    }),
};

export const taskApi = {
  getAll: () => request<Task[]>("/tasks"),
  create: (task: TaskInput) =>
    request<Task>("/tasks", { method: "POST", body: JSON.stringify(task) }),
  /** Saves edits. The server rebuilds the schedule afterwards. */
  update: (task: Task) =>
    request<Task>(`/tasks/${task.id}`, { method: "PUT", body: JSON.stringify(task) }),
  /** Marks done and removes only this task from the schedule; other tasks keep their times. */
  complete: (id: string) => request<Task>(`/tasks/${id}/complete`, { method: "POST" }),
  /** Moves a done task back to "to do"; the server gives it a slot again. */
  reopen: (id: string) => request<Task>(`/tasks/${id}/reopen`, { method: "POST" }),
  /**
   * Sets the status directly. Done removes only this task from the schedule;
   * reopening a done task rebuilds it; To do ↔ In progress moves nothing.
   */
  setStatus: (id: string, status: TaskStatus) =>
    request<Task>(`/tasks/${id}/status`, { method: "POST", body: JSON.stringify({ status }) }),
  remove: (id: string) => request<void>(`/tasks/${id}`, { method: "DELETE" }),
};

export const notesApi = {
  getAll: () => request<Note[]>("/notes"),
  create: (note: NoteInput) =>
    request<Note>("/notes", { method: "POST", body: JSON.stringify(note) }),
  update: (id: string, note: NoteInput) =>
    request<Note>(`/notes/${id}`, { method: "PUT", body: JSON.stringify(note) }),
  remove: (id: string) => request<void>(`/notes/${id}`, { method: "DELETE" }),
};

export const settingsApi = {
  get: () => request<Settings>("/settings"),
  /** Saves settings; the server rebuilds the schedule with them. */
  update: (settings: Partial<Settings>) =>
    request<Settings>("/settings", { method: "PUT", body: JSON.stringify(settings) }),
};

export const strategyApi = {
  getAll: () => request<StrategyInfo[]>("/strategies"),
};

export const metaApi = {
  get: () => request<Meta>("/meta"),
};

export const scheduleApi = {
  /**
   * Reads the saved schedule. Passing a date ("YYYY-MM-DD") only filters it —
   * nothing is rescheduled by viewing a different day.
   */
  current: (date?: string) =>
    request<CurrentScheduleResponse>(
      `/schedules/current${date ? `?date=${encodeURIComponent(date)}` : ""}`,
    ),
  /** Same as `current`, filtered to slots starting between two dates (inclusive). */
  range: (from: string, to: string) =>
    request<CurrentScheduleResponse>(
      `/schedules/current?from=${encodeURIComponent(from)}&to=${encodeURIComponent(to)}`,
    ),
};

/** "2026-09-19" for a Date, in the user's local time zone. */
export function toDateKey(date: Date) {
  const year = date.getFullYear();
  const month = String(date.getMonth() + 1).padStart(2, "0");
  const day = String(date.getDate()).padStart(2, "0");
  return `${year}-${month}-${day}`;
}

import {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useMemo,
  useState,
  type ReactNode,
} from "react";
import { useAuth } from "../context/AuthContext";
import type { Task } from "../services/api";
import { useAppData } from "./AppDataContext";

/**
 * The focus session lives here — above the pages — so it survives switching
 * tabs. It is saved per account in localStorage, so a refresh doesn't lose it
 * either.
 *
 * Time is stored as "elapsed so far" plus "running since", not as a ticking
 * counter, so it stays accurate whether or not the Focus page is on screen.
 *
 * A session ends only when its task is completed or deleted (or the user
 * explicitly switches to another task / ends it).
 */

type StoredSession = {
  taskId: string;
  /** Focused time banked before the current run, in ms. */
  elapsedMs: number;
  /** Epoch ms when the current run started, or null while paused. */
  runningSince: number | null;
};

type FocusSessionValue = {
  /** The task being focused on, or null. */
  task: Task | null;
  running: boolean;
  totalSeconds: number;
  secondsLeft: number;
  /** Seconds already focused in this session. */
  elapsedSeconds: number;
  /** Starts a fresh session on this task (and marks it In progress). */
  begin: (task: Task) => Promise<void>;
  start: () => void;
  pause: () => void;
  reset: () => void;
  /** Ends the session without touching the task. */
  end: () => void;
};

const FocusSessionContext = createContext<FocusSessionValue | null>(null);

function storageKey(userId: string) {
  return `imtps.focus.${userId}`;
}

function readStored(userId: string | undefined): StoredSession | null {
  if (!userId) return null;
  try {
    const raw = localStorage.getItem(storageKey(userId));
    return raw ? (JSON.parse(raw) as StoredSession) : null;
  } catch {
    return null;
  }
}

export function FocusSessionProvider({ children }: { children: ReactNode }) {
  const { user } = useAuth();
  const { tasks, loading, setTaskStatus } = useAppData();
  const userId = user?.id;

  const [session, setSession] = useState<StoredSession | null>(() => readStored(userId));
  const [now, setNow] = useState(() => Date.now());

  // Persist every change.
  useEffect(() => {
    if (!userId) return;
    if (session) localStorage.setItem(storageKey(userId), JSON.stringify(session));
    else localStorage.removeItem(storageKey(userId));
  }, [session, userId]);

  const task = useMemo(
    () => (session ? tasks.find((item) => item.id === session.taskId) ?? null : null),
    [session, tasks],
  );

  // The session ends once its task is completed or deleted.
  useEffect(() => {
    if (loading || !session) return;
    if (!task || task.status === "DONE") setSession(null);
  }, [loading, session, task]);

  const totalSeconds = Math.max((task?.durationMinutes ?? 0) * 60, 60);
  const running = Boolean(session?.runningSince);
  const elapsedMs = session
    ? session.elapsedMs + (session.runningSince ? now - session.runningSince : 0)
    : 0;
  const elapsedSeconds = Math.min(Math.floor(elapsedMs / 1000), totalSeconds);
  const secondsLeft = Math.max(totalSeconds - elapsedSeconds, 0);

  // Tick while running (on any page), and stop cleanly at zero.
  useEffect(() => {
    if (!running) return;
    const timer = window.setInterval(() => setNow(Date.now()), 1000);
    return () => window.clearInterval(timer);
  }, [running]);

  useEffect(() => {
    if (running && secondsLeft === 0) {
      setSession((current) =>
        current ? { ...current, elapsedMs: totalSeconds * 1000, runningSince: null } : current,
      );
    }
  }, [running, secondsLeft, totalSeconds]);

  const start = useCallback(() => {
    const at = Date.now();
    setNow(at);
    setSession((current) =>
      current && !current.runningSince ? { ...current, runningSince: at } : current,
    );
  }, []);

  const pause = useCallback(() => {
    const at = Date.now();
    setNow(at);
    setSession((current) =>
      current && current.runningSince
        ? { ...current, elapsedMs: current.elapsedMs + (at - current.runningSince), runningSince: null }
        : current,
    );
  }, []);

  const reset = useCallback(() => {
    setSession((current) => (current ? { ...current, elapsedMs: 0, runningSince: null } : current));
  }, []);

  const end = useCallback(() => setSession(null), []);

  const begin = useCallback(async (next: Task) => {
    setSession({ taskId: next.id, elapsedMs: 0, runningSince: null });
    // Picking a task to focus on means you've started it. To do → In progress
    // doesn't move anything on the schedule.
    if (next.status === "TO_DO") {
      await setTaskStatus(next.id, "IN_PROGRESS");
    }
  }, [setTaskStatus]);

  const value = useMemo<FocusSessionValue>(
    () => ({ task, running, totalSeconds, secondsLeft, elapsedSeconds, begin, start, pause, reset, end }),
    [task, running, totalSeconds, secondsLeft, elapsedSeconds, begin, start, pause, reset, end],
  );

  return <FocusSessionContext.Provider value={value}>{children}</FocusSessionContext.Provider>;
}

export function useFocusSession() {
  const context = useContext(FocusSessionContext);
  if (!context) throw new Error("useFocusSession must be used inside a FocusSessionProvider");
  return context;
}

import {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useMemo,
  useState,
  type ReactNode,
} from "react";
import {
  errorMessage,
  metaApi,
  settingsApi,
  strategyApi,
  taskApi,
  type Category,
  type Meta,
  type Settings,
  type StrategyInfo,
  type Task,
  type TaskInput,
  type TaskStatus,
} from "../services/api";

/**
 * Holds the backend-owned data the whole app shares, so a task created on one
 * page is immediately visible on every other page.
 *
 * What lives here:
 *  - tasks, strategies, meta and settings: all fetched from the backend.
 *  - scheduleVersion: bumped whenever something happened that changes the
 *    saved schedule (a task was added, edited, completed, reopened or deleted,
 *    or settings were saved). Pages that show the schedule re-read it when this
 *    changes — they never regenerate it themselves.
 *
 * The planning selection (strategy + focus category) is part of the user's
 * settings on the server, so it follows the account rather than the browser.
 */

type PlanningSelection = {
  strategyId: string;
  focusCategory: Category;
};

type AppData = {
  tasks: Task[];
  strategies: StrategyInfo[];
  meta: Meta | null;
  settings: Settings | null;

  loading: boolean;
  error: string;

  selection: PlanningSelection;
  setStrategyId: (strategyId: string) => Promise<void>;
  setFocusCategory: (focusCategory: Category) => Promise<void>;

  /** The full record for the currently selected strategy, once strategies have loaded. */
  selectedStrategy: StrategyInfo | null;

  /** Changes whenever the saved schedule may have changed. */
  scheduleVersion: number;

  refresh: () => Promise<void>;
  createTask: (task: TaskInput) => Promise<Task>;
  updateTask: (task: Task) => Promise<Task>;
  completeTask: (id: string) => Promise<Task>;
  reopenTask: (id: string) => Promise<Task>;
  /** Sets To do / In progress / Done directly (see taskApi.setStatus for schedule effects). */
  setTaskStatus: (id: string, status: TaskStatus) => Promise<Task>;
  deleteTask: (id: string) => Promise<void>;
  saveSettings: (settings: Partial<Settings>) => Promise<Settings>;
};

const AppDataContext = createContext<AppData | null>(null);

/** Sets (or, with no colours, clears) the --cat-<category> CSS variables on the page. */
export function applyCategoryColors(colors?: Record<string, string>) {
  const style = document.documentElement.style;
  for (let index = style.length - 1; index >= 0; index--) {
    const name = style[index];
    if (name.startsWith("--cat-")) style.removeProperty(name);
  }
  Object.entries(colors ?? {}).forEach(([category, color]) => {
    style.setProperty(`--cat-${category.toLowerCase()}`, color);
  });
}

/** Browser-wide keys from older versions that could leak one user's data into another's session. */
const LEGACY_KEYS = [
  "imtps.notes",
  "imtps.planningSelection",
  "imtps.currentSchedule",
  "imtps.defaultFocusMinutes",
];

export function AppDataProvider({ children }: { children: ReactNode }) {
  const [tasks, setTasks] = useState<Task[]>([]);
  const [strategies, setStrategies] = useState<StrategyInfo[]>([]);
  const [meta, setMeta] = useState<Meta | null>(null);
  const [settings, setSettings] = useState<Settings | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [scheduleVersion, setScheduleVersion] = useState(0);

  const bumpSchedule = useCallback(() => setScheduleVersion((value) => value + 1), []);

  const load = useCallback(async () => {
    try {
      setLoading(true);
      setError("");

      const [loadedTasks, loadedStrategies, loadedMeta, loadedSettings] = await Promise.all([
        taskApi.getAll(),
        strategyApi.getAll(),
        metaApi.get(),
        settingsApi.get(),
      ]);

      setTasks(loadedTasks);
      setStrategies(loadedStrategies);
      setMeta(loadedMeta);
      setSettings(loadedSettings);
      bumpSchedule();
    } catch (err) {
      setError(errorMessage(err, "We couldn't load your data. Please refresh the page."));
    } finally {
      setLoading(false);
    }
  }, [bumpSchedule]);

  useEffect(() => {
    LEGACY_KEYS.forEach((key) => localStorage.removeItem(key));
    load();
  }, [load]);

  const replaceTask = useCallback((updated: Task) => {
    setTasks((current) => current.map((item) => (item.id === updated.id ? updated : item)));
  }, []);

  const createTask = useCallback(async (task: TaskInput) => {
    const created = await taskApi.create(task);
    setTasks((current) => [...current, created]);
    bumpSchedule();
    return created;
  }, [bumpSchedule]);

  const updateTask = useCallback(async (task: Task) => {
    const updated = await taskApi.update(task);
    replaceTask(updated);
    bumpSchedule();
    return updated;
  }, [replaceTask, bumpSchedule]);

  const completeTask = useCallback(async (id: string) => {
    const updated = await taskApi.complete(id);
    replaceTask(updated);
    bumpSchedule();
    return updated;
  }, [replaceTask, bumpSchedule]);

  const reopenTask = useCallback(async (id: string) => {
    const updated = await taskApi.reopen(id);
    replaceTask(updated);
    bumpSchedule();
    return updated;
  }, [replaceTask, bumpSchedule]);

  const setTaskStatus = useCallback(async (id: string, status: TaskStatus) => {
    const updated = await taskApi.setStatus(id, status);
    replaceTask(updated);
    bumpSchedule();
    return updated;
  }, [replaceTask, bumpSchedule]);

  const deleteTask = useCallback(async (id: string) => {
    await taskApi.remove(id);
    setTasks((current) => current.filter((item) => item.id !== id));
    bumpSchedule();
  }, [bumpSchedule]);

  const saveSettings = useCallback(async (changes: Partial<Settings>) => {
    const saved = await settingsApi.update(changes);
    setSettings(saved);
    bumpSchedule();
    return saved;
  }, [bumpSchedule]);

  const setStrategyId = useCallback(async (strategyId: string) => {
    await saveSettings({ strategyId });
  }, [saveSettings]);

  const setFocusCategory = useCallback(async (focusCategory: Category) => {
    await saveSettings({ focusCategory });
  }, [saveSettings]);

  // Category colours are account settings; exposing them as CSS variables
  // (--cat-academic, ...) lets every page's styles pick them up.
  useEffect(() => {
    applyCategoryColors(settings?.categoryColors);
  }, [settings?.categoryColors]);

  const selection = useMemo<PlanningSelection>(
    () => ({
      strategyId: settings?.strategyId ?? "",
      focusCategory: settings?.focusCategory ?? "",
    }),
    [settings],
  );

  const value = useMemo<AppData>(
    () => ({
      tasks,
      strategies,
      meta,
      settings,
      loading,
      error,
      selection,
      setStrategyId,
      setFocusCategory,
      selectedStrategy: strategies.find((item) => item.id === selection.strategyId) ?? null,
      scheduleVersion,
      refresh: load,
      createTask,
      updateTask,
      completeTask,
      reopenTask,
      setTaskStatus,
      deleteTask,
      saveSettings,
    }),
    [
      tasks,
      strategies,
      meta,
      settings,
      loading,
      error,
      selection,
      setStrategyId,
      setFocusCategory,
      scheduleVersion,
      load,
      createTask,
      updateTask,
      completeTask,
      reopenTask,
      setTaskStatus,
      deleteTask,
      saveSettings,
    ],
  );

  return <AppDataContext.Provider value={value}>{children}</AppDataContext.Provider>;
}

export function useAppData() {
  const context = useContext(AppDataContext);

  if (!context) {
    throw new Error("useAppData must be used inside an AppDataProvider");
  }

  return context;
}

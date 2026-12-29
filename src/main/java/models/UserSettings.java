package models;

import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import utils.Category;

/**
 * One user's planning preferences, persisted in the {@code user_settings} table.
 *
 * <p>These are the inputs the server needs to rebuild a user's schedule on its own: strategy, focus category, the daily
 * availability window, the earliest moment scheduling may begin, and how to treat tasks longer than one day's availability. It also
 * carries two purely presentational preferences that should follow the account rather than the browser: what happens to a focus
 * session when the user leaves the Focus page, and the colour used for each category.</p>
 */
public class UserSettings {

    public static final String DEFAULT_STRATEGY = "deadline";
    public static final LocalTime DEFAULT_DAY_START = LocalTime.of(8, 0);
    public static final LocalTime DEFAULT_DAY_END = LocalTime.of(20, 0);

    /** Long tasks are split into parts across as many days as they need. */
    public static final String LONG_TASKS_SPLIT = "split";
    /** A task may not be longer than one day's available hours. */
    public static final String LONG_TASKS_LIMIT = "limit";

    /** Leaving the Focus page pauses the timer. */
    public static final String FOCUS_LEAVE_PAUSE = "pause";
    /** Leaving the Focus page keeps the timer running. */
    public static final String FOCUS_LEAVE_KEEP = "keep";

    /** Default category colours (match the app's original palette). */
    public static final Map<String, String> DEFAULT_COLORS;
    static {
        Map<String, String> colors = new LinkedHashMap<>();
        colors.put("ACADEMIC", "#648cff");
        colors.put("FAMILY", "#ef8b57");
        colors.put("HEALTH", "#2cc5a4");
        colors.put("LEISURE", "#9a72f5");
        DEFAULT_COLORS = Collections.unmodifiableMap(colors);
    }

    private final String userId;
    private final String strategyId;
    private final Category focusCategory;
    private final LocalTime dayStart;
    private final LocalTime dayEnd;
    /** Earliest moment the scheduler may place work. {@code null} means "from now". */
    private final LocalDateTime scheduleStart;
    private final String longTaskMode;
    private final String focusOnLeave;
    private final Map<String, String> categoryColors;

    public UserSettings(String userId, String strategyId, Category focusCategory,
                        LocalTime dayStart, LocalTime dayEnd, LocalDateTime scheduleStart,
                        String longTaskMode, String focusOnLeave, Map<String, String> categoryColors) {
        this.userId = userId;
        this.strategyId = strategyId;
        this.focusCategory = focusCategory;
        this.dayStart = dayStart;
        this.dayEnd = dayEnd;
        this.scheduleStart = scheduleStart;
        this.longTaskMode = longTaskMode == null ? LONG_TASKS_SPLIT : longTaskMode;
        this.focusOnLeave = focusOnLeave == null ? FOCUS_LEAVE_PAUSE : focusOnLeave;

        // Always a full map: defaults for anything missing.
        Map<String, String> colors = new LinkedHashMap<>(DEFAULT_COLORS);
        if (categoryColors != null) colors.putAll(categoryColors);
        this.categoryColors = Collections.unmodifiableMap(colors);
    }

    /** The settings a brand-new account starts with. */
    public static UserSettings defaults(String userId) {
        return new UserSettings(userId, DEFAULT_STRATEGY, Category.ACADEMIC, DEFAULT_DAY_START, DEFAULT_DAY_END, null,
                LONG_TASKS_SPLIT, FOCUS_LEAVE_PAUSE, null);
    }

    /** @return how many minutes of availability each day has */
    public long dailyWindowMinutes() {
        return java.time.Duration.between(dayStart, dayEnd).toMinutes();
    }

    public boolean splitsLongTasks() {
        return LONG_TASKS_SPLIT.equals(longTaskMode);
    }

    public String getUserId() { return userId; }
    public String getStrategyId() { return strategyId; }
    public Category getFocusCategory() { return focusCategory; }
    public LocalTime getDayStart() { return dayStart; }
    public LocalTime getDayEnd() { return dayEnd; }
    public LocalDateTime getScheduleStart() { return scheduleStart; }
    public String getLongTaskMode() { return longTaskMode; }
    public String getFocusOnLeave() { return focusOnLeave; }
    public Map<String, String> getCategoryColors() { return categoryColors; }
}

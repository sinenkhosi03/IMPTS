package models;

import java.util.Collections;
import java.util.List;

/**
 * A user's saved schedule as read back from the {@code schedules} and {@code scheduled_tasks} tables.
 *
 * <p>Unlike {@link Schedule} (which is produced fresh by the scheduler), this is the <em>persisted</em> plan: once it's written, every
 * page reads from it, so browsing to another date just filters these rows rather than re-running a strategy. It only changes when the
 * server deliberately rebuilds it (a task is added or edited, or planning settings change) or when a task is completed or deleted —
 * in which case that one row is removed and every other row keeps its time.</p>
 */
public class StoredSchedule {

    private final String id;
    private final String strategyId;
    private final String focusCategory;
    private final String dayStart;
    private final String dayEnd;
    private final String generatedAt;
    private final List<ScheduledTask> items;

    public StoredSchedule(String id, String strategyId, String focusCategory, String dayStart, String dayEnd,
                          String generatedAt, List<ScheduledTask> items) {
        this.id = id;
        this.strategyId = strategyId;
        this.focusCategory = focusCategory;
        this.dayStart = dayStart;
        this.dayEnd = dayEnd;
        this.generatedAt = generatedAt;
        this.items = Collections.unmodifiableList(items);
    }

    public String getId() { return id; }
    public String getStrategyId() { return strategyId; }
    public String getFocusCategory() { return focusCategory; }
    public String getDayStart() { return dayStart; }
    public String getDayEnd() { return dayEnd; }
    public String getGeneratedAt() { return generatedAt; }
    public List<ScheduledTask> getItems() { return items; }
}

package repositories;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import models.Schedule;
import models.ScheduledTask;
import models.StoredSchedule;
import models.Task;
import models.UserSettings;

/**
 * Persists each user's current schedule in {@code schedules} + {@code scheduled_tasks}.
 *
 * <p>A user has at most one schedule at a time: {@link #replace} swaps the old one out atomically. Completing or deleting a task only
 * removes that task's row via {@link #removeTask}, which leaves every other row — and therefore every other task's time — untouched.</p>
 */
public class ScheduleDB {

    public ScheduleDB() {
        DatabaseConnection.initializeDatabase();
    }

    /** Deletes the user's existing schedule (if any) and stores {@code schedule} in its place, in one transaction. */
    public void replace(String userId, UserSettings settings, Schedule schedule) {
        String scheduleId = UUID.randomUUID().toString();

        try (Connection connection = DatabaseConnection.getConnection()) {
            connection.setAutoCommit(false);
            try {
                deleteForUser(connection, userId);

                try (PreparedStatement insert = connection.prepareStatement(
                        "INSERT INTO schedules (id, user_id, strategy, focus_category, day_start, day_end, " +
                        "total_scheduled_minutes, deadline_clash_count, generated_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)")) {
                    insert.setString(1, scheduleId);
                    insert.setString(2, userId);
                    insert.setString(3, settings.getStrategyId());
                    insert.setString(4, settings.getFocusCategory().name());
                    insert.setString(5, settings.getDayStart().toString());
                    insert.setString(6, settings.getDayEnd().toString());
                    insert.setLong(7, schedule.getTotalScheduledMinutes());
                    insert.setInt(8, schedule.getDeadlineClashCount());
                    insert.setString(9, LocalDateTime.now().withNano(0).toString());
                    insert.executeUpdate();
                }

                try (PreparedStatement insertItem = connection.prepareStatement(
                        "INSERT INTO scheduled_tasks (schedule_id, task_id, sequence_order, start_time, end_time, " +
                        "deadline_slack_minutes, has_deadline_clash) VALUES (?, ?, ?, ?, ?, ?, ?)")) {
                    int order = 0;
                    for (ScheduledTask item : schedule.getScheduledTasks()) {
                        insertItem.setString(1, scheduleId);
                        insertItem.setString(2, item.getTask().getId());
                        insertItem.setInt(3, order++);
                        insertItem.setString(4, item.getStartTime().toString());
                        insertItem.setString(5, item.getEndTime().toString());
                        insertItem.setLong(6, item.getDeadlineSlackMinutes());
                        insertItem.setInt(7, item.hasDeadlineClash() ? 1 : 0);
                        insertItem.addBatch();
                    }
                    insertItem.executeBatch();
                }

                connection.commit();
            } catch (SQLException e) {
                connection.rollback();
                throw e;
            }
        } catch (SQLException e) {
            throw new RuntimeException("Could not save schedule to database.", e);
        }
    }

    /**
     * Reads the user's current schedule.
     *
     * @param tasksById the user's tasks, used to attach full task details to each row; rows whose task no longer exists are skipped
     * @return the stored schedule, or {@code null} if the user has never had one generated
     */
    public StoredSchedule findCurrent(String userId, Map<String, Task> tasksById) {
        try (Connection connection = DatabaseConnection.getConnection()) {
            String scheduleId;
            String strategy;
            String focus;
            String dayStart;
            String dayEnd;
            String generatedAt;

            try (PreparedStatement query = connection.prepareStatement(
                    "SELECT * FROM schedules WHERE user_id = ? ORDER BY generated_at DESC LIMIT 1")) {
                query.setString(1, userId);
                try (ResultSet row = query.executeQuery()) {
                    if (!row.next()) return null;
                    scheduleId = row.getString("id");
                    strategy = row.getString("strategy");
                    focus = row.getString("focus_category");
                    dayStart = row.getString("day_start");
                    dayEnd = row.getString("day_end");
                    generatedAt = row.getString("generated_at");
                }
            }

            List<ScheduledTask> items = new ArrayList<>();
            try (PreparedStatement query = connection.prepareStatement(
                    "SELECT * FROM scheduled_tasks WHERE schedule_id = ? ORDER BY start_time, sequence_order")) {
                query.setString(1, scheduleId);
                try (ResultSet row = query.executeQuery()) {
                    while (row.next()) {
                        Task task = tasksById.get(row.getString("task_id"));
                        if (task == null) continue;
                        items.add(new ScheduledTask(
                                task,
                                LocalDateTime.parse(row.getString("start_time")),
                                LocalDateTime.parse(row.getString("end_time"))));
                    }
                }
            }

            return new StoredSchedule(scheduleId, strategy, focus, dayStart, dayEnd, generatedAt, items);
        } catch (SQLException e) {
            throw new RuntimeException("Could not read schedule from database.", e);
        }
    }

    /**
     * Adds one slot to the end of the user's existing schedule without touching any other row.
     *
     * @return {@code false} if the user has no saved schedule yet (the caller should build one instead)
     */
    public boolean append(String userId, ScheduledTask item) {
        try (Connection connection = DatabaseConnection.getConnection()) {
            String scheduleId;
            try (PreparedStatement query = connection.prepareStatement(
                    "SELECT id FROM schedules WHERE user_id = ? ORDER BY generated_at DESC LIMIT 1")) {
                query.setString(1, userId);
                try (ResultSet row = query.executeQuery()) {
                    if (!row.next()) return false;
                    scheduleId = row.getString("id");
                }
            }

            try (PreparedStatement insert = connection.prepareStatement(
                    "INSERT INTO scheduled_tasks (schedule_id, task_id, sequence_order, start_time, end_time, " +
                    "deadline_slack_minutes, has_deadline_clash) " +
                    "VALUES (?, ?, (SELECT COALESCE(MAX(sequence_order), -1) + 1 FROM scheduled_tasks WHERE schedule_id = ?), ?, ?, ?, ?)")) {
                insert.setString(1, scheduleId);
                insert.setString(2, item.getTask().getId());
                insert.setString(3, scheduleId);
                insert.setString(4, item.getStartTime().toString());
                insert.setString(5, item.getEndTime().toString());
                insert.setLong(6, item.getDeadlineSlackMinutes());
                insert.setInt(7, item.hasDeadlineClash() ? 1 : 0);
                insert.executeUpdate();
            }
            return true;
        } catch (SQLException e) {
            throw new RuntimeException("Could not add task to schedule.", e);
        }
    }

    /** Removes one task (every part of it, if it was split) from the user's schedule without touching any other row. */
    public void removeTask(String userId, String taskId) {
        String sql = "DELETE FROM scheduled_tasks WHERE task_id = ? " +
                     "AND schedule_id IN (SELECT id FROM schedules WHERE user_id = ?)";

        try (
            Connection connection = DatabaseConnection.getConnection();
            PreparedStatement statement = connection.prepareStatement(sql)
        ) {
            statement.setString(1, taskId);
            statement.setString(2, userId);
            statement.executeUpdate();
        } catch (SQLException e) {
            throw new RuntimeException("Could not remove task from schedule.", e);
        }
    }

    private void deleteForUser(Connection connection, String userId) throws SQLException {
        try (PreparedStatement deleteItems = connection.prepareStatement(
                "DELETE FROM scheduled_tasks WHERE schedule_id IN (SELECT id FROM schedules WHERE user_id = ?)")) {
            deleteItems.setString(1, userId);
            deleteItems.executeUpdate();
        }
        try (PreparedStatement deleteSchedules = connection.prepareStatement(
                "DELETE FROM schedules WHERE user_id = ?")) {
            deleteSchedules.setString(1, userId);
            deleteSchedules.executeUpdate();
        }
    }
}

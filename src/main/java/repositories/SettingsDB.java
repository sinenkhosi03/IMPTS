package repositories;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import models.UserSettings;
import utils.Category;

/**
 * Stores each user's planning preferences in {@code user_settings} (one row per user).
 */
public class SettingsDB {

    public SettingsDB() {
        DatabaseConnection.initializeDatabase();
    }

    /** @return the user's saved settings, or the defaults if they have never saved any */
    public UserSettings find(String userId) {
        String sql = "SELECT * FROM user_settings WHERE user_id = ?";

        try (
            Connection connection = DatabaseConnection.getConnection();
            PreparedStatement statement = connection.prepareStatement(sql)
        ) {
            statement.setString(1, userId);
            try (ResultSet row = statement.executeQuery()) {
                if (!row.next()) return UserSettings.defaults(userId);

                String focus = row.getString("default_focus_category");
                String scheduleStart = row.getString("schedule_start");
                return new UserSettings(
                        userId,
                        row.getString("default_strategy"),
                        focus == null ? Category.ACADEMIC : Category.valueOf(focus),
                        LocalTime.parse(row.getString("day_start")),
                        LocalTime.parse(row.getString("day_end")),
                        scheduleStart == null || scheduleStart.isBlank() ? null : LocalDateTime.parse(scheduleStart),
                        row.getString("long_task_mode"),
                        row.getString("focus_on_leave"),
                        decodeColors(row.getString("category_colors")));
            }
        } catch (SQLException e) {
            throw new RuntimeException("Could not read settings from database.", e);
        }
    }

    /** Inserts or replaces the user's settings row. */
    public void save(UserSettings settings) {
        String sql =
                "INSERT INTO user_settings (id, user_id, default_strategy, default_focus_category, day_start, day_end, schedule_start, " +
                "long_task_mode, focus_on_leave, category_colors, updated_at) " +
                "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, datetime('now')) " +
                "ON CONFLICT(user_id) DO UPDATE SET " +
                "default_strategy = excluded.default_strategy, " +
                "default_focus_category = excluded.default_focus_category, " +
                "day_start = excluded.day_start, " +
                "day_end = excluded.day_end, " +
                "schedule_start = excluded.schedule_start, " +
                "long_task_mode = excluded.long_task_mode, " +
                "focus_on_leave = excluded.focus_on_leave, " +
                "category_colors = excluded.category_colors, " +
                "updated_at = datetime('now')";

        try (
            Connection connection = DatabaseConnection.getConnection();
            PreparedStatement statement = connection.prepareStatement(sql)
        ) {
            statement.setString(1, UUID.randomUUID().toString());
            statement.setString(2, settings.getUserId());
            statement.setString(3, settings.getStrategyId());
            statement.setString(4, settings.getFocusCategory().name());
            statement.setString(5, settings.getDayStart().toString());
            statement.setString(6, settings.getDayEnd().toString());
            statement.setString(7, settings.getScheduleStart() == null ? null : settings.getScheduleStart().toString());
            statement.setString(8, settings.getLongTaskMode());
            statement.setString(9, settings.getFocusOnLeave());
            statement.setString(10, encodeColors(settings.getCategoryColors()));
            statement.executeUpdate();
        } catch (SQLException e) {
            throw new RuntimeException("Could not save settings to database.", e);
        }
    }

    /** Stored as {@code ACADEMIC=#648cff;FAMILY=#ef8b57} — simple, and keeps this layer free of a JSON dependency. */
    private static String encodeColors(Map<String, String> colors) {
        StringBuilder out = new StringBuilder();
        for (Map.Entry<String, String> entry : colors.entrySet()) {
            if (out.length() > 0) out.append(';');
            out.append(entry.getKey()).append('=').append(entry.getValue());
        }
        return out.toString();
    }

    private static Map<String, String> decodeColors(String raw) {
        Map<String, String> colors = new LinkedHashMap<>();
        if (raw == null || raw.isBlank()) return colors;
        for (String pair : raw.split(";")) {
            int eq = pair.indexOf('=');
            if (eq > 0) colors.put(pair.substring(0, eq), pair.substring(eq + 1));
        }
        return colors;
    }
}

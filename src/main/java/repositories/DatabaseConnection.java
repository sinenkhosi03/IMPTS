package repositories;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;

/**
 * Handles the connection between the IMTPS application and
 * the SQLite database.
 *
 * It is also responsible for creating the required database
 * tables when the application starts.
 */
public class DatabaseConnection {

    // Location of the SQLite database.
    // If imtps.db does not exist, SQLite will create it automatically.
    private static final String DATABASE_URL = "jdbc:sqlite:imtps.db";

    /**
     * Opens and returns a connection to the IMTPS SQLite database.
     *
     * @return an active database connection
     * @throws SQLException if the connection cannot be opened
     */
    public static Connection getConnection() throws SQLException {
        return DriverManager.getConnection(DATABASE_URL);
    }

    /**
     * Sets up the database when the application starts.
     * The tasks table is only created if it does not already exist,
     * so existing task data will not be deleted.
     */
    public static void initializeDatabase() {
        /*
         * try-with-resources automatically closes the database
         * connection and statement when this block finishes.
         */
        try (
            Connection connection = getConnection();
            Statement statement = connection.createStatement()
        ) {

            // Create tables if this is the first time
            // the application is using the database.
            createTables(statement);

            System.out.println("Database initialized successfully.");

        } catch (SQLException e) {

            // Stop initialization and keep the original SQL error
            // available so that the cause can be diagnosed.
            throw new RuntimeException(
                "Could not initialize database.",
                e
            );
        }
    }

    private static void createTables(Statement statement){

        String usersTable = "CREATE TABLE IF NOT EXISTS users (" +
        "id TEXT PRIMARY KEY,"+
        "full_name TEXT NOT NULL," +
        "email TEXT NOT NULL UNIQUE,"+
        "password_hash TEXT NOT NULL,"+
        "created_at TEXT NOT NULL DEFAULT (datetime('now'))"+
        ")";

        String taskTable = "CREATE TABLE IF NOT EXISTS tasks ("+
        "id                TEXT PRIMARY KEY,"+
        "user_id           TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,"+
        "title             TEXT NOT NULL,"+
        "description       TEXT,"+
        "category          TEXT NOT NULL CHECK (category IN ('ACADEMIC','FAMILY','HEALTH','LEISURE')),"+
        "deadline          TEXT NOT NULL,"+
        "duration_minutes  INTEGER NOT NULL CHECK (duration_minutes > 0),"+
        "importance        TEXT NOT NULL CHECK (importance IN ('LOW','MEDIUM','HIGH')),"+
        "effort            TEXT NOT NULL CHECK (effort IN ('LOW','MEDIUM','HIGH')),"+
        "status            TEXT NOT NULL CHECK (status IN ('TO_DO','IN_PROGRESS','DONE')) DEFAULT 'TO_DO',"+
        "created_at        TEXT NOT NULL DEFAULT (datetime('now')),"+
        "updated_at        TEXT,"+
        "completed_at      TEXT"+
        ")";

        String userAppSettingTables = "CREATE TABLE IF NOT EXISTS user_settings ("+
        "id                       TEXT PRIMARY KEY,"+
        "user_id                  TEXT NOT NULL UNIQUE REFERENCES users(id) ON DELETE CASCADE,"+
        "theme                    TEXT NOT NULL CHECK (theme IN ('light','dark')) DEFAULT 'light',"+
        "default_strategy         TEXT NOT NULL CHECK (default_strategy IN ('deadline','focus','slack','balance')) DEFAULT 'deadline',"+
        "default_focus_category   TEXT CHECK (default_focus_category IN ('ACADEMIC','FAMILY','HEALTH','LEISURE')),"+
        "default_focus_minutes    INTEGER CHECK (default_focus_minutes IN (30,45,60,90)) DEFAULT 45,"+
        "day_start                TEXT NOT NULL DEFAULT '08:00',"+
        "day_end                  TEXT NOT NULL DEFAULT '20:00',"+
        "notifications_enabled    INTEGER NOT NULL DEFAULT 1,"+
        "schedule_start           TEXT,"+
        "updated_at               TEXT"+
        ")";


        String notesTable = "CREATE TABLE IF NOT EXISTS notes ("+
        "id         TEXT PRIMARY KEY,"+
        "user_id    TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,"+
        "title      TEXT NOT NULL,"+
        "body       TEXT NOT NULL,"+
        "tag        TEXT NOT NULL DEFAULT 'General',"+
        "created_at TEXT NOT NULL DEFAULT (datetime('now')),"+
        "updated_at TEXT"+
        ")";

        String scheduleTable = "CREATE TABLE IF NOT EXISTS schedules ("+
        "id                       TEXT PRIMARY KEY,"+
        "user_id                  TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,"+
        "strategy                 TEXT NOT NULL CHECK (strategy IN ('deadline','focus','slack','balance')),"+
        "focus_category           TEXT CHECK (focus_category IN ('ACADEMIC','FAMILY','HEALTH','LEISURE')),"+
        "day_start                TEXT NOT NULL,"+
        "day_end                  TEXT NOT NULL,"+
        "total_scheduled_minutes  INTEGER NOT NULL,"+
        "deadline_clash_count     INTEGER NOT NULL,"+
        "generated_at             TEXT NOT NULL DEFAULT (datetime('now'))"+
        ")";

        String scheduledTaskTable = "CREATE TABLE IF NOT EXISTS scheduled_tasks ("+
        "id                      INTEGER PRIMARY KEY AUTOINCREMENT,"+
        "schedule_id             TEXT NOT NULL REFERENCES schedules(id) ON DELETE CASCADE,"+
        "task_id                 TEXT NOT NULL REFERENCES tasks(id),"+
        "sequence_order          INTEGER NOT NULL,"+
        "start_time              TEXT NOT NULL,"+
        "end_time                TEXT NOT NULL,"+
        "deadline_slack_minutes  INTEGER NOT NULL,"+
        "has_deadline_clash      INTEGER NOT NULL CHECK (has_deadline_clash IN (0,1)),"+
        "UNIQUE (schedule_id, sequence_order)"+
        ")";


        try{
            statement.execute("PRAGMA foreign_keys = ON");

            statement.execute(usersTable);

            statement.execute(taskTable);
            statement.execute("CREATE INDEX IF NOT EXISTS idx_tasks_user_id  ON tasks(user_id)");
            statement.execute("CREATE INDEX IF NOT EXISTS idx_tasks_deadline ON tasks(deadline)");
            statement.execute("CREATE INDEX IF NOT EXISTS idx_tasks_status   ON tasks(status)");

            statement.execute(userAppSettingTables);

            statement.execute(notesTable);
            statement.execute("CREATE INDEX IF NOT EXISTS idx_notes_user_id ON notes(user_id)");

            statement.execute(scheduleTable);
            statement.execute("CREATE INDEX IF NOT EXISTS idx_schedules_user_id ON schedules(user_id)");

            statement.execute(scheduledTaskTable);
            statement.execute("CREATE INDEX IF NOT EXISTS idx_scheduled_tasks_schedule_id ON scheduled_tasks(schedule_id)");
            statement.execute("CREATE INDEX IF NOT EXISTS idx_scheduled_tasks_task_id     ON scheduled_tasks(task_id);");

            // Columns added after the first release. CREATE TABLE IF NOT EXISTS leaves an existing
            // table untouched, so older databases get the new columns added here instead.
            addColumnIfMissing(statement, "tasks", "completed_at", "TEXT");
            addColumnIfMissing(statement, "user_settings", "schedule_start", "TEXT");
            addColumnIfMissing(statement, "tasks", "pinned_date", "TEXT");
            addColumnIfMissing(statement, "user_settings", "long_task_mode", "TEXT");
            addColumnIfMissing(statement, "user_settings", "focus_on_leave", "TEXT");
            addColumnIfMissing(statement, "user_settings", "category_colors", "TEXT");

        }catch(Exception e){
            e.printStackTrace();

            throw new RuntimeException("Failed to create database tables.", e);
        }
        
    }

    /**
     * Adds a column to an existing table when an older database file doesn't have it yet, so upgrading never requires
     * deleting {@code imtps.db}.
     */
    private static void addColumnIfMissing(Statement statement, String table, String column, String type) throws SQLException {
        boolean exists = false;
        try (java.sql.ResultSet columns = statement.executeQuery("PRAGMA table_info(" + table + ")")) {
            while (columns.next()) {
                if (column.equalsIgnoreCase(columns.getString("name"))) {
                    exists = true;
                    break;
                }
            }
        }
        if (!exists) {
            statement.execute("ALTER TABLE " + table + " ADD COLUMN " + column + " " + type);
        }
    }
}

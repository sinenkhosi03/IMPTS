package repositories;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.NoSuchElementException;

import java.sql.ResultSet;

import utils.Category;
import utils.TaskStatus;
import utils.Weights;

import java.time.LocalDateTime;

import models.Task;
/**
 * Repository responsible for storing and retrieving tasks.
 *
 * Task data is persisted in an SQLite database using JDBC.
 * This class provides CRUD operations for Task objects.
 */
public class TaskDB {
    

    public TaskDB() {
        DatabaseConnection.initializeDatabase();
    }

    /**
     * Adds a task to the SQLite database.
     *
     * A PreparedStatement is used to safely insert the task values
     * into the database.
     *
     * @param task the task to be saved
     */
    public void add(Task task) {

        String sql =
                "INSERT INTO tasks " +
                "(id, user_id, title, description, category, deadline, " +
                "duration_minutes, importance, effort, status, pinned_date) " +
                "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";

        try (
            Connection connection = DatabaseConnection.getConnection();
            PreparedStatement statement = connection.prepareStatement(sql)
        ) {

            // Convert the Task object's values into values SQLite can store.
            // created_at/updated_at are left to the column defaults on insert.
            statement.setString(1, task.getId());
            statement.setString(2, task.getUserId());
            statement.setString(3, task.getTitle());
            statement.setString(4, task.getDescription());
            statement.setString(5, task.getCategory().name());
            statement.setString(6, task.getDeadline().toString());
            statement.setInt(7, task.getDurationMinutes());
            statement.setString(8, task.getImportance().name());
            statement.setString(9, task.getEffort().name());
            statement.setString(10, task.getStatus().name());
            statement.setString(11, task.getPinnedDate() == null ? null : task.getPinnedDate().toString());

            // Execute the INSERT statement.
            statement.executeUpdate();

        } catch (SQLException e) {
            throw new RuntimeException(
                    "Could not save task to database.",
                    e
            );
        }
    }

    /**
     * Removes a task from the SQLite database using its ID, scoped to the
     * owning user so one account can never delete another account's task.
     *
     * @param id     the ID of the task to remove
     * @param userId the ID of the user who must own that task
     */
    public void remove(String id, String userId) {

        String sql = "DELETE FROM tasks WHERE id = ? AND user_id = ?";

        try (
            Connection connection = DatabaseConnection.getConnection();
            PreparedStatement statement = connection.prepareStatement(sql)
        ) {

            statement.setString(1, id);
            statement.setString(2, userId);

            int rowsDeleted = statement.executeUpdate();

            // If no row was deleted, the task either doesn't exist or isn't this user's.
            if (rowsDeleted == 0) {
                throw new NoSuchElementException(
                        "No task with id " + id
                );
            }

        } catch (SQLException e) {
            throw new RuntimeException(
                    "Could not remove task from database.",
                    e
            );
        }
    }

    /**
     * Updates an existing task in the SQLite database, scoped to the owning
     * user so one account can never modify another account's task.
     *
     * @param task the task containing the updated values; {@code task.getUserId()}
     *             must match the row's existing owner for the update to apply
     */
    public void update(Task task) {

        String sql =
                "UPDATE tasks SET " +
                "title = ?, " +
                "description = ?, " +
                "category = ?, " +
                "deadline = ?, " +
                "duration_minutes = ?, " +
                "importance = ?, " +
                "effort = ?, " +
                "status = ?, " +
                "completed_at = ?, " +
                "pinned_date = ?, " +
                "updated_at = datetime('now') " +
                "WHERE id = ? AND user_id = ?";

        try (
            Connection connection = DatabaseConnection.getConnection();
            PreparedStatement statement = connection.prepareStatement(sql)
        ) {

            statement.setString(1, task.getTitle());
            statement.setString(2, task.getDescription());
            statement.setString(3, task.getCategory().name());
            statement.setString(4, task.getDeadline().toString());
            statement.setInt(5, task.getDurationMinutes());
            statement.setString(6, task.getImportance().name());
            statement.setString(7, task.getEffort().name());
            statement.setString(8, task.getStatus().name());
            statement.setString(9, task.getCompletedAt() == null ? null : task.getCompletedAt().toString());
            statement.setString(10, task.getPinnedDate() == null ? null : task.getPinnedDate().toString());

            // The ID + owner identify which existing task must be updated.
            statement.setString(11, task.getId());
            statement.setString(12, task.getUserId());

            int rowsUpdated = statement.executeUpdate();

            // If no row was updated, the task either doesn't exist or isn't this user's.
            if (rowsUpdated == 0) {
                throw new NoSuchElementException(
                        "No task with id " + task.getId()
                );
            }

        } catch (SQLException e) {
            throw new RuntimeException(
                    "Could not update task in database.",
                    e
            );
        }
    }


    /**
     * Finds a task in the database using its unique ID, scoped to the owning
     * user so one account can never read another account's task by guessing its ID.
     *
     * @param id     the ID of the task to find
     * @param userId the ID of the user who must own that task
     * @return the matching Task, or null if no task with that ID exists for that user
     */
    public Task findById(String id, String userId) {

        String sql = "SELECT * FROM tasks WHERE id = ? AND user_id = ?";

        try (
            Connection connection = DatabaseConnection.getConnection();
            PreparedStatement statement = connection.prepareStatement(sql)
        ) {

            statement.setString(1, id);
            statement.setString(2, userId);

            try (ResultSet resultSet = statement.executeQuery()) {

                if (resultSet.next()) {
                    return mapToTask(resultSet);
                }

                return null;
            }

        } catch (SQLException e) {
            throw new RuntimeException(
                    "Could not retrieve task from database.",
                    e
            );
        }
    }

    /**
     * Retrieves every task belonging to one user.
     *
     * Each database row is converted back into a Task object.
     *
     * @param userId the ID of the user whose tasks should be returned
     * @return a list containing that user's stored tasks
     */
    public List<Task> findAll(String userId) {

        List<Task> tasks = new ArrayList<>();
        String sql = "SELECT * FROM tasks WHERE user_id = ? ORDER BY deadline";

        try (
            Connection connection = DatabaseConnection.getConnection();
            PreparedStatement statement = connection.prepareStatement(sql)
        ) {

            statement.setString(1, userId);

            try (ResultSet resultSet = statement.executeQuery()) {
                while (resultSet.next()) {
                    tasks.add(mapToTask(resultSet));
                }
            }

            return tasks;

        } catch (SQLException e) {
            throw new RuntimeException(
                    "Could not retrieve tasks from database.",
                    e
            );
        }
    }
    
    /**
     * Converts the current row of a ResultSet into a Task object.
     *
     * @param resultSet the database result containing task data
     * @return a Task created from the current database row
     * @throws SQLException if the database values cannot be read
     */
    private Task mapToTask(ResultSet resultSet) throws SQLException {

        String completedAt = resultSet.getString("completed_at");
        String pinnedDate = resultSet.getString("pinned_date");

        return new Task(
                resultSet.getString("id"),
                resultSet.getString("user_id"),
                resultSet.getString("title"),
                resultSet.getString("description"),
                Category.valueOf(resultSet.getString("category")),
                LocalDateTime.parse(resultSet.getString("deadline")),
                resultSet.getInt("duration_minutes"),
                Weights.valueOf(resultSet.getString("importance")),
                Weights.valueOf(resultSet.getString("effort")),
                TaskStatus.valueOf(resultSet.getString("status")),
                completedAt == null ? null : LocalDateTime.parse(completedAt),
                pinnedDate == null || pinnedDate.isBlank() ? null : java.time.LocalDate.parse(pinnedDate)
        );
    }
}
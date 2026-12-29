package repositories;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.NoSuchElementException;

import models.Note;

/**
 * Stores notes in the {@code notes} table. Every query is scoped by {@code user_id}, so a user only ever sees their own notes.
 */
public class NoteDB {

    public NoteDB() {
        DatabaseConnection.initializeDatabase();
    }

    public List<Note> findAll(String userId) {
        String sql = "SELECT * FROM notes WHERE user_id = ? ORDER BY COALESCE(updated_at, created_at) DESC";
        List<Note> notes = new ArrayList<>();

        try (
            Connection connection = DatabaseConnection.getConnection();
            PreparedStatement statement = connection.prepareStatement(sql)
        ) {
            statement.setString(1, userId);
            try (ResultSet row = statement.executeQuery()) {
                while (row.next()) notes.add(map(row));
            }
            return notes;
        } catch (SQLException e) {
            throw new RuntimeException("Could not retrieve notes from database.", e);
        }
    }

    public Note findById(String id, String userId) {
        String sql = "SELECT * FROM notes WHERE id = ? AND user_id = ?";

        try (
            Connection connection = DatabaseConnection.getConnection();
            PreparedStatement statement = connection.prepareStatement(sql)
        ) {
            statement.setString(1, id);
            statement.setString(2, userId);
            try (ResultSet row = statement.executeQuery()) {
                return row.next() ? map(row) : null;
            }
        } catch (SQLException e) {
            throw new RuntimeException("Could not retrieve note from database.", e);
        }
    }

    public void add(Note note) {
        String sql = "INSERT INTO notes (id, user_id, title, body, tag, created_at) VALUES (?, ?, ?, ?, ?, ?)";

        try (
            Connection connection = DatabaseConnection.getConnection();
            PreparedStatement statement = connection.prepareStatement(sql)
        ) {
            statement.setString(1, note.getId());
            statement.setString(2, note.getUserId());
            statement.setString(3, note.getTitle());
            statement.setString(4, note.getBody());
            statement.setString(5, note.getTag());
            statement.setString(6, note.getCreatedAt());
            statement.executeUpdate();
        } catch (SQLException e) {
            throw new RuntimeException("Could not save note to database.", e);
        }
    }

    public void update(Note note) {
        String sql = "UPDATE notes SET title = ?, body = ?, tag = ?, updated_at = ? WHERE id = ? AND user_id = ?";

        try (
            Connection connection = DatabaseConnection.getConnection();
            PreparedStatement statement = connection.prepareStatement(sql)
        ) {
            statement.setString(1, note.getTitle());
            statement.setString(2, note.getBody());
            statement.setString(3, note.getTag());
            statement.setString(4, note.getUpdatedAt());
            statement.setString(5, note.getId());
            statement.setString(6, note.getUserId());
            if (statement.executeUpdate() == 0) {
                throw new NoSuchElementException("That note no longer exists.");
            }
        } catch (SQLException e) {
            throw new RuntimeException("Could not update note in database.", e);
        }
    }

    public void remove(String id, String userId) {
        String sql = "DELETE FROM notes WHERE id = ? AND user_id = ?";

        try (
            Connection connection = DatabaseConnection.getConnection();
            PreparedStatement statement = connection.prepareStatement(sql)
        ) {
            statement.setString(1, id);
            statement.setString(2, userId);
            if (statement.executeUpdate() == 0) {
                throw new NoSuchElementException("That note no longer exists.");
            }
        } catch (SQLException e) {
            throw new RuntimeException("Could not delete note from database.", e);
        }
    }

    private Note map(ResultSet row) throws SQLException {
        return new Note(
                row.getString("id"),
                row.getString("user_id"),
                row.getString("title"),
                row.getString("body"),
                row.getString("tag"),
                row.getString("created_at"),
                row.getString("updated_at"));
    }
}

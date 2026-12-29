package repositories;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

import models.User;

/**
 * Repository responsible for storing and retrieving user accounts.
 *
 * <p>Mirrors {@link TaskDB}'s style: a thin layer over JDBC/SQLite with no business-rule validation of its own
 * (that lives in {@code services.AuthService}).</p>
 */
public class UserDB {

    public UserDB() {
        DatabaseConnection.initializeDatabase();
    }

    /**
     * Adds a new user to the database.
     *
     * @param user the user to persist
     */
    public void add(User user) {
        String sql =
                "INSERT INTO users (id, full_name, email, password_hash, created_at) " +
                "VALUES (?, ?, ?, ?, ?)";

        try (
            Connection connection = DatabaseConnection.getConnection();
            PreparedStatement statement = connection.prepareStatement(sql)
        ) {
            statement.setString(1, user.getId());
            statement.setString(2, user.getFullName());
            statement.setString(3, user.getEmail());
            statement.setString(4, user.getPasswordHash());
            statement.setString(5, user.getCreatedAt());

            statement.executeUpdate();
        } catch (SQLException e) {
            throw new RuntimeException("Could not save user to database.", e);
        }
    }

    /**
     * Finds a user by their (case-sensitive, already-normalised) email address.
     *
     * @param email the email to look up
     * @return the matching user, or {@code null} if no account exists with that email
     */
    public User findByEmail(String email) {
        String sql = "SELECT * FROM users WHERE email = ?";

        try (
            Connection connection = DatabaseConnection.getConnection();
            PreparedStatement statement = connection.prepareStatement(sql)
        ) {
            statement.setString(1, email);

            try (ResultSet resultSet = statement.executeQuery()) {
                return resultSet.next() ? mapToUser(resultSet) : null;
            }
        } catch (SQLException e) {
            throw new RuntimeException("Could not retrieve user from database.", e);
        }
    }

    /**
     * Finds a user by ID.
     *
     * @param id the ID of the user to find
     * @return the matching user, or {@code null} if none exists
     */
    public User findById(String id) {
        String sql = "SELECT * FROM users WHERE id = ?";

        try (
            Connection connection = DatabaseConnection.getConnection();
            PreparedStatement statement = connection.prepareStatement(sql)
        ) {
            statement.setString(1, id);

            try (ResultSet resultSet = statement.executeQuery()) {
                return resultSet.next() ? mapToUser(resultSet) : null;
            }
        } catch (SQLException e) {
            throw new RuntimeException("Could not retrieve user from database.", e);
        }
    }

    /** Changes the display name of an existing account. */
    public void updateFullName(String id, String fullName) {
        executeUserUpdate("UPDATE users SET full_name = ? WHERE id = ?", fullName, id);
    }

    /** Replaces the stored password hash of an existing account. */
    public void updatePasswordHash(String id, String passwordHash) {
        executeUserUpdate("UPDATE users SET password_hash = ? WHERE id = ?", passwordHash, id);
    }

    private void executeUserUpdate(String sql, String value, String id) {
        try (
            Connection connection = DatabaseConnection.getConnection();
            PreparedStatement statement = connection.prepareStatement(sql)
        ) {
            statement.setString(1, value);
            statement.setString(2, id);
            statement.executeUpdate();
        } catch (SQLException e) {
            throw new RuntimeException("Could not update user in database.", e);
        }
    }

    private User mapToUser(ResultSet resultSet) throws SQLException {
        return new User(
                resultSet.getString("id"),
                resultSet.getString("full_name"),
                resultSet.getString("email"),
                resultSet.getString("password_hash"),
                resultSet.getString("created_at")
        );
    }
}

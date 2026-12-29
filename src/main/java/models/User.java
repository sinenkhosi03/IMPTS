package models;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * A registered IMTPS account.
 *
 * <p>{@code User} owns every {@link Task} created through the API — {@code repositories.TaskDB} scopes every read and write by
 * {@link #id}, so one account can never see or modify another account's tasks. {@link #passwordHash} is never the plain-text password;
 * see {@code utils.PasswordHasher}.</p>
 *
 * <p><b>Collaborators:</b> created and authenticated by {@code services.AuthService}; stored by {@code repositories.UserDB};
 * referenced (by {@link #id}) from every {@link Task}.</p>
 */
public class User {

    private final String id;
    private final String fullName;
    private final String email;
    private final String passwordHash;
    private final String createdAt;

    /**
     * Creates a brand-new user with a freshly generated {@link #id}.
     *
     * @param fullName     display name
     * @param email        used as the login identifier; callers should normalise (trim + lowercase) before this is called
     * @param passwordHash an already-hashed password (see {@code utils.PasswordHasher#hash(String)}) — never plain text
     */
    public User(String fullName, String email, String passwordHash) {
        this.id = UUID.randomUUID().toString();
        this.fullName = fullName;
        this.email = email;
        this.passwordHash = passwordHash;
        this.createdAt = LocalDateTime.now().toString();
    }

    /** Creates a {@code User} from data that already exists in the database, preserving its original ID and timestamp. */
    public User(String id, String fullName, String email, String passwordHash, String createdAt) {
        this.id = id;
        this.fullName = fullName;
        this.email = email;
        this.passwordHash = passwordHash;
        this.createdAt = createdAt;
    }

    public String getId() {
        return id;
    }

    public String getFullName() {
        return fullName;
    }

    public String getEmail() {
        return email;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public String getCreatedAt() {
        return createdAt;
    }

    @Override
    public String toString() {
        return "User{id=" + id + ", email=" + email + "}";
    }
}

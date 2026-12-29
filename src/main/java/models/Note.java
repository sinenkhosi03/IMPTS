package models;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * A free-text note owned by exactly one user. Notes are never shared or seeded — a new account starts with none.
 */
public class Note {

    private final String id;
    private final String userId;
    private String title;
    private String body;
    private String tag;
    private final String createdAt;
    private String updatedAt;

    /** Creates a brand-new note with a fresh ID. */
    public Note(String userId, String title, String body, String tag) {
        this(UUID.randomUUID().toString(), userId, title, body, tag, LocalDateTime.now().withNano(0).toString(), null);
    }

    /** Rebuilds a note that already exists in the database. */
    public Note(String id, String userId, String title, String body, String tag, String createdAt, String updatedAt) {
        this.id = id;
        this.userId = userId;
        this.title = title;
        this.body = body;
        this.tag = tag;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public String getId() { return id; }
    public String getUserId() { return userId; }
    public String getTitle() { return title; }
    public String getBody() { return body; }
    public String getTag() { return tag; }
    public String getCreatedAt() { return createdAt; }
    public String getUpdatedAt() { return updatedAt; }

    public void setTitle(String title) { this.title = title; }
    public void setBody(String body) { this.body = body; }
    public void setTag(String tag) { this.tag = tag; }
    public void setUpdatedAt(String updatedAt) { this.updatedAt = updatedAt; }
}

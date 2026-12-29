package services;

import java.time.LocalDateTime;
import java.util.List;
import java.util.NoSuchElementException;

import models.Note;
import repositories.NoteDB;

/** Validates and coordinates note CRUD. Notes always belong to exactly one user; none are created automatically. */
public class NoteService {

    private static final String DEFAULT_TAG = "General";

    private final NoteDB noteDB;

    public NoteService(NoteDB noteDB) {
        this.noteDB = noteDB;
    }

    public List<Note> getAll(String userId) {
        return noteDB.findAll(userId);
    }

    public Note create(String userId, String title, String body, String tag) {
        Note note = new Note(userId, requireTitle(title), requireBody(body), tagOrDefault(tag));
        noteDB.add(note);
        return note;
    }

    public Note update(String id, String userId, String title, String body, String tag) {
        Note note = noteDB.findById(id, userId);
        if (note == null) throw new NoSuchElementException("That note no longer exists.");

        note.setTitle(requireTitle(title));
        note.setBody(requireBody(body));
        note.setTag(tagOrDefault(tag));
        note.setUpdatedAt(LocalDateTime.now().withNano(0).toString());
        noteDB.update(note);
        return note;
    }

    public void delete(String id, String userId) {
        noteDB.remove(id, userId);
    }

    private String requireTitle(String title) {
        if (title == null || title.isBlank()) throw new IllegalArgumentException("Please give the note a title.");
        return title.trim();
    }

    private String requireBody(String body) {
        if (body == null || body.isBlank()) throw new IllegalArgumentException("The note can't be empty.");
        return body.trim();
    }

    private String tagOrDefault(String tag) {
        return tag == null || tag.isBlank() ? DEFAULT_TAG : tag.trim();
    }
}

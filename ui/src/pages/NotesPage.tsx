import {
  Lightbulb,
  Pencil,
  Trash2,
  Plus,
  Search,
  StickyNote,
  X,
} from "lucide-react";
import { type FormEvent, useEffect, useMemo, useState } from "react";
import { errorMessage, notesApi, type Note } from "../services/api";
import "./NotesPage.css";

const TAGS = ["General", "Academic", "Project", "Reminder", "Personal"];

function dateLabel(value: string) {
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return value;
  return date.toLocaleDateString("en-ZA", {
    day: "numeric",
    month: "short",
    year: "numeric",
  });
}

/**
 * Notes are stored on the server against the signed-in account. A new account
 * starts with no notes, and one user can never see another user's notes (they
 * used to live in browser-wide localStorage, which leaked between accounts).
 */
export default function NotesPage() {
  const [notes, setNotes] = useState<Note[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [formError, setFormError] = useState("");
  const [saving, setSaving] = useState(false);
  const [query, setQuery] = useState("");
  const [showForm, setShowForm] = useState(false);
  const [editingNote, setEditingNote] = useState<Note | null>(null);

  useEffect(() => {
    let cancelled = false;

    notesApi
      .getAll()
      .then((loaded) => {
        if (!cancelled) setNotes(loaded);
      })
      .catch((err) => {
        if (!cancelled) setError(errorMessage(err, "We couldn't load your notes. Please refresh the page."));
      })
      .finally(() => {
        if (!cancelled) setLoading(false);
      });

    return () => {
      cancelled = true;
    };
  }, []);

  async function deleteNote(note: Note) {
    if (!window.confirm(`Delete "${note.title}"? This can't be undone.`)) return;
    try {
      setError("");
      await notesApi.remove(note.id);
      setNotes((current) => current.filter((item) => item.id !== note.id));
    } catch (err) {
      setError(errorMessage(err, "We couldn't delete this note. Please try again."));
    }
  }

  function openNewNote() {
    setFormError("");
    setEditingNote(null);
    setShowForm(true);
  }

  function openEditNote(note: Note) {
    setFormError("");
    setEditingNote(note);
    setShowForm(true);
  }

  function closeForm() {
    setEditingNote(null);
    setShowForm(false);
  }

  const filteredNotes = useMemo(
    () =>
      notes.filter((note) =>
        `${note.title} ${note.body} ${note.tag}`
          .toLowerCase()
          .includes(query.toLowerCase()),
      ),
    [notes, query],
  );

  async function saveNote(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const form = new FormData(event.currentTarget);
    const input = {
      title: String(form.get("title") ?? ""),
      body: String(form.get("body") ?? ""),
      tag: String(form.get("tag") ?? "General"),
    };

    try {
      setFormError("");
      setSaving(true);

      if (editingNote) {
        const updated = await notesApi.update(editingNote.id, input);
        setNotes((current) => [updated, ...current.filter((note) => note.id !== updated.id)]);
      } else {
        const created = await notesApi.create(input);
        setNotes((current) => [created, ...current]);
      }

      closeForm();
    } catch (err) {
      setFormError(errorMessage(err, "We couldn't save this note. Please try again."));
    } finally {
      setSaving(false);
    }
  }

  return (
    <div className="notes-page">
      <header className="notes-header">
        <div>
          <span className="notes-eyebrow">Capture it before you forget</span>
          <h1>Notes</h1>
          <p>Keep quick thoughts, reminders and ideas close to your plan.</p>
        </div>

        <button className="new-note-button" onClick={openNewNote}>
          <Plus size={18} />
          New Note
        </button>
      </header>

      <section className="notes-tools">
        <label className="notes-search">
          <Search size={18} />
          <input
            value={query}
            onChange={(event) => setQuery(event.target.value)}
            placeholder="Search your notes..."
          />
        </label>

        <div className="notes-count">
          <StickyNote size={17} />
          <span>{notes.length} {notes.length === 1 ? "note" : "notes"}</span>
        </div>
      </section>

      {error && (
        <div className="notes-empty" role="alert">
          <p>{error}</p>
        </div>
      )}

      {loading ? (
        <div className="notes-empty">
          <p>Loading your notes...</p>
        </div>
      ) : (
        <section className="notes-grid">
          {filteredNotes.map((note) => (
            <article className="note-card" key={note.id}>
              <div className="note-card-top">
                <span className={`note-tag ${note.tag.toLowerCase()}`}>
                  {note.tag}
                </span>
                <div className="note-card-actions">
                  <button
                    type="button"
                    aria-label={`Edit ${note.title}`}
                    title="Edit note"
                    onClick={() => openEditNote(note)}
                  >
                    <Pencil size={17} />
                  </button>
                  <button
                    type="button"
                    aria-label={`Delete ${note.title}`}
                    title="Delete note"
                    onClick={() => deleteNote(note)}
                  >
                    <Trash2 size={17} />
                  </button>
                </div>
              </div>

              <h2>{note.title}</h2>
              <p>{note.body}</p>

              <footer>
                <span>
                  {dateLabel(note.createdAt)}
                  {note.updatedAt && " (edited)"}
                </span>
              </footer>
            </article>
          ))}

          <button className="note-add-card" onClick={openNewNote}>
            <span><Plus size={22} /></span>
            <strong>Add a note</strong>
            <small>Write down anything on your mind.</small>
          </button>
        </section>
      )}

      {!loading && !error && filteredNotes.length === 0 && (
        <div className="notes-empty">
          <Search size={28} />
          <h3>{notes.length === 0 ? "No notes yet" : "No matching notes"}</h3>
          <p>
            {notes.length === 0
              ? "Create your first note using the New Note button."
              : "Try a different search."}
          </p>
        </div>
      )}

      <aside className="notes-tip">
        <Lightbulb size={18} />
        <div>
          <strong>Keep notes lightweight.</strong>
          <span>
            Notes are for thoughts and reminders. Anything that needs scheduling
            should become a task.
          </span>
        </div>
      </aside>

      {showForm && (
        <div className="note-modal-backdrop" onMouseDown={closeForm}>
          <div className="note-modal" onMouseDown={(event) => event.stopPropagation()}>
            <div className="note-modal-heading">
              <div>
                <span>Quick capture</span>
                <h2>{editingNote ? "Edit note" : "New note"}</h2>
              </div>
              <button onClick={closeForm} aria-label="Close">
                <X size={19} />
              </button>
            </div>

            {formError && <p className="note-form-error" role="alert">{formError}</p>}

            <form onSubmit={saveNote} className="note-form">
              <label>
                <span>Title</span>
                <input
                  name="title"
                  defaultValue={editingNote?.title ?? ""}
                  placeholder="What's this about?"
                  autoFocus
                  required
                />
              </label>

              <label>
                <span>Note</span>
                <textarea
                  name="body"
                  rows={6}
                  defaultValue={editingNote?.body ?? ""}
                  placeholder="Write anything on your mind..."
                  required
                />
              </label>

              <label>
                <span>Tag</span>
                <select name="tag" defaultValue={editingNote?.tag ?? "General"}>
                  {TAGS.map((tag) => (
                    <option key={tag}>{tag}</option>
                  ))}
                </select>
              </label>

              <div className="note-form-actions">
                <button type="button" onClick={closeForm}>
                  Cancel
                </button>
                <button type="submit" disabled={saving}>
                  {saving ? "Saving..." : editingNote ? "Save Changes" : "Save Note"}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}
    </div>
  );
}

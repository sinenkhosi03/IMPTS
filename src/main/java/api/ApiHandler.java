package api;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.NoSuchElementException;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpExchange;

import models.Note;
import models.ScheduledTask;
import models.StoredSchedule;
import models.Task;
import models.User;
import models.UserSettings;
import services.AuthService;
import services.ConflictException;
import services.NoteService;
import services.ScheduleService;
import services.SettingsService;
import services.StrategyCatalog;
import services.TaskManager;
import services.UnauthorizedException;
import strategies.SchedulingStrategy;
import utils.Category;
import utils.TaskStatus;
import utils.Weights;

/**
 * Translates HTTP requests into service calls and service results/exceptions into JSON responses.
 *
 * <p>Every handler runs through {@link #respond}, which maps exceptions to status codes with messages a user can act on
 * (400 bad input, 401 signed out / wrong credentials, 404 not found, 409 conflict, 500 our fault) so the UI never has to show a
 * raw technical error.</p>
 */
public class ApiHandler {
    private final TaskManager taskManager;
    private final StrategyCatalog strategyCatalog;
    private final AuthService authService;
    private final SettingsService settingsService;
    private final ScheduleService scheduleService;
    private final NoteService noteService;
    private final Gson gson = new GsonBuilder().disableHtmlEscaping().serializeNulls().create();

    public ApiHandler(TaskManager taskManager, StrategyCatalog strategyCatalog, AuthService authService,
                      SettingsService settingsService, ScheduleService scheduleService, NoteService noteService) {
        this.taskManager = taskManager;
        this.strategyCatalog = strategyCatalog;
        this.authService = authService;
        this.settingsService = settingsService;
        this.scheduleService = scheduleService;
        this.noteService = noteService;
    }

    // ------------------------------------------------------------------ auth

    public void handleAuthRegister(HttpExchange exchange) throws IOException {
        respond(exchange, () -> {
            requireMethod(exchange, "POST");
            JsonObject body = readBody(exchange);
            // Registering does not sign the user in: the UI sends them to the sign-in page.
            User user = authService.register(
                    optionalString(body, "fullName"),
                    optionalString(body, "email"),
                    optionalString(body, "password"));

            JsonObject response = new JsonObject();
            response.add("user", userJson(user));
            response.addProperty("message", "Your account has been created. Please sign in.");
            sendJson(exchange, 201, response);
        });
    }

    public void handleAuthLogin(HttpExchange exchange) throws IOException {
        respond(exchange, () -> {
            requireMethod(exchange, "POST");
            JsonObject body = readBody(exchange);
            AuthService.AuthResult result = authService.login(
                    optionalString(body, "email"),
                    optionalString(body, "password"));
            sendJson(exchange, 200, authJson(result));
        });
    }

    public void handleAuthLogout(HttpExchange exchange) throws IOException {
        respond(exchange, () -> {
            requireMethod(exchange, "POST");
            authService.logout(bearerToken(exchange));
            JsonObject response = new JsonObject();
            response.addProperty("loggedOut", true);
            sendJson(exchange, 200, response);
        });
    }

    public void handleAuthMe(HttpExchange exchange) throws IOException {
        respond(exchange, () -> {
            requireMethod(exchange, "GET");
            sendJson(exchange, 200, userJson(requireAuth(exchange)));
        });
    }

    /** {@code PUT /api/account/profile} (change name) and {@code PUT /api/account/password} (change password). */
    public void handleAccount(HttpExchange exchange) throws IOException {
        respond(exchange, () -> {
            requireMethod(exchange, "PUT");
            User user = requireAuth(exchange);
            String path = exchange.getRequestURI().getPath();
            JsonObject body = readBody(exchange);

            if (path.endsWith("/profile")) {
                User updated = authService.updateFullName(user.getId(), optionalString(body, "fullName"));
                sendJson(exchange, 200, userJson(updated));
                return;
            }

            if (path.endsWith("/password")) {
                authService.changePassword(user.getId(),
                        optionalString(body, "currentPassword"),
                        optionalString(body, "newPassword"));
                JsonObject response = new JsonObject();
                response.addProperty("changed", true);
                sendJson(exchange, 200, response);
                return;
            }

            throw new NoSuchElementException("That page doesn't exist.");
        });
    }

    public void handleHealth(HttpExchange exchange) throws IOException {
        respond(exchange, () -> {
            requireMethod(exchange, "GET");
            JsonObject response = new JsonObject();
            response.addProperty("status", "ok");
            sendJson(exchange, 200, response);
        });
    }

    // ------------------------------------------------------------ catalogue

    /**
     * Serves the strategy catalogue, built by asking each strategy to describe itself. This is the only place the UI should get
     * strategy names, descriptions, rules or weightings from — no page should hold its own copy.
     */
    public void handleStrategies(HttpExchange exchange) throws IOException {
        respond(exchange, () -> {
            requireMethod(exchange, "GET");
            List<JsonObject> response = new ArrayList<>();
            for (SchedulingStrategy strategy : strategyCatalog.listAll()) {
                response.add(strategyJson(strategy));
            }
            sendJson(exchange, 200, response);
        });
    }

    /**
     * Serves the enum vocabularies the UI needs for its dropdowns (categories, importance/effort weights, task statuses) so those option
     * lists come from the backend enums rather than being retyped in each form.
     */
    public void handleMeta(HttpExchange exchange) throws IOException {
        respond(exchange, () -> {
            requireMethod(exchange, "GET");
            JsonObject response = new JsonObject();

            JsonArray categories = new JsonArray();
            for (Category category : Category.values()) categories.add(category.name());
            response.add("categories", categories);

            JsonArray weights = new JsonArray();
            for (Weights weight : Weights.values()) {
                JsonObject item = new JsonObject();
                item.addProperty("name", weight.name());
                item.addProperty("weight", weight.getWeight());
                weights.add(item);
            }
            response.add("weights", weights);

            JsonArray statuses = new JsonArray();
            for (TaskStatus status : TaskStatus.values()) statuses.add(status.name());
            response.add("statuses", statuses);

            sendJson(exchange, 200, response);
        });
    }

    // ---------------------------------------------------------------- tasks

    /**
     * Task CRUD plus {@code POST /api/tasks/{id}/complete}, {@code /reopen} and {@code /status}. A task created with a
     * {@code pinnedDate} is added to the end of that day instead of triggering a rebuild.
     *
     * <p>Schedule side-effects live here so they happen no matter which page made the change: adding or editing a task rebuilds
     * the saved schedule; completing or deleting one only removes that task's slot, so every other task keeps its time.</p>
     */
    public void handleTasks(HttpExchange exchange) throws IOException {
        respond(exchange, () -> {
            String userId = requireAuth(exchange).getId();
            String method = exchange.getRequestMethod();
            String[] parts = pathAfter(exchange.getRequestURI(), "/api/tasks");
            String id = parts.length > 0 ? parts[0] : null;
            String action = parts.length > 1 ? parts[1] : null;

            if (parts.length > 2) throw new NoSuchElementException("That page doesn't exist.");

            if ("GET".equals(method) && id == null) {
                List<JsonObject> response = new ArrayList<>();
                for (Task task : taskManager.getAllTasks(userId)) response.add(taskJson(task));
                sendJson(exchange, 200, response);
                return;
            }

            if ("GET".equals(method) && action == null) {
                sendJson(exchange, 200, taskJson(findTask(id, userId)));
                return;
            }

            if ("POST".equals(method) && id == null) {
                JsonObject body = readBody(exchange);
                LocalDate pinnedDate = pinnedDate(body, null);
                int duration = durationMinutes(body);
                scheduleService.checkDuration(userId, duration, pinnedDate != null);

                Task task = taskManager.createTask(
                        userId,
                        optionalString(body, "title"),
                        optionalString(body, "description"),
                        parseEnum(Category.class, optionalString(body, "category"), "Please choose a category."),
                        parseDateTime(optionalString(body, "deadline"), "Please enter a valid deadline date and time."),
                        duration,
                        parseEnum(Weights.class, optionalString(body, "importance"), "Please choose an importance level."),
                        parseEnum(Weights.class, optionalString(body, "effort"), "Please choose an effort level."),
                        pinnedDate);

                if (pinnedDate != null) {
                    // Added to a chosen day: goes after that day's last task, nothing else moves.
                    scheduleService.appendPinned(userId, task);
                } else {
                    scheduleService.regenerate(userId);
                }
                sendJson(exchange, 201, taskJson(task));
                return;
            }

            if ("POST".equals(method) && "status".equals(action)) {
                JsonObject body = readBody(exchange);
                TaskStatus next = parseEnum(TaskStatus.class, optionalString(body, "status"), "Please choose a valid status.");
                TaskStatus previous = findTask(id, userId).getStatus();
                Task task = taskManager.changeStatus(id, userId, next);

                if (next == TaskStatus.DONE) {
                    scheduleService.removeTask(userId, id);        // only this task's slot goes
                } else if (previous == TaskStatus.DONE) {
                    scheduleService.regenerate(userId);             // reopened: needs a slot again
                }
                // To do <-> In progress doesn't move anything.
                sendJson(exchange, 200, taskJson(task));
                return;
            }

            if ("POST".equals(method) && "complete".equals(action)) {
                Task task = taskManager.completeTask(id, userId);
                scheduleService.removeTask(userId, id);
                sendJson(exchange, 200, taskJson(task));
                return;
            }

            if ("POST".equals(method) && "reopen".equals(action)) {
                Task task = taskManager.reopenTask(id, userId);
                // A reopened task needs a slot again, so the plan is rebuilt.
                scheduleService.regenerate(userId);
                sendJson(exchange, 200, taskJson(task));
                return;
            }

            if ("PUT".equals(method) && id != null && action == null) {
                Task task = findTask(id, userId);
                LocalDateTime previousDeadline = task.getDeadline();
                JsonObject body = readBody(exchange);

                task.setTitle(optionalString(body, "title").trim());
                task.setDescription(optionalString(body, "description"));
                task.setCategory(parseEnum(Category.class, optionalString(body, "category"), "Please choose a category."));
                task.setDeadline(parseDateTime(optionalString(body, "deadline"), "Please enter a valid deadline date and time."));
                task.setDurationMinutes(durationMinutes(body));
                if (body.has("pinnedDate")) {
                    task.setPinnedDate(pinnedDate(body, task.getPinnedDate()));
                }
                scheduleService.checkDuration(userId, task.getDurationMinutes(), task.getPinnedDate() != null);
                task.setImportance(parseEnum(Weights.class, optionalString(body, "importance"), "Please choose an importance level."));
                task.setEffort(parseEnum(Weights.class, optionalString(body, "effort"), "Please choose an effort level."));
                if (body.has("status") && !body.get("status").isJsonNull()) {
                    task.setStatus(parseEnum(TaskStatus.class, body.get("status").getAsString(), "Please choose a valid status."));
                }
                taskManager.updateTask(task, previousDeadline);

                if (task.getStatus() == TaskStatus.DONE) {
                    scheduleService.removeTask(userId, id);
                } else {
                    scheduleService.regenerate(userId);
                }
                sendJson(exchange, 200, taskJson(task));
                return;
            }

            if ("DELETE".equals(method) && id != null && action == null) {
                // Take it off the schedule first (scheduled_tasks references tasks), leaving other slots alone.
                scheduleService.removeTask(userId, id);
                taskManager.deleteTask(id, userId);

                JsonObject response = new JsonObject();
                response.addProperty("deleted", true);
                response.addProperty("id", id);
                sendJson(exchange, 200, response);
                return;
            }

            throw new MethodNotAllowed();
        });
    }

    // ------------------------------------------------------------- settings

    /** {@code GET/PUT /api/settings}. Saving settings rebuilds the schedule, since they change how it is laid out. */
    public void handleSettings(HttpExchange exchange) throws IOException {
        respond(exchange, () -> {
            String userId = requireAuth(exchange).getId();
            String method = exchange.getRequestMethod();

            if ("GET".equals(method)) {
                sendJson(exchange, 200, settingsJson(settingsService.get(userId)));
                return;
            }

            if ("PUT".equals(method)) {
                JsonObject body = readBody(exchange);
                UserSettings current = settingsService.get(userId);

                String strategy = body.has("strategyId") ? optionalString(body, "strategyId").toLowerCase() : current.getStrategyId();
                Category focus = body.has("focusCategory")
                        ? parseEnum(Category.class, optionalString(body, "focusCategory"), "Please choose a focus category.")
                        : current.getFocusCategory();
                LocalTime dayStart = body.has("dayStart")
                        ? parseTime(optionalString(body, "dayStart"), "Please enter a valid start time for your available hours, e.g. 08:00.")
                        : current.getDayStart();
                LocalTime dayEnd = body.has("dayEnd")
                        ? parseTime(optionalString(body, "dayEnd"), "Please enter a valid end time for your available hours, e.g. 20:00.")
                        : current.getDayEnd();
                LocalDateTime scheduleStart = current.getScheduleStart();
                if (body.has("scheduleStart")) {
                    String raw = optionalString(body, "scheduleStart");
                    scheduleStart = raw.isBlank() ? null
                            : parseDateTime(raw, "Please enter a valid date and time to start scheduling from.");
                }
                String longTaskMode = body.has("longTaskMode") ? optionalString(body, "longTaskMode") : current.getLongTaskMode();
                String focusOnLeave = body.has("focusOnLeave") ? optionalString(body, "focusOnLeave") : current.getFocusOnLeave();

                java.util.Map<String, String> colors = new java.util.LinkedHashMap<>(current.getCategoryColors());
                if (body.has("categoryColors") && body.get("categoryColors").isJsonObject()) {
                    for (java.util.Map.Entry<String, JsonElement> entry : body.getAsJsonObject("categoryColors").entrySet()) {
                        String value = entry.getValue().isJsonNull() ? "" : entry.getValue().getAsString().trim();
                        colors.put(entry.getKey().toUpperCase(), value.toLowerCase());
                    }
                }

                UserSettings proposed = new UserSettings(userId, strategy, focus, dayStart, dayEnd, scheduleStart,
                        longTaskMode, focusOnLeave, colors);
                settingsService.validate(proposed);
                scheduleService.checkTasksFit(userId, proposed);
                UserSettings saved = settingsService.update(proposed);

                // Only settings that change how tasks are laid out rebuild the plan (colours and focus behaviour don't).
                if (planningChanged(current, saved)) {
                    scheduleService.regenerate(userId);
                }
                sendJson(exchange, 200, settingsJson(saved));
                return;
            }

            throw new MethodNotAllowed();
        });
    }

    // ------------------------------------------------------------ schedules

    /**
     * {@code GET /api/schedules/current[?date=YYYY-MM-DD | ?from=YYYY-MM-DD&to=YYYY-MM-DD]} — the user's <em>saved</em> schedule,
     * optionally filtered to one day or an inclusive date range.
     * This never re-runs a strategy; it only reads what was saved the last time the plan was rebuilt.
     */
    public void handleCurrentSchedule(HttpExchange exchange) throws IOException {
        respond(exchange, () -> {
            requireMethod(exchange, "GET");
            String userId = requireAuth(exchange).getId();
            // ?date=D is one day; ?from=A&to=B is an inclusive range (week / month views).
            LocalDate from = parseDateParam(exchange, "from");
            LocalDate to = parseDateParam(exchange, "to");
            LocalDate date = parseDateParam(exchange, "date");
            if (date != null) {
                from = date;
                to = date;
            }
            if (from != null && to != null && to.isBefore(from)) {
                throw new IllegalArgumentException("The end of the date range must be after its start.");
            }

            StoredSchedule stored = scheduleService.getCurrent(userId);

            // A long task split across days has several slots; number them so the UI can show "Part 2 of 3".
            java.util.Map<String, Integer> partCounts = new java.util.HashMap<>();
            for (ScheduledTask scheduled : stored.getItems()) partCounts.merge(scheduled.getTask().getId(), 1, Integer::sum);
            java.util.Map<String, Integer> partSeen = new java.util.HashMap<>();

            List<JsonObject> items = new ArrayList<>();
            long minutes = 0;
            int clashes = 0;
            for (ScheduledTask scheduled : stored.getItems()) {
                String taskId = scheduled.getTask().getId();
                int part = partSeen.merge(taskId, 1, Integer::sum);
                LocalDate day = scheduled.getStartTime().toLocalDate();
                if ((from != null && day.isBefore(from)) || (to != null && day.isAfter(to))) continue;

                JsonObject item = scheduledItemJson(scheduled);
                item.addProperty("part", part);
                item.addProperty("parts", partCounts.get(taskId));
                items.add(item);
                minutes += scheduled.getDurationMinutes();
                if (scheduled.hasDeadlineClash()) clashes++;
            }

            SchedulingStrategy strategy = strategyCatalog.create(stored.getStrategyId(), Category.ACADEMIC);
            JsonObject response = new JsonObject();
            response.addProperty("strategy", strategy.getStrategyName());
            response.addProperty("strategyId", stored.getStrategyId());
            response.addProperty("focusCategory", stored.getFocusCategory());
            response.addProperty("dayStart", stored.getDayStart());
            response.addProperty("dayEnd", stored.getDayEnd());
            response.addProperty("generatedAt", stored.getGeneratedAt());
            response.add("items", gson.toJsonTree(items));
            response.addProperty("totalScheduledMinutes", minutes);
            response.addProperty("deadlineClashes", clashes);
            response.addProperty("totalItems", stored.getItems().size());
            sendJson(exchange, 200, response);
        });
    }

    // ---------------------------------------------------------------- notes

    /** {@code GET/POST /api/notes}, {@code PUT/DELETE /api/notes/{id}}. Notes always belong to the signed-in user. */
    public void handleNotes(HttpExchange exchange) throws IOException {
        respond(exchange, () -> {
            String userId = requireAuth(exchange).getId();
            String method = exchange.getRequestMethod();
            String[] parts = pathAfter(exchange.getRequestURI(), "/api/notes");
            if (parts.length > 1) throw new NoSuchElementException("That page doesn't exist.");
            String id = parts.length == 1 ? parts[0] : null;

            if ("GET".equals(method) && id == null) {
                List<JsonObject> response = new ArrayList<>();
                for (Note note : noteService.getAll(userId)) response.add(noteJson(note));
                sendJson(exchange, 200, response);
                return;
            }

            if ("POST".equals(method) && id == null) {
                JsonObject body = readBody(exchange);
                Note note = noteService.create(userId,
                        optionalString(body, "title"), optionalString(body, "body"), optionalString(body, "tag"));
                sendJson(exchange, 201, noteJson(note));
                return;
            }

            if ("PUT".equals(method) && id != null) {
                JsonObject body = readBody(exchange);
                Note note = noteService.update(id, userId,
                        optionalString(body, "title"), optionalString(body, "body"), optionalString(body, "tag"));
                sendJson(exchange, 200, noteJson(note));
                return;
            }

            if ("DELETE".equals(method) && id != null) {
                noteService.delete(id, userId);
                JsonObject response = new JsonObject();
                response.addProperty("deleted", true);
                response.addProperty("id", id);
                sendJson(exchange, 200, response);
                return;
            }

            throw new MethodNotAllowed();
        });
    }

    // ------------------------------------------------------------- helpers

    @FunctionalInterface
    private interface Action {
        void run() throws Exception;
    }

    /** Signals an HTTP method the endpoint doesn't support. */
    private static final class MethodNotAllowed extends RuntimeException {
        MethodNotAllowed() {
            super("That action isn't supported here.");
        }
    }

    /**
     * Runs a handler and turns any exception into a JSON error with a message the user can understand. Technical detail is only
     * ever printed to the server console, never sent to the browser.
     */
    private void respond(HttpExchange exchange, Action action) throws IOException {
        if (preflight(exchange)) return;
        try {
            action.run();
        } catch (UnauthorizedException e) {
            sendError(exchange, 401, e.getMessage());
        } catch (ConflictException e) {
            sendError(exchange, 409, e.getMessage());
        } catch (NoSuchElementException e) {
            sendError(exchange, 404, e.getMessage());
        } catch (MethodNotAllowed e) {
            sendError(exchange, 405, e.getMessage());
        } catch (JsonParseException | IllegalStateException e) {
            sendError(exchange, 400, "The request couldn't be read. Please refresh the page and try again.");
        } catch (IllegalArgumentException e) {
            sendError(exchange, 400, e.getMessage());
        } catch (Exception e) {
            e.printStackTrace();
            sendError(exchange, 500, "Something went wrong on our side. Please try again in a moment.");
        } finally {
            exchange.close();
        }
    }

    private void requireMethod(HttpExchange exchange, String method) {
        if (!method.equals(exchange.getRequestMethod())) throw new MethodNotAllowed();
    }

    private Task findTask(String id, String userId) {
        Task task = taskManager.getTaskById(id, userId);
        if (task == null) throw new NoSuchElementException("That task no longer exists. It may have been deleted.");
        return task;
    }

    private LocalDate parseDateParam(HttpExchange exchange, String name) {
        String raw = queryParam(exchange.getRequestURI(), name);
        if (raw == null || raw.isBlank()) return null;
        try {
            return LocalDate.parse(raw.trim());
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("Please choose a valid date.");
        }
    }

    private <E extends Enum<E>> E parseEnum(Class<E> type, String value, String message) {
        if (value == null || value.isBlank()) throw new IllegalArgumentException(message);
        try {
            return Enum.valueOf(type, value.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(message);
        }
    }

    private LocalDateTime parseDateTime(String value, String message) {
        if (value == null || value.isBlank()) throw new IllegalArgumentException(message);
        try {
            return LocalDateTime.parse(value.trim());
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException(message);
        }
    }

    private LocalTime parseTime(String value, String message) {
        if (value == null || value.isBlank()) throw new IllegalArgumentException(message);
        try {
            return LocalTime.parse(value.trim());
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException(message);
        }
    }

    /**
     * Reads the optional {@code pinnedDate} ("YYYY-MM-DD", or null/blank for "not pinned"). A new pinned date can't be in the
     * past; keeping a task on the day it was already pinned to is always allowed.
     */
    private LocalDate pinnedDate(JsonObject body, LocalDate existing) {
        if (!body.has("pinnedDate") || body.get("pinnedDate").isJsonNull()) return null;
        String raw = body.get("pinnedDate").getAsString().trim();
        if (raw.isEmpty()) return null;
        LocalDate date;
        try {
            date = LocalDate.parse(raw);
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("Please choose a valid day for this task.");
        }
        if (date.isBefore(LocalDate.now()) && !date.equals(existing)) {
            throw new IllegalArgumentException("That day has already passed. Please add the task to today or a later day.");
        }
        return date;
    }

    private boolean planningChanged(UserSettings before, UserSettings after) {
        return !java.util.Objects.equals(before.getStrategyId(), after.getStrategyId())
                || before.getFocusCategory() != after.getFocusCategory()
                || !before.getDayStart().equals(after.getDayStart())
                || !before.getDayEnd().equals(after.getDayEnd())
                || !java.util.Objects.equals(before.getScheduleStart(), after.getScheduleStart())
                || !java.util.Objects.equals(before.getLongTaskMode(), after.getLongTaskMode());
    }

    /** Any whole number of minutes above zero is accepted — there is no upper limit. */
    private int durationMinutes(JsonObject body) {
        JsonElement value = body.get("durationMinutes");
        if (value == null || value.isJsonNull() || value.getAsString().isBlank()) {
            throw new IllegalArgumentException("Please enter how long the task will take.");
        }
        long minutes;
        try {
            minutes = Math.round(value.getAsDouble());
        } catch (NumberFormatException | UnsupportedOperationException e) {
            throw new IllegalArgumentException("Duration must be a number of minutes.");
        }
        if (minutes <= 0) throw new IllegalArgumentException("Duration must be at least 1 minute.");
        if (minutes > Integer.MAX_VALUE) throw new IllegalArgumentException("That duration is too large to store.");
        return (int) minutes;
    }

    /** Splits the path after {@code base} into its non-empty segments, e.g. {@code /api/tasks/abc/complete} → [abc, complete]. */
    private String[] pathAfter(URI uri, String base) {
        String path = uri.getPath();
        if (!path.startsWith(base)) return new String[0];
        String rest = path.substring(base.length());
        List<String> parts = new ArrayList<>();
        for (String part : rest.split("/")) if (!part.isBlank()) parts.add(part);
        return parts.toArray(new String[0]);
    }

    private String queryParam(URI uri, String name) {
        String query = uri.getRawQuery();
        if (query == null) return null;
        for (String pair : query.split("&")) {
            int eq = pair.indexOf('=');
            String key = eq < 0 ? pair : pair.substring(0, eq);
            if (key.equals(name)) {
                return eq < 0 ? "" : java.net.URLDecoder.decode(pair.substring(eq + 1), StandardCharsets.UTF_8);
            }
        }
        return null;
    }

    private JsonObject readBody(HttpExchange exchange) throws IOException {
        try (InputStream input = exchange.getRequestBody()) {
            String text = new String(input.readAllBytes(), StandardCharsets.UTF_8);
            if (text.isBlank()) throw new IllegalArgumentException("The request was empty. Please fill in the form and try again.");
            return JsonParser.parseString(text).getAsJsonObject();
        }
    }

    private String optionalString(JsonObject body, String name) {
        return body.has(name) && !body.get(name).isJsonNull() ? body.get(name).getAsString() : "";
    }

    private User requireAuth(HttpExchange exchange) {
        return authService.requireUser(bearerToken(exchange));
    }

    private String bearerToken(HttpExchange exchange) {
        String header = exchange.getRequestHeaders().getFirst("Authorization");
        if (header == null || !header.startsWith("Bearer ")) return null;
        return header.substring("Bearer ".length()).trim();
    }

    // ---------------------------------------------------------------- json

    private JsonObject strategyJson(SchedulingStrategy strategy) {
        JsonObject json = new JsonObject();
        json.addProperty("id", strategy.getStrategyId());
        json.addProperty("name", strategy.getStrategyName());
        json.addProperty("description", strategy.getDescription());
        json.addProperty("bestFor", strategy.getBestFor());
        json.addProperty("usesFocusCategory", strategy.usesFocusCategory());
        json.addProperty("tradeOff", strategy.getTradeOff());

        JsonArray howItWorks = new JsonArray();
        for (String step : strategy.getHowItWorks()) howItWorks.add(step);
        json.add("howItWorks", howItWorks);

        JsonArray strengths = new JsonArray();
        for (String strength : strategy.getStrengths()) strengths.add(strength);
        json.add("strengths", strengths);

        JsonArray limitations = new JsonArray();
        for (String limitation : strategy.getLimitations()) limitations.add(limitation);
        json.add("limitations", limitations);

        return json;
    }


    private JsonObject scheduledItemJson(ScheduledTask scheduled) {
        JsonObject item = new JsonObject();
        item.add("task", taskJson(scheduled.getTask()));
        item.addProperty("startTime", scheduled.getStartTime().toString());
        item.addProperty("endTime", scheduled.getEndTime().toString());
        item.addProperty("deadlineClash", scheduled.hasDeadlineClash());
        return item;
    }

    private JsonObject taskJson(Task task) {
        JsonObject json = new JsonObject();
        json.addProperty("id", task.getId());
        json.addProperty("title", task.getTitle());
        json.addProperty("description", task.getDescription());
        json.addProperty("category", task.getCategory().name());
        json.addProperty("deadline", task.getDeadline().toString());
        json.addProperty("durationMinutes", task.getDurationMinutes());
        json.addProperty("importance", task.getImportance().name());
        json.addProperty("effort", task.getEffort().name());
        json.addProperty("status", task.getStatus().name());
        json.addProperty("completedAt", task.getCompletedAt() == null ? null : task.getCompletedAt().toString());
        json.addProperty("pinnedDate", task.getPinnedDate() == null ? null : task.getPinnedDate().toString());
        return json;
    }

    private JsonObject settingsJson(UserSettings settings) {
        JsonObject json = new JsonObject();
        json.addProperty("strategyId", settings.getStrategyId());
        json.addProperty("focusCategory", settings.getFocusCategory().name());
        json.addProperty("dayStart", settings.getDayStart().toString());
        json.addProperty("dayEnd", settings.getDayEnd().toString());
        json.addProperty("scheduleStart", settings.getScheduleStart() == null ? null : settings.getScheduleStart().toString());
        json.addProperty("longTaskMode", settings.getLongTaskMode());
        json.addProperty("focusOnLeave", settings.getFocusOnLeave());
        JsonObject colors = new JsonObject();
        for (java.util.Map.Entry<String, String> entry : settings.getCategoryColors().entrySet()) {
            colors.addProperty(entry.getKey(), entry.getValue());
        }
        json.add("categoryColors", colors);
        return json;
    }

    private JsonObject noteJson(Note note) {
        JsonObject json = new JsonObject();
        json.addProperty("id", note.getId());
        json.addProperty("title", note.getTitle());
        json.addProperty("body", note.getBody());
        json.addProperty("tag", note.getTag());
        json.addProperty("createdAt", note.getCreatedAt());
        json.addProperty("updatedAt", note.getUpdatedAt());
        return json;
    }

    private JsonObject authJson(AuthService.AuthResult result) {
        JsonObject json = new JsonObject();
        json.add("user", userJson(result.getUser()));
        json.addProperty("token", result.getToken());
        return json;
    }

    private JsonObject userJson(User user) {
        JsonObject json = new JsonObject();
        json.addProperty("id", user.getId());
        json.addProperty("fullName", user.getFullName());
        json.addProperty("email", user.getEmail());
        return json;
    }

    // ---------------------------------------------------------------- http

    private boolean preflight(HttpExchange exchange) throws IOException {
        addCors(exchange);
        if ("OPTIONS".equals(exchange.getRequestMethod())) {
            exchange.sendResponseHeaders(204, -1);
            exchange.close();
            return true;
        }
        return false;
    }

    private void addCors(HttpExchange exchange) {
        exchange.getResponseHeaders().set("Access-Control-Allow-Origin", "http://localhost:5173");
        exchange.getResponseHeaders().set("Access-Control-Allow-Methods", "GET, POST, PUT, DELETE, OPTIONS");
        exchange.getResponseHeaders().set("Access-Control-Allow-Headers", "Content-Type, Authorization");
    }

    private void sendError(HttpExchange exchange, int status, String message) throws IOException {
        JsonObject error = new JsonObject();
        error.addProperty("error", message == null || message.isBlank()
                ? "Something went wrong. Please try again."
                : message);
        sendJson(exchange, status, error);
    }

    private void sendJson(HttpExchange exchange, int status, Object value) throws IOException {
        addCors(exchange);
        byte[] bytes = gson.toJson(value).getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream output = exchange.getResponseBody()) {
            output.write(bytes);
        }
    }
}

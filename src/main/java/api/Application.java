package api;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.concurrent.Executors;

import com.sun.net.httpserver.HttpServer;

import repositories.NoteDB;
import repositories.ScheduleDB;
import repositories.SettingsDB;
import repositories.TaskDB;
import repositories.UserDB;
import services.AuthService;
import services.NoteService;
import services.ScheduleService;
import services.SessionManager;
import services.SettingsService;
import services.StrategyCatalog;
import services.TaskManager;

/**
 * Entry point for the IMTPS backend. Wires up the repositories, services and {@link ApiHandler}, then starts a plain
 * {@link HttpServer} on port 8080 with one route per REST resource (auth, tasks, notes, settings, schedules, strategies,
 * meta, health). Run with {@code mvn clean compile exec:java}; the SQLite database file is created automatically on first
 * run by {@code repositories.DatabaseConnection}.
 */
public class Application {
    public static void main(String[] args) throws IOException {
        StrategyCatalog strategyCatalog = new StrategyCatalog();
        TaskManager taskManager = new TaskManager(new TaskDB());
        AuthService authService = new AuthService(new UserDB(), new SessionManager());
        SettingsService settingsService = new SettingsService(new SettingsDB(), strategyCatalog);
        ScheduleService scheduleService = new ScheduleService(taskManager, settingsService, new ScheduleDB(), strategyCatalog);
        NoteService noteService = new NoteService(new NoteDB());

        ApiHandler apiHandler = new ApiHandler(
                taskManager, strategyCatalog, authService, settingsService, scheduleService, noteService);

        HttpServer server = HttpServer.create(new InetSocketAddress(8080), 0);
        server.createContext("/api/auth/register", apiHandler::handleAuthRegister);
        server.createContext("/api/auth/login", apiHandler::handleAuthLogin);
        server.createContext("/api/auth/logout", apiHandler::handleAuthLogout);
        server.createContext("/api/auth/me", apiHandler::handleAuthMe);
        server.createContext("/api/account", apiHandler::handleAccount);
        server.createContext("/api/tasks", apiHandler::handleTasks);
        server.createContext("/api/notes", apiHandler::handleNotes);
        server.createContext("/api/settings", apiHandler::handleSettings);
        server.createContext("/api/strategies", apiHandler::handleStrategies);
        server.createContext("/api/meta", apiHandler::handleMeta);
        server.createContext("/api/schedules/current", apiHandler::handleCurrentSchedule);
        server.createContext("/api/health", apiHandler::handleHealth);
        server.setExecutor(Executors.newFixedThreadPool(8));
        server.start();

        System.out.println("IMTPS API running on http://localhost:8080");
    }
}

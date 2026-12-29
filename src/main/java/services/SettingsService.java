package services;

import java.util.Map;
import java.util.regex.Pattern;

import models.UserSettings;
import repositories.SettingsDB;
import utils.Category;

/**
 * Reads and validates each user's settings.
 */
public class SettingsService {

    private static final Pattern HEX_COLOR = Pattern.compile("^#[0-9a-fA-F]{6}$");

    private final SettingsDB settingsDB;
    private final StrategyCatalog strategyCatalog;

    public SettingsService(SettingsDB settingsDB, StrategyCatalog strategyCatalog) {
        this.settingsDB = settingsDB;
        this.strategyCatalog = strategyCatalog;
    }

    public UserSettings get(String userId) {
        return settingsDB.find(userId);
    }

    /**
     * Checks every value, throwing a user-facing message for the first problem found.
     *
     * @throws IllegalArgumentException if any value is invalid
     */
    public void validate(UserSettings settings) {
        if (settings.getStrategyId() == null || settings.getStrategyId().isBlank()) {
            throw new IllegalArgumentException("Please choose a scheduling strategy.");
        }
        strategyCatalog.create(settings.getStrategyId(), settings.getFocusCategory()); // friendly error if unknown

        if (settings.getFocusCategory() == null) {
            throw new IllegalArgumentException("Please choose a focus category.");
        }
        if (settings.getDayStart() == null || settings.getDayEnd() == null) {
            throw new IllegalArgumentException("Please set both the start and end of your available hours.");
        }
        if (!settings.getDayStart().isBefore(settings.getDayEnd())) {
            throw new IllegalArgumentException("Your available hours must start before they end (e.g. 08:00 to 20:00).");
        }
        if (!UserSettings.LONG_TASKS_SPLIT.equals(settings.getLongTaskMode())
                && !UserSettings.LONG_TASKS_LIMIT.equals(settings.getLongTaskMode())) {
            throw new IllegalArgumentException("Please choose how tasks longer than one day should be handled.");
        }
        if (!UserSettings.FOCUS_LEAVE_PAUSE.equals(settings.getFocusOnLeave())
                && !UserSettings.FOCUS_LEAVE_KEEP.equals(settings.getFocusOnLeave())) {
            throw new IllegalArgumentException("Please choose what happens when you leave a focus session.");
        }
        for (Map.Entry<String, String> entry : settings.getCategoryColors().entrySet()) {
            try {
                Category.valueOf(entry.getKey());
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException("\"" + entry.getKey() + "\" isn't a category IMTPS knows about.");
            }
            if (entry.getValue() == null || !HEX_COLOR.matcher(entry.getValue()).matches()) {
                throw new IllegalArgumentException("Please pick a valid colour for " + entry.getKey().toLowerCase() + ".");
            }
        }
    }

    /** Validates and saves new settings. */
    public UserSettings update(UserSettings settings) {
        validate(settings);
        settingsDB.save(settings);
        return settings;
    }
}

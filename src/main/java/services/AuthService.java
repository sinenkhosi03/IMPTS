package services;

import java.util.regex.Pattern;

import models.User;
import repositories.UserDB;
import utils.PasswordHasher;

/**
 * Validates and coordinates every account-related operation (register, login, session lookup, logout) on behalf of the API layer,
 * the same role {@code TaskManager} plays for tasks.
 *
 * <p>This is the only class {@code api.ApiHandler} should go through for authentication — it's the layer that guarantees a user can
 * never be created with a blank name, a malformed email, a duplicate email, or a too-short password, and that a session token always
 * maps back to a real, still-existing account.</p>
 *
 * <p><b>Collaborators:</b> wraps one {@link UserDB} and one {@link SessionManager}; called directly by {@code api.ApiHandler}.</p>
 */
public class AuthService {

    private static final Pattern EMAIL_PATTERN = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");
    private static final int MIN_PASSWORD_LENGTH = 6;

    private final UserDB userDB;
    private final SessionManager sessionManager;

    public AuthService(UserDB userDB, SessionManager sessionManager) {
        this.userDB = userDB;
        this.sessionManager = sessionManager;
    }

    /**
     * Validates the given fields and creates a new account. The user is deliberately <em>not</em> logged in — they are sent to the
     * sign-in page and sign in with the credentials they just chose.
     *
     * @throws IllegalArgumentException if any field fails validation
     * @throws ConflictException if the email is already registered
     */
    public User register(String fullName, String email, String password) {
        String trimmedName = validateFullName(fullName);
        String normalisedEmail = validateEmail(email);
        validatePassword(password);

        if (userDB.findByEmail(normalisedEmail) != null) {
            throw new ConflictException("An account with this email already exists. Try signing in instead.");
        }

        User user = new User(trimmedName, normalisedEmail, PasswordHasher.hash(password));
        userDB.add(user);
        return user;
    }

    /**
     * Verifies credentials and starts a new session.
     *
     * @throws UnauthorizedException if the email is unknown or the password doesn't match (with a message saying which)
     */
    public AuthResult login(String email, String password) {
        String normalisedEmail = normaliseEmail(email);
        if (normalisedEmail.isEmpty()) {
            throw new IllegalArgumentException("Please enter your email address.");
        }
        if (password == null || password.isEmpty()) {
            throw new IllegalArgumentException("Please enter your password.");
        }

        User user = userDB.findByEmail(normalisedEmail);
        if (user == null) {
            throw new UnauthorizedException("We couldn't find an account with that email. Check the spelling or create an account.");
        }
        if (!PasswordHasher.verify(password, user.getPasswordHash())) {
            throw new UnauthorizedException("That password is incorrect. Please try again.");
        }

        return new AuthResult(user, sessionManager.createSession(user.getId()));
    }

    /** Changes the account's display name and returns the updated account. */
    public User updateFullName(String userId, String fullName) {
        userDB.updateFullName(userId, validateFullName(fullName));
        return userDB.findById(userId);
    }

    /**
     * Changes the account's password after confirming the current one.
     *
     * @throws IllegalArgumentException if the current password is wrong or the new one is too short / unchanged
     */
    public void changePassword(String userId, String currentPassword, String newPassword) {
        User user = userDB.findById(userId);
        if (user == null) {
            throw new UnauthorizedException("Your session has expired. Please sign in again.");
        }
        if (currentPassword == null || !PasswordHasher.verify(currentPassword, user.getPasswordHash())) {
            throw new IllegalArgumentException("Your current password is incorrect.");
        }
        validatePassword(newPassword);
        if (currentPassword.equals(newPassword)) {
            throw new IllegalArgumentException("Your new password must be different from your current one.");
        }
        userDB.updatePasswordHash(userId, PasswordHasher.hash(newPassword));
    }

    /**
     * Resolves a bearer token to the user it belongs to.
     *
     * @param token the token from an {@code Authorization: Bearer <token>} header, possibly {@code null}
     * @return the authenticated user
     * @throws UnauthorizedException if the token is missing, unknown, expired, or its account no longer exists
     */
    public User requireUser(String token) {
        String userId = sessionManager.getUserId(token);
        if (userId == null) {
            throw new UnauthorizedException("Your session has expired. Please sign in again.");
        }

        User user = userDB.findById(userId);
        if (user == null) {
            throw new UnauthorizedException("Your session has expired. Please sign in again.");
        }

        return user;
    }

    /** Ends the session for the given token, if any. */
    public void logout(String token) {
        sessionManager.invalidate(token);
    }

    private String validateFullName(String fullName) {
        if (fullName == null || fullName.isBlank()) {
            throw new IllegalArgumentException("Please enter your full name.");
        }
        return fullName.trim();
    }

    private String validateEmail(String email) {
        String normalised = normaliseEmail(email);
        if (!EMAIL_PATTERN.matcher(normalised).matches()) {
            throw new IllegalArgumentException("Please enter a valid email address, e.g. name@example.com.");
        }
        return normalised;
    }

    private String normaliseEmail(String email) {
        if (email == null) {
            throw new IllegalArgumentException("Please enter your email address.");
        }
        return email.trim().toLowerCase();
    }

    private void validatePassword(String password) {
        if (password == null || password.length() < MIN_PASSWORD_LENGTH) {
            throw new IllegalArgumentException("Your password must be at least " + MIN_PASSWORD_LENGTH + " characters long.");
        }
    }

    /** Pairs the account that just registered/logged in with the session token issued for it. */
    public static final class AuthResult {
        private final User user;
        private final String token;

        public AuthResult(User user, String token) {
            this.user = user;
            this.token = token;
        }

        public User getUser() {
            return user;
        }

        public String getToken() {
            return token;
        }
    }
}

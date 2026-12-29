package services;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Issues and validates the bearer tokens that back every logged-in session.
 *
 * <p>Sessions are kept in memory rather than in the database — IMTPS runs as a single local process, so there's nothing to gain from
 * persisting them, and it keeps the "no comparison-style extra tables" footprint of this change small. The trade-off is that every
 * session is dropped if the server restarts, which simply means the user has to log in again.</p>
 *
 * <p><b>Collaborators:</b> owned by {@code services.AuthService}, which creates a session on register/login and validates a token on
 * every authenticated API call.</p>
 */
public class SessionManager {

    private static final long SESSION_LIFETIME_SECONDS = 7L * 24 * 60 * 60; // 7 days

    private final Map<String, Session> sessionsByToken = new ConcurrentHashMap<>();

    /**
     * Creates a new session for the given user.
     *
     * @param userId the ID of the user who just registered or logged in
     * @return a freshly generated bearer token identifying this session
     */
    public String createSession(String userId) {
        String token = UUID.randomUUID().toString();
        sessionsByToken.put(token, new Session(userId, Instant.now().plusSeconds(SESSION_LIFETIME_SECONDS)));
        return token;
    }

    /**
     * @param token a bearer token, as sent in an {@code Authorization: Bearer <token>} header
     * @return the ID of the user that token belongs to, or {@code null} if the token is missing, unknown, or expired
     */
    public String getUserId(String token) {
        if (token == null || token.isBlank()) {
            return null;
        }

        Session session = sessionsByToken.get(token);
        if (session == null) {
            return null;
        }

        if (Instant.now().isAfter(session.expiresAt)) {
            sessionsByToken.remove(token);
            return null;
        }

        return session.userId;
    }

    /** Ends a session (logout). Silently does nothing if the token doesn't exist. */
    public void invalidate(String token) {
        if (token != null) {
            sessionsByToken.remove(token);
        }
    }

    private static final class Session {
        private final String userId;
        private final Instant expiresAt;

        private Session(String userId, Instant expiresAt) {
            this.userId = userId;
            this.expiresAt = expiresAt;
        }
    }
}

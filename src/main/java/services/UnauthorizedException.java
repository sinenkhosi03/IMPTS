package services;

/**
 * Thrown when a request has no valid session — a missing/expired/unknown token, or (during login) a wrong
 * email/password pair. {@code api.ApiHandler} catches this and maps it to an HTTP 401 response.
 */
public class UnauthorizedException extends RuntimeException {

    public UnauthorizedException(String message) {
        super(message);
    }
}

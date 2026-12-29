package services;

/** Thrown when a request clashes with existing data, e.g. registering an email that already has an account. Mapped to HTTP 409. */
public class ConflictException extends RuntimeException {
    public ConflictException(String message) {
        super(message);
    }
}

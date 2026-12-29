package utils;

import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.security.spec.InvalidKeySpecException;
import java.util.Base64;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/**
 * Hashes and verifies user passwords using PBKDF2WithHmacSHA256.
 *
 * <p>PBKDF2 is built into the JDK ({@code javax.crypto}), so no extra dependency is needed on top of what {@code pom.xml} already declares.
 * Every hash is salted with a fresh random salt, and the salt plus iteration count are stored alongside the derived key so a password can be
 * verified later without needing to know how it was hashed in advance.</p>
 *
 * <p>Stored format: {@code <iterations>:<base64 salt>:<base64 derived key>}.</p>
 */
public final class PasswordHasher {

    private static final String ALGORITHM = "PBKDF2WithHmacSHA256";
    private static final int ITERATIONS = 120_000;
    private static final int KEY_LENGTH_BITS = 256;
    private static final int SALT_LENGTH_BYTES = 16;

    private PasswordHasher() {
        // utility class, not meant to be instantiated
    }

    /**
     * @param password the plain-text password to hash
     * @return a salted PBKDF2 hash, safe to store in place of the plain-text password
     */
    public static String hash(String password) {
        byte[] salt = new byte[SALT_LENGTH_BYTES];
        new SecureRandom().nextBytes(salt);

        byte[] derivedKey = pbkdf2(password, salt, ITERATIONS);

        return ITERATIONS + ":" + encode(salt) + ":" + encode(derivedKey);
    }

    /**
     * @param password     the plain-text password to check
     * @param storedHash    a hash previously produced by {@link #hash(String)}
     * @return {@code true} if {@code password} matches the password that produced {@code storedHash}
     */
    public static boolean verify(String password, String storedHash) {
        if (password == null || storedHash == null) {
            return false;
        }

        String[] parts = storedHash.split(":");
        if (parts.length != 3) {
            return false;
        }

        try {
            int iterations = Integer.parseInt(parts[0]);
            byte[] salt = decode(parts[1]);
            byte[] expectedKey = decode(parts[2]);

            byte[] actualKey = pbkdf2(password, salt, iterations);

            return constantTimeEquals(expectedKey, actualKey);
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private static byte[] pbkdf2(String password, byte[] salt, int iterations) {
        PBEKeySpec spec = new PBEKeySpec(password.toCharArray(), salt, iterations, KEY_LENGTH_BITS);

        try {
            SecretKeyFactory factory = SecretKeyFactory.getInstance(ALGORITHM);
            return factory.generateSecret(spec).getEncoded();
        } catch (NoSuchAlgorithmException | InvalidKeySpecException e) {
            // PBKDF2WithHmacSHA256 is a standard JDK algorithm; this should never happen.
            throw new IllegalStateException("Could not hash password.", e);
        } finally {
            spec.clearPassword();
        }
    }

    /** Compares two byte arrays in constant time, so verification doesn't leak timing information. */
    private static boolean constantTimeEquals(byte[] a, byte[] b) {
        if (a.length != b.length) {
            return false;
        }

        int difference = 0;
        for (int i = 0; i < a.length; i++) {
            difference |= a[i] ^ b[i];
        }

        return difference == 0;
    }

    private static String encode(byte[] bytes) {
        return Base64.getEncoder().encodeToString(bytes);
    }

    private static byte[] decode(String value) {
        return Base64.getDecoder().decode(value);
    }
}

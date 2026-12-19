package authentication_and_security;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;

public final class RecoveryCode {
    private static final SecureRandom RANDOM = new SecureRandom();

    private RecoveryCode() {}

    public static String generate() {
        byte[] random = new byte[24];
        RANDOM.nextBytes(random);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(random);
    }

    public static String verifier(String code) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(code.getBytes(StandardCharsets.US_ASCII));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    public static boolean matches(String expected, String code) {
        return expected != null && code != null && code.matches("[A-Za-z0-9_-]{32}")
                && MessageDigest.isEqual(expected.getBytes(StandardCharsets.US_ASCII),
                                          verifier(code).getBytes(StandardCharsets.US_ASCII));
    }
}

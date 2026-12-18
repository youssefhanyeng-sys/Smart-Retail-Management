package customer_loyalty;

import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

public final class CustomerAccount {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int ITERATIONS = 600_000;

    private final int customerId;
    private final byte[] salt;
    private final byte[] passwordHash;

    CustomerAccount(int customerId, char[] password) {
        this.customerId = customerId;
        this.salt = new byte[16];

        RANDOM.nextBytes(salt);
        this.passwordHash = hash(password, salt);
    }

    public int getCustomerId() {
        return customerId;
    }

    boolean matchesPassword(char[] password) {
        byte[] candidate = hash(password, salt);

        try {
            return MessageDigest.isEqual(passwordHash, candidate);
        } finally {
            java.util.Arrays.fill(candidate, (byte) 0);
        }
    }

    private static byte[] hash(char[] password, byte[] salt) {
        PBEKeySpec spec = new PBEKeySpec(password, salt, ITERATIONS, 256);

        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                    .generateSecret(spec)
                    .getEncoded();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Password hashing failed", e);
        } finally {
            spec.clearPassword();
        }
    }
}
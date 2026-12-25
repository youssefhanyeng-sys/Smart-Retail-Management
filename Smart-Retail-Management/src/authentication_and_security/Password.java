package authentication_and_security;

import business_errors.BusinessException.BusinessCode;
import business_errors.BusinessException;

import java.io.Serializable;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

public final class Password implements Serializable {
    private static final long serialVersionUID = 1L;
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int ITERATIONS = 600_000;
    private static final int SALT_BYTES = 16;
    private static final int HASH_BYTES = 32;
    private static final String PREFIX = "pbkdf2-sha256$" + ITERATIONS + "$";
    private byte[] salt;
    private byte[] hash;
    private String recoveryVerifier;

    public Password(char[] password) {
        changePassword(password);
    }

    private Password(byte[] salt, byte[] hash) {
        this.salt = salt;
        this.hash = hash;
    }

    // Only the storage adapter in this package handles encoded verifiers.
    synchronized String encode() {
        Base64.Encoder encoder = Base64.getEncoder();
        String passwordVerifier = PREFIX + encoder.encodeToString(salt) + "$" + encoder.encodeToString(hash);
        return recoveryVerifier == null ? passwordVerifier : passwordVerifier + "$" + recoveryVerifier;
    }

    static Password restore(String encoded) {
        // Never let a file select an arbitrary algorithm, work factor or key size.
        if (encoded != null && encoded.startsWith(PREFIX) && encoded.length() <= PREFIX.length() + 24 + 1 + 44 + 1 + 43) {
            String[] parts = encoded.substring(PREFIX.length()).split("\\$", -1);
            if (parts.length == 2 || (parts.length == 3 && parts[2].matches("[A-Za-z0-9_-]{43}"))) {
                try {
                    Base64.Decoder decoder = Base64.getDecoder();
                    byte[] salt = decoder.decode(parts[0]);
                    byte[] hash = decoder.decode(parts[1]);
                    Password restored = new Password(salt, hash);
                    if (parts.length == 3) restored.recoveryVerifier = parts[2];
                    if (salt.length == SALT_BYTES && hash.length == HASH_BYTES && restored.encode().equals(encoded))
                        return restored;
                } catch (IllegalArgumentException invalid) {
                    // Do not propagate the input or decoder message.
                }
            }
        }
        throw new IllegalArgumentException("Invalid stored password verifier");
    }

    public synchronized void changePassword(char[] password) {
        try {
            if (password == null || password.length == 0) {
                throw new BusinessException(BusinessCode.INVALID_INPUT);
            }
            byte[] newSalt = new byte[SALT_BYTES];
            RANDOM.nextBytes(newSalt);
            byte[] newHash = hashPassword(password, newSalt);
            if (hash != null) {
                Arrays.fill(hash, (byte) 0);
            }
            salt = newSalt;
            hash = newHash;
            recoveryVerifier = null;
        } finally {
            clear(password);
        }
    }

    synchronized String issueRecoveryCode() {
        String code = RecoveryCode.generate();
        recoveryVerifier = RecoveryCode.verifier(code);
        return code;
    }

    synchronized boolean resetWithRecoveryCode(String code, char[] replacement) {
        if (!RecoveryCode.matches(recoveryVerifier, code)) {
            return false;
        }
        changePassword(replacement);
        return true;
    }

    public synchronized boolean verifyPassword(char[] password) {
        try {
            if (password == null || password.length == 0) {
                return false;
            }
            byte[] attemptedHash = hashPassword(password, salt);
            try {
                return MessageDigest.isEqual(hash, attemptedHash);
            } finally {
                Arrays.fill(attemptedHash, (byte) 0);
            }
        } finally {
            clear(password);
        }
    }

    public static void clear(char[] password) {
        if (password != null) {
            Arrays.fill(password, '\0');
        }
    }

    private byte[] hashPassword(char[] password, byte[] salt) {
        PBEKeySpec key = new PBEKeySpec(password, salt, ITERATIONS, HASH_BYTES * 8);
        try {
            SecretKeyFactory factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256");
            return factory.generateSecret(key).getEncoded();
        } catch (GeneralSecurityException error) {
            throw new BusinessException(BusinessCode.HASH_FAILURE);
        } finally {
            key.clearPassword();
        }
    }
}

package authentication_and_security;

import business_errors.BusinessException;
import business_errors.BusinessException.BusinessCode;

import java.io.Serializable;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

public final class Password implements Serializable {
    private static final long serialVersionUID = 1L;
    private static final SecureRandom RANDOM = new SecureRandom();
    private byte[] salt;
    private byte[] hash;

    public Password(char[] password) {
        changePassword(password);
    }

    public synchronized void changePassword(char[] password) {
        try {
            if (password == null || password.length == 0) {
                throw new BusinessException(BusinessCode.INVALID_INPUT);
            }
            byte[] newSalt = new byte[16];
            RANDOM.nextBytes(newSalt);
            byte[] newHash = hashPassword(password, newSalt);
            if (hash != null) {
                Arrays.fill(hash, (byte) 0);
            }
            salt = newSalt;
            hash = newHash;
        } finally {
            clear(password);
        }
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
        PBEKeySpec key = new PBEKeySpec(password, salt, 600000, 256);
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

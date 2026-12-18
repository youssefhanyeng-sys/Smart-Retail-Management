package authentication_and_security;

import java.io.Serializable;
import java.security.*;
import java.util.Arrays;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

public final class Password implements Serializable
     {

        private byte[] salt;
        private byte[] hash;

        public Password(char[] password) {
            changePassword(password);
        }

        public void changePassword(char[] password) {

            byte[] newSalt = new byte[16];
            new SecureRandom().nextBytes(newSalt);

            byte[] newHash = hashPassword(password, newSalt);

            this.salt = newSalt;
            this.hash = newHash;
        }

        public boolean verifyPassword(char[] password) {

            if (password == null || password.length == 0)
                return false;

            byte[] newHash = hashPassword(password, salt);

            return MessageDigest.isEqual(hash, newHash);
        }

        private byte[] hashPassword(char[] password, byte[] salt) {

            if (password == null || password.length == 0)
                throw new IllegalArgumentException("Empty password");

            PBEKeySpec key = new PBEKeySpec(
                    password, salt, 600000, 256
            );

            try {
                return SecretKeyFactory
                        .getInstance("PBKDF2WithHmacSHA256")
                        .generateSecret(key)
                        .getEncoded();

            } catch (GeneralSecurityException e) {
                throw new IllegalStateException("Hashing failed", e);

            } finally {
                key.clearPassword();
                Arrays.fill(password, '\0');
            }
        }
    }


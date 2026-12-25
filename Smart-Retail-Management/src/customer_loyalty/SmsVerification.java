package customer_loyalty;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;

public final class SmsVerification {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int EXPIRY_SECONDS = 600;

    private final Map<String, VerificationCode> codes = new HashMap<>();

    public synchronized void sendCode(String phone) {
        Instant now = Instant.now();
        Iterator<VerificationCode> old = codes.values().iterator();
        while (old.hasNext()) {
            if (!now.isBefore(old.next().getExpiresAt())) {
                old.remove();
            }
        }

        String code = String.format(Locale.ROOT, "%06d", RANDOM.nextInt(1_000_000));

        codes.put(phone, new VerificationCode(
                code, now.plusSeconds(EXPIRY_SECONDS)
        ));

        System.out.println("[Local demo] Verification code: " + code);
    }

    public synchronized boolean checkCode(String phone, String enteredCode) {
        VerificationCode saved = codes.get(phone);

        if (saved == null) {
            return false;
        }

        if (!Instant.now().isBefore(saved.getExpiresAt())) {
            codes.remove(phone);
            return false;
        }

        if (!saved.getValue().equals(enteredCode.strip())) {
            return false;
        }

        codes.remove(phone);
        return true;
    }

    private static class VerificationCode {
        private final String value;
        private final Instant expiresAt;

        private VerificationCode(String value, Instant expiresAt) {
            this.value = value;
            this.expiresAt = expiresAt;
        }

        public String getValue() {
            return value;
        }

        public Instant getExpiresAt() {
            return expiresAt;
        }
    }
}
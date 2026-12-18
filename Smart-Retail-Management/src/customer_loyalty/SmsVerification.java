package customer_loyalty;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

public final class SmsVerification {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int EXPIRY_SECONDS = 600;

    private final Map<String, VerificationCode> codes = new HashMap<>();

    public synchronized void sendCode(String phone) {
        Instant now = Instant.now();
        codes.values().removeIf(code -> !now.isBefore(code.expiresAt()));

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

        if (!Instant.now().isBefore(saved.expiresAt())) {
            codes.remove(phone);
            return false;
        }

        if (!saved.value().equals(enteredCode.strip())) {
            return false;
        }

        codes.remove(phone);
        return true;
    }

    private record VerificationCode(String value, Instant expiresAt) {
    }
}
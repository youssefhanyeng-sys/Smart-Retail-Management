package customer_loyalty;

import authentication_and_security.Password;
import authentication_and_security.RecoveryCode;

import java.time.Instant;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

public final class CustomerAuthService {

    private static final int MAX_CODE_ATTEMPTS = 5;
    private static final int SIGNUP_EXPIRY_SECONDS = 600;

    private final CustomerManager customers;
    private final SmsVerification smsVerification;

    private final Map<Integer, String> recoveryVerifiers = new HashMap<>();
    private final Map<Integer, CustomerAccount> accounts = new HashMap<>();
    private final Map<String, PendingSignup> pendingSignups = new HashMap<>();

    public CustomerAuthService(
            CustomerManager customers,
            SmsVerification smsVerification) {

        this.customers = Objects.requireNonNull(customers, "Customer manager is required");
        this.smsVerification = Objects.requireNonNull(
                smsVerification, "SMS verification is required"
        );
    }

    public synchronized void startSignup(String name, String phone, String email) {
        String cleanName = clean(name);
        String cleanPhone = clean(phone);
        String cleanEmail = normalizeEmail(email);

        if (!cleanName.matches("[a-zA-Z ]+")) {
            throw new IllegalArgumentException("Enter a valid name.");
        }

        if (!cleanPhone.matches("01[0125][0-9]{8}")) {
            throw new IllegalArgumentException("Enter a valid Egyptian mobile number.");
        }

        if (!cleanEmail.matches("[a-z0-9._%+-]+@[a-z0-9.-]+\\.[a-z]{2,}")) {
            throw new IllegalArgumentException("Enter a valid email address.");
        }

        Instant now = Instant.now();
        Iterator<PendingSignup> waiting = pendingSignups.values().iterator();
        while (waiting.hasNext()) {
            if (!now.isBefore(waiting.next().expiresAt)) {
                waiting.remove();
            }
        }

        smsVerification.sendCode(cleanPhone);
        pendingSignups.put(
                cleanEmail,
                new PendingSignup(cleanName, cleanPhone, now.plusSeconds(SIGNUP_EXPIRY_SECONDS))
        );
    }

    public synchronized Customer completeSignup(
            String email, String code, char[] password) {

        String cleanEmail = normalizeEmail(email);
        PendingSignup signup = pendingSignups.get(cleanEmail);

        if (signup == null || !Instant.now().isBefore(signup.expiresAt)) {
            pendingSignups.remove(cleanEmail);
            throw new IllegalArgumentException("Verification expired. Start sign-up again.");
        }

        if (password == null || password.length < 15 || password.length > 128) {
            throw new IllegalArgumentException("Use a password of 15 to 128 characters.");
        }

        String cleanCode = clean(code);

        if (!cleanCode.matches("[0-9]{6}")
                || !smsVerification.checkCode(signup.phone, cleanCode)) {

            signup.attempts++;

            if (signup.attempts >= MAX_CODE_ATTEMPTS) {
                pendingSignups.remove(cleanEmail);
                throw new IllegalArgumentException("Too many attempts. Start sign-up again.");
            }

            throw new IllegalArgumentException("Incorrect verification code.");
        }

        pendingSignups.remove(cleanEmail);

        synchronized (customers) {
            Customer customer = findMatchingProfile(cleanEmail, signup.phone);

            if (customer == null) {
                customer = customers.registerCustomer(
                        signup.name, signup.phone, cleanEmail
                );
            }

            int customerId = customer.getCustomerId();

            if (!customer.getActive()) {
                throw new IllegalArgumentException("This customer profile is inactive.");
            }

            if (accounts.containsKey(customerId)) {
                throw new IllegalArgumentException("This customer already has an account. Sign in.");
            }

            accounts.put(customerId, new CustomerAccount(customerId, password));
            return customer;
        }
    }

    public synchronized Customer login(String email, char[] password) {
        String cleanEmail = normalizeEmail(email);

        if (cleanEmail.isEmpty() || password == null || password.length > 128) {
            throw new IllegalArgumentException("Invalid email or password.");
        }

        for (Customer customer : customers.listCustomers()) {
            if (customer.getActive() && cleanEmail.equalsIgnoreCase(customer.getEmail())) {
                CustomerAccount account = accounts.get(customer.getCustomerId());

                if (account != null && account.matchesPassword(password)) {
                    return customer;
                }
            }
        }

        throw new IllegalArgumentException("Invalid email or password.");
    }

    public synchronized String issueRecoveryCode(String email, char[] currentPassword) {
        try {
            Customer customer = login(email, currentPassword);
            String code = RecoveryCode.generate();
            recoveryVerifiers.put(customer.getCustomerId(), RecoveryCode.verifier(code));
            return code;
        } finally {
            Password.clear(currentPassword);
        }
    }

    public synchronized void resetPassword(String email, String code, char[] replacement) {
        try {
            if (replacement == null || replacement.length < 15 || replacement.length > 128) {
                throw new IllegalArgumentException("Use a password of 15 to 128 characters.");
            }
            String cleanEmail = normalizeEmail(email);
            for (Customer customer : customers.listCustomers()) {
                int id = customer.getCustomerId();
                if (customer.getActive() && cleanEmail.equalsIgnoreCase(customer.getEmail())
                        && RecoveryCode.matches(recoveryVerifiers.get(id), code)) {
                    accounts.put(id, new CustomerAccount(id, replacement));
                    recoveryVerifiers.remove(id);
                    return;
                }
            }
            throw new IllegalArgumentException("Unable to reset password. Check your recovery code.");
        } finally {
            Password.clear(replacement);
        }
    }

    private Customer findMatchingProfile(String email, String phone) {
        Customer match = null;

        for (Customer customer : customers.listCustomers()) {
            boolean sameEmail = email.equalsIgnoreCase(customer.getEmail());
            boolean samePhone = phone.equals(customer.getPhone());

            if (sameEmail || samePhone) {
                if (!sameEmail || !samePhone || match != null) {
                    throw new IllegalArgumentException(
                            "This email or phone is already linked to another profile. Contact the store."
                    );
                }

                match = customer;
            }
        }

        return match;
    }

    private static String normalizeEmail(String email) {
        return clean(email).toLowerCase(Locale.ROOT);
    }

    private static String clean(String value) {
        return value == null ? "" : value.strip();
    }

    private static final class PendingSignup {
        private final String name;
        private final String phone;
        private final Instant expiresAt;
        private int attempts;

        private PendingSignup(String name, String phone, Instant expiresAt) {
            this.name = name;
            this.phone = phone;
            this.expiresAt = expiresAt;
        }
    }
}
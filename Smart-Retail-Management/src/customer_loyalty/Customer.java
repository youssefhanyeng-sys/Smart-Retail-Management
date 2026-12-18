
package customer_loyalty;

import java.time.LocalDate;
import missing_values.InputType;
import missing_values.InputValidator;

public final class Customer {

    private final int customerId;
    private String fullName;
    private String phone;
    private String email;
    private final LocalDate registrationDate;
    private boolean active;

    public Customer(int customerId, String fullName, String phone,
                    String email, LocalDate registrationDate,
                    boolean active) {

        if (customerId <= 0) {
            throw new IllegalArgumentException("Invalid Customer ID");
        }

        this.customerId = customerId;

        updateEmail(email);
        updatePhone(phone);
        updateName(fullName);

        this.registrationDate = registrationDate;
        this.active = active;
    }

    public Customer(int customerId, String fullName, String phone) {

        if (customerId <= 0) {
            throw new IllegalArgumentException("Invalid Customer ID");
        }

        this.customerId = customerId;
        this.registrationDate = null;

        updatePhone(phone);
        updateName(fullName);
    }

    private Customer(String pickupName) {

        this.customerId = 0;
        this.registrationDate = null;

        this.fullName = pickupName == null || pickupName.isBlank()
                ? "Guest" : pickupName.strip();

        this.active = false;
    }

    public static Customer guest(String pickupName) {
        return new Customer(pickupName);
    }

    public boolean isGuest() {
        return customerId == 0;
    }

    public int getCustomerId() {
        return customerId;
    }

    public String getFullName() {
        return fullName;
    }

    public String getEmail() {
        return email;
    }

    public String getPhone() {
        return phone;
    }

    public LocalDate getRegistrationDate() {
        return registrationDate;
    }

    public boolean getActive() {
        return active;
    }

    public void updateName(String name) {
        this.fullName = InputValidator.check(InputType.NAME, name);
    }

    public void updatePhone(String phone) {
        this.phone = InputValidator.check(InputType.PHONE, phone);
    }

    public void updateEmail(String email) {
        this.email = InputValidator.check(InputType.EMAIL, email);
    }

    public void deactivate() {
        this.active = false;
    }
}

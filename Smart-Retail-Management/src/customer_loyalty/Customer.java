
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

    public Customer(Customer source) {
        customerId = source.customerId;
        fullName = source.fullName;
        phone = source.phone;
        email = source.email;
        registrationDate = source.registrationDate;
        active = source.active;
    }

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

    /** Loading must never ask the console to correct a corrupt record. */
    public static Customer restore(int id, String name, String phone, String email, LocalDate date, boolean active) {
        if (id == 0 && !active && phone == null && email == null && date == null) return guest(name);
        if (id <= 0 || name == null || name.isBlank() || !name.matches("[a-zA-Z ]+")
                || phone == null || !phone.matches("01[0125][0-9]{8}")
                || (email != null && !email.matches("^[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,}$"))) {
            throw new IllegalArgumentException("Invalid stored customer " + id);
        }
        return new Customer(id, name, phone, date, email, active);
    }

    private Customer(int id, String name, String phone, LocalDate date, String email, boolean active) {
        customerId = id;
        fullName = name;
        this.phone = phone;
        registrationDate = date;
        this.email = email;
        this.active = active;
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

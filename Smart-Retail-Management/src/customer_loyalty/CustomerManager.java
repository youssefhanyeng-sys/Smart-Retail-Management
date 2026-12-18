
package customer_loyalty;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

import missing_values.CustomerDuplicateChecker;
import missing_values.InputType;
import missing_values.InputValidator;

import util.IdGenerator;
import util.IdGenerator.Category;

public class CustomerManager {

    private final Map<Integer, Customer> customers = new HashMap<>();

    private final IdGenerator idGenerator;

    public CustomerManager(IdGenerator idGenerator) {

        this.idGenerator = Objects.requireNonNull(
                idGenerator, "ID Generator is required"
        );
    }

    public synchronized Customer registerCustomer(
            String fullName, String phone, String email) {

        String validName = InputValidator.check(
                InputType.NAME, fullName).strip();

        String validPhone = CustomerDuplicateChecker.check(
                InputType.PHONE, phone, customers.values(), null
        );

        String validEmail = CustomerDuplicateChecker.check(
                InputType.EMAIL, email, customers.values(), null
        );

        int customerId = idGenerator.nextId(Category.CUSTOMER);

        Customer registered = new Customer(
                customerId,
                validName,
                validPhone,
                validEmail,
                LocalDate.now(),
                true
        );

        customers.put(customerId, registered);

        return registered;
    }

    public synchronized Customer findById(int customerId) {

        if (customerId <= 0) {
            throw new IllegalArgumentException("Invalid Customer ID");
        }

        Customer found = customers.get(customerId);

        if (found == null) {
            throw new IllegalArgumentException(
                    "No customer found with ID " + customerId
            );
        }

        return found;
    }

    public synchronized List<Customer> searchCustomers(String name) {

        String query = InputValidator.check(
                InputType.NAME, name
        ).strip().toLowerCase(Locale.ROOT);

        List<Customer> matches = new ArrayList<>();

        for (Customer customer : customers.values()) {

            String fullName = customer.getFullName()
                    .toLowerCase(Locale.ROOT);

            if (fullName.contains(query)) {
                matches.add(customer);
            }
        }

        return matches;
    }

    public synchronized Customer findByPhone(String phone) {

        String query = InputValidator.check(InputType.PHONE, phone);

        for (Customer customer : customers.values()) {

            if (customer.getActive()
                    && query.equals(customer.getPhone())) {

                return customer;
            }
        }

        return null;
    }

    public synchronized void updateCustomer(
            int customerId, String fullName,
            String phone, String email) {

        Customer customer = findById(customerId);

        int id = customer.getCustomerId();

        String validName = InputValidator.check(
                InputType.NAME, fullName).strip();

        String validPhone = CustomerDuplicateChecker.check(
                InputType.PHONE, phone, customers.values(), id
        );

        String validEmail = CustomerDuplicateChecker.check(
                InputType.EMAIL, email, customers.values(), id
        );

        customer.updateName(validName);
        customer.updatePhone(validPhone);
        customer.updateEmail(validEmail);
    }

    public synchronized List<Customer> listCustomers() {
    return List.copyOf(customers.values());
}
}

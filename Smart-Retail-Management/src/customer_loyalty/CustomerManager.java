package customer_loyalty;

import missing_values.CustomerDuplicateChecker;
import missing_values.Duplicating_anything;
import missing_values.InputType;
import missing_values.InputValidator;
import missing_values.Missing_anything;
import persistence.AppState;
import util.IdGenerator.Category;
import util.IdGenerator;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * Customer profiles. They are kept in the shop's AppState, so a registration made
 * during a command is saved with that command.
 */
public class CustomerManager {

    private final AppState state;
    private final IdGenerator idGenerator;
    private final Clock clock;

    public CustomerManager(AppState state, IdGenerator idGenerator, Clock clock) {
        this.state = Objects.requireNonNull(state, "Shop state is required");
        this.idGenerator = Objects.requireNonNull(
                idGenerator, "ID Generator is required"
        );
        this.clock = Objects.requireNonNull(clock, "Clock is required");
    }

    /** A manager over its own empty state, for unit tests and standalone demos. */
    public CustomerManager(IdGenerator idGenerator) {
        this(new AppState(), idGenerator, Clock.systemDefaultZone());
    }

    private Collection<Customer> customers() {
        return state.getCustomers();
    }

    private Customer lookup(int customerId) {
        for (Customer customer : state.getCustomers()) {
            if (customer.getCustomerId() == customerId) return customer;
        }
        return null;
    }

    public synchronized Customer registerCustomer(
            String fullName, String phone, String email) {

        String validName = InputValidator.check(
                InputType.NAME, fullName
        ).strip();

        String validPhone = CustomerDuplicateChecker.check(
                InputType.PHONE, phone, customers(), null
        );

        String validEmail = CustomerDuplicateChecker.check(
                InputType.EMAIL, email, customers(), null
        );

        int customerId = idGenerator.nextId(Category.CUSTOMER);

        Customer registered = new Customer(
                customerId,
                validName,
                validPhone,
                validEmail,
                LocalDate.now(clock),
                true
        );

        state.addCustomer(registered);
        return registered;
    }

    public synchronized Customer findById(int customerId) {
        if (customerId <= 0) {
            throw new IllegalArgumentException("Invalid Customer ID");
        }

        Customer found = lookup(customerId);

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

        for (Customer customer : customers()) {
            String fullName = customer.getFullName().toLowerCase(Locale.ROOT);

            if (fullName.contains(query)) {
                matches.add(customer);
            }
        }

        return matches;
    }

    public synchronized Customer findByPhone(String phone) {
        String query = InputValidator.check(InputType.PHONE, phone);

        for (Customer customer : customers()) {
            if (customer.getActive() && query.equals(customer.getPhone())) {
                return customer;
            }
        }

        return null;
    }

    public synchronized void updateCustomer(
            int customerId, String fullName, String phone, String email) {

        Customer customer = findById(customerId);
        int id = customer.getCustomerId();

        String validName = InputValidator.check(
                InputType.NAME, fullName
        ).strip();

        String validPhone = CustomerDuplicateChecker.check(
                InputType.PHONE, phone, customers(), id
        );

        String validEmail = CustomerDuplicateChecker.check(
                InputType.EMAIL, email, customers(), id
        );

        customer.updateName(validName);
        customer.updatePhone(validPhone);
        customer.updateEmail(validEmail);
    }

    public synchronized List<Customer> listCustomers() {
        return List.copyOf(customers());
    }

    /** Check all fields under the same lock before issuing an ID or changing a record. */
    public synchronized Customer saveProfile(Integer id, String name, String phone, String email) {
        if (id != null && !findById(id).getActive()) {
            throw new IllegalArgumentException("This customer is inactive.");
        }
        try {
            name = InputValidator.validate(InputType.NAME, name == null ? null : name.strip());
            phone = InputValidator.validate(InputType.PHONE, phone == null ? null : phone.strip());
            email = InputValidator.validate(InputType.EMAIL, email == null ? null : email.strip());
            CustomerDuplicateChecker.requireUnique(InputType.PHONE, phone, customers(), id);
            CustomerDuplicateChecker.requireUnique(InputType.EMAIL, email, customers(), id);
        } catch (Missing_anything invalid) {
            throw new IllegalArgumentException(invalid.getMessage(), invalid);
        } catch (Duplicating_anything invalid) {
            throw new IllegalArgumentException(invalid.getMessage(), invalid);
        }
        if (id == null) return registerCustomer(name, phone, email);
        updateCustomer(id, name, phone, email);
        return findById(id);
    }

    public synchronized List<Customer> searchActive(String nameOrPhone) {
        String term = nameOrPhone.strip().toLowerCase(Locale.ROOT);
        List<Customer> sorted = new ArrayList<>();
        for (Customer customer : customers()) {
            if (customer.getActive() && (customer.getFullName().toLowerCase(Locale.ROOT).contains(term)
                        || customer.getPhone().contains(term))) {
                sorted.add(customer);
            }
        }
        sorted.sort(new Comparator<Customer>() {
            @Override
            public int compare(Customer first, Customer second) {
                int result = first.getFullName().compareToIgnoreCase(second.getFullName());
                if (result != 0) {
                    return result;
                }
                return Integer.compare(first.getCustomerId(), second.getCustomerId());
            }
        });
        return Collections.unmodifiableList(sorted);
    }
}

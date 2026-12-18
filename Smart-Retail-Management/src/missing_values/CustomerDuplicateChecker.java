package missing_values;

import java.util.Collection;
import customer_loyalty.Customer;

public class CustomerDuplicateChecker {

    private CustomerDuplicateChecker() {
    }

    public static String check(
            InputType type,
            String content,
            Collection<Customer> customers,
            Integer currentCustomerId
    ) {
        if (type != InputType.PHONE && type != InputType.EMAIL) {
            throw new IllegalArgumentException(
                    "Duplicate checking supports phone and email only."
            );
        }

        while (true) {
            try {
                String validValue = InputValidator.check(type, content);

                requireUnique(
                        type, validValue, customers, currentCustomerId
                );

                return validValue;

            } catch (Duplicating_anything e) {
                System.out.println(e.getMessage());
                content = InputValidator.readAgain(type);
            }
        }
    }

    public static void requireUnique(
            InputType type,
            String value,
            Collection<Customer> customers,
            Integer currentCustomerId
    ) throws Duplicating_anything {
        if (type != InputType.PHONE && type != InputType.EMAIL) {
            throw new IllegalArgumentException("Duplicate checking supports phone and email only.");
        }

        for (Customer existing : customers) {

            if (currentCustomerId != null
                    && existing.getCustomerId() == currentCustomerId) {
                continue;
            }

            if (type == InputType.PHONE
                    && value.equals(existing.getPhone())) {

                throw new Duplicating_anything(
                        "This phone number already belongs to another customer."
                );
            }

            if (type == InputType.EMAIL
                    && value.equalsIgnoreCase(existing.getEmail())) {

                throw new Duplicating_anything(
                        "This email already belongs to another customer."
                );
            }
        }
    }
}

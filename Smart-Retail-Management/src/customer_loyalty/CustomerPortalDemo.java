package customer_loyalty;

import missing_values.InputValidator;
import util.IdGenerator;

import java.io.Console;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.NoSuchElementException;

public final class CustomerPortalDemo {

    public static void main(String[] args) {
        IdGenerator idGenerator = new IdGenerator();
        CustomerManager customers = new CustomerManager(idGenerator);
    CustomerAuthService auth = new CustomerAuthService(customers, new SmsVerification());

        while (true) {
            System.out.println();
            System.out.println("1. Customer sign-up");
            System.out.println("2. Customer login");
            System.out.println("3. Cashier - add customer");
            System.out.println("4. Cashier - list customers");
            System.out.println("5. Save a recovery code");
            System.out.println("6. Forgot password");
            System.out.println("0. Exit");

            try {
                switch (InputValidator.readLine("Choose an option: ").strip()) {
                    case "1":
                        signUp(auth);
                        break;
                    case "2":
                        logIn(auth);
                        break;
                    case "3":
                        addCustomer(customers);
                        break;
                    case "4":
                        listCustomers(customers);
                        break;
                    case "5":
                        saveRecoveryCode(auth);
                        break;
                    case "6":
                        resetPassword(auth);
                        break;
                    case "0":
                        return;
                    default:
                        System.out.println("Choose an option from 0 to 6.");
                        break;
                }
            } catch (NoSuchElementException e) {
                return;
            } catch (IllegalArgumentException e) {
                System.out.println(e.getMessage());
            }
        }
    }

    private static void signUp(CustomerAuthService auth) {
        String name = InputValidator.readLine("Full name: ");
        String phone = InputValidator.readLine("Phone: ");
        String email = InputValidator.readLine("Email: ");

        auth.startSignup(name, phone, email);

        String code = InputValidator.readLine("Enter verification code: ");
        char[] password = readPassword("Choose a password: ");

        try {
            Customer customer = auth.completeSignup(email, code, password);
            System.out.printf(
                    "Account created for %s. Customer ID: %d%n",
                    customer.getFullName(), customer.getCustomerId()
            );
        } finally {
            Arrays.fill(password, '\0');
        }
    }

    private static void logIn(CustomerAuthService auth) {
        String email = InputValidator.readLine("Email: ");
        char[] password = readPassword("Password: ");

        try {
            Customer customer = auth.login(email, password);
            System.out.println("Welcome, " + customer.getFullName());
        } finally {
            Arrays.fill(password, '\0');
        }
    }

    private static void saveRecoveryCode(CustomerAuthService auth) {
        String email = InputValidator.readLine("Email: ");
        char[] current = readPassword("Current password: ");
        String code = auth.issueRecoveryCode(email, current);
        System.out.println("Save this one-time recovery code privately: " + code);
    }

    private static void resetPassword(CustomerAuthService auth) {
        String email = InputValidator.readLine("Email: ");
        String code = InputValidator.readLine("Saved recovery code: ").strip();
        char[] password = readPassword("New password: ");
        try {
            char[] confirmation = readPassword("Confirm new password: ");
            try {
                if (!Arrays.equals(password, confirmation)) {
                    throw new IllegalArgumentException("The passwords do not match.");
                }
                auth.resetPassword(email, code, password);
                System.out.println("Password updated. Sign in with your new password.");
            } finally {
                Arrays.fill(confirmation, '\0');
            }
        } finally {
            Arrays.fill(password, '\0');
        }
    }

    private static void addCustomer(CustomerManager customers) {
        String name = InputValidator.readLine("Full name: ");
        String phone = InputValidator.readLine("Phone: ");
        String email = InputValidator.readLine("Email: ").strip();

        Customer customer = customers.registerCustomer(name, phone, email);

        System.out.printf(
                "Customer added. Customer ID: %d%n", customer.getCustomerId()
        );
    }

    private static void listCustomers(CustomerManager customers) {
        List<Customer> customerList = new ArrayList<>(customers.listCustomers());
        customerList.sort(new Comparator<Customer>() {
            @Override
            public int compare(Customer first, Customer second) {
                return Integer.compare(first.getCustomerId(), second.getCustomerId());
            }
        });

        if (customerList.isEmpty()) {
            System.out.println("No customers registered.");
            return;
        }

        System.out.println("ID | Name | Phone | Email");

        for (Customer customer : customerList) {
            System.out.printf(
                    "%d | %s | %s | %s%n",
                    customer.getCustomerId(),
                    customer.getFullName(),
                    customer.getPhone(),
                    customer.getEmail()
            );
        }
    }

    private static char[] readPassword(String prompt) {
        Console console = System.console();

        if (console != null) {
            char[] password = console.readPassword("%s", prompt);
            if (password == null) {
                throw new NoSuchElementException();
            }
            return password;
        }

        return InputValidator.readLine(prompt + "(visible in this console) ")
                .toCharArray();
    }
}
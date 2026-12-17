import customer_loyalty.Customer;
import customer_loyalty.CustomerManager;

public class App {
    public static void main(String[] args) {
        CustomerManager customers = new CustomerManager();
        Customer registered = customers.registerCustomer(
                "Sample Customer", "01000000000", "sample@example.com"
        );

        Customer found = customers.findById(registered.getCustomerId());
        System.out.println("Customer ID: " + found.getCustomerId());
        System.out.println("Name: " + found.getFullName());
    }
}

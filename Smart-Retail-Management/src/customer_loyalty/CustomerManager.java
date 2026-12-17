package customer_loyalty;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import missing_value.InputType;
import missing_value.InputValidator;

public class CustomerManager {

private final Map<String, Customer> customers = new HashMap<>();



public synchronized Customer registerCustomer(String fullName, String phone, String email){
//String ==customer ID
 String customerId = UUID.randomUUID().toString();



  while (customers.containsKey(customerId)) {
        customerId = UUID.randomUUID().toString();
    }

   Customer registered = new Customer( customerId, fullName, phone, email, LocalDate.now(), true);
customers.put(customerId, registered);

return registered;

}


public synchronized Customer findByPhone(String phone) {

String query = InputValidator.check(InputType.PHONE, phone);

  for (Customer customer : customers.values()) {
        if (customer.getActive() && query.equals(customer.getPhone())) {
            return customer;
        }
    }



    return null;
}
    

public synchronized Customer findById(String customerId){
     String id = InputValidator.check(InputType.CUSTOMER_ID , customerId);
      Customer found = customers.get(id);

        if (found == null) {
        throw new IllegalArgumentException("No customer found with ID " + id);
    }

    return found;

}

public synchronized List<Customer> searchCustomers(String name) {
    String query = InputValidator.check(InputType.NAME, name)
            .strip()
            .toLowerCase(Locale.ROOT);

    List<Customer> matches = new ArrayList<>();

    for (Customer customer : customers.values()) {
        String fullName = customer.getFullName().toLowerCase(Locale.ROOT);

        if (fullName.contains(query)) {
            matches.add(customer);
        }
    }

    return matches;
}



}

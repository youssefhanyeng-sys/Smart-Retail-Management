package customer_loyalty;

import java.time.LocalDate;
import java.util.UUID;
import missing_values.InputType;
import missing_values.InputValidator;
public final class Customer {

    String customerId = UUID.randomUUID().toString();
    private String fullName; 
    private String phone; 
    private String email;
    private final LocalDate registrationDate;
    private boolean active;

    public Customer(String customerId, String fullName, String phone, String email, LocalDate registrationDate, boolean active) {

        // this.customerId = customerId;
        // this.fullName = fullName;
        // this.phone = phone;
        // this.email = email;
          if (customerId == null || customerId.isBlank()) {
        throw new IllegalArgumentException("Customer ID is missing");
    }
    this.customerId = customerId;
        updateEmail(email);
        updatePhone(phone);
        updateName(fullName);
       
        this.registrationDate = registrationDate;
        this.active = active;
        
    }

    

     public Customer(String fullName, String phone){

        this.registrationDate = null;
       
        updatePhone(phone);
        updateName(fullName);
       
     }

      private Customer(String pickupName) {
        this.customerId = null;
        this.registrationDate = null;
        this.fullName = pickupName == null || pickupName.isBlank() ? "Guest" : pickupName.strip();
        this.active = false;
    }

      public static Customer guest(String pickupName) {
        return new Customer(pickupName);
    }
    public boolean isGuest() {
        return customerId == null;
    }






    public String getCustomerId() {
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

    public boolean getActive(){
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

   public void deactivate(){
    this.active = false;
   } 
    

}

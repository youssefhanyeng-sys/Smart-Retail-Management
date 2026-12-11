package customer_loyalty;

import java.time.LocalDate;
import missing_value.InputType;
import missing_value.InputValidator;

public class Customer {

    private String customerId;
    private String fullName; 
    private String phone; 
    private String email;
    private LocalDate registrationDate;
    private boolean active;

    

    public String getCustomerId() {
        return customerId;
    }

    public String getFullName() {
        return fullName;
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

package supplier;

public class Supplier {
    private final String supplierId;
    private String companyName;
    private String contactPerson;
    private String phone;
    private String email;
    private String address;
    private String notes;
    private boolean active;

    public Supplier(String supplierId, String companyName, String contactPerson,
                    String phone, String email, String address, String notes) {
        if (supplierId == null || supplierId.isBlank()) {
            throw new IllegalArgumentException("Supplier ID is required");
        }
        this.supplierId = supplierId;
        this.notes = notes == null ? "" : notes;
        this.active = true;
        updateContactDetails(companyName, contactPerson, phone, email, address);
    }

    /** Company name is required; other contact fields may be empty. */
    public void updateContactDetails(String companyName, String contactPerson,
                                     String phone, String email, String address) {
        if (companyName == null || companyName.isBlank()) {
            throw new IllegalArgumentException("Company name must not be blank");
        }
        if (email != null && !email.isBlank() && !email.contains("@")) {
            throw new IllegalArgumentException("Invalid email address");
        }
        this.companyName = companyName.trim();
        this.contactPerson = contactPerson == null ? "" : contactPerson.trim();
        this.phone = phone == null ? "" : phone.trim();
        this.email = email == null ? "" : email.trim();
        this.address = address == null ? "" : address.trim();
    }

    public void setNotes(String notes) {
        this.notes = notes == null ? "" : notes;
    }

    /** Past purchases stay intact; new purchases are blocked by PurchaseService. */
    public void deactivate() {
        this.active = false;
    }

    public String getSupplierId() { return supplierId; }
    public String getCompanyName() { return companyName; }
    public String getContactPerson() { return contactPerson; }
    public String getPhone() { return phone; }
    public String getEmail() { return email; }
    public String getAddress() { return address; }
    public String getNotes() { return notes; }
    public boolean isActive() { return active; }
}
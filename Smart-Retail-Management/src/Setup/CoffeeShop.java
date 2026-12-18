package Setup;

import business_errors.BusinessException;
import business_errors.BusinessException.BusinessCode;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.io.Serializable;

/** Keeps one stable shop ID and the current contact details. */
public final class CoffeeShop implements Serializable {
    private final String businessId;
    private String name;
    private String address;
    private String phone;
    private String email;
    private String logoPath;
    private StoreSettings settings;

    public String getBusinessId() { return businessId; }

    public String getName() { return name; }

    public String getAddress() { return address; }

    public String getPhone() { return phone; }

    public String getEmail() { return email; }

    public String getLogoPath() { return logoPath; }

    /** Restores a legacy snapshot that stored settings without shop details. */
    public CoffeeShop() {
        this.businessId = null;
    }

    public CoffeeShop(CoffeeShop source) {
        this.businessId = source.businessId;
        this.name = source.name;
        this.address = source.address;
        this.phone = source.phone;
        this.email = source.email;
        this.logoPath = source.logoPath;
        this.settings = source.getSettings();
    }

    public CoffeeShop(String businessId, String name, String address, String phone, String email,
            String logoPath, StoreSettings settings) {
        this.businessId = BusinessException.validateId(businessId);
        updateBusinessDetails(name, address, phone, email, logoPath);
        replace(settings);
    }
    void replace(StoreSettings s) {
        if (s == null) {
            throw new BusinessException(BusinessCode.INVALID_INPUT);
        }
        if (!s.validateSettings()) {
            throw new BusinessException(BusinessCode.INVALID_INPUT);
        }
        settings = s.copy();
    }

    public void setSettings(StoreSettings settings) {
        if (settings == null || !settings.validateSettings()) {
            throw new IllegalArgumentException("Invalid settings");
        }
        this.settings = settings.copy();
    }

    public StoreSettings getSettings() {
        return settings == null ? null : settings.copy();
    }

    public CoffeeShop copy() {
        return new CoffeeShop(this);
    }

    public void updateBusinessDetails(
            String name, String address, String phone, String email, String logoPath) {
        BusinessException.validateText(name);
        BusinessException.validateText(address);
        if (!(BusinessException.validateText(phone).matches("[+0-9 ()-]*[0-9][0-9 ()-]*")
                && BusinessException.validateText(email).matches("[^ @]+@[^ @]+[.][^ @]+") && logoPath != null)) {
            throw new BusinessException(BusinessCode.INVALID_INPUT);
        }
        this.name = name.strip();
        this.address = address.strip();
        this.phone = phone.strip();
        this.email = email.strip();
        this.logoPath = logoPath;
    }

    public boolean isOpen(LocalDateTime now) {
        if (now == null || settings == null) {
            throw new BusinessException(BusinessCode.INVALID_INPUT);
        }
        LocalTime time = now.toLocalTime();
        LocalTime start = settings.getOpeningTime();
        LocalTime end = settings.getClosingTime();

        if (start.isBefore(end)) {
            return !time.isBefore(start) && time.isBefore(end);
        }
        // Overnight opening, for example 20:00 to 02:00.
        return !time.isBefore(start) || time.isBefore(end);
    }
}

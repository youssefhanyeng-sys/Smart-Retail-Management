package Setup;

public class CoffeeShop {
    private StoreSettings settings;

    public CoffeeShop() {}

    public CoffeeShop(CoffeeShop source) {
        if (source.settings != null) setSettings(source.settings);
    }

    public StoreSettings getSettings() {
        return settings == null ? null : copy(settings);
    }

    public void setSettings(StoreSettings settings) {
        if (settings == null || !settings.validateSettings()) throw new IllegalArgumentException("Invalid settings");
        this.settings = copy(settings);
    }

    private static StoreSettings copy(StoreSettings s) {
        return new StoreSettings(s.getCurrency(), s.getOpeningTime(), s.getClosingTime(), s.getTaxRate(),
                s.getMaxCashierDiscount(), s.getExpiryWarningDays(), s.getReceiptFooter(), s.isLoyaltyEnabled());
    }
}

package Setup;

import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.Currency;
import java.util.Locale;

public class StoreSettings {
    private String currency;
    private LocalTime openingTime;
    private LocalTime closingTime;
    private BigDecimal taxRate;
    private BigDecimal maxCashierDiscount;
    private int expiryWarningDays;
    private String receiptFooter;
    private boolean loyaltyEnabled;

    /** First-run setup can construct an unconfigured object before applying all settings. */
    public StoreSettings() {}

    public StoreSettings(String currency, LocalTime openingTime, LocalTime closingTime,
                         BigDecimal taxRate, BigDecimal maxCashierDiscount, int expiryWarningDays,
                         String receiptFooter, boolean loyaltyEnabled) {
        updateSettings(currency, openingTime, closingTime, taxRate, maxCashierDiscount,
                expiryWarningDays, receiptFooter, loyaltyEnabled);
    }

    public StoreSettings(String currency, LocalTime openingTime, LocalTime closingTime) {
        this(currency, openingTime, closingTime, BigDecimal.ZERO, BigDecimal.ZERO, 0, "", false);
    }

    public StoreSettings copy() {
        return new StoreSettings(currency, openingTime, closingTime, taxRate, maxCashierDiscount,
                expiryWarningDays, receiptFooter, loyaltyEnabled);
    }

    /** Both rates are fractions. Overnight opening hours are allowed. */
    public final void updateSettings(String currency, LocalTime openingTime, LocalTime closingTime,
                               BigDecimal taxRate, BigDecimal maxCashierDiscount, int expiryWarningDays,
                               String receiptFooter, boolean loyaltyEnabled) {
        if (currency != null) {
            currency = currency.strip().toUpperCase(Locale.ROOT);
        }
        validate(currency, openingTime, closingTime, taxRate, maxCashierDiscount, expiryWarningDays, receiptFooter);

        this.currency = currency;
        this.openingTime = openingTime;
        this.closingTime = closingTime;
        this.taxRate = taxRate;
        this.maxCashierDiscount = maxCashierDiscount;
        this.expiryWarningDays = expiryWarningDays;
        this.receiptFooter = receiptFooter;
        this.loyaltyEnabled = loyaltyEnabled;
    }

    private static void validate(String currency, LocalTime openingTime, LocalTime closingTime,
                                 BigDecimal taxRate, BigDecimal maxCashierDiscount, int expiryWarningDays,
                                 String receiptFooter) {
        if (currency == null) throw new IllegalArgumentException("Currency is required");
        Currency.getInstance(currency);
        if (openingTime == null || closingTime == null) {
            throw new IllegalArgumentException("Opening and closing times are required");
        }
        requireRate(taxRate, "taxRate");
        requireRate(maxCashierDiscount, "maxCashierDiscount");
        if (expiryWarningDays < 0) throw new IllegalArgumentException("Negative expiryWarningDays");
        if (receiptFooter == null) throw new IllegalArgumentException("Use an empty string for no footer");
    }

    private static void requireRate(BigDecimal rate, String key) {
        if (rate == null || rate.signum() < 0 || rate.compareTo(BigDecimal.ONE) > 0) {
            throw new IllegalArgumentException(key + " must be between 0 and 1");
        }
    }

    public boolean validateSettings() {
        try {
            if (currency != null) {
            currency = currency.strip().toUpperCase(Locale.ROOT);
        }
        validate(currency, openingTime, closingTime, taxRate, maxCashierDiscount, expiryWarningDays, receiptFooter);
            return true;
        } catch (IllegalArgumentException invalid) {
            return false;
        }
    }

    public String getCurrency() { return currency; }
    public LocalTime getOpeningTime() { return openingTime; }
    public LocalTime getClosingTime() { return closingTime; }
    public BigDecimal getTaxRate() { return taxRate; }
    public BigDecimal getMaxCashierDiscount() { return maxCashierDiscount; }
    public int getExpiryWarningDays() { return expiryWarningDays; }
    public String getReceiptFooter() { return receiptFooter; }
    public boolean isLoyaltyEnabled() { return loyaltyEnabled; }
    public boolean getLoyaltyEnabled() { return loyaltyEnabled; }
}

package Setup;

import java.util.Currency;
import java.util.Locale;
import java.math.BigDecimal;
import java.time.LocalTime;
import java.io.Serializable;
import business_errors.BusinessException;
import business_errors.BusinessException.BusinessCode;

/** Collects the rules that apply to future sales. */
public final class StoreSettings implements Serializable {
    private String currency;
    private LocalTime openingTime;
    private LocalTime closingTime;
    private BigDecimal taxRate;
    private BigDecimal maxCashierDiscount;
    private int expiryWarningDays;
    private String receiptFooter;
    private boolean loyaltyEnabled;

    public String getCurrency() { return currency; }

    public LocalTime getOpeningTime() { return openingTime; }

    public LocalTime getClosingTime() { return closingTime; }

    public BigDecimal getTaxRate() { return taxRate; }

    public BigDecimal getMaxCashierDiscount() { return maxCashierDiscount; }

    public int getExpiryWarningDays() { return expiryWarningDays; }

    public String getReceiptFooter() { return receiptFooter; }

    public boolean getLoyaltyEnabled() { return loyaltyEnabled; }

    // Lab 4. A shorter constructor delegates to the full constructor.
    public StoreSettings(String currency, LocalTime openingTime, LocalTime closingTime) {
        this(currency, openingTime, closingTime, BigDecimal.ZERO, BigDecimal.ZERO, 0, "", false);
    }

    public StoreSettings(String currency, LocalTime openingTime, LocalTime closingTime,
            BigDecimal taxRate, BigDecimal maxCashierDiscount, int expiryWarningDays,
            String receiptFooter, boolean loyaltyEnabled) {
        updateSettings(currency, openingTime, closingTime, taxRate, maxCashierDiscount,
                expiryWarningDays, receiptFooter, loyaltyEnabled);
    }

    public StoreSettings copy() {
        return new StoreSettings(currency, openingTime, closingTime, taxRate, maxCashierDiscount,
                expiryWarningDays, receiptFooter, loyaltyEnabled);
    }

    public void updateSettings(String currency, LocalTime openingTime, LocalTime closingTime,
            BigDecimal taxRate, BigDecimal maxCashierDiscount, int expiryWarningDays,
            String receiptFooter, boolean loyaltyEnabled) {
        String iso = BusinessException.validateText(currency).toUpperCase(Locale.ROOT);
        try {
            if (!(Currency.getInstance(iso).getDefaultFractionDigits() >= 0)) {
                throw new BusinessException(BusinessCode.INVALID_INPUT);
            }
        } catch (IllegalArgumentException e) {
            throw new BusinessException(BusinessCode.INVALID_INPUT);
        }
        if (!(openingTime != null && closingTime != null && !openingTime.equals(closingTime)
                && expiryWarningDays >= 0 && receiptFooter != null)) {
            throw new BusinessException(BusinessCode.INVALID_INPUT);
        }
        if (!(BusinessException.validateAmount(taxRate).compareTo(BigDecimal.ONE) <= 0
                && BusinessException.validateAmount(maxCashierDiscount).compareTo(BigDecimal.ONE) <= 0)) {
            throw new BusinessException(BusinessCode.INVALID_INPUT);
        }
        this.currency = iso;
        this.openingTime = openingTime;
        this.closingTime = closingTime;
        this.taxRate = taxRate;
        this.maxCashierDiscount = maxCashierDiscount;
        this.expiryWarningDays = expiryWarningDays;
        this.receiptFooter = receiptFooter;
        this.loyaltyEnabled = loyaltyEnabled;
    }

    public boolean validateSettings() {
        try {
            copy();
            return true;
        } catch (BusinessException e) {
            return false;
        }
    }
}

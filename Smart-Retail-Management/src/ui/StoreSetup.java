package ui;

import Setup.CoffeeShop;
import Setup.StoreSettings;
import persistence.AppState;
import persistence.StateCoordinator;
import product.Category;
import product.DrinkVariant;
import product.MenuItem;
import product.Product;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Currency;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Both interfaces accept percentages. The domain stores fractions. */
public final class StoreSetup {
    private final StateCoordinator state;
    private boolean firstRun;

    public StoreSetup(StateCoordinator state, boolean firstRun) {
        this.state = state;
        this.firstRun = firstRun;
    }

    public synchronized boolean isFirstRun() {
        return firstRun;
    }

    /** Staff sign-in, sales, refunds and the kitchen queue on the same saved store. */
    public store.LiveStore liveStore() {
        return new store.LiveStore(state);
    }

    public StoreSettings currentSettings() {
        CoffeeShop shop = state.getCurrentState().getCoffeeShop();
        return shop == null ? null : shop.getSettings();
    }

    /** Expose menu descriptions only. Stock and staff records stay private. */
    public List<String> menu(String keyword) {
        AppState snapshot = state.getCurrentState();
        String currency = snapshot.getCoffeeShop().getSettings().getCurrency();
        List<Category> categories = snapshot.getCategories();
        List<String> rows = new ArrayList<>();
        for (Product product : snapshot.getProducts()) {
            if (!product.isSellable() || !product.getName().toLowerCase(Locale.ROOT)
                    .contains(keyword.strip().toLowerCase(Locale.ROOT))) continue;
            boolean found = false;
            for (Category category : categories) {
                if (category.isActive()
                    && category.getCategoryId().equals(product.getCategoryId())) {
                    found = true;
                }
            }
            if (!found) continue;
            if (product instanceof MenuItem) {
                MenuItem drink = (MenuItem) product;
                for (DrinkVariant size : drink.getAvailableVariants()) {
                    rows.add(product.getName() + " | " + size.getSizeName() + " | " + size.getPrice() + " " + currency);
                }
            } else {
                rows.add(product.getName() + " | " + product.getBasePrice() + " " + currency);
            }
        }
        return rows.isEmpty() ? List.of("No matching menu items.") : List.copyOf(rows);
    }

    /** The setup field a value came from, so both interfaces can name it in the error. */
    public enum Field {
        CURRENCY("Currency code"), OPENING("Opening time"), CLOSING("Closing time"), TAX("Tax (%)"),
        DISCOUNT("Maximum cashier discount (%)"), EXPIRY_DAYS("Expiry warning days");

        private final String label;
        Field(String label) { this.label = label; }
        public String label() { return label; }
    }

    /** A setup value that cannot be used. The message starts with the field's label. */
    public static final class InvalidSetting extends IllegalArgumentException {
        private final Field field;

        InvalidSetting(Field field, String advice) {
            super(field.label() + ": " + advice);
            this.field = field;
        }

        public Field field() { return field; }
    }

    private static final Pattern TIME = Pattern.compile("([01]?[0-9]|2[0-3]):([0-5][0-9])");

    /**
     * Accepts H:mm or HH:mm on a 24-hour clock. A closing time of 24:00 means
     * midnight at the end of the day and is stored as 00:00.
     */
    public static LocalTime parseTime(Field field, String text) {
        String value = text == null ? "" : text.strip();
        if (value.equals("24:00")) {
            if (field == Field.CLOSING) return LocalTime.MIDNIGHT;
            throw new InvalidSetting(field, "24:00 is only valid as a closing time. Use 00:00 for midnight.");
        }
        Matcher time = TIME.matcher(value);
        if (!time.matches()) {
            throw new InvalidSetting(field, "use a 24-hour time such as 8:30, 08:30 or 22:00"
                    + (field == Field.CLOSING ? " (24:00 means midnight)." : "."));
        }
        return LocalTime.of(Integer.parseInt(time.group(1)), Integer.parseInt(time.group(2)));
    }

    /** Shows a midnight closing time as 24:00, the way the owner entered it. */
    public static String formatHours(StoreSettings settings) {
        LocalTime closing = settings.getClosingTime();
        return settings.getOpeningTime() + " to "
                + (closing.equals(LocalTime.MIDNIGHT) ? "24:00" : closing.toString());
    }

    private static BigDecimal percent(Field field, String text) {
        try {
            BigDecimal value = new BigDecimal(text.strip());
            if (value.signum() >= 0 && value.compareTo(BigDecimal.valueOf(100)) <= 0) return value.movePointLeft(2);
        } catch (NumberFormatException notNumber) {
            // Reported below with the field name.
        }
        throw new InvalidSetting(field, "enter a number from 0 to 100.");
    }

    public static StoreSettings parse(String currency, String opening, String closing, String tax,
                                      String discount, String days, String footer, boolean loyalty) {
        String code = currency.strip().toUpperCase(Locale.ROOT);
        try {
            if (!code.matches("[A-Z]{3}")) throw new IllegalArgumentException();
            Currency.getInstance(code);
        } catch (IllegalArgumentException unknown) {
            throw new InvalidSetting(Field.CURRENCY, "use a 3-letter currency code such as EGP or USD.");
        }
        LocalTime open = parseTime(Field.OPENING, opening);
        LocalTime close = parseTime(Field.CLOSING, closing);
        BigDecimal taxRate = percent(Field.TAX, tax);
        BigDecimal maxDiscount = percent(Field.DISCOUNT, discount);
        int warningDays;
        try {
            warningDays = Integer.parseInt(days.strip());
        } catch (NumberFormatException notWhole) {
            warningDays = -1;
        }
        if (warningDays < 0) throw new InvalidSetting(Field.EXPIRY_DAYS, "enter a whole number, 0 or more.");
        return new StoreSettings(code, open, close, taxRate, maxDiscount, warningDays, footer.strip(), loyalty);
    }

    public synchronized void save(StoreSettings settings) throws IOException {
        save(settings, null);
    }

    /** The shop's name and contact details for receipts; all four, or none at setup. */
    public static class Details {
        private final String name;
        private final String address;
        private final String phone;
        private final String email;

        public Details(String name, String address, String phone, String email) {
            this.name = name;
            this.address = address;
            this.phone = phone;
            this.email = email;
        }

        public String getName() {
            return name;
        }

        public String getAddress() {
            return address;
        }

        public String getPhone() {
            return phone;
        }

        public String getEmail() {
            return email;
        }

        private static boolean isBlank(String value) {
            return value == null || value.isBlank();
        }

        public boolean blank() {
            return isBlank(name) && isBlank(address) && isBlank(phone) && isBlank(email);
        }
    }

    /** The named shop for these details, or null when they are blank. Refuses incomplete details. */
    public static CoffeeShop named(StoreSettings settings, Details details) {
        if (details == null || details.blank()) return null;
        try {
            return new CoffeeShop("1", details.getName(), details.getAddress(), details.getPhone(), details.getEmail(),
                    "", settings);
        } catch (business_errors.BusinessException invalid) {
            throw new IllegalArgumentException("Fill in the shop name, address, phone and email "
                    + "(name@example.com), or leave all four empty and add them later on Shop details.");
        }
    }

    /**
     * Saves the first settings and, when given, the shop's details. Details are all or
     * nothing; the owner can add them later on Shop details.
     */
    public synchronized void save(StoreSettings settings, Details details) throws IOException {
        if (!firstRun) throw new IllegalStateException("Setup is closed for existing stores");
        CoffeeShop prepared = named(settings, details);
        synchronized (state) {
            AppState candidate = state.startChange();
            if (candidate.getVersion() != 0 || candidate.getCoffeeShop() != null) {
                throw new IllegalStateException("Store is already configured");
            }
            CoffeeShop shop = prepared == null ? new CoffeeShop() : prepared;
            if (prepared == null) shop.setSettings(settings);
            candidate.setCoffeeShop(shop);
            // Loyalty points are worth money at the till: 1 point per 10 spent, 0.50 per point
            // spent back (5% back). Owners change the value in the back office.
            java.time.LocalDate today = java.time.LocalDate.now();
            candidate.addDiscount(new discount.DiscountPolicy(
                    candidate.nextId(util.IdGenerator.Category.DISCOUNT_POLICY), "Loyalty points",
                    discount.DiscountType.LOYALTY_REWARD, store.BackOffice.DEFAULT_POINT_VALUE, BigDecimal.ZERO,
                    today, today.plusYears(10), false, settings.isLoyaltyEnabled()));
            state.saveChange(candidate);
        }
        firstRun = false;
    }
}

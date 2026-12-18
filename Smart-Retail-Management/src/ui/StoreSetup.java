package ui;

import Setup.CoffeeShop;
import Setup.StoreSettings;
import persistence.StateCoordinator;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.Locale;
import java.util.ArrayList;
import java.util.List;
import product.MenuItem;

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

    public StoreSettings currentSettings() {
        var shop = state.getCurrentState().getCoffeeShop();
        return shop == null ? null : shop.getSettings();
    }

    /** Expose menu descriptions only. Stock and staff records stay private. */
    public List<String> menu(String keyword) {
        var snapshot = state.getCurrentState();
        String currency = snapshot.getCoffeeShop().getSettings().getCurrency();
        var categories = snapshot.getCategories();
        List<String> rows = new ArrayList<>();
        for (var product : snapshot.getProducts()) {
            if (!product.isSellable() || !product.getName().toLowerCase(Locale.ROOT)
                    .contains(keyword.strip().toLowerCase(Locale.ROOT))) continue;
            if (categories.stream().noneMatch(c -> c.isActive()
                    && c.getCategoryId().equals(product.getCategoryId()))) continue;
            if (product instanceof MenuItem drink) {
                for (var size : drink.getAvailableVariants()) {
                    rows.add(product.getName() + " | " + size.getSizeName() + " | " + size.getPrice() + " " + currency);
                }
            } else {
                rows.add(product.getName() + " | " + product.getBasePrice() + " " + currency);
            }
        }
        return rows.isEmpty() ? List.of("No matching menu items.") : List.copyOf(rows);
    }

    public static StoreSettings parse(String currency, String opening, String closing, String tax,
                                      String discount, String days, String footer, boolean loyalty) {
        return new StoreSettings(currency.strip().toUpperCase(Locale.ROOT),
                LocalTime.parse(opening.strip()), LocalTime.parse(closing.strip()),
                new BigDecimal(tax.strip()).movePointLeft(2),
                new BigDecimal(discount.strip()).movePointLeft(2),
                Integer.parseInt(days.strip()), footer.strip(), loyalty);
    }

    public synchronized void save(StoreSettings settings) throws IOException {
        if (!firstRun) throw new IllegalStateException("Setup is closed for existing stores");
        state.update(candidate -> {
            if (candidate.getVersion() != 0 || candidate.getCoffeeShop() != null) {
                throw new IllegalStateException("Store is already configured");
            }
            CoffeeShop shop = new CoffeeShop();
            shop.setSettings(settings);
            candidate.setCoffeeShop(shop);
            return null;
        });
        firstRun = false;
    }
}

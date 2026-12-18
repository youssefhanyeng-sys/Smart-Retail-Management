package pos_tests;

import order.MenuService;
import product.*;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

public class MenuServiceTest {
    private static int passed;

    private static void check(boolean condition, String label) {
        if (!condition) {
            throw new AssertionError(label);
        }
        passed++;
        System.out.println("PASS: " + label);
    }

    public static void main(String[] args) {
        Category drinks = new Category("D", "Drinks", "");
        Category goods = new Category("G", "Goods", "");
        Category empty = new Category("E", "Empty", "");
        UnitProduct mug = new UnitProduct("M", "CUP-01", "Mug", "", "G",
                BigDecimal.TEN, null, "STOCK-M");
        MenuItem latte = new MenuItem("L", "LAT-01", "Latte", "", "D",
                BigDecimal.TEN, null, 3);
        Recipe recipe = new Recipe("R", "Latte recipe");
        recipe.addIngredient(new RecipeItem("BEANS", BigDecimal.TEN));
        DrinkVariant small = new DrinkVariant("S", "Small", BigDecimal.TEN, recipe);
        DrinkVariant large = new DrinkVariant("B", "Large", new BigDecimal("20"), recipe);
        latte.addVariant(small);
        latte.addVariant(large);
        DrinkOption shot = new DrinkOption("X", "Shot", BigDecimal.ONE, 1, List.of());
        OptionGroup extras = new OptionGroup("EX", "Extras", 0, 1, false, List.of(shot));
        latte.addOptionGroup(extras);

        // Simulate stock for the mug and only the second variant.
        MenuService.StockCheck stock = new MenuService.StockCheck() {
            public boolean canSell(Product product) {
                return product == mug;
            }
            public boolean canPrepare(MenuItem drink, DrinkVariant variant) {
                return drink == latte && variant == large;
            }
        };

        List<Product> source = new ArrayList<>(List.of(mug, latte));
        MenuService menu = new MenuService(List.of(drinks, goods, empty), source, stock);
        source.clear();
        check(menu.getAvailableProducts().equals(List.of(mug, latte)), "Copy catalog list");
        check(menu.getAvailableCategories().equals(List.of(drinks, goods)), "Hide empty category");
        check(menu.getProductsByCategory("D").equals(List.of(latte)), "Filter category");
        check(menu.searchMenu("  LaTT ").equals(List.of(latte)), "Search name");
        check(menu.searchMenu("cup-0").equals(List.of(mug)), "Search SKU");
        check(menu.searchMenu(" ").size() == 2, "Blank search shows catalog");
        check(menu.getProductOptions("L").equals(List.of(extras)), "Drink options");
        check(menu.getProductOptions("M").isEmpty(), "No retail options");
        check(!menu.isProductAvailable("unknown"), "Unknown product");
        check(menu.isProductAvailable("M"), "Direct stock");
        check(menu.isProductAvailable("L"), "Second variant feasible");
        large.deactivate();
        check(!menu.isProductAvailable("L"), "Unavailable variant cannot fulfill order");
        check(menu.searchMenu("latte").contains(latte), "Show sold-out catalog item");
        small.deactivate();
        check(menu.getProductOptions("L").isEmpty(), "Hide drink without variants");
        goods.deactivate();
        check(menu.getAvailableProducts().isEmpty(), "Hide inactive category");
        goods.activate();
        mug.setAvailability(false);
        check(!menu.isProductAvailable("M"), "Catalog overrides stock");
        mug.setAvailability(true);
        try {
            menu.getAvailableProducts().clear();
            throw new AssertionError("Mutable product list");
        } catch (UnsupportedOperationException expected) {
            check(true, "Unmodifiable product list");
        }
        mug.deactivate();
        check(menu.getAvailableCategories().isEmpty(), "Hide inactive products");
        System.out.println("ALL " + passed + " MENU SERVICE TESTS PASSED");
    }
}

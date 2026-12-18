package pos_tests;

import inventory.MeasurementUnit;
import order.OrderItem;
import order.SelectedOption;
import product.DrinkOption;
import product.DrinkVariant;
import product.MenuItem;
import product.OptionGroup;
import product.Recipe;
import product.RecipeAdjustment;
import product.RecipeItem;
import product.UnitProduct;
import product.WeightedProduct;

import java.math.BigDecimal;
import java.util.List;

public class OrderItemTest {

    private static int passed = 0;

    public static void main(String[] args) {

        // ================= REGULAR PRODUCT =================

        UnitProduct mug = new UnitProduct(
                "PROD-001",
                "MUG-001",
                "Coffee Mug",
                "",
                "CAT-001",
                bd("50"),
                null,
                "STOCK-MUG"
        );

        OrderItem retail = new OrderItem(
                "LINE-001", mug, bd("2"), null
        );

        check(
                retail.getLineId().equals("LINE-001")
                        && retail.getProduct() == mug
                        && retail.getSpecialInstructions().isEmpty(),
                "Regular product information"
        );

        check(
                equal(retail.calculateSubtotal(), "100"),
                "Regular product subtotal"
        );

        check(
                equal(requirement(
                        retail, "STOCK-MUG"), "2"),
                "Direct stock requirement"
        );

        retail.setQuantity(bd("3"));

        check(
                equal(retail.calculateSubtotal(), "150"),
                "Update product quantity"
        );

        expectException(
                IllegalArgumentException.class,
                () -> retail.setQuantity(bd("1.5")),
                "Reject fractional unit quantity"
        );

        check(
                equal(retail.getQuantity(), "3"),
                "Preserve quantity after rejected update"
        );

        mug.setPrice(bd("60"));

        check(
                equal(retail.getPriceSnapshot(), "50")
                        && equal(
                        retail.calculateCurrentUnitPrice(), "60"),
                "Preserve draft price snapshot"
        );

        expectException(
                IllegalArgumentException.class,
                () -> retail.selectVariant(null),
                "Reject variants for retail products"
        );

        DrinkOption extraShot = new DrinkOption(
                "OPT-SHOT",
                "Extra Espresso Shot",
                bd("20"),
                2,
                List.of(
                        new RecipeAdjustment(
                                "STOCK-BEANS", bd("10"))
                )
        );

        expectException(
                IllegalArgumentException.class,
                () -> retail.addOption(
                        new SelectedOption(extraShot, 1)),
                "Reject options for retail products"
        );

        // ================= WEIGHTED PRODUCT =================

        WeightedProduct beans = new WeightedProduct(
                "PROD-002",
                "BEANS-001",
                "Coffee Beans",
                "",
                "CAT-001",
                bd("800"),
                null,
                "STOCK-BEANS",
                MeasurementUnit.KILOGRAM
        );

        OrderItem weighted = new OrderItem(
                "LINE-002", beans, bd("0.250"), ""
        );

        check(
                equal(weighted.calculateSubtotal(), "200"),
                "Weighted product subtotal"
        );

        check(
                equal(requirement(
                        weighted, "STOCK-BEANS"), "250"),
                "Convert kilograms to grams"
        );

        expectException(
                IllegalArgumentException.class,
                () -> weighted.setQuantity(bd("0.1234")),
                "Reject excessive quantity precision"
        );

        expectException(
                IllegalArgumentException.class,
                () -> weighted.setQuantity(BigDecimal.ZERO),
                "Reject zero product quantity"
        );

        // ================= PREPARED DRINK =================

        Recipe recipe = new Recipe(
                "RECIPE-001", "Large Cappuccino"
        );

        recipe.addIngredient(new RecipeItem(
                "STOCK-BEANS", bd("20")));

        recipe.addIngredient(new RecipeItem(
                "STOCK-MILK", bd("100")));

        DrinkVariant large = new DrinkVariant(
                "VAR-001",
                "Large",
                bd("100"),
                recipe
        );

        MenuItem cappuccino = new MenuItem(
                "PROD-003",
                "CAP-001",
                "Cappuccino",
                "",
                "CAT-002",
                bd("85"),
                null,
                4
        );

        cappuccino.addVariant(large);

        DrinkOption extraMilk = new DrinkOption(
                "OPT-EXTRA-MILK",
                "Extra Milk",
                bd("10"),
                2,
                List.of(
                        new RecipeAdjustment(
                                "STOCK-MILK", bd("25"))
                )
        );

        OptionGroup extras = new OptionGroup(
                "GROUP-001",
                "Extras",
                0,
                2,
                false,
                List.of(extraShot, extraMilk)
        );

        DrinkOption normalMilk = new DrinkOption(
                "OPT-NORMAL",
                "Normal Milk",
                BigDecimal.ZERO,
                1,
                List.of()
        );

        DrinkOption noMilk = new DrinkOption(
                "OPT-NONE",
                "No Milk",
                BigDecimal.ZERO,
                1,
                List.of(
                        new RecipeAdjustment(
                                "STOCK-MILK", bd("-100"))
                )
        );

        DrinkOption excessiveRemoval = new DrinkOption(
                "OPT-INVALID",
                "Remove Too Much Milk",
                BigDecimal.ZERO,
                1,
                List.of(
                        new RecipeAdjustment(
                                "STOCK-MILK", bd("-120"))
                )
        );

        OptionGroup milkGroup = new OptionGroup(
                "GROUP-002",
                "Milk Preference",
                1,
                1,
                true,
                List.of(
                        normalMilk,
                        noMilk,
                        excessiveRemoval
                )
        );

        cappuccino.addOptionGroup(extras);
        cappuccino.addOptionGroup(milkGroup);

        OrderItem drink = new OrderItem(
                "LINE-003",
                cappuccino,
                bd("2"),
                "Serve hot"
        );

        check(
                equal(drink.calculateUnitPrice(), "85"),
                "Initial menu base price"
        );

        expectException(
                IllegalStateException.class,
                drink::getRecipeRequirements,
                "Reject missing drink variant"
        );

        DrinkVariant foreignVariant = new DrinkVariant(
                "VAR-001",
                "Foreign Variant",
                bd("10"),
                recipe
        );

        expectException(
                IllegalArgumentException.class,
                () -> drink.selectVariant(foreignVariant),
                "Reject foreign variant"
        );

        drink.selectVariant(large);

        check(
                drink.getSelectedVariant() == large
                        && equal(
                        drink.calculateUnitPrice(), "100"),
                "Selected variant replaces base price"
        );

        expectException(
                IllegalArgumentException.class,
                drink::getRecipeRequirements,
                "Reject missing required option"
        );

        drink.addOption(
                new SelectedOption(normalMilk, 1)
        );

        check(
                equal(requirement(
                        drink, "STOCK-BEANS"), "40")
                        && equal(requirement(
                        drink, "STOCK-MILK"), "200"),
                "Base recipe multiplied by drink quantity"
        );

        drink.addOption(
                new SelectedOption(extraShot, 2)
        );

        check(
                equal(drink.calculateUnitPrice(), "140")
                        && equal(
                        drink.calculateSubtotal(), "280"),
                "Variant and option price calculation"
        );

        check(
                equal(requirement(
                        drink, "STOCK-BEANS"), "80")
                        && equal(requirement(
                        drink, "STOCK-MILK"), "200"),
                "Calculate adjusted ingredient requirements"
        );

        expectException(
                IllegalArgumentException.class,
                () -> drink.addOption(
                        new SelectedOption(extraShot, 1)),
                "Reject duplicate option"
        );

        expectException(
                IllegalArgumentException.class,
                () -> drink.addOption(
                        new SelectedOption(extraMilk, 1)),
                "Reject option group maximum exceeded"
        );

        DrinkOption foreignOption = new DrinkOption(
                "OPT-SHOT",
                "Foreign Option",
                BigDecimal.ZERO,
                2,
                List.of()
        );

        expectException(
                IllegalArgumentException.class,
                () -> drink.addOption(
                        new SelectedOption(foreignOption, 1)),
                "Reject foreign option with matching ID"
        );

        expectException(
                UnsupportedOperationException.class,
                () -> drink.getOptions().clear(),
                "Selected options list is unmodifiable"
        );

        expectException(
                UnsupportedOperationException.class,
                () -> drink.getRecipeRequirements().clear(),
                "Recipe requirements list is unmodifiable"
        );

        extraShot.setAvailable(false);

        expectException(
                IllegalArgumentException.class,
                drink::getRecipeRequirements,
                "Revalidate option availability"
        );

        extraShot.setAvailable(true);

        drink.removeOption("OPT-SHOT");

        check(
                equal(drink.calculateUnitPrice(), "100"),
                "Update price after removing option"
        );

        drink.removeOption("OPT-NORMAL");

        expectException(
                IllegalArgumentException.class,
                drink::getRecipeRequirements,
                "Revalidate required group after removal"
        );

        drink.addOption(
                new SelectedOption(noMilk, 1)
        );

        check(
                equal(requirement(
                        drink, "STOCK-MILK"), "0")
                        && equal(requirement(
                        drink, "STOCK-BEANS"), "40"),
                "Remove ingredient using signed adjustment"
        );

        drink.removeOption("OPT-NONE");

        drink.addOption(
                new SelectedOption(excessiveRemoval, 1)
        );

        expectException(
                IllegalArgumentException.class,
                drink::getRecipeRequirements,
                "Reject negative ingredient requirement"
        );

        drink.removeOption("OPT-INVALID");

        drink.addOption(
                new SelectedOption(normalMilk, 1)
        );

        expectException(
                IllegalArgumentException.class,
                () -> drink.removeOption("UNKNOWN"),
                "Reject removing nonexistent option"
        );

        large.setPrice(bd("110"));

        check(
                equal(drink.calculateUnitPrice(), "100")
                        && equal(
                        drink.calculateCurrentUnitPrice(), "110"),
                "Preserve variant price snapshot"
        );

        drink.selectVariant(large);

        check(
                equal(drink.calculateSubtotal(), "220"),
                "Refresh price after variant selection"
        );

        large.deactivate();

        expectException(
                IllegalArgumentException.class,
                drink::getRecipeRequirements,
                "Reject unavailable variant"
        );

        // ================= CONSTRUCTOR VALIDATION =================

        expectException(
                IllegalArgumentException.class,
                () -> new OrderItem(
                        "", mug, bd("1"), ""),
                "Reject invalid order line ID"
        );

        expectException(
                IllegalArgumentException.class,
                () -> new OrderItem(
                        "LINE-004", null, bd("1"), ""),
                "Reject missing product"
        );

        mug.deactivate();

        expectException(
                IllegalArgumentException.class,
                () -> new OrderItem(
                        "LINE-005", mug, bd("1"), ""),
                "Reject inactive product"
        );

        System.out.println("------------------------------");

        System.out.println(
                "ALL " + passed +
                        " ORDER ITEM TESTS PASSED"
        );
    }

    private static BigDecimal bd(String value) {

        return new BigDecimal(value);
    }

    private static boolean equal(
            BigDecimal actual,
            String expected) {

        return actual.compareTo(bd(expected)) == 0;
    }

    private static BigDecimal requirement(
            OrderItem item,
            String stockId) {

        for (RecipeItem ingredient
                : item.getRecipeRequirements()) {

            if (ingredient.getStockId().equals(stockId)) {

                return ingredient.getRequiredQuantity();
            }
        }

        return BigDecimal.ZERO;
    }

    private static void check(
            boolean condition,
            String testName) {

        if (!condition) {

            throw new AssertionError(
                    "FAIL: " + testName);
        }

        passed++;

        System.out.println("PASS: " + testName);
    }

    private static void expectException(
            Class<? extends Exception> expectedType,
            Runnable action,
            String testName) {

        try {

            action.run();

        } catch (Exception exception) {

            check(
                    expectedType.isInstance(exception),
                    testName
            );

            return;
        }

        throw new AssertionError(
                "FAIL: " + testName);
    }
}

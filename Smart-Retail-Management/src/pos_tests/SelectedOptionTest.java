package pos_tests;

import order.SelectedOption;
import product.DrinkOption;

import java.math.BigDecimal;
import java.util.List;

public class SelectedOptionTest {

    private static int passed = 0;

    public static void main(String[] args) {

        DrinkOption extraShot = new DrinkOption(
                "OPT-001",
                "Extra Espresso Shot",
                new BigDecimal("20.00"),
                3,
                List.of()
        );

        SelectedOption selection =
                new SelectedOption(extraShot, 2);

        check(
                selection.getOption() == extraShot,
                "Correct drink option reference"
        );

        check(
                selection.getQuantity() == 2,
                "Correct selected quantity"
        );

        SelectedOption single =
                new SelectedOption(extraShot, 1);

        check(
                equal(single.calculateExtraPrice(), "20.00"),
                "Single option price"
        );

        check(
                equal(selection.calculateExtraPrice(), "40.00"),
                "Multiple option price"
        );

        SelectedOption maximum =
                new SelectedOption(extraShot, 3);

        check(
                equal(maximum.calculateExtraPrice(), "60.00"),
                "Maximum allowed selection"
        );

        DrinkOption freeOption = new DrinkOption(
                "OPT-002",
                "No Sugar",
                BigDecimal.ZERO,
                1,
                List.of()
        );

        SelectedOption freeSelection =
                new SelectedOption(freeOption, 1);

        check(
                equal(freeSelection.calculateExtraPrice(), "0"),
                "Free option"
        );

        DrinkOption preciseOption = new DrinkOption(
                "OPT-003",
                "Custom Add-on",
                new BigDecimal("12.345"),
                3,
                List.of()
        );

        SelectedOption preciseSelection =
                new SelectedOption(preciseOption, 3);

        check(
                equal(
                        preciseSelection.calculateExtraPrice(),
                        "37.035"
                ),
                "Preserve intermediate decimal precision"
        );

        expectIllegalArgument(
                () -> new SelectedOption(null, 1),
                "Reject missing drink option"
        );

        expectIllegalArgument(
                () -> new SelectedOption(extraShot, 0),
                "Reject zero selection"
        );

        expectIllegalArgument(
                () -> new SelectedOption(extraShot, -1),
                "Reject negative selection"
        );

        expectIllegalArgument(
                () -> new SelectedOption(extraShot, 4),
                "Reject exceeding maximum selection"
        );

        extraShot.setAvailable(false);

        expectIllegalArgument(
                () -> new SelectedOption(extraShot, 1),
                "Reject unavailable drink option"
        );

        System.out.println("------------------------------");

        System.out.println(
                "ALL " + passed +
                        " SELECTED OPTION TESTS PASSED"
        );
    }

    private static boolean equal(
            BigDecimal actual,
            String expected) {

        return actual.compareTo(
                new BigDecimal(expected)) == 0;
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

    private static void expectIllegalArgument(
            Runnable action,
            String testName) {

        try {

            action.run();

        } catch (IllegalArgumentException exception) {

            check(true, testName);
            return;
        }

        throw new AssertionError(
                "FAIL: " + testName);
    }
}
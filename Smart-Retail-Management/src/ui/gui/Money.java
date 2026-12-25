package ui.gui;

import order.OrderItem;
import order.SelectedOption;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/** Shared display helpers for amounts and basket lines. */
final class Money {
    private Money() {}

    static String money(BigDecimal amount) {
        return amount.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    /** Reads a typed amount such as 500 or 500.00; never negative. */
    static BigDecimal parse(String typed) {
        try {
            BigDecimal amount = new BigDecimal(typed == null ? "" : typed.strip());
            if (amount.signum() < 0) throw new IllegalArgumentException("Amounts cannot be negative.");
            return amount;
        } catch (NumberFormatException invalid) {
            throw new IllegalArgumentException("Enter an amount such as 500.00.");
        }
    }

    static String describe(OrderItem item) {
        List<String> names = new ArrayList<>();
        for (SelectedOption selected : item.getOptions()) {
            names.add(selected.getOption().getName());
        }
        return (String.join(", ", names) + " " + item.getSpecialInstructions()).strip();
    }
}

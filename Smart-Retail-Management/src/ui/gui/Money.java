package ui.gui;

import order.OrderItem;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.stream.Collectors;

/** Shared display helpers for amounts and basket lines. */
final class Money {
    private Money() {}

    static String money(BigDecimal amount) {
        return amount.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    static String describe(OrderItem item) {
        String extras = item.getOptions().stream().map(o -> o.getOption().getName())
                .collect(Collectors.joining(", "));
        return (extras + " " + item.getSpecialInstructions()).strip();
    }
}

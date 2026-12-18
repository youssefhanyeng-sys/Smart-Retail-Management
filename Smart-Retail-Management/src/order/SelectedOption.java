package order;

import product.DrinkOption;

import java.math.BigDecimal;

public final class SelectedOption {

    private final DrinkOption option;
    private final int quantity;

    // A previously purchased option may no longer be available.
    SelectedOption(SelectedOption source, DrinkOption copiedOption) {
        option = copiedOption;
        quantity = source.quantity;
    }

    public SelectedOption(DrinkOption option, int quantity) {
        this(option, quantity, false);
    }

    public static SelectedOption restore(DrinkOption option, int quantity) {
        return new SelectedOption(option, quantity, true);
    }

    private SelectedOption(DrinkOption option, int quantity, boolean historical) {

        if (option == null) {
            throw new IllegalArgumentException(
                    "Drink option is required");
        }

        if (quantity <= 0 || quantity > option.getMaxSelection() || (!historical && !option.validateSelection(quantity))) {
            throw new IllegalArgumentException(
                    "Invalid option selection");
        }

        this.option = option;
        this.quantity = quantity;
    }

    public BigDecimal calculateExtraPrice() {

        return option.getExtraPrice()
                .multiply(BigDecimal.valueOf(quantity));
    }

    public DrinkOption getOption() {

        return option;
    }

    public int getQuantity() {

        return quantity;
    }
}

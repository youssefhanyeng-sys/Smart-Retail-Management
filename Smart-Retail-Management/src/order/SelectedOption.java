package order;

import product.DrinkOption;

import java.math.BigDecimal;

public final class SelectedOption {

    private final DrinkOption option;
    private final int quantity;

    public SelectedOption(DrinkOption option, int quantity) {

        if (option == null) {
            throw new IllegalArgumentException(
                    "Drink option is required");
        }

        if (!option.validateSelection(quantity)) {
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

package payment;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

public class CashPayment implements PaymentMethod {

    private final BigDecimal cashReceived;

    /** Reads cash typed at a till: digits with up to two decimal places. */
    public static CashPayment parse(String input) {
        String amount = input == null ? "" : input.strip();
        if (!amount.matches("[0-9]{1,12}([.][0-9]{1,2})?"))
            throw new NumberFormatException("Enter cash with up to two decimal places.");
        return new CashPayment(new BigDecimal(amount));
    }

    public CashPayment(BigDecimal cashReceived) {

        if (cashReceived == null || cashReceived.signum() < 0) {
            throw new IllegalArgumentException("Invalid cash amount");
        }

        this.cashReceived = cashReceived;
    }

    @Override
    public PaymentResult pay(BigDecimal amount) {

        if (amount == null || amount.signum() < 0) {
            throw new IllegalArgumentException("Invalid payment amount");
        }

        if (cashReceived.compareTo(amount) < 0) {

            return new PaymentResult(
                    UUID.randomUUID().toString(),
                    getMethodName(),
                    PaymentStatus.DECLINED,
                    amount,
                    cashReceived,
                    BigDecimal.ZERO,
                    null,
                    LocalDateTime.now()
            );
        }

        return new PaymentResult(
                UUID.randomUUID().toString(),
                getMethodName(),
                PaymentStatus.APPROVED,
                amount,
                cashReceived,
                calculateChange(amount),
                null,
                LocalDateTime.now()
        );
    }

    @Override
    public PaymentResult refund(BigDecimal amount, String reference) {

        if (amount == null || amount.signum() <= 0) {
            throw new IllegalArgumentException("Invalid refund amount");
        }

        if (reference == null || reference.isBlank()) {
            throw new IllegalArgumentException("Invalid payment reference");
        }

        return new PaymentResult(
                UUID.randomUUID().toString(),
                getMethodName(),
                PaymentStatus.REFUNDED,
                amount,
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                reference,
                LocalDateTime.now()
        );
    }

    public BigDecimal calculateChange(BigDecimal amount) {

        if (amount == null || amount.signum() < 0) {
            throw new IllegalArgumentException("Invalid payment amount");
        }

        if (cashReceived.compareTo(amount) < 0) {
            throw new IllegalArgumentException("Insufficient cash");
        }

        return cashReceived.subtract(amount);
    }

    @Override
    public String getMethodName() {
        return "CASH";
    }
}

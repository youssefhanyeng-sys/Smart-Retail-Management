package payment;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

public class DigitalWalletPayment implements PaymentMethod {

    private final String providerName;
    private final String externalReference;
    private final boolean externallyApproved;

    public DigitalWalletPayment(String providerName,
                                String externalReference,
                                boolean externallyApproved) {

        if (providerName == null || providerName.isBlank()) {
            throw new IllegalArgumentException("Invalid wallet provider");
        }

        this.providerName = providerName;
        this.externalReference = externalReference;
        this.externallyApproved = externallyApproved;
    }

    @Override
    public PaymentResult pay(BigDecimal amount) {

        if (amount == null || amount.signum() < 0) {
            throw new IllegalArgumentException("Invalid payment amount");
        }

        if (!externallyApproved ||
                externalReference == null ||
                externalReference.isBlank()) {

            return new PaymentResult(
                    UUID.randomUUID().toString(),
                    getMethodName(),
                    PaymentStatus.DECLINED,
                    amount,
                    BigDecimal.ZERO,
                    BigDecimal.ZERO,
                    externalReference,
                    LocalDateTime.now()
            );
        }

        return new PaymentResult(
                UUID.randomUUID().toString(),
                getMethodName(),
                PaymentStatus.APPROVED,
                amount,
                amount,
                BigDecimal.ZERO,
                externalReference,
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

        PaymentStatus status;

        if (externallyApproved) {
            status = PaymentStatus.REFUNDED;
        } else {
            status = PaymentStatus.DECLINED;
        }

        return new PaymentResult(
                UUID.randomUUID().toString(),
                getMethodName(),
                status,
                amount,
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                reference,
                LocalDateTime.now()
        );
    }

    @Override
    public String getMethodName() {
        return "DIGITAL_WALLET";
    }

    public String getProviderName() {
        return providerName;
    }
}
package payment;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public final class PaymentResult {

    private final String paymentId;
    private final String paymentMethod;
    private final PaymentStatus status;
    private final BigDecimal requestedAmount;
    private final BigDecimal receivedAmount;
    private final BigDecimal change;
    private final String externalReference;
    private final LocalDateTime timestamp;

    public PaymentResult(String paymentId,
                         String paymentMethod,
                         PaymentStatus status,
                         BigDecimal requestedAmount,
                         BigDecimal receivedAmount,
                         BigDecimal change,
                         String externalReference,
                         LocalDateTime timestamp) {

        if (paymentId == null || paymentId.isBlank()) {
            throw new IllegalArgumentException("Invalid payment ID");
        }

        if (paymentMethod == null || paymentMethod.isBlank()) {
            throw new IllegalArgumentException("Invalid payment method");
        }

        if (status == null || timestamp == null) {
            throw new IllegalArgumentException("Invalid status or timestamp");
        }

        if (requestedAmount == null ||
                requestedAmount.signum() < 0) {
            throw new IllegalArgumentException("Invalid requested amount");
        }

        if (receivedAmount == null ||
                receivedAmount.signum() < 0) {
            throw new IllegalArgumentException("Invalid received amount");
        }

        if (change == null || change.signum() < 0) {
            throw new IllegalArgumentException("Invalid change");
        }

        if (status == PaymentStatus.APPROVED &&
                receivedAmount.subtract(requestedAmount)
                        .compareTo(change) != 0) {
            throw new IllegalArgumentException("Incorrect payment amounts");
        }

        if (status != PaymentStatus.APPROVED &&
                change.signum() != 0) {
            throw new IllegalArgumentException("Unexpected change");
        }

        this.paymentId = paymentId;
        this.paymentMethod = paymentMethod;
        this.status = status;
        this.requestedAmount = requestedAmount;
        this.receivedAmount = receivedAmount;
        this.change = change;
        this.externalReference = externalReference;
        this.timestamp = timestamp;
    }

    public boolean isSuccessful() {
        return status == PaymentStatus.APPROVED ||
                status == PaymentStatus.REFUNDED;
    }

    public BigDecimal getChange() {
        return change;
    }

    public String getReference() {
        if (externalReference == null ||
                externalReference.isBlank()) {
            return paymentId;
        }

        return externalReference;
    }

    public String getPaymentId() {
        return paymentId;
    }

    public String getPaymentMethod() {
        return paymentMethod;
    }

    public PaymentStatus getStatus() {
        return status;
    }

    public BigDecimal getRequestedAmount() {
        return requestedAmount;
    }

    public BigDecimal getReceivedAmount() {
        return receivedAmount;
    }

    public String getExternalReference() {
        return externalReference;
    }

    public LocalDateTime getTimestamp() {
        return timestamp;
    }
}

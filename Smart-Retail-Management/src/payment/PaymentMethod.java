package payment;

import java.math.BigDecimal;

public interface PaymentMethod {

    PaymentResult pay(BigDecimal amount);

    PaymentResult refund(BigDecimal amount, String reference);

    String getMethodName();
}
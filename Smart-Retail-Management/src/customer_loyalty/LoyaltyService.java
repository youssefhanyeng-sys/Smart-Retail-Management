package customer_loyalty;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import transaction.sale.Sale;

public class LoyaltyService {
    private static final BigDecimal SPEND_PER_POINT = BigDecimal.TEN;

    private final CustomerManager customerManager;
    private final Map<String, LoyaltyAccount> accounts = new HashMap<>();
    private final Map<String, LoyaltyMovement> earningsBySaleId = new LinkedHashMap<>();

    public LoyaltyService(CustomerManager customerManager) {
        this.customerManager = Objects.requireNonNull(customerManager, "Customer manager is required");
    }

    public synchronized LoyaltyAccount enrollCustomer(String customerId) {
        Customer customer = customerManager.findById(customerId);
        if (!customer.getActive()) {
            throw new IllegalArgumentException("Only active customers can enroll in loyalty");
        }

        String registeredId = customer.getCustomerId();
        LoyaltyAccount existing = accounts.get(registeredId);
        if (existing != null) {
            return existing;
        }

        LoyaltyAccount newAccount = new LoyaltyAccount(registeredId, LocalDate.now());
        accounts.put(registeredId, newAccount);
        return newAccount;
    }

    public synchronized LoyaltyAccount findAccount(String customerId) {
        Customer customer = customerManager.findById(customerId);
        String registeredId = customer.getCustomerId();
        return accounts.get(registeredId);
    }

    public int calculateEarnedPoints(Sale sale) {
        return sale.getNetRevenue().max(BigDecimal.ZERO)
                .divideToIntegralValue(SPEND_PER_POINT).intValueExact();
    }

    public synchronized void awardPoints(Sale sale) {
        String saleId = sale.getTransactionId();
        String customerId = sale.getCustomerId();
        LoyaltyAccount account = accounts.get(customerId);
        if (account == null || earningsBySaleId.containsKey(saleId)) {
            return;
        }
        if (!customerManager.findById(customerId).getActive()) {
            return;
        }

        int points = calculateEarnedPoints(sale);
        if (points == 0) {
            return;
        }

        LoyaltyMovement movement = new LoyaltyMovement(
                UUID.randomUUID().toString(), customerId, saleId,
                points, "Points earned on sale", LocalDateTime.now()
        );
        account.addPoints(points);
        earningsBySaleId.put(saleId, movement);
    }
}

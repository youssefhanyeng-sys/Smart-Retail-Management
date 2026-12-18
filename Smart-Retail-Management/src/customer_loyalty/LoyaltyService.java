
package customer_loyalty;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

import transaction.sale.Sale;

import util.IdGenerator;
import util.IdGenerator.Category;

public class LoyaltyService {

    private static final BigDecimal SPEND_PER_POINT = BigDecimal.TEN;

    private final CustomerManager customerManager;
    private final IdGenerator idGenerator;

    private final Map<Integer, LoyaltyAccount> accounts =
            new HashMap<>();

    private final Map<Integer, LoyaltyMovement> earningsBySaleId =
            new LinkedHashMap<>();

    public LoyaltyService(
            CustomerManager customerManager,
            IdGenerator idGenerator
    ) {

        this.customerManager = Objects.requireNonNull(
                customerManager, "Customer manager is required"
        );

        this.idGenerator = Objects.requireNonNull(
                idGenerator, "ID Generator is required"
        );
    }

    public synchronized LoyaltyAccount enrollCustomer(int customerId) {

        Customer customer = customerManager.findById(customerId);

        if (!customer.getActive()) {
            throw new IllegalArgumentException(
                    "Only active customers can enroll in loyalty"
            );
        }

        int registeredId = customer.getCustomerId();

        LoyaltyAccount existing = accounts.get(registeredId);

        if (existing != null) {
            return existing;
        }

        LoyaltyAccount newAccount = new LoyaltyAccount(
                registeredId, LocalDate.now()
        );

        accounts.put(registeredId, newAccount);

        return newAccount;
    }

    public synchronized LoyaltyAccount findAccount(int customerId) {

        Customer customer = customerManager.findById(customerId);

        int registeredId = customer.getCustomerId();

        return accounts.get(registeredId);
    }

    public synchronized boolean earnedOnSale(int saleId) {
        return earningsBySaleId.containsKey(saleId);
    }

    public boolean isActiveCustomer(int customerId) {
        return customerManager.findById(customerId).getActive();
    }

    public int calculateEarnedPoints(Sale sale) {
        return calculateEarnedPointsForSpend(sale.getNetRevenue());
    }

    public int calculateEarnedPointsForSpend(BigDecimal netSpend) {
        return netSpend
                .max(BigDecimal.ZERO)
                .divideToIntegralValue(SPEND_PER_POINT)
                .intValueExact();
    }

    public synchronized void awardPoints(Sale sale) {

        int saleId = sale.getTransactionId();
        int customerId = sale.getCustomerId();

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

        int movementId = idGenerator.nextId(
                Category.LOYALTY_MOVEMENT
        );

        LoyaltyMovement movement = new LoyaltyMovement(
                movementId,
                customerId,
                saleId,
                points,
                "Points earned on sale",
                LocalDateTime.now()
        );

        account.addPoints(points);

        earningsBySaleId.put(saleId, movement);
    }
}

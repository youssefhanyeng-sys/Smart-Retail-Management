package customer_loyalty;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Objects;

public class LoyaltyAccount {

    private final String customerId;
    private  int pointsBalance;
    private  MembershipTier tier;
    private final LocalDate createdDate;    
    private static final BigDecimal SILVER_MINIMUM_SPEND = new BigDecimal("500.00");
    private static final BigDecimal GOLD_MINIMUM_SPEND = new BigDecimal("1500.00");


    public LoyaltyAccount( String customerId, LocalDate createdDate) {
        
        if (customerId == null || customerId.isBlank()) {
            throw new IllegalArgumentException("Customer ID is required");
        }
      
        this.customerId = customerId.strip();
        this.createdDate = Objects.requireNonNull(createdDate, "Creation date is required");
        this.pointsBalance = 0;
        this.tier = MembershipTier.REGULAR;
    }






    

    public String getCustomerId() {
        return customerId;
    }

    public LocalDate getCreatedDate() {
        return createdDate;
    }

    public MembershipTier getTier() {
        return tier;
    }


    

    public int getPointsBalance() {
        return pointsBalance;
    }

    public void addPoints(int points){

         if (points <= 0) {
            throw new IllegalArgumentException("Earned points must be positive");
        }
        this.pointsBalance = Math.addExact( pointsBalance, points);

    }

    public void redeemPoints(int points) {
        if (points <= 0) {
            throw new IllegalArgumentException("Redeemed points must be positive");
        }
        if (points > pointsBalance) {
            throw new IllegalArgumentException("Insufficient loyalty points");
        }
        pointsBalance -= points;
    }
    
public void updateTier(BigDecimal qualifyingSpend) {
    if (qualifyingSpend == null || qualifyingSpend.signum() < 0) {
        throw new IllegalArgumentException("Qualifying spending must be zero or greater");
    }

    if (qualifyingSpend.compareTo(GOLD_MINIMUM_SPEND) >= 0) {
        tier = MembershipTier.GOLD;
    } else if (qualifyingSpend.compareTo(SILVER_MINIMUM_SPEND) >= 0) {
        tier = MembershipTier.SILVER;
    } else {
        tier = MembershipTier.REGULAR;
    }
}



}

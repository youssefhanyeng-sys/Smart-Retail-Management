package customer_loyalty;

import java.time.LocalDate;

public class LoyaltyAccount {
    private String accountId;
    private  String customerId;
    private  int pointsBalance;
    private  MembershipTier tier;
    private  LocalDate createdDate;

    public int getPointsBalance() {
        return pointsBalance;
    }

    public void addPoints(int points){

        this.pointsBalance+=points;

    }
    
}

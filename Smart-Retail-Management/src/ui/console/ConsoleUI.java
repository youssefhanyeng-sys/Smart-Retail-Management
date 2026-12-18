package ui.console;

import customer_loyalty.Customer;
import customer_loyalty.CustomerManager;
import customer_loyalty.LoyaltyService;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.List;
import java.util.NoSuchElementException;
import util.IdGenerator;
import util.IdGenerator.Category;
import missing_values.InputValidator;
import payment.CashPayment;
import payment.PaymentResult;
import payment.PaymentStatus;
import receipt.Receipt;
import transaction.sale.Sale;
import transaction.sale.SaleItem;
import ui.gui.TableManagementScreen;

public class ConsoleUI {
    private static final BigDecimal COFFEE_PRICE = new BigDecimal("50.00");
    private final CustomerManager customers;
    private final LoyaltyService loyalty;
    private final IdGenerator ids;
    private final int demoCashierId;
    private final int demoCoffeeId;

    public ConsoleUI(CustomerManager customers, LoyaltyService loyalty) {
        this(customers, loyalty, new IdGenerator());
    }

    public ConsoleUI(CustomerManager customers, LoyaltyService loyalty, IdGenerator ids) {
        this.customers = customers;
        this.loyalty = loyalty;
        this.ids = ids;
        demoCashierId = ids.nextId(Category.EMPLOYEE);
        demoCoffeeId = ids.nextId(Category.PRODUCT);
    }

    public void run() {
        try {
            while (true) {
                System.out.println("1. Guest order");
                System.out.println("2. Registered customer order");
                System.out.println("3. Live table availability");
                System.out.println("0. Exit");

                String option = InputValidator.readLine("Choose an option: ").strip();
                try {
                    switch (option) {
                        case "1" -> {
                            String pickupName = InputValidator.readLine("Pickup name (optional): ").strip();
                            checkout(Customer.guest(pickupName));
                        }
                        case "2" -> {
                            String phone = InputValidator.readLine("Customer phone: ").strip();
                            Customer customer = customers.findByPhone(phone);
                            if (customer == null) {
                                System.out.println("No active customer found for that phone.");
                            } else {
                                checkout(customer);
                            }
                        }
                        case "3" -> TableManagementScreen.showWindow();
                        case "0" -> {
                            return;
                        }
                        default -> System.out.println("Choose 1, 2, 3, or 0.");
                    }
                } catch (NumberFormatException | ArithmeticException e) {
                    System.out.println("Enter a whole-number quantity and a cash amount with up to two decimal places.");
                } catch (IllegalArgumentException e) {
                    System.out.println(e.getMessage());
                }
            }
        } catch (NoSuchElementException e) {
            return;
        }
    }

    private void checkout(Customer customer) {
        System.out.println("Demo menu: Coffee - " + COFFEE_PRICE.toPlainString() + " EGP");
        int quantity = Integer.parseInt(InputValidator.readLine("Quantity: ").strip());
        if (quantity <= 0) {
            throw new IllegalArgumentException("Quantity must be greater than zero.");
        }

        BigDecimal total = COFFEE_PRICE.multiply(BigDecimal.valueOf(quantity));
        System.out.println("Total: " + total.toPlainString() + " EGP");
        BigDecimal cash = new BigDecimal(InputValidator.readLine("Cash received: ").strip())
                .setScale(2, RoundingMode.UNNECESSARY);
        PaymentResult payment = new CashPayment(cash).pay(total);
        if (payment.getStatus() != PaymentStatus.APPROVED) {
            System.out.println("Payment declined: insufficient cash.");
            return;
        }

        int orderId = ids.nextId(Category.ORDER);
        LocalDateTime now = LocalDateTime.now();
        SaleItem item = new SaleItem(ids.nextId(Category.TRANSACTION_LINE), demoCoffeeId, "Coffee", "", "",
                BigDecimal.valueOf(quantity), COFFEE_PRICE, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);
        Sale sale = new Sale(ids.nextId(Category.TRANSACTION), demoCashierId, now, orderId,
                customer.getCustomerId(), 0, List.of(item), payment);
        Receipt receipt = new Receipt(ids.nextId(Category.RECEIPT), sale, orderId, customer.getFullName(),
                "Demo cashier", "Smart Coffee", null, "EGP", now);
        
        System.out.println(receipt.formatReceipt());
    }
}

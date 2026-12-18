package ui.console;

import Setup.StoreSettings;
import ui.StoreSetup;
import java.io.IOException;
import java.time.format.DateTimeParseException;
import java.util.Locale;
import customer_loyalty.Customer;
import customer_loyalty.CustomerManager;
import customer_loyalty.LoyaltyService;
import java.math.BigDecimal;
import dining_table_session.TableManager;
import order.Order;
import order.OrderStatus;
import order.OrderItem;
import java.util.NoSuchElementException;
import util.IdGenerator;
import missing_values.InputValidator;
import payment.CardPayment;
import payment.DigitalWalletPayment;
import payment.PaymentMethod;
import ui.gui.TableManagementScreen;

public class ConsoleUI {
    public static void start(StoreSetup setup) throws IOException {
        try {
            if (setup.isFirstRun() && !configure(setup)) return;
            var settings = setup.currentSettings();
            if (settings == null) {
                System.out.println("Existing snapshot has no store settings. Setup skipped to protect saved data.");
                return;
            }
            System.out.printf("Store loaded | %s | %s to %s%n", settings.getCurrency(),
                    settings.getOpeningTime(), settings.getClosingTime());
            System.out.println("Staff login is pending. Use --demo for an isolated checkout.");
            publicMenu(setup);
        } catch (NoSuchElementException endOfInput) {
            System.out.println("Setup cancelled. Nothing saved.");
        }
    }

    private static boolean configure(StoreSetup setup) throws IOException {
        System.out.println("First run | Store settings");
        while (yes("Configure store now? (y/n): ")) {
            try {
                StoreSettings settings = StoreSetup.parse(read("Currency code (e.g. EGP): "),
                        read("Opening time (HH:mm): "), read("Closing time (HH:mm): "),
                        read("Tax (%): "), read("Maximum cashier discount (%): "),
                        read("Expiry warning days: "), read("Receipt footer (optional): "),
                        yes("Enable loyalty? (y/n): "));
                if (!yes("Save settings? (y/n): ")) return false;
                setup.save(settings);
                System.out.println("Store settings saved.");
                return true;
            } catch (DateTimeParseException invalidTime) {
                System.out.println("Use a 24-hour time such as 08:30.");
            } catch (IllegalArgumentException | ArithmeticException invalid) {
                System.out.println("Invalid store settings. Check the currency, percentages (0 to 100) and days.");
            }
        }
        return false;
    }

    private static String read(String prompt) {
        return InputValidator.readLine(prompt).strip();
    }

    private static boolean yes(String prompt) {
        while (true) {
            switch (read(prompt).toLowerCase(Locale.ROOT)) {
                case "y", "yes" -> { return true; }
                case "n", "no" -> { return false; }
                default -> System.out.println("Enter y or n.");
            }
        }
    }

    private final CustomerManager customers;
    private final LoyaltyService loyalty;
    private final DemoShop shop;

    public ConsoleUI(CustomerManager customers, LoyaltyService loyalty) {
        this(customers, loyalty, new IdGenerator());
    }

    public ConsoleUI(CustomerManager customers, LoyaltyService loyalty, IdGenerator ids) {
        this.customers = customers;
        this.loyalty = loyalty;
        shop = new DemoShop(ids, loyalty);
    }

    private static void tables() {
        var view = new TableManager().getAvailability();
        if (!view.live()) System.out.println("Live table feed unavailable.");
        else System.out.println("Available tables: " + view.availableCount());
        view.tables().forEach((number, status) -> System.out.println(number + " | " + status));
    }

    private static void publicMenu(StoreSetup setup) {
        while (true) {
            try {
                switch (read("1 Menu | 2 Search | 3 Tables | 0 Exit > ")) {
                    case "1" -> setup.menu("").forEach(System.out::println);
                    case "2" -> setup.menu(read("Search: ")).forEach(System.out::println);
                    case "3" -> tables();
                    case "0" -> { return; }
                    default -> System.out.println("Select a listed option.");
                }
            } catch (NoSuchElementException end) {
                return;
            }
        }
    }

    public void run() {
        System.out.println("Training only | EGP | zero tax | use fictional customer details");
        try {
            while (true) {
                System.out.println("""
                        1 Quick guest coffee    2 Quick member coffee    3 Tables
                        4 Build order           5 Customers              6 Kitchen
                        7 Orders & receipts     8 Stock & menu           9 Sales summary
                        10 Return               11 Table window          0 Exit""");
                try {
                    switch (read("Choose an option: ")) {
                        case "1" -> quick(Customer.guest(read("Pickup name (optional): ")));
                        case "2" -> quick(member(read("Customer phone: ")));
                        case "3" -> tables();
                        case "4" -> basket();
                        case "5" -> customers();
                        case "6" -> kitchen();
                        case "7" -> history();
                        case "8" -> management();
                        case "9" -> System.out.println(shop.report());
                        case "10" -> refund();
                        case "11" -> {
                            if (java.awt.GraphicsEnvironment.isHeadless()) tables();
                            else TableManagementScreen.showWindow();
                        }
                        case "0" -> { return; }
                        default -> System.out.println("Select a listed option.");
                    }
                } catch (NumberFormatException | ArithmeticException invalid) {
                    System.out.println("Use whole numbers and cash with up to two decimal places.");
                } catch (IllegalArgumentException | IllegalStateException | SecurityException invalid) {
                    System.out.println(invalid.getMessage());
                }
            }
        } catch (NoSuchElementException end) {
            System.out.println("Demo ended.");
        }
    }

    private Customer member(String phone) {
        Customer customer = customers.findByPhone(phone);
        if (customer == null) throw new IllegalArgumentException("No active customer found for that phone.");
        return customer;
    }

    private void customers() {
        switch (read("1 Register & enroll | 2 Find by phone | 3 Search by name | 4 Edit | 0 Back > ")) {
            case "1" -> {
                var customer = customers.registerCustomer(read("Name: "), read("Phone: "), read("Email: "));
                loyalty.enrollCustomer(customer.getCustomerId());
                profile(customer);
            }
            case "2" -> profile(member(read("Phone: ")));
            case "3" -> customers.searchCustomers(read("Name: ")).forEach(this::profile);
            case "4" -> {
                Customer customer = member(read("Current phone: "));
                customers.updateCustomer(customer.getCustomerId(), read("Name: "), read("Phone: "), read("Email: "));
                profile(customer);
            }
            case "0" -> { }
            default -> System.out.println("Unknown customer command.");
        }
    }

    private void profile(Customer customer) {
        var account = loyalty.findAccount(customer.getCustomerId());
        System.out.printf("%s | %s | %s%n", customer.getFullName(), customer.getPhone(),
                account == null ? "Not enrolled" : "Points: " + account.getPointsBalance());
    }

    private static int number(String prompt) {
        return Integer.parseInt(read(prompt));
    }

    private void quick(Customer customer) {
        Order order = shop.draft(customer);
        System.out.println("Regular coffee | 50.00 EGP");
        shop.add(order, shop.coffeeId(), number("Quantity: "), false, false, "");
        checkout(order, "1");
    }

    private void basket() {
        String phone = read("Member phone (blank for guest): ");
        Customer customer = phone.isEmpty() ? Customer.guest(read("Pickup name: ")) : member(phone);
        Order order = shop.draft(customer);
        while (true) {
            for (var line : order.getItems()) printLine(line);
            System.out.println("Subtotal: " + order.calculateSubtotal() + " EGP");
            try {
                if (basketCommand(order)) return;
            } catch (IllegalArgumentException | IllegalStateException | ArithmeticException failure) {
                if (order.getStatus() != OrderStatus.DRAFT) throw failure;
                System.out.println(failure.getMessage() + " Basket kept.");
            }
        }
    }

    private boolean basketCommand(Order order) {
        switch (read("1 Add | 2 Change quantity | 3 Remove | 4 Pay | 0 Cancel > ")) {
            case "1" -> {
                shop.menu.getAvailableProducts().forEach(product ->
                        System.out.println(product.getProductId() + " " + product.getName()
                                + " " + product.getBasePrice() + " EGP"
                                + (shop.menu.isProductAvailable(product.getProductId()) ? "" : " (sold out)")));
                String id = read("Product ID: ");
                int quantity = number("Quantity: ");
                boolean coffee = id.equals(shop.coffeeId());
                boolean large = coffee && yes("Large (+15 EGP)? (y/n): ");
                boolean shot = coffee && yes("Extra shot (+10 EGP)? (y/n): ");
                shop.add(order, id, quantity, large, shot, read("Notes (optional): "));
            }
            case "2" -> order.updateQuantity(number("Line: "), BigDecimal.valueOf(number("Quantity: ")));
            case "3" -> order.removeItem(number("Line: "));
            case "4" -> {
                shop.clearOffer(order);
                shop.check(order);
                if (yes("Simulate manager approval for 10% off? (y/n): ")) shop.applyOffer(order);
                checkout(order, read("1 Cash | 2 Simulated card | 3 Simulated wallet | 0 Cancel > "));
                return true;
            }
            case "0" -> { shop.cancelDraft(order); return true; }
            default -> System.out.println("Unknown basket command.");
        }
        return false;
    }

    private static void printLine(OrderItem line) {
        var size = line.getSelectedVariant();
        System.out.printf("Line %d | %s x %s %s %s | %s%n", line.getLineId(), line.getQuantity(),
                line.getProduct().getName(), size == null ? "" : size.getSizeName(),
                line.getOptions().isEmpty() ? "" : "Extra shot", line.getSpecialInstructions());
    }

    private void checkout(Order order, String choice) {
        if (choice.equals("0")) return;
        shop.check(order);
        System.out.println("Total: " + order.calculateTotal() + " EGP");
        String reference = "DEMO-" + order.getOrderId();
        PaymentMethod method = switch (choice) {
            case "1" -> DemoShop.cashPayment(read("Cash received: "));
            case "2" -> new CardPayment(reference, yes("Simulate approval? (y/n): "));
            case "3" -> new DigitalWalletPayment("Demo wallet", reference, yes("Simulate approval? (y/n): "));
            default -> throw new IllegalArgumentException("Unknown payment method.");
        };
        System.out.println(shop.pay(order, method).formatReceipt());
        if (order.getCustomerId() > 0) profile(customers.findById(order.getCustomerId()));
    }

    private void kitchen() {
        while (true) {
            var tickets = shop.pending();
            if (tickets.isEmpty()) {
                System.out.println("Kitchen queue empty.");
                return;
            }
            for (var ticket : tickets) {
                System.out.printf("Ticket %d | Order %d | %s | %s%n", ticket.getTicketId(),
                        ticket.getOrderNumber(), ticket.getPickupName(), ticket.getStatus());
                shop.history().stream().map(DemoShop.Purchase::order)
                        .filter(o -> o.getOrderId() == ticket.getOrderId())
                        .forEach(o -> o.getItems().forEach(ConsoleUI::printLine));
            }
            int id = number("Advance ticket ID (0 back): ");
            if (id == 0) return;
            System.out.println("Ticket " + id + " -> " + shop.advance(id));
        }
    }

    private void history() {
        for (var purchase : shop.history()) {
            var order = purchase.order();
            System.out.printf("Receipt %d | Order %d | %s | %s | %s EGP%n",
                    purchase.receipt().getReceiptNumber(), order.getOrderNumber(),
                    order.getPickupName(), order.getStatus(), purchase.sale().getTotal());
        }
        int id = number("Reprint receipt number (0 back): ");
        if (id != 0) System.out.println(shop.purchase(id).receipt().formatReceipt());
    }

    private void management() {
        shop.inventory().forEach(System.out::println);
        switch (read("1 Receive stock | 2 Toggle product | 3 Search menu | 0 Back > ")) {
            case "1" -> shop.receive(read("beans or cookies: "), number("Quantity: "));
            case "2" -> shop.toggle(read("Product ID: "));
            case "3" -> shop.menu.searchMenu(read("Search: ")).forEach(product ->
                    System.out.println(product.getProductId() + " " + product.getName()));
            case "0" -> { return; }
            default -> throw new IllegalArgumentException("Unknown management command");
        }
        shop.inventory().forEach(System.out::println);
    }

    private void refund() {
        int receipt = number("Receipt number: ");
        var purchase = shop.purchase(receipt);
        purchase.order().getItems().forEach(ConsoleUI::printLine);
        int line = number("Line: ");
        int quantity = number("Quantity: ");
        String reason = read("Reason: ");
        var quote = shop.quoteRefund(receipt, java.util.Map.of(line, quantity), reason);
        System.out.println("Refund due: " + quote.amount() + " EGP");
        if (yes("Simulate manager approval? Points adjusted, no food restocked (y/n): ")) {
            System.out.println("Refunded: " + shop.postRefund(quote, true).getTotal() + " EGP");
        }
    }
}

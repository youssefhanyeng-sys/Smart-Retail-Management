package ui.console;

import business_errors.BusinessException;
import dining_table_session.TableManager;
import expense_transaction_queries.Expense;
import kitchen.KitchenService.PreparationTicket;
import missing_values.InputValidator;
import order.Order;
import order.OrderItem;
import order.OrderType;
import order.OrderStatus;
import payment.CardPayment;
import payment.DigitalWalletPayment;
import payment.PaymentMethod;
import product.DrinkOption;
import product.DrinkVariant;
import product.MenuItem;
import product.OptionGroup;
import product.Product;
import receipt.Receipt;
import store.Accounts;
import store.Cart;
import store.LiveStore;
import store.StaffSession;
import ui.StoreSetup;

import java.io.Console;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

import static authentication_and_security.Permission.*;

/** The console till for a saved store: staff sign-in, then the actions each role may use. */
public final class StaffConsole {
    private final StoreSetup setup;
    private final LiveStore store;
    private final String currency;

    public StaffConsole(StoreSetup setup) {
        this.setup = setup;
        this.store = setup.liveStore();
        this.currency = setup.currentSettings().getCurrency();
    }

    public void run() {
        try {
            while (true) {
                boolean staff = store.hasStaff();
                if (!staff) System.out.println("No staff accounts yet. Choose 4 to create the owner account.");
                switch (read("1 Menu | 2 Search menu | 3 Tables | 4 "
                        + (staff ? "Staff sign in" : "Create owner account") + " | 0 Exit > ")) {
                    case "1" -> setup.menu("").forEach(System.out::println);
                    case "2" -> setup.menu(read("Search: ")).forEach(System.out::println);
                    case "3" -> tables();
                    case "4" -> {
                        if (staff) signIn();
                        else createOwner();
                    }
                    case "0" -> { return; }
                    default -> System.out.println("Select a listed option.");
                }
            }
        } catch (NoSuchElementException endOfInput) {
            System.out.println("Session ended.");
        }
    }

    // ================= ACCOUNTS =================

    private void createOwner() {
        System.out.println("Owner account | the owner has every permission at the till.");
        while (true) {
            String name = read("Full name: ");
            String phone = read("Phone: ");
            String email = read("Email: ");
            String username = read("Username: ");
            char[] password = secret("Password: ");
            char[] again = secret("Repeat password: ");
            try {
                if (password.length == 0 || !Arrays.equals(password, again)) {
                    System.out.println("The passwords are empty or do not match.");
                    if (!yes("Try again? (y/n): ")) return;
                    continue;
                }
                store.createOwner(name, phone, email, username, password);
                System.out.println("Owner account created. Sign in with " + username.strip()
                        + ", then choose 7 Shop details to set the store name printed on receipts.");
                return;
            } catch (BusinessException invalid) {
                System.out.println("Check the name, phone, email (name@example.com) and username.");
                if (!yes("Try again? (y/n): ")) return;
            } catch (IOException failure) {
                System.out.println("Could not save the account. Check the data folder.");
                return;
            } finally {
                Arrays.fill(password, '\0');
                Arrays.fill(again, '\0');
            }
        }
    }

    private void signIn() {
        StaffSession session;
        try {
            session = store.login(read("Username: "), secret("Password: "));
        } catch (BusinessException failed) {
            System.out.println("Sign-in failed. Check the username and password.");
            return;
        }
        System.out.println("Signed in as " + session + ".");
        printAlerts(session);
        staffMenu(session);
        System.out.println("Signed out.");
    }

    private void printAlerts(StaffSession session) {
        var alerts = store.alerts(session);
        if (alerts.isEmpty()) return;
        System.out.println("Alerts (" + alerts.size() + "):");
        alerts.stream().limit(10).forEach(a -> System.out.println("  " + a.getPriority() + " | " + a.getTitle()
                + " | " + a.getMessage()));
        if (alerts.size() > 10) System.out.println("  ...and " + (alerts.size() - 10) + " more.");
    }

    private void staffMenu(StaffSession session) {
        boolean sells = session.allows(PROCESS_SALE);
        boolean prepares = session.allows(PREPARE_ORDER);
        boolean refunds = session.allows(PROCESS_REFUND);
        boolean staff = session.allows(MANAGE_EMPLOYEES);
        boolean catalog = session.allows(MANAGE_PRODUCTS) || session.allows(MANAGE_INVENTORY);
        boolean business = session.allows(MANAGE_BUSINESS);
        boolean money = session.allows(VIEW_REPORTS) || session.allows(MANAGE_EXPENSES);
        BackOfficeConsole office = new BackOfficeConsole(store.backOffice(), currency);
        StringBuilder options = new StringBuilder();
        if (sells) options.append("1 New sale | 2 Receipts | ");
        if (sells || prepares) options.append("3 Kitchen queue | ");
        if (refunds) options.append("4 Refund | ");
        if (staff) options.append("5 Staff | ");
        if (catalog) options.append("6 Menu and stock | ");
        if (business) options.append("7 Shop details | ");
        if (money) options.append("8 Reports and expenses | ");
        if (sells) options.append("9 My shift | ");
        options.append("0 Sign out > ");
        while (true) {
            String choice = read(options.toString());
            try {
                switch (choice) {
                    case "1" -> { if (sells) sale(session); else unavailable(); }
                    case "2" -> { if (sells) receipts(session); else unavailable(); }
                    case "3" -> { if (sells || prepares) kitchen(session); else unavailable(); }
                    case "4" -> { if (refunds) refund(session); else unavailable(); }
                    case "5" -> { if (staff) office.staff(session); else unavailable(); }
                    case "6" -> { if (catalog) office.catalog(session); else unavailable(); }
                    case "7" -> { if (business) office.shopDetails(session); else unavailable(); }
                    case "8" -> { if (money) accounts(session); else unavailable(); }
                    case "9" -> { if (sells) shift(session); else unavailable(); }
                    case "0" -> { return; }
                    default -> unavailable();
                }
            } catch (NumberFormatException invalid) {
                System.out.println("Enter a whole number.");
            } catch (BusinessException | IllegalArgumentException | IllegalStateException
                     | SecurityException | ArithmeticException refused) {
                System.out.println(refused.getMessage());
            } catch (IOException failure) {
                System.out.println("Could not save. Check the data folder. Nothing was changed.");
            }
        }
    }

    // ================= REPORTS, EXPENSES AND SHIFTS =================

    private void accounts(StaffSession session) throws IOException {
        Accounts accounts = store.accounts();
        while (true) {
            String choice = read("1 Profit and loss | 2 Record expense | 3 List expenses | 4 Shifts | 0 Back > ");
            try {
                switch (choice) {
                    case "1" -> {
                        LocalDate from = date("From (YYYY-MM-DD, blank for today): ");
                        LocalDate to = date("To (YYYY-MM-DD, blank for today): ");
                        System.out.print(accounts.report(session, from, to).format(currency));
                    }
                    case "2" -> {
                        Expense.Category[] categories = Expense.Category.values();
                        for (int i = 0; i < categories.length; i++)
                            System.out.println((i + 1) + ". " + categories[i]);
                        int picked = number("Category number: ");
                        if (picked < 1 || picked > categories.length) throw new IllegalArgumentException("No such category.");
                        String description = read("Description: ");
                        BigDecimal amount = amount("Amount: ");
                        LocalDate day = date("Date (YYYY-MM-DD, blank for today): ");
                        var saved = accounts.recordExpense(session, categories[picked - 1], description, amount, day,
                                read("Payment reference (optional): "));
                        System.out.println("Expense " + saved.id() + " saved: " + money(saved.amount()) + ".");
                    }
                    case "3" -> {
                        LocalDate from = date("From (YYYY-MM-DD, blank for today): ");
                        LocalDate to = date("To (YYYY-MM-DD, blank for today): ");
                        var list = accounts.expenses(session, from, to);
                        if (list.isEmpty()) System.out.println("No expenses in those dates.");
                        list.forEach(e -> System.out.println(e.date() + " | " + e.category() + " | " + e.description()
                                + " | " + money(e.amount())));
                    }
                    case "4" -> {
                        var shifts = accounts.shifts(session);
                        if (shifts.isEmpty()) System.out.println("No shifts yet.");
                        shifts.forEach(s -> System.out.println("Shift " + s.id() + " | " + s.employeeName() + " | "
                                + s.opened().toLocalDate() + " " + s.opened().toLocalTime().withNano(0)
                                + (s.open() ? " | open | expected " + money(s.expectedCash())
                                : " | counted " + money(s.countedCash()) + " | difference " + money(s.difference()))));
                    }
                    case "0" -> { return; }
                    default -> unavailable();
                }
            } catch (NumberFormatException invalid) {
                System.out.println("Enter a whole number.");
            } catch (BusinessException | IllegalArgumentException | IllegalStateException
                     | SecurityException | ArithmeticException refused) {
                System.out.println(refused.getMessage());
            }
        }
    }

    private void shift(StaffSession session) throws IOException {
        Accounts accounts = store.accounts();
        var current = accounts.currentShift(session);
        if (current == null) {
            System.out.println("No open shift.");
            if (!yes("Open a shift now? (y/n): ")) return;
            BigDecimal cash = amount("Cash in the drawer to start: ");
            var opened = accounts.openShift(session, secret("Confirm your password: "), cash);
            System.out.println("Shift " + opened.id() + " opened with " + money(opened.openingCash()) + ".");
            return;
        }
        System.out.println("Shift " + current.id() + " open since " + current.opened().toLocalTime().withNano(0)
                + " | float " + money(current.openingCash()) + " | expected in drawer " + money(current.expectedCash()));
        if (!yes("Close the shift now? (y/n): ")) return;
        BigDecimal counted = amount("Cash counted in the drawer: ");
        var closed = accounts.closeShift(session, secret("Confirm your password: "), counted);
        int sign = closed.difference().signum();
        System.out.println("Shift " + closed.id() + " closed. Expected " + money(closed.expectedCash()) + ", counted "
                + money(closed.countedCash()) + (sign == 0 ? ". The drawer balances."
                : sign < 0 ? ". Short by " + money(closed.difference().negate()) + "."
                : ". Over by " + money(closed.difference()) + "."));
    }

    private static LocalDate date(String prompt) {
        String typed = read(prompt);
        if (typed.isEmpty()) return LocalDate.now();
        try {
            return LocalDate.parse(typed);
        } catch (java.time.format.DateTimeParseException invalid) {
            throw new IllegalArgumentException("Use YYYY-MM-DD, for example 2026-12-31.");
        }
    }

    private static BigDecimal amount(String prompt) {
        String typed = read(prompt);
        try {
            return new BigDecimal(typed);
        } catch (NumberFormatException invalid) {
            throw new IllegalArgumentException("\"" + typed + "\" is not an amount.");
        }
    }

    private static void unavailable() {
        System.out.println("Select a listed option.");
    }

    // ================= SALES =================

    private void sale(StaffSession session) throws IOException {
        Cart cart = new Cart();
        while (true) {
            if (!cart.isEmpty()) printBasket(store.preview(session, cart));
            String choice = read("1 Add item | 2 Change quantity | 3 Remove line | 4 Pay"
                    + " | 5 Dine-in, customer or discount | 0 Cancel sale > ");
            try {
                switch (choice) {
                    case "1" -> addItem(session, cart);
                    case "2" -> {
                        int index = line(cart);
                        cart.setQuantity(index, number("New quantity (0 removes): "));
                    }
                    case "3" -> cart.remove(line(cart));
                    case "4" -> {
                        if (cart.isEmpty()) {
                            System.out.println("Add at least one item first.");
                        } else if (pay(session, cart)) {
                            return;
                        }
                    }
                    case "5" -> orderDetails(session, cart);
                    case "0" -> {
                        System.out.println("Sale cancelled. Nothing was charged.");
                        return;
                    }
                    default -> unavailable();
                }
            } catch (NumberFormatException invalid) {
                System.out.println("Enter a whole number.");
            } catch (IllegalArgumentException | IllegalStateException | ArithmeticException refused) {
                System.out.println(refused.getMessage() + " The basket was kept.");
            }
        }
    }

    /** Dine-in table, a registered customer for loyalty points, and a discount. */
    private void orderDetails(StaffSession session, Cart cart) throws IOException {
        if (yes("Dine in? (y/n): ")) {
            int table = number("Table number: ");
            if (table <= 0) throw new IllegalArgumentException("Table numbers start at 1.");
            cart.setOrderType(OrderType.DINE_IN);
            cart.setTableNumber(table);
        } else {
            cart.setOrderType(OrderType.TAKEAWAY);
        }
        String search = read("Customer phone or name (blank for a guest): ");
        if (search.isBlank()) {
            cart.setCustomerId(0);
        } else {
            List<LiveStore.CustomerView> found = store.findCustomers(session, search);
            for (int i = 0; i < found.size(); i++) System.out.println((i + 1) + ". " + found.get(i));
            int picked = found.isEmpty() ? 0 : number("Customer number (0 to register someone new): ");
            if (picked > found.size() || picked < 0) throw new IllegalArgumentException("No such customer.");
            LiveStore.CustomerView customer;
            if (picked > 0) {
                customer = found.get(picked - 1);
            } else if (yes("Register a new customer? (y/n): ")) {
                customer = store.registerCustomer(session, read("Full name: "), read("Phone: "),
                        read("Email (optional): "), yes("Join the loyalty program? (y/n): "));
            } else {
                customer = null;
            }
            cart.setCustomerId(customer == null ? 0 : customer.id());
            if (customer != null) {
                System.out.println("Customer: " + customer);
                if (cart.getPickupName().isBlank()) cart.setPickupName(customer.fullName());
            }
        }
        List<LiveStore.DiscountView> discounts = store.catalog(session).discounts();
        if (discounts.isEmpty()) {
            cart.setDiscountPolicyId(0);
            return;
        }
        for (int i = 0; i < discounts.size(); i++)
            System.out.println((i + 1) + ". " + discounts.get(i)
                    + (discounts.get(i).needsApproval() ? " - needs a manager" : ""));
        int choice = number("Discount number (0 for none): ");
        if (choice < 0 || choice > discounts.size()) throw new IllegalArgumentException("No such discount.");
        cart.setDiscountPolicyId(choice == 0 ? 0 : discounts.get(choice - 1).policyId());
        try {
            store.preview(session, cart);
        } catch (RuntimeException refused) {
            cart.setDiscountPolicyId(0);
            throw refused;
        }
    }

    private int line(Cart cart) {
        if (cart.isEmpty()) throw new IllegalArgumentException("The basket is empty.");
        int line = number("Line: ");
        if (line < 1 || line > cart.lines().size()) throw new IllegalArgumentException("No such line.");
        return line - 1;
    }

    private void printBasket(Order order) {
        int number = 1;
        for (OrderItem item : order.getItems()) {
            var size = item.getSelectedVariant();
            StringBuilder text = new StringBuilder(number++ + ". " + item.getQuantity().toPlainString() + " x "
                    + item.getProduct().getName());
            if (size != null) text.append(" ").append(size.getSizeName());
            item.getOptions().forEach(o -> text.append(" + ").append(o.getQuantity()).append(" ").append(o.getOption().getName()));
            if (!item.getSpecialInstructions().isBlank()) text.append(" (").append(item.getSpecialInstructions()).append(")");
            System.out.println(text + " | " + money(item.calculateSubtotal()));
        }
        String discount = order.getDiscountAmount().signum() > 0
                ? " | Discount -" + money(order.getDiscountAmount()) : "";
        System.out.println("Subtotal " + money(order.calculateSubtotal()) + discount + " | Tax "
                + money(order.calculateTax()) + " | Total " + money(order.calculateTotal()));
    }

    private void addItem(StaffSession session, Cart cart) {
        LiveStore.Catalog catalog = store.catalog(session);
        List<Product> products = catalog.menu().getAvailableProducts();
        if (products.isEmpty()) {
            System.out.println("The menu is empty. A manager adds items under 6 Menu and stock.");
            return;
        }
        for (int i = 0; i < products.size(); i++) {
            Product product = products.get(i);
            boolean available = catalog.menu().isProductAvailable(product.getProductId());
            System.out.println((i + 1) + ". " + product.getName() + " | "
                    + (available ? "from " + money(product.getBasePrice()) : "sold out"));
        }
        int choice = number("Item number (0 back): ");
        if (choice == 0) return;
        if (choice < 1 || choice > products.size()) throw new IllegalArgumentException("No such item.");
        Product product = products.get(choice - 1);
        String size = null;
        Map<String, Integer> extras = new LinkedHashMap<>();
        if (product instanceof MenuItem drink) {
            List<DrinkVariant> sizes = drink.getAvailableVariants();
            for (int i = 0; i < sizes.size(); i++)
                System.out.println((i + 1) + ". " + sizes.get(i).getSizeName() + " | " + money(sizes.get(i).getPrice()));
            int picked = sizes.size() == 1 ? 1 : number("Size number: ");
            if (picked < 1 || picked > sizes.size()) throw new IllegalArgumentException("No such size.");
            size = sizes.get(picked - 1).getVariantId();
            for (OptionGroup group : drink.getOptionGroups()) {
                for (DrinkOption option : group.getOptions()) {
                    if (!option.isAvailable()) continue;
                    int limit = Math.min(group.getMaxSelections(), option.getMaxSelection());
                    int count = limit == 1 ? (yes(option.getName() + " (+" + money(option.getExtraPrice()) + ")? (y/n): ") ? 1 : 0)
                            : number(option.getName() + " (+" + money(option.getExtraPrice()) + ") count, 0 to " + limit + ": ");
                    if (count > 0) extras.put(option.getOptionId(), count);
                }
            }
        }
        int quantity = number("Quantity: ");
        String notes = read("Instructions (optional): ");
        cart.add(new Cart.Line(product.getProductId(), size, extras, quantity, notes));
        try {
            store.preview(session, cart);
        } catch (RuntimeException refused) {
            cart.remove(cart.lines().size() - 1);
            throw refused;
        }
    }

    private boolean pay(StaffSession session, Cart cart) throws IOException {
        String pickup = read("Pickup name (optional): ");
        if (!pickup.isBlank()) cart.setPickupName(pickup);
        BigDecimal total = store.preview(session, cart).calculateTotal();
        System.out.println("Total due: " + money(total));
        PaymentMethod method = switch (read("1 Cash | 2 Card | 3 Wallet | 0 Back > ")) {
            case "1" -> {
                var cash = payment.CashPayment.parse(read("Cash received: "));
                if (cash.pay(total).getStatus() != payment.PaymentStatus.APPROVED)
                    throw new IllegalArgumentException("Not enough cash for " + money(total) + ".");
                yield cash;
            }
            case "2" -> new CardPayment(read("Card terminal reference: "), yes("Approved on the card terminal? (y/n): "));
            case "3" -> new DigitalWalletPayment(read("Wallet provider: "), read("Wallet reference: "),
                    yes("Approved in the wallet app? (y/n): "));
            default -> null;
        };
        if (method == null) return false;
        Receipt receipt;
        if (store.discountNeedsApproval(session, cart)) {
            System.out.println("This discount needs a manager or owner.");
            receipt = store.checkout(session, cart, method, read("Approving manager or owner username: "),
                    secret("Approver password: "));
        } else {
            receipt = store.checkout(session, cart, method);
        }
        System.out.println(receipt.formatReceipt());
        return true;
    }

    private void receipts(StaffSession session) {
        List<Receipt> receipts = store.receipts(session);
        if (receipts.isEmpty()) {
            System.out.println("No receipts yet.");
            return;
        }
        receipts.stream().limit(15).forEach(r -> System.out.printf("Receipt %d | Order %d | %s | %s | %s%n",
                r.getReceiptNumber(), r.getOrderNumber(), r.getCustomerName(), money(r.getTotal()),
                r.getIssuedAt().toLocalDate() + " " + r.getIssuedAt().toLocalTime().withNano(0)));
        int number = number("Reprint receipt number (0 back): ");
        if (number == 0) return;
        receipts.stream().filter(r -> r.getReceiptNumber() == number).findFirst()
                .ifPresentOrElse(r -> System.out.println(r.formatReceipt()),
                        () -> System.out.println("No receipt " + number + "."));
    }

    // ================= KITCHEN =================

    private void kitchen(StaffSession session) throws IOException {
        while (true) {
            List<PreparationTicket> board = store.kitchenBoard(session);
            if (board.isEmpty()) {
                System.out.println("Kitchen queue empty.");
                return;
            }
            for (PreparationTicket ticket : board) {
                System.out.printf("Ticket %d | Order %d | %s%s | %s%n", ticket.ticketId(), ticket.orderNumber(),
                        ticket.pickupName(), ticket.tableNumber() > 0 ? " | Table " + ticket.tableNumber() : "",
                        stage(ticket.status()));
                for (var line : ticket.lines()) {
                    System.out.println("   " + line.quantity().toPlainString() + " x " + line.product()
                            + (line.size().isBlank() ? "" : " " + line.size())
                            + (line.options().isEmpty() ? "" : " + " + plain(String.join(", ", line.options())))
                            + (line.instructions().isBlank() ? "" : " (" + line.instructions() + ")"));
                }
            }
            int id = number("Advance ticket number (0 back): ");
            if (id == 0) return;
            PreparationTicket shown = board.stream().filter(t -> t.ticketId() == id).findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("No open ticket " + id + "."));
            System.out.println("Ticket " + id + " is now " + stage(store.advanceTicket(session, id, shown.status())));
        }
    }

    private static String stage(OrderStatus status) {
        return switch (status) {
            case PAID -> "waiting";
            case PREPARING -> "preparing";
            case READY -> "ready for pickup";
            case COMPLETED -> "handed over";
            default -> status.name().toLowerCase(Locale.ROOT);
        };
    }

    // ================= REFUNDS =================

    private void refund(StaffSession session) throws IOException {
        int receipt = number("Receipt number: ");
        LiveStore.RefundableSale sale = store.findSale(session, receipt);
        for (LiveStore.RefundLine line : sale.lines()) {
            System.out.printf("Line %d | %s | sold %s | refunded %s%n", line.saleLineId(), plain(line.description()),
                    line.sold().toPlainString(), line.returned().toPlainString());
        }
        System.out.println("Paid " + money(sale.receipt().getTotal()) + " by " + sale.paymentMethod()
                + " | already refunded " + money(sale.refunded()));
        if (sale.status() != OrderStatus.COMPLETED) {
            System.out.println("Hand the order over before refunding it.");
            return;
        }
        Map<Integer, BigDecimal> quantities = new LinkedHashMap<>();
        do {
            int line = number("Line to refund: ");
            int quantity = number("Quantity: ");
            if (quantity <= 0) throw new IllegalArgumentException("Quantity must be at least 1.");
            quantities.merge(line, BigDecimal.valueOf(quantity), BigDecimal::add);
        } while (yes("Refund another line? (y/n): "));
        var quote = store.quoteRefund(session, receipt, quantities, read("Reason: "));
        System.out.println("Refund due: " + money(quote.amount()) + " by " + quote.paymentMethod());
        if (!yes("Ask a manager to approve now? (y/n): ")) {
            System.out.println("Refund not recorded.");
            return;
        }
        String approver = read("Approving manager or owner username: ");
        char[] password = secret("Approver password: ");
        boolean terminal = quote.paymentMethod().equals("CASH")
                || yes("Refund approved on the payment terminal? (y/n): ");
        var refund = store.refund(session, quote, approver, password, terminal);
        System.out.println("Refunded " + money(refund.getTotal()) + ". Return " + refund.getTransactionId() + " saved.");
    }

    // ================= INPUT =================

    private static void tables() {
        var view = new TableManager().getAvailability();
        if (!view.live()) System.out.println("Live table feed unavailable.");
        else System.out.println("Available tables: " + view.availableCount());
        view.tables().forEach((number, status) -> System.out.println(number + " | " + status));
    }

    private String money(BigDecimal amount) {
        return amount.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString() + " " + currency;
    }

    /** Windows consoles often cannot show the GUI's typographic symbols. */
    private static String plain(String text) {
        return text.replace('×', 'x').replace('·', '-').replace('•', '-');
    }

    static String read(String prompt) {
        return InputValidator.readLine(prompt).strip();
    }

    /** Hides typing in a real terminal. Piped input, as in tests, is read as a line. */
    static char[] secret(String prompt) {
        Console console = System.console();
        if (isTerminal(console)) {
            char[] typed = console.readPassword(prompt);
            if (typed == null) throw new NoSuchElementException();
            return typed;
        }
        return read(prompt).toCharArray();
    }

    /**
     * Java 22 added Console.isTerminal(); on Java 21 System.console() is already null
     * unless both input and output are a terminal. Reflection keeps the project on Java 21.
     */
    private static boolean isTerminal(Console console) {
        if (console == null) return false;
        try {
            return (Boolean) Console.class.getMethod("isTerminal").invoke(console);
        } catch (ReflectiveOperationException olderJava) {
            return true;
        }
    }

    static int number(String prompt) {
        return Integer.parseInt(read(prompt));
    }

    static boolean yes(String prompt) {
        while (true) {
            switch (read(prompt).toLowerCase(Locale.ROOT)) {
                case "y", "yes" -> { return true; }
                case "n", "no" -> { return false; }
                default -> System.out.println("Enter y or n.");
            }
        }
    }
}

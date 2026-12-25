package ui.console;

import business_errors.BusinessException;
import dining_table_session.TableManager;
import expense_transaction_queries.Expense;
import kitchen.KitchenService.PreparationTicket;
import kitchen.KitchenService;
import missing_values.InputValidator;
import notification.Notification;
import order.Order;
import order.OrderItem;
import order.OrderStatus;
import order.OrderType;
import order.SelectedOption;
import payment.CardPayment;
import payment.CashPayment;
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
import transaction.returns.Return;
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
                    case "1":
                        for (String string : setup.menu("")) {
                            System.out.println(string);
                        }
                        break;
                    case "2":
                        for (String string : setup.menu(read("Search: "))) {
                            System.out.println(string);
                        }
                        break;
                    case "3":
                        tables();
                        break;
                    case "4":
                        if (staff) signIn();
                        else createOwner();
                        break;
                    case "0":
                        return;
                    default:
                        System.out.println("Select a listed option.");
                        break;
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
        List<Notification> alerts = store.alerts(session);
        if (alerts.isEmpty()) return;
        System.out.println("Alerts (" + alerts.size() + "):");
        for (int i = 0; i < alerts.size() && i < 10; i++) {
            Notification alert = alerts.get(i);
            System.out.println("  " + alert.getPriority() + " | " + alert.getTitle() + " | " + alert.getMessage());
        }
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
                    case "1":
                        if (sells) sale(session); else unavailable();
                        break;
                    case "2":
                        if (sells) receipts(session); else unavailable();
                        break;
                    case "3":
                        if (sells || prepares) kitchen(session); else unavailable();
                        break;
                    case "4":
                        if (refunds) refund(session); else unavailable();
                        break;
                    case "5":
                        if (staff) office.staff(session); else unavailable();
                        break;
                    case "6":
                        if (catalog) office.catalog(session); else unavailable();
                        break;
                    case "7":
                        if (business) office.shopDetails(session); else unavailable();
                        break;
                    case "8":
                        if (money) accounts(session); else unavailable();
                        break;
                    case "9":
                        if (sells) shift(session); else unavailable();
                        break;
                    case "0":
                        return;
                    default:
                        unavailable();
                        break;
                }
            } catch (NumberFormatException invalid) {
                System.out.println("Enter a whole number.");
            } catch (BusinessException refused) {
                System.out.println(refused.getMessage());
            } catch (IllegalArgumentException refused) {
                System.out.println(refused.getMessage());
            } catch (IllegalStateException refused) {
                System.out.println(refused.getMessage());
            } catch (SecurityException refused) {
                System.out.println(refused.getMessage());
            } catch (ArithmeticException refused) {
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
                    case "1": {
                        LocalDate from = date("From (YYYY-MM-DD, blank for today): ");
                        LocalDate to = date("To (YYYY-MM-DD, blank for today): ");
                        System.out.print(accounts.report(session, from, to).format(currency));
                        break;
                    }
                    case "2": {
                        Expense.Category[] categories = Expense.Category.values();
                        for (int i = 0; i < categories.length; i++)
                            System.out.println((i + 1) + ". " + categories[i]);
                        int picked = number("Category number: ");
                        if (picked < 1 || picked > categories.length) throw new IllegalArgumentException("No such category.");
                        String description = read("Description: ");
                        BigDecimal amount = amount("Amount: ");
                        LocalDate day = date("Date (YYYY-MM-DD, blank for today): ");
                        Accounts.ExpenseView saved = accounts.recordExpense(session, categories[picked - 1], description, amount, day,
                                read("Payment reference (optional): "));
                        System.out.println("Expense " + saved.getId() + " saved: " + money(saved.getAmount()) + ".");
                        break;
                    }
                    case "3": {
                        LocalDate from = date("From (YYYY-MM-DD, blank for today): ");
                        LocalDate to = date("To (YYYY-MM-DD, blank for today): ");
                        List<Accounts.ExpenseView> list = accounts.expenses(session, from, to);
                        if (list.isEmpty()) System.out.println("No expenses in those dates.");
                        for (Accounts.ExpenseView e : list) {
                            System.out.println(e.getDate() + " | " + e.getCategory() + " | " + e.getDescription()
                                + " | " + money(e.getAmount()));
                        }
                        break;
                    }
                    case "4": {
                        List<Accounts.ShiftView> shifts = accounts.shifts(session);
                        if (shifts.isEmpty()) System.out.println("No shifts yet.");
                        for (Accounts.ShiftView s : shifts) {
                            System.out.println("Shift " + s.getId() + " | " + s.getEmployeeName() + " | "
                                + s.getOpened().toLocalDate() + " " + s.getOpened().toLocalTime().withNano(0)
                                + (s.open() ? " | open | expected " + money(s.getExpectedCash())
                                : " | counted " + money(s.getCountedCash()) + " | difference " + money(s.getDifference())));
                        }
                        break;
                    }
                    case "0":
                        return;
                    default:
                        unavailable();
                        break;
                }
            } catch (NumberFormatException invalid) {
                System.out.println("Enter a whole number.");
            } catch (BusinessException refused) {
                System.out.println(refused.getMessage());
            } catch (IllegalArgumentException refused) {
                System.out.println(refused.getMessage());
            } catch (IllegalStateException refused) {
                System.out.println(refused.getMessage());
            } catch (SecurityException refused) {
                System.out.println(refused.getMessage());
            } catch (ArithmeticException refused) {
                System.out.println(refused.getMessage());
            }
        }
    }

    private void shift(StaffSession session) throws IOException {
        Accounts accounts = store.accounts();
        Accounts.ShiftView current = accounts.currentShift(session);
        if (current == null) {
            System.out.println("No open shift.");
            if (!yes("Open a shift now? (y/n): ")) return;
            BigDecimal cash = amount("Cash in the drawer to start: ");
            Accounts.ShiftView opened = accounts.openShift(session, secret("Confirm your password: "), cash);
            System.out.println("Shift " + opened.getId() + " opened with " + money(opened.getOpeningCash()) + ".");
            return;
        }
        System.out.println("Shift " + current.getId() + " open since " + current.getOpened().toLocalTime().withNano(0)
                + " | float " + money(current.getOpeningCash()) + " | expected in drawer " + money(current.getExpectedCash()));
        if (!yes("Close the shift now? (y/n): ")) return;
        BigDecimal counted = amount("Cash counted in the drawer: ");
        Accounts.ShiftView closed = accounts.closeShift(session, secret("Confirm your password: "), counted);
        int sign = closed.getDifference().signum();
        System.out.println("Shift " + closed.getId() + " closed. Expected " + money(closed.getExpectedCash()) + ", counted "
                + money(closed.getCountedCash()) + (sign == 0 ? ". The drawer balances."
                : sign < 0 ? ". Short by " + money(closed.getDifference().negate()) + "."
                : ". Over by " + money(closed.getDifference()) + "."));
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
                    case "1":
                        addItem(session, cart);
                        break;
                    case "2": {
                        int index = line(cart);
                        cart.setQuantity(index, number("New quantity (0 removes): "));
                        break;
                    }
                    case "3":
                        cart.remove(line(cart));
                        break;
                    case "4":
                        if (cart.isEmpty()) {
                            System.out.println("Add at least one item first.");
                        } else if (pay(session, cart)) {
                            return;
                        }
                        break;
                    case "5":
                        orderDetails(session, cart);
                        break;
                    case "0":
                        System.out.println("Sale cancelled. Nothing was charged.");
                        return;
                    default:
                        unavailable();
                        break;
                }
            } catch (NumberFormatException invalid) {
                System.out.println("Enter a whole number.");
            } catch (IllegalArgumentException refused) {
                System.out.println(refused.getMessage() + " The basket was kept.");
            } catch (IllegalStateException refused) {
                System.out.println(refused.getMessage() + " The basket was kept.");
            } catch (ArithmeticException refused) {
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
                        read("Email: "), yes("Join the loyalty program? (y/n): "));
            } else {
                customer = null;
            }
            cart.setCustomerId(customer == null ? 0 : customer.getId());
            if (customer != null) {
                System.out.println("Customer: " + customer);
                if (cart.getPickupName().isBlank()) cart.setPickupName(customer.getFullName());
            }
        }
        List<LiveStore.DiscountView> discounts = store.catalog(session).getDiscounts();
        if (discounts.isEmpty()) {
            cart.setDiscountPolicyId(0);
            return;
        }
        for (int i = 0; i < discounts.size(); i++)
            System.out.println((i + 1) + ". " + discounts.get(i)
                    + (discounts.get(i).needsApproval() ? " - needs a manager" : ""));
        int choice = number("Discount number (0 for none): ");
        if (choice < 0 || choice > discounts.size()) throw new IllegalArgumentException("No such discount.");
        cart.setDiscountPolicyId(choice == 0 ? 0 : discounts.get(choice - 1).getPolicyId());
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
            DrinkVariant size = item.getSelectedVariant();
            StringBuilder text = new StringBuilder(number++ + ". " + item.getQuantity().toPlainString() + " x "
                    + item.getProduct().getName());
            if (size != null) text.append(" ").append(size.getSizeName());
            for (SelectedOption o : item.getOptions()) {
                text.append(" + ").append(o.getQuantity()).append(" ").append(o.getOption().getName());
            }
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
        List<Product> products = catalog.getMenu().getAvailableProducts();
        if (products.isEmpty()) {
            System.out.println("The menu is empty. A manager adds items under 6 Menu and stock.");
            return;
        }
        for (int i = 0; i < products.size(); i++) {
            Product product = products.get(i);
            boolean available = catalog.getMenu().isProductAvailable(product.getProductId());
            System.out.println((i + 1) + ". " + product.getName() + " | "
                    + (available ? "from " + money(product.getBasePrice()) : "sold out"));
        }
        int choice = number("Item number (0 back): ");
        if (choice == 0) return;
        if (choice < 1 || choice > products.size()) throw new IllegalArgumentException("No such item.");
        Product product = products.get(choice - 1);
        String size = null;
        Map<String, Integer> extras = new LinkedHashMap<>();
        if (product instanceof MenuItem) {
            MenuItem drink = (MenuItem) product;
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
        PaymentMethod method;
        switch (read("1 Cash | 2 Card | 3 Wallet | 0 Back > ")) {
            case "1": {
                CashPayment cash = payment.CashPayment.parse(read("Cash received: "));
                if (cash.pay(total).getStatus() != payment.PaymentStatus.APPROVED)
                    throw new IllegalArgumentException("Not enough cash for " + money(total) + ".");
                method = cash;
                break;
            }
            case "2":
                method = new CardPayment(read("Card terminal reference: "), yes("Approved on the card terminal? (y/n): "));
                break;
            case "3":
                method = new DigitalWalletPayment(read("Wallet provider: "), read("Wallet reference: "),
                    yes("Approved in the wallet app? (y/n): "));
                break;
            default:
                method = null;
                break;
        }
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
        for (int i = 0; i < receipts.size() && i < 15; i++) {
            Receipt receipt = receipts.get(i);
            System.out.printf("Receipt %d | Order %d | %s | %s | %s%n",
                    receipt.getReceiptNumber(), receipt.getOrderNumber(), receipt.getCustomerName(),
                    money(receipt.getTotal()),
                    receipt.getIssuedAt().toLocalDate() + " " + receipt.getIssuedAt().toLocalTime().withNano(0));
        }
        int number = number("Reprint receipt number (0 back): ");
        if (number == 0) return;
        for (Receipt receipt : receipts) {
            if (receipt.getReceiptNumber() == number) {
                System.out.println(receipt.formatReceipt());
                return;
            }
        }
        System.out.println("No receipt " + number + ".");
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
                System.out.printf("Ticket %d | Order %d | %s%s | %s%n", ticket.getTicketId(), ticket.getOrderNumber(),
                        ticket.getPickupName(), ticket.getTableNumber() > 0 ? " | Table " + ticket.getTableNumber() : "",
                        stage(ticket.getStatus()));
                for (KitchenService.PreparationLine line : ticket.getLines()) {
                    System.out.println("   " + line.getQuantity().toPlainString() + " x " + line.getProduct()
                            + (line.getSize().isBlank() ? "" : " " + line.getSize())
                            + (line.getOptions().isEmpty() ? "" : " + " + plain(String.join(", ", line.getOptions())))
                            + (line.getInstructions().isBlank() ? "" : " (" + line.getInstructions() + ")"));
                }
            }
            int id = number("Advance ticket number (0 back): ");
            if (id == 0) return;
            PreparationTicket shown = null;
            for (PreparationTicket preparationTicket : board) {
                if (preparationTicket.getTicketId() == id) {
                    shown = preparationTicket;
                    break;
                }
            }
            if (shown == null) {
                throw new IllegalArgumentException("No open ticket " + id + ".");
            }
            System.out.println("Ticket " + id + " is now " + stage(store.advanceTicket(session, id, shown.getStatus())));
        }
    }

    private static String stage(OrderStatus status) {
        switch (status) {
            case PAID:
                return "waiting";
            case PREPARING:
                return "preparing";
            case READY:
                return "ready for pickup";
            case COMPLETED:
                return "handed over";
            default:
                return status.name().toLowerCase(Locale.ROOT);
        }
    }

    // ================= REFUNDS =================

    private void refund(StaffSession session) throws IOException {
        int receipt = number("Receipt number: ");
        LiveStore.RefundableSale sale = store.findSale(session, receipt);
        for (LiveStore.RefundLine line : sale.getLines()) {
            System.out.printf("Line %d | %s | sold %s | refunded %s%n", line.getSaleLineId(), plain(line.getDescription()),
                    line.getSold().toPlainString(), line.getReturned().toPlainString());
        }
        System.out.println("Paid " + money(sale.getReceipt().getTotal()) + " by " + sale.getPaymentMethod()
                + " | already refunded " + money(sale.getRefunded()));
        if (sale.getStatus() != OrderStatus.COMPLETED) {
            System.out.println("Hand the order over before refunding it.");
            return;
        }
        Map<Integer, BigDecimal> quantities = new LinkedHashMap<>();
        do {
            int line = number("Line to refund: ");
            int quantity = number("Quantity: ");
            if (quantity <= 0) throw new IllegalArgumentException("Quantity must be at least 1.");
            quantities.put(line, quantities.getOrDefault(line, BigDecimal.ZERO).add(BigDecimal.valueOf(quantity)));
        } while (yes("Refund another line? (y/n): "));
        LiveStore.RefundQuote quote = store.quoteRefund(session, receipt, quantities, read("Reason: "));
        System.out.println("Refund due: " + money(quote.getAmount()) + " by " + quote.getPaymentMethod());
        if (!yes("Ask a manager to approve now? (y/n): ")) {
            System.out.println("Refund not recorded.");
            return;
        }
        String approver = read("Approving manager or owner username: ");
        char[] password = secret("Approver password: ");
        boolean terminal = quote.getPaymentMethod().equals("CASH")
                || yes("Refund approved on the payment terminal? (y/n): ");
        Return refund = store.refund(session, quote, approver, password, terminal);
        System.out.println("Refunded " + money(refund.getTotal()) + ". Return " + refund.getTransactionId() + " saved.");
    }

    // ================= INPUT =================

    private static void tables() {
        TableManager.Availability view = new TableManager().getAvailability();
        if (!view.isLive()) System.out.println("Live table feed unavailable.");
        else System.out.println("Available tables: " + view.availableCount());
        for (Integer number : view.getTables().keySet()) {
            System.out.println(number + " | " + view.getTables().get(number));
        }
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
                case "y":
                case "yes":
                    return true;
                case "n":
                case "no":
                    return false;
                default:
                    System.out.println("Enter y or n.");
                    break;
            }
        }
    }
}

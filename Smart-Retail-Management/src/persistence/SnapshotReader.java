package persistence;

import expense_transaction_queries.Expense;
import inventory.MovementType;
import inventory.StockAdjustment;
import transaction.purchase.Purchase;
import transaction.purchase.PurchaseItem;

import Shifts.AuditLog;
import authentication_and_security.EmployeeRecord;
import Shifts.Shift;
import customer_loyalty.*;
import discount.DiscountPolicy;
import discount.DiscountType;
import inventory.*;
import kitchen.KitchenTicket;
import order.*;
import payment.PaymentResult;
import payment.PaymentStatus;
import persistence.SnapshotTables.Row;
import product.*;
import receipt.Receipt;
import supplier.Supplier;
import transaction.returns.Return;
import transaction.returns.ReturnItem;
import transaction.sale.Sale;
import transaction.sale.SaleItem;
import util.IdGenerator;

import java.util.*;
import static persistence.SnapshotTables.Table.*;

/** Rebuild a fresh object graph in dependency order. No service commands run during loading. */
final class SnapshotReader {
    private final SnapshotTables tables;
    private final Map<String, Product> products = new HashMap<>();
    private final Map<List<String>, DrinkOption> options = new HashMap<>();

    SnapshotReader(SnapshotTables tables) {
        this.tables = tables;
    }

    AppState decode(long version) {
        AppState state = readCounters(version);
        for (Row r : tables.rows(EMPLOYEES)) {
            state.addEmployee(new EmployeeRecord(r.text("employeeId"), r.text("role"), r.text("fullName"),
                    r.text("phone"), r.text("email"), r.text("username"), r.decimal("salary"),
                    r.date("hireDate"), r.flag("active"), r.text("verifier")).restore());
        }
        for (Row r : tables.rows(SHIFTS)) state.addShift(readShift(r));
        for (Row r : tables.rows(AUDIT_LOGS)) {
            state.addAuditLog(r.text("logId") == null ? new AuditLog() :
                    new AuditLog(r.text("logId"), r.text("employeeId"), AuditLog.Action.valueOf(r.text("action")),
                            r.text("entityId"), r.time("timestamp")));
        }
        readInventory(state);
        readCatalog(state);
        readCustomers(state);
        readOrders(state);
        readTransactions(state);
        return state;
    }

    private static Shift readShift(Row row) {
        if (row.text("shiftId") == null) return new Shift(); // Round-trip check requires an empty slot.
        Shift shift = new Shift(row.text("shiftId"), row.text("employeeId"),
                row.decimal("openingCash"), row.time("startTime"));
        boolean ended = row.text("endTime") != null;
        if (ended != (row.text("closingCash") != null))
            throw new IllegalArgumentException("Incomplete shift closing data");
        // Rebuild the immutable value without replaying service commands or writing audit events.
        return ended ? shift.closeShift(row.decimal("closingCash"), row.time("endTime")) : shift;
    }

    private AppState readCounters(long version) {
        Map<IdGenerator.Category, Integer> ids = new EnumMap<>(IdGenerator.Category.class);
        Map<String, Integer> orders = new HashMap<>();
        Map<String, Integer> receipts = new HashMap<>();
        for (Row r : tables.rows(COUNTERS)) {
            String key = r.text("key");
            int value = r.number("value");
            if (key.isBlank() || value < 0) throw new IllegalArgumentException("Invalid counter");
            switch (r.text("kind")) {
                case "id" -> ids.put(IdGenerator.Category.valueOf(key), value);
                case "order" -> orders.put(key, value);
                case "receipt" -> receipts.put(key, value);
                default -> throw new IllegalArgumentException("Unknown counter");
            }
        }
        return AppState.restoreCounters(version, ids, orders, receipts);
    }

    private void readInventory(AppState state) {
        for (Row r : tables.rows(STOCK_ITEMS)) {
            state.addStockItem(new StockItem(r.text("stockId"), r.text("name"),
                    MeasurementUnit.valueOf(r.text("baseUnit")), r.decimal("reorderLevel"),
                    r.decimal("targetLevel"), r.flag("perishable")));
        }
        for (Row r : tables.rows(STOCK_BATCHES)) {
            StockBatch batch = new StockBatch(r.text("batchId"), r.text("stockId"), r.text("purchaseId"),
                    r.decimal("initialQuantity"), r.decimal("unitCost"), r.date("receivedDate"), r.date("expiryDate"));
            var used = batch.getInitialQuantity().subtract(r.decimal("remainingQuantity"));
            if (used.signum() != 0) batch.deduct(used);
            state.addBatch(batch);
        }
        for (Row r : tables.rows(STOCK_MOVEMENTS)) {
            state.addStockMovement(new StockMovement(r.text("movementId"), r.text("batchId"),
                    r.text("transactionId"), r.text("saleLineId"), r.text("employeeId"),
                    MovementType.valueOf(r.text("type")), r.decimal("quantityChange"),
                    r.decimal("recordedUnitCost"), r.time("timestamp"), r.text("reason")));
        }
        for (Row r : tables.rows(SUPPLIERS)) {
            Supplier supplier = new Supplier(r.text("supplierId"), r.text("companyName"), r.text("contactPerson"),
                    r.text("phone"), r.text("email"), r.text("address"), r.text("notes"));
            if (!r.flag("active")) supplier.deactivate();
            state.addSupplier(supplier);
        }
    }

    private void readCatalog(AppState state) {
        for (Row r : tables.rows(CATEGORIES)) {
            Category category = new Category(r.text("categoryId"), r.text("name"), r.text("description"));
            if (!r.flag("active")) category.deactivate();
            state.addCategory(category);
        }
        var ingredients = tables.index(RECIPE_ITEMS, 1);
        for (Row r : tables.rows(RECIPES)) {
            String id = r.text("recipeId");
            state.addRecipe(recipe(id, r.text("name"), ingredients.getOrDefault(List.of(id), List.of())));
        }
        for (Row r : tables.rows(PRODUCTS)) {
            String id = r.text("productId");
            String sku = r.text("sku");
            String name = r.text("name");
            String description = r.text("description");
            String category = r.text("categoryId");
            var price = r.decimal("basePrice");
            String image = r.text("imagePath");
            Product product = switch (r.text("type")) {
                case "MenuItem" -> new MenuItem(id, sku, name, description, category, price, image,
                        r.number("preparationMinutes"));
                case "UnitProduct" -> new UnitProduct(id, sku, name, description, category, price, image, r.text("stockId"));
                case "WeightedProduct" -> new WeightedProduct(id, sku, name, description, category, price,
                        image, r.text("stockId"), MeasurementUnit.valueOf(r.text("sellingUnit")));
                default -> throw new IllegalArgumentException("Unknown product type");
            };
            if (!r.flag("active")) product.deactivate();
            product.setAvailability(r.flag("available"));
            products.put(id, product);
            state.addProduct(product);
        }
        readMenu();
    }

    private static Recipe recipe(String id, String name, List<Row> items) {
        Recipe recipe = new Recipe(id, name);
        for (Row r : items) recipe.addIngredient(new RecipeItem(r.text("stockId"), r.decimal("requiredQuantity")));
        return recipe;
    }

    private void readMenu() {
        var ingredients = tables.index(VARIANT_ITEMS, 2);
        for (Row r : tables.rows(VARIANTS)) {
            String product = r.text("productId");
            String variant = r.text("variantId");
            var items = ingredients.getOrDefault(List.of(product, variant), List.of());
            var v = new DrinkVariant(variant, r.text("sizeName"), r.decimal("price"),
                    recipe(r.text("recipeId"), r.text("recipeName"), items));
            if (!r.flag("available")) v.deactivate();
            ((MenuItem) products.get(product)).addVariant(v);
        }
        var choices = tables.index(OPTIONS, 2);
        var changes = tables.index(ADJUSTMENTS, 3);
        for (Row group : tables.rows(OPTION_GROUPS)) {
            String product = group.text("productId");
            String id = group.text("groupId");
            List<DrinkOption> members = new ArrayList<>();
            for (Row r : choices.getOrDefault(List.of(product, id), List.of())) {
                String option = r.text("optionId");
                var deltas = changes.getOrDefault(List.of(product, id, option), List.of()).stream()
                        .map(a -> new RecipeAdjustment(a.text("stockId"), a.decimal("quantityDelta"))).toList();
                DrinkOption choice = new DrinkOption(option, r.text("name"), r.decimal("extraPrice"),
                        r.number("maxSelection"), deltas);
                choice.setAvailable(r.flag("available"));
                if (options.put(List.of(product, option), choice) != null) {
                    throw new IllegalArgumentException("Ambiguous option " + option);
                }
                members.add(choice);
            }
            ((MenuItem) products.get(product)).addOptionGroup(new OptionGroup(id, group.text("groupName"),
                    group.number("minSelections"), group.number("maxSelections"), group.flag("required"), members));
        }
    }

    private void readCustomers(AppState state) {
        for (Row r : tables.rows(CUSTOMERS)) {
            state.addCustomer(Customer.restore(r.number("customerId"), r.text("fullName"), r.text("phone"),
                    r.text("email"), r.date("registrationDate"), r.flag("active")));
        }
        for (Row r : tables.rows(LOYALTY_ACCOUNTS)) {
            state.addLoyaltyAccount(LoyaltyAccount.restore(r.number("customerId"), r.date("createdDate"),
                    r.number("pointsBalance"), MembershipTier.valueOf(r.text("tier"))));
        }
        for (Row r : tables.rows(LOYALTY_MOVEMENTS)) {
            state.addLoyaltyMovement(new LoyaltyMovement(r.number("movementId"), r.number("customerId"),
                    r.number("transactionId"), r.number("pointsChange"), r.text("reason"), r.time("timestamp")));
        }
    }

    private void readOrders(AppState state) {
        for (Row r : tables.rows(DISCOUNTS)) {
            state.addDiscount(new DiscountPolicy(r.number("policyId"), r.text("name"),
                    DiscountType.valueOf(r.text("type")), r.decimal("discountValue"), r.decimal("minimumOrder"),
                    r.date("validFrom"), r.date("validTo"), r.flag("requiresApproval"), r.flag("active")));
        }
        var lines = tables.index(ORDER_ITEMS, 1);
        var choices = tables.index(SELECTED_OPTIONS, 2);
        for (Row r : tables.rows(ORDERS)) {
            String id = r.text("orderId");
            List<OrderItem> items = new ArrayList<>();
            for (Row line : lines.getOrDefault(List.of(id), List.of())) {
                String product = line.text("productId");
                var key = List.of(id, line.text("lineId"));
                var selected = choices.getOrDefault(key, List.of()).stream()
                        .map(c -> SelectedOption.restore(options.get(List.of(product, c.text("optionId"))),
                                c.number("quantity"))).toList();
                items.add(new OrderItem(line.number("lineId"), products.get(product), line.decimal("quantity"),
                        line.text("specialInstructions"), line.decimal("priceSnapshot"), line.text("variantId"), selected));
            }
            state.addOrder(Order.restore(r.number("orderId"), r.number("orderNumber"), r.text("pickupName"),
                    r.number("cashierId"), OrderType.valueOf(r.text("type")), r.decimal("taxRatePercent"),
                    r.time("createdAt"), r.number("customerId"), r.number("tableSessionId"), r.text("customerNotes"),
                    items, r.number("discountPolicyId"), r.number("discountApproverId"), r.decimal("discountAmount"),
                    r.number("redeemedPoints"), r.decimal("taxAmount"), OrderStatus.valueOf(r.text("status")),
                    r.time("paidAt"), r.time("completedAt")));
        }
        for (Row r : tables.rows(KITCHEN_TICKETS)) {
            state.addKitchenTicket(KitchenTicket.restore(r.number("ticketId"), r.number("orderId"),
                    r.number("orderNumber"), r.text("pickupName"), r.number("tableNumber"), r.time("queuedAt"),
                    r.number("assignedBaristaId"), r.time("startedAt"), r.time("readyAt"),
                    OrderStatus.valueOf(r.text("status"))));
        }
    }

    private static Row one(Map<List<String>, List<Row>> index, List<String> key) {
        var rows = index.get(key);
        if (rows == null || rows.size() != 1) throw new IllegalArgumentException("Invalid transaction link " + key);
        return rows.get(0);
    }

    private void readTransactions(AppState state) {
        var payments = tables.index(PAYMENTS, 1);
        var sales = tables.index(SALES, 1);
        var returns = tables.index(RETURNS, 1);
        var saleLines = tables.index(SALE_ITEMS, 1);
        var returnLines = tables.index(RETURN_ITEMS, 1);
        var purchases = tables.index(PURCHASES, 1);
        var purchaseLines = tables.index(PURCHASE_ITEMS, 1);
        var adjustments = tables.index(STOCK_ADJUSTMENTS, 1);
        var expenses = tables.index(EXPENSES, 1);
        Map<Integer, Sale> byId = new HashMap<>();
        for (Row r : tables.rows(TRANSACTIONS)) {
            var key = List.of(r.text("transactionId"));
            int id = r.number("transactionId");
            int employee = r.number("employeeId");
            var time = r.time("timestamp");
            switch (r.text("type")) {
                case "PURCHASE" -> {
                    Row h = one(purchases, key);
                    List<Row> rows = new ArrayList<>(purchaseLines.getOrDefault(key, List.of()));
                    rows.sort(java.util.Comparator.comparingInt(l -> l.number("position")));
                    var lines = rows.stream().map(l -> new PurchaseItem(l.text("stockId"), l.decimal("quantity"),
                            l.decimal("unitCost"), l.date("expiryDate"))).toList();
                    state.addTransaction(new Purchase(id, employee, time, h.text("supplierId"),
                            h.text("invoiceNumber"), h.date("receivedDate"), lines, h.decimal("amountPaid"),
                            h.text("paymentReference"), h.text("shiftId")));
                    continue;
                }
                case "STOCK_ADJUSTMENT" -> {
                    Row a = one(adjustments, key);
                    state.addTransaction(new StockAdjustment(id, employee, time, a.text("stockId"),
                            a.text("batchId"), a.decimal("quantityChange"), a.text("reason"),
                            MovementType.valueOf(a.text("movementType")), a.decimal("recordedCost")));
                    continue;
                }
                case "EXPENSE" -> {
                    Row e = one(expenses, key);
                    state.addTransaction(new Expense(id, employee, time,
                            Expense.Category.valueOf(e.text("category")), e.text("description"),
                            e.decimal("amount"), e.date("date"), e.text("paymentReference")));
                    continue;
                }
                default -> { }
            }
            Row p = one(payments, key);
            var payment = new PaymentResult(p.text("paymentId"), p.text("paymentMethod"),
                    PaymentStatus.valueOf(p.text("status")), p.decimal("requestedAmount"),
                    p.decimal("receivedAmount"), p.decimal("change"), p.text("externalReference"), p.time("timestamp"));
            switch (r.text("type")) {
                case "SALE" -> {
                    Row s = one(sales, key);
                    var lines = saleLines.getOrDefault(key, List.of()).stream().map(l -> SaleItem.restore(
                            l.number("saleLineId"), l.number("productId"), l.text("productName"),
                            l.text("variantDescription"), l.text("selectedOptions"), l.decimal("quantity"),
                            l.decimal("originalUnitPrice"), l.decimal("allocatedDiscount"), l.decimal("allocatedTax"),
                            l.decimal("recordedCost"), l.decimal("netAmount"))).toList();
                    Sale sale = new Sale(id, employee, time, s.number("orderId"), s.number("customerId"),
                            s.number("shiftId"), lines, payment);
                    byId.put(id, sale);
                    state.addTransaction(sale);
                }
                case "RETURN" -> {
                    Row s = one(returns, key);
                    var lines = returnLines.getOrDefault(key, List.of()).stream().map(l -> new ReturnItem(
                            l.number("originalSaleLineId"), l.decimal("returnedQuantity"),
                            l.decimal("refundAmountBeforeTax"), l.decimal("reversedTax"), l.flag("restock"))).toList();
                    state.addTransaction(new Return(id, employee, time, s.number("originalSaleId"),
                            s.number("approverId"), s.text("reason"), s.number("shiftId"), lines, payment));
                }
                default -> throw new IllegalArgumentException("Unsupported transaction type");
            }
        }
        for (Row r : tables.rows(RECEIPTS)) {
            state.addReceipt(new Receipt(r.number("receiptNumber"), byId.get(r.number("saleId")),
                    r.number("orderNumber"), r.text("customerName"), r.text("cashierName"),
                    r.text("storeName"), r.text("storeAddress"), r.text("currency"), r.time("issuedAt")));
        }
    }
}

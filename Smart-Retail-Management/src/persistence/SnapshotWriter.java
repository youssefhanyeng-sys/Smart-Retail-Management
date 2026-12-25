package persistence;

import Shifts.AuditLog;
import Shifts.Shift;
import authentication_and_security.Employee;
import authentication_and_security.EmployeeRecord;
import customer_loyalty.Customer;
import customer_loyalty.LoyaltyAccount;
import customer_loyalty.LoyaltyMovement;
import discount.DiscountPolicy;
import expense_transaction_queries.Expense;
import inventory.StockAdjustment;
import inventory.StockBatch;
import inventory.StockItem;
import inventory.StockMovement;
import kitchen.KitchenTicket;
import order.Order;
import order.OrderItem;
import order.SelectedOption;
import payment.PaymentResult;
import product.Category;
import product.DrinkOption;
import product.DrinkVariant;
import product.MenuItem;
import product.OptionGroup;
import product.Product;
import product.Recipe;
import product.RecipeAdjustment;
import product.RecipeItem;
import product.WeightedProduct;
import receipt.Receipt;
import supplier.Supplier;
import transaction.Transaction;
import transaction.purchase.Purchase;
import transaction.purchase.PurchaseItem;
import transaction.returns.Return;
import transaction.returns.ReturnItem;
import transaction.sale.Sale;
import transaction.sale.SaleItem;

import java.util.Map;
import java.util.TreeMap;

import static persistence.SnapshotTables.Table.*;

/** Encode scalar fields and foreign keys only. */
public final class SnapshotWriter {
    private final SnapshotTables tables = new SnapshotTables();

    private SnapshotWriter() {}

    public void writeEmployee(EmployeeRecord r) {
        tables.add(EMPLOYEES, r.getId(), r.getRole(), r.getFullName(), r.getPhone(), r.getEmail(), r.getUsername(),
                r.getSalary(), r.getHireDate(), r.isActive(), r.getVerifier());
    }

    static SnapshotTables encode(AppState state) {
        SnapshotWriter writer = new SnapshotWriter();
        SnapshotTables t = writer.tables;
        counters(t, "id", state.getIdCounters());
        counters(t, "order", state.getOrderCounters());
        counters(t, "receipt", state.getReceiptCounters());
        int shiftPosition = 0;
        for (Shift shift : state.getShifts()) {
            t.add(SHIFTS, shiftPosition++, shift.getShiftId(), shift.getEmployeeId(), shift.getStartTime(),
                    shift.getOpeningCash(), shift.getEndTime(), shift.getClosingCash());
        }
        for (Employee employee : state.getEmployees()) {
            EmployeeRecord.writeTo(employee, writer);
        }
        int auditPosition = 0;
        for (AuditLog log : state.getAuditLogs()) {
            t.add(AUDIT_LOGS, auditPosition++, log.getLogId(), log.getEmployeeId(), log.getAction(),
                    log.getEntityId(), log.getTimestamp());
        }
        for (Category c : state.getCategories()) t.add(CATEGORIES, c.getCategoryId(), c.getName(), c.getDescription(), c.isActive());
        for (Recipe recipe : state.getRecipes()) {
            t.add(RECIPES, recipe.getRecipeId(), recipe.getName());
            for (RecipeItem item : recipe.getIngredients()) {
                t.add(RECIPE_ITEMS, recipe.getRecipeId(), item.getStockId(), item.getRequiredQuantity());
            }
        }
        for (Product p : state.getProducts()) {
            t.add(PRODUCTS, p.getProductId(), p.getClass().getSimpleName(), p.getSku(), p.getName(),
                    p.getDescription(), p.getCategoryId(), p.getBasePrice(), p.getImagePath(),
                    p.getStockId(), p.isActive(), p.isAvailable(),
                    p instanceof WeightedProduct ? ((WeightedProduct) p).getSellingUnit() : null,
                    p instanceof MenuItem ? ((MenuItem) p).getPreparationMinutes() : null);
            if (p instanceof MenuItem) {
                MenuItem menu = (MenuItem) p;
                writeMenu(t, menu);
            }
        }
        for (StockItem r : state.getStockItems()) {
            t.add(STOCK_ITEMS, r.getStockId(), r.getName(), r.getBaseUnit(), r.getReorderLevel(),
                    r.getTargetLevel(), r.isPerishable());
        }
        for (StockBatch r : state.getBatches()) {
            t.add(STOCK_BATCHES, r.getBatchId(), r.getStockId(), r.getPurchaseId(), r.getInitialQuantity(),
                    r.getUnitCost(), r.getReceivedDate(), r.getExpiryDate(),
                    r.getRemainingQuantity());
        }
        for (StockMovement r : state.getStockMovements()) {
            t.add(STOCK_MOVEMENTS, r.getMovementId(), r.getBatchId(), r.getTransactionId(), r.getSaleLineId(),
                    r.getEmployeeId(), r.getType(), r.getQuantityChange(), r.getRecordedUnitCost(),
                    r.getTimestamp(), r.getReason());
        }
        for (Supplier r : state.getSuppliers()) {
            t.add(SUPPLIERS, r.getSupplierId(), r.getCompanyName(), r.getContactPerson(), r.getPhone(),
                    r.getEmail(), r.getAddress(), r.getNotes(), r.isActive());
        }
        for (Customer r : state.getCustomers()) {
            t.add(CUSTOMERS, r.getCustomerId(), r.getFullName(), r.getPhone(), r.getEmail(),
                    r.getRegistrationDate(), r.getActive());
        }
        for (LoyaltyAccount r : state.getLoyaltyAccounts()) {
            t.add(LOYALTY_ACCOUNTS, r.getCustomerId(), r.getCreatedDate(), r.getPointsBalance(), r.getTier());
        }
        for (LoyaltyMovement r : state.getLoyaltyMovements()) {
            t.add(LOYALTY_MOVEMENTS, r.getMovementId(), r.getCustomerId(), r.getTransactionId(),
                    r.getPointsChange(), r.getReason(), r.getTimestamp());
        }
        for (DiscountPolicy r : state.getDiscounts()) {
            t.add(DISCOUNTS, r.getPolicyId(), r.getName(), r.getType(), r.getDiscountValue(),
                    r.getMinimumOrder(), r.getValidFrom(), r.getValidTo(), r.isRequiresApproval(),
                    r.isActive());
        }
        for (KitchenTicket r : state.getKitchenTickets()) {
            t.add(KITCHEN_TICKETS, r.getTicketId(), r.getOrderId(), r.getOrderNumber(), r.getPickupName(),
                    r.getTableNumber(), r.getQueuedAt(), r.getAssignedBaristaId(), r.getStartedAt(),
                    r.getReadyAt(), r.getStatus());
        }
        for (Receipt r : state.getReceipts()) {
            t.add(RECEIPTS, r.getReceiptNumber(), r.getSaleId(), r.getOrderNumber(), r.getCustomerName(),
                    r.getCashierName(), r.getStoreName(), r.getStoreAddress(), r.getCurrency(),
                    r.getIssuedAt());
        }
        for (Order order : state.getOrders()) writeOrder(t, order);
        writeTransactions(t, state);
        return t;
    }

    private static void counters(SnapshotTables t, String kind, Map<?, Integer> values) {
        Map<Object, Integer> sorted = new TreeMap<>(values);
        for (Object key : sorted.keySet()) {
            t.add(COUNTERS, kind, key, sorted.get(key));
        }
    }

    private static void writeMenu(SnapshotTables t, MenuItem menu) {
        String product = menu.getProductId();
        for (DrinkVariant v : menu.getAllVariants()) {
            Recipe recipe = v.getRecipe();
            t.add(VARIANTS, product, v.getVariantId(), v.getSizeName(), v.getPrice(), v.isAvailable(),
                    recipe.getRecipeId(), recipe.getName());
            for (RecipeItem item : recipe.getIngredients()) {
                t.add(VARIANT_ITEMS, product, v.getVariantId(), item.getStockId(), item.getRequiredQuantity());
            }
        }
        for (OptionGroup g : menu.getOptionGroups()) {
            t.add(OPTION_GROUPS, product, g.getGroupId(), g.getGroupName(), g.getMinSelections(),
                    g.getMaxSelections(), g.isRequired());
            for (DrinkOption o : g.getOptions()) {
                t.add(OPTIONS, product, g.getGroupId(), o.getOptionId(), o.getName(), o.getExtraPrice(),
                        o.getMaxSelection(), o.isAvailable());
                for (RecipeAdjustment a : o.getAdjustments()) {
                    t.add(ADJUSTMENTS, product, g.getGroupId(), o.getOptionId(), a.getStockId(), a.getQuantityDelta());
                }
            }
        }
    }

    private static void writeOrder(SnapshotTables t, Order o) {
        t.add(ORDERS, o.getOrderId(), o.getOrderNumber(), o.getPickupName(), o.getCashierId(), o.getType(),
                o.getTaxRatePercent(), o.getCreatedAt(), o.getCustomerId(), o.getTableSessionId(),
                o.getCustomerNotes(), o.getDiscountPolicyId(), o.getDiscountApproverId(),
                o.getDiscountAmount(), o.getRedeemedPoints(), o.getTaxAmount(), o.getStatus(),
                o.getPaidAt(), o.getCompletedAt());
        for (OrderItem line : o.getItems()) {
            DrinkVariant variant = line.getSelectedVariant();
            t.add(ORDER_ITEMS, o.getOrderId(), line.getLineId(), line.getProduct().getProductId(),
                    line.getQuantity(), line.getSpecialInstructions(), line.getPriceSnapshot(),
                    variant == null ? null : variant.getVariantId());
            for (SelectedOption choice : line.getOptions()) {
                t.add(SELECTED_OPTIONS, o.getOrderId(), line.getLineId(), choice.getOption().getOptionId(), choice.getQuantity());
            }
        }
    }

    private static void writeTransactions(SnapshotTables t, AppState state) {
        for (Transaction transaction : state.getTransactions()) {
            int id = transaction.getTransactionId();
            t.add(TRANSACTIONS, id, transaction.getTransactionType(), transaction.getEmployeeId(), transaction.getTimestamp());
            PaymentResult payment;
            if (transaction instanceof Sale) {
                Sale sale = (Sale) transaction;
                payment = sale.getPayment();
                t.add(SALES, sale.getTransactionId(), sale.getOrderId(), sale.getCustomerId(), sale.getShiftId());
                for (SaleItem line : sale.getItems()) {
                    t.add(SALE_ITEMS, id, line.getSaleLineId(), line.getProductId(), line.getProductName(),
                            line.getVariantDescription(), line.getSelectedOptions(),
                            line.getQuantity(), line.getOriginalUnitPrice(),
                            line.getAllocatedDiscount(), line.getAllocatedTax(),
                            line.getRecordedCost(), line.getNetAmount());
                }
            } else if (transaction instanceof Return) {
                Return refund = (Return) transaction;
                payment = refund.getRefundResult();
                t.add(RETURNS, refund.getTransactionId(), refund.getOriginalSaleId(), refund.getApproverId(),
                        refund.getReason(), refund.getShiftId());
                for (ReturnItem line : refund.getItems()) {
                    t.add(RETURN_ITEMS, id, line.getOriginalSaleLineId(), line.getReturnedQuantity(),
                            line.getRefundAmountBeforeTax(), line.getReversedTax(), line.isRestock());
                }
            } else if (transaction instanceof Purchase) {
                Purchase purchase = (Purchase) transaction;
                t.add(PURCHASES, id, purchase.getSupplierId(), purchase.getInvoiceNumber(),
                        purchase.getReceivedDate(), purchase.getAmountPaid(), purchase.getPaymentReference(),
                        purchase.getShiftId());
                int position = 0;
                for (PurchaseItem line : purchase.getItems()) {
                    t.add(PURCHASE_ITEMS, id, position++, line.getStockId(), line.getQuantity(),
                            line.getUnitCost(), line.getExpiryDate());
                }
                continue;
            } else if (transaction instanceof StockAdjustment) {
                StockAdjustment adjustment = (StockAdjustment) transaction;
                t.add(STOCK_ADJUSTMENTS, id, adjustment.getStockId(), adjustment.getBatchId(),
                        adjustment.getQuantityChange(), adjustment.getReason(), adjustment.getMovementType(),
                        adjustment.getRecordedCost());
                continue;
            } else if (transaction instanceof Expense) {
                Expense expense = (Expense) transaction;
                t.add(EXPENSES, id, expense.getCategory(), expense.getDescription(), expense.getAmount(),
                        expense.getDate(), expense.getPaymentReference());
                continue;
            } else {
                throw new IllegalArgumentException("Unsupported transaction " + id);
            }
            t.add(PAYMENTS, id, payment.getPaymentId(), payment.getPaymentMethod(), payment.getStatus(),
                    payment.getRequestedAmount(), payment.getReceivedAmount(), payment.getChange(),
                    payment.getExternalReference(), payment.getTimestamp());
        }
    }
}

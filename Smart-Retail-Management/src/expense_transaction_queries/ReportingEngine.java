package expense_transaction_queries;

import inventory.MovementType;
import inventory.StockMovement;
import persistence.AppState;
import transaction.Transaction;
import transaction.purchase.Purchase;
import transaction.returns.Return;
import transaction.returns.ReturnItem;
import transaction.sale.Sale;
import transaction.sale.SaleItem;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import static java.math.BigDecimal.ZERO;

/**
 * Builds the profit and loss statement from saved records only: sales, refunds,
 * deliveries and expenses from the transaction history, and the cost of what was
 * sold, restocked or thrown away from the stock ledger.
 */
public final class ReportingEngine {
    private static final int TOP_PRODUCTS = 5;

    private final TransactionManager transactions;
    private final ExpenseManager expenses;
    private final AppState state;

    public ReportingEngine(TransactionManager transactions, ExpenseManager expenses,
            AppState state) {
        this.transactions = Objects.requireNonNull(transactions, "Transaction manager is required.");
        this.expenses = Objects.requireNonNull(expenses, "Expense manager is required.");
        this.state = Objects.requireNonNull(state, "Shop state is required.");
    }

    public FinancialReport generate(LocalDate from, LocalDate to) {
        TransactionManager.validateDateRange(from, to);
        int salesCount = 0;
        int refundCount = 0;
        BigDecimal gross = ZERO, discounts = ZERO, refunds = ZERO, tax = ZERO, cogs = ZERO;
        BigDecimal purchases = ZERO, purchasesPaid = ZERO;
        Map<String, BigDecimal> takings = new HashMap<>();
        Map<String, BigDecimal[]> products = new LinkedHashMap<>();
        Map<Integer, Sale> salesById = new HashMap<>();
        for (Transaction t : transactions.listAll())
            if (t instanceof Sale) {
                Sale sale = (Sale) t;
                salesById.put(sale.getTransactionId(), sale);
            }

        for (Transaction transaction : transactions.listTransactions(from, to)) {
            if (transaction instanceof Sale) {
                Sale sale = (Sale) transaction;
                salesCount++;
                gross = gross.add(sale.getGrossAmount());
                discounts = discounts.add(sale.getDiscount());
                tax = tax.add(sale.getTaxAmount());
                cogs = cogs.add(sale.getCostOfGoodsSold());
                takings.put(sale.getPayment().getPaymentMethod(),
                        takings.getOrDefault(sale.getPayment().getPaymentMethod(), BigDecimal.ZERO).add(sale.getTotal()));
                for (SaleItem item : sale.getItems()) {
                    BigDecimal[] totals = products.get(item.getProductName());
                    if (totals == null) {
                        totals = new BigDecimal[]{ZERO, ZERO};
                        products.put(item.getProductName(), totals);
                    }
                    totals[0] = totals[0].add(item.getQuantity());
                    totals[1] = totals[1].add(item.getNetAmount());
                }
            } else if (transaction instanceof Return) {
                Return refund = (Return) transaction;
                refundCount++;
                for (ReturnItem item : refund.getItems()) {
                    refunds = refunds.add(item.getRefundAmountBeforeTax());
                    tax = tax.subtract(item.getReversedTax());
                }
                Sale original = salesById.get(refund.getOriginalSaleId());
                String method = original == null ? refund.getRefundResult().getPaymentMethod()
                        : original.getPayment().getPaymentMethod();
                takings.put(method, takings.getOrDefault(method, BigDecimal.ZERO).add(refund.getTotal().negate()));
            } else if (transaction instanceof Purchase) {
                Purchase purchase = (Purchase) transaction;
                purchases = purchases.add(purchase.getTotal());
                purchasesPaid = purchasesPaid.add(purchase.getAmountPaid());
            }
        }

        // Restocked returns put their cost back on the shelf; waste and corrections are
        // valued at the lot's recorded cost (a positive correction found stock, so it is a gain).
        BigDecimal wasteAndCorrections = ZERO;
        for (StockMovement movement : state.getStockMovements()) {
            LocalDate day = movement.getTimestamp().toLocalDate();
            if (day.isBefore(from) || day.isAfter(to)) continue;
            BigDecimal value = movement.getQuantityChange().multiply(movement.getRecordedUnitCost());
            if (movement.getType() == MovementType.RETURN) cogs = cogs.subtract(value);
            else if (movement.getType() == MovementType.WASTE || movement.getType() == MovementType.ADJUSTMENT)
                wasteAndCorrections = wasteAndCorrections.subtract(value);
        }

        BigDecimal expenseTotal = ZERO;
        Map<Expense.Category, BigDecimal> byCategory = new EnumMap<>(Expense.Category.class);
        for (Expense expense : expenses.listExpenses(from, to)) {
            expenseTotal = expenseTotal.add(expense.getAmount());
            byCategory.put(expense.getCategory(),
                    byCategory.getOrDefault(expense.getCategory(), BigDecimal.ZERO).add(expense.getAmount()));
        }

        List<FinancialReport.ProductLine> top = new ArrayList<>();
        for (String name : products.keySet()) {
            BigDecimal[] totals = products.get(name);
            top.add(new FinancialReport.ProductLine(name, totals[0], totals[1]));
        }
        top.sort(new Comparator<FinancialReport.ProductLine>() {
            @Override
            public int compare(FinancialReport.ProductLine first, FinancialReport.ProductLine second) {
                int result = second.getRevenue().compareTo(first.getRevenue());
                if (result != 0) {
                    return result;
                }
                return first.getProduct().compareTo(second.getProduct());
            }
        });

        return new FinancialReport(from, to, salesCount, gross, discounts, refundCount, refunds, tax, cogs,
                wasteAndCorrections, expenseTotal, byCategory, purchases, purchasesPaid, takings,
                top.subList(0, Math.min(TOP_PRODUCTS, top.size())));
    }
}

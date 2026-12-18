package reporting.training;

import authentication_and_security.Permission;
import persistence.CsvFileHandler;
import reporting.training.SalesReport.*;
import transaction.Transaction;
import transaction.returns.Return;
import transaction.sale.Sale;
import transaction.sale.SaleItem;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.*;
import java.time.LocalDate;
import java.util.*;
import java.util.function.*;

import static authentication_and_security.Permission.*;
import static java.math.BigDecimal.ZERO;

/** Read-only reporting for the demo shop, which never restocks served items. */
public final class TrainingReports {
    private final Supplier<List<Transaction>> history;
    private final Predicate<Permission> allowed;

    public TrainingReports(Supplier<List<Transaction>> history, Predicate<Permission> allowed) {
        this.history = Objects.requireNonNull(history);
        this.allowed = Objects.requireNonNull(allowed);
    }

    public SalesReport generate(LocalDate from, LocalDate to) {
        if (!allowed.test(VIEW_REPORTS)) throw new SecurityException("Report access denied.");
        if (from == null || to == null || from.isAfter(to))
            throw new IllegalArgumentException("Start date must be on or before end date.");

        List<Transaction> records = history.get();
        Map<Integer, Sale> sales = new HashMap<>();
        for (Transaction record : records)
            if (record instanceof Sale sale) sales.put(sale.getTransactionId(), sale);

        Map<LocalDate, Totals> daily = new TreeMap<>();
        Map<String, Totals> payments = new TreeMap<>();
        Map<Integer, Product> products = new TreeMap<>();
        for (Transaction record : records) {
            LocalDate date = record.getTimestamp().toLocalDate();
            if (date.isBefore(from) || date.isAfter(to)) continue;
            Totals amounts;
            String method;
            if (record instanceof Sale sale) {
                amounts = new Totals(1, 0, sale.getGrossAmount(), sale.getDiscount(), ZERO,
                        sale.getTaxAmount(), ZERO, sale.getCostOfGoodsSold());
                method = sale.getPayment().getPaymentMethod();
                for (SaleItem item : sale.getItems())
                    products.merge(item.getProductId(), new Product(item.getProductName(),
                            item.getQuantity(), item.getNetAmount()), Product::plus);
            } else if (record instanceof Return refund) {
                // A refund can refer to a sale before the start of this period.
                Sale original = sales.get(refund.getOriginalSaleId());
                if (original == null) throw new IllegalStateException("Original sale missing.");
                BigDecimal amount = ZERO, tax = ZERO;
                for (var item : refund.getItems()) {
                    if (item.isRestock()) throw new IllegalStateException("Training does not support restocking.");
                    SaleItem line = original.getItems().stream()
                            .filter(s -> s.getSaleLineId() == item.getOriginalSaleLineId())
                            .findFirst().orElseThrow(() -> new IllegalStateException("Sale line missing."));
                    amount = amount.add(item.getRefundAmountBeforeTax());
                    tax = tax.add(item.getReversedTax());
                    products.merge(line.getProductId(), new Product(line.getProductName(),
                            item.getReturnedQuantity().negate(), item.getRefundAmountBeforeTax().negate()), Product::plus);
                }
                amounts = new Totals(0, 1, ZERO, ZERO, amount, ZERO, tax, ZERO);
                method = refund.getRefundResult().getPaymentMethod();
            } else continue;
            daily.merge(date, amounts, Totals::plus);
            payments.merge(method, amounts, Totals::plus);
        }
        Totals totals = daily.values().stream().reduce(Totals.EMPTY, Totals::plus);
        return new SalesReport(from, to, totals, daily, payments, products);
    }

    public boolean canExport() {
        return allowed.test(VIEW_REPORTS) && allowed.test(EXPORT_DATA);
    }

    @FunctionalInterface
    public interface Export { void write() throws IOException; }

    /** Check session permissions on the calling thread, then write only this snapshot off the EDT. */
    public Export prepareExport(SalesReport report, Path path) {
        if (!canExport()) throw new SecurityException("Report export denied.");
        Objects.requireNonNull(report);
        return () -> {
            StringBuilder csv = new StringBuilder("From,To,Group,Key,Name,Metric,Value\r\n");
            appendTotals(csv, report, "Summary", "", report.totals());
            report.daily().forEach((date, t) -> appendTotals(csv, report, "Day", date.toString(), t));
            report.payments().forEach((method, t) -> appendTotals(csv, report, "Payment", method, t));
            report.products().forEach((id, p) -> {
                append(csv, report, "Product", id.toString(), p.name(), "Net units", p.units());
                append(csv, report, "Product", id.toString(), p.name(), "Net sales EGP", p.revenue());
            });
            Files.writeString(path, csv, StandardOpenOption.CREATE_NEW);
        };
    }

    private static void appendTotals(StringBuilder csv, SalesReport r, String group, String key, Totals t) {
        append(csv, r, group, key, "", "Orders", t.orders());
        append(csv, r, group, key, "", "Returns", t.returns());
        append(csv, r, group, key, "", "Gross sales EGP", t.gross());
        append(csv, r, group, key, "", "Discounts EGP", t.discounts());
        append(csv, r, group, key, "", "Refunds before tax EGP", t.refunds());
        append(csv, r, group, key, "", "Net sales EGP", t.netSales());
        append(csv, r, group, key, "", "Cost of goods EGP", t.cost());
        append(csv, r, group, key, "", "Gross profit EGP", t.grossProfit());
        append(csv, r, group, key, "", "Net tax EGP", t.netTax());
        append(csv, r, group, key, "", "Collected EGP", t.collected());
        append(csv, r, group, key, "", "Refunded EGP", t.refunded());
        append(csv, r, group, key, "", "Net collected EGP", t.netCollected());
    }

    private static void append(StringBuilder csv, SalesReport r, String group, String key,
                               String name, String metric, Number value) {
        csv.append(r.from()).append(',').append(r.to()).append(',').append(group).append(',')
                .append(field(key)).append(',').append(field(name)).append(',').append(metric)
                .append(',').append(value instanceof BigDecimal d ? d.toPlainString() : value).append("\r\n");
    }

    private static String field(String value) {
        String trimmed = value.stripLeading();
        if (!trimmed.isEmpty() && "=+-@".indexOf(trimmed.charAt(0)) >= 0) value = "'" + value;
        return new CsvFileHandler().escapeField(value);
    }
}

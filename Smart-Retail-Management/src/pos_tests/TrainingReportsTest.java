package pos_tests;

import payment.CashPayment;
import reporting.training.TrainingReports;
import transaction.returns.Return;
import transaction.returns.ReturnService;
import transaction.sale.Sale;
import transaction.sale.SaleItem;

import java.math.BigDecimal;
import java.nio.file.*;
import java.time.LocalDate;
import java.util.List;

import static authentication_and_security.Permission.VIEW_REPORTS;
import static java.math.BigDecimal.*;

public class TrainingReportsTest {
    public static void main(String[] args) throws Exception {
        var day = LocalDate.of(2026, 1, 31);
        var next = day.plusDays(1);
        var cash = new CashPayment(valueOf(99));
        var item = new SaleItem(7, 42, "=Coffee, special", "Large", "", valueOf(2),
                valueOf(50), TEN, valueOf(9), valueOf(30));
        var sale = new Sale(1, 1, day.atStartOfDay(), 1, 0, 0, List.of(item), cash.pay(valueOf(99)));
        var line = new ReturnService().calculateReturnItem(sale.getItems().getFirst(), List.of(), ONE, false);
        var refund = new Return(2, 1, next.atTime(23, 59, 59), 1, 2, "Private reason", 0, List.of(line),
                cash.refund(line.getRefundAmount(), sale.getPayment().getReference()));
        var reports = new TrainingReports(() -> List.of(refund, sale), p -> true);
        var report = reports.generate(day, next);
        var t = report.totals();
        assert t.orders() == 1 && t.returns() == 1;
        equal(t.gross(), "100");
        equal(t.discounts(), "10");
        equal(t.refunds(), "45");
        equal(t.netSales(), "45");
        equal(t.cost(), "30");
        equal(t.grossProfit(), "15");
        equal(t.netTax(), "4.5");
        equal(t.netCollected(), "49.50");
        equal(report.payments().get(cash.getMethodName()).netCollected(), "49.50");
        equal(report.products().get(42).units(), "1");
        equal(report.products().get(42).revenue(), "45");
        equal(reports.generate(day, day).totals().netCollected(), "99");
        var returnsOnly = reports.generate(next, next);
        equal(returnsOnly.totals().netCollected(), "-49.50");
        equal(returnsOnly.totals().grossProfit(), "-45");
        equal(returnsOnly.products().get(42).units(), "-1");
        assert reports.generate(next.plusDays(1), LocalDate.MAX).daily().isEmpty();
        try {
            reports.generate(next, day);
            throw new AssertionError("Reversed dates accepted");
        } catch (IllegalArgumentException expected) {}
        try {
            new TrainingReports(() -> { throw new AssertionError("Read before access check"); }, p -> false)
                    .generate(day, next);
            throw new AssertionError("Unauthorized report");
        } catch (SecurityException expected) {}

        var dir = Files.createTempDirectory("reports-");
        var path = dir.resolve("export.csv");
        try {
            var reader = new TrainingReports(List::of, p -> p == VIEW_REPORTS);
            try {
                reader.prepareExport(report, path);
                throw new AssertionError("Export without permission");
            } catch (SecurityException expected) {}
            reports.prepareExport(report, path).write();
            String csv = Files.readString(path);
            assert csv.contains("Summary,,,Net sales EGP,45");
            assert csv.contains("Product,42,\"'=Coffee, special\",Net units,1");
            assert !csv.contains("Private reason");
            try {
                reports.prepareExport(returnsOnly, path).write();
                throw new AssertionError("Replaced existing file");
            } catch (FileAlreadyExistsException expected) {}
            assert Files.readString(path).equals(csv);
        } finally {
            Files.deleteIfExists(path);
            Files.delete(dir);
        }
        System.out.println("Training reports passed");
    }

    private static void equal(BigDecimal actual, String expected) {
        if (actual.compareTo(new BigDecimal(expected)) != 0)
            throw new AssertionError(actual + " != " + expected);
    }
}

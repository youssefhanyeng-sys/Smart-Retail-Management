package persistence;

import transaction.returns.Return;
import transaction.returns.ReturnItem;
import transaction.returns.ReturnService;
import transaction.sale.Sale;
import transaction.sale.SaleItem;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Reconciles partial returns independently for each original sale line. */
final class RefundValidator {
    private RefundValidator() {}

    private static class LineKey {
        private final int saleId;
        private final int lineId;

        private LineKey(int saleId, int lineId) {
            this.saleId = saleId;
            this.lineId = lineId;
        }

        public int getSaleId() {
            return saleId;
        }

        public int getLineId() {
            return lineId;
        }

        @Override
        public boolean equals(Object object) {
            if (!(object instanceof LineKey)) {
                return false;
            }
            LineKey other = (LineKey) object;
            return saleId == other.saleId
                    && lineId == other.lineId;
        }

        @Override
        public int hashCode() {
            return Objects.hash(saleId, lineId);
        }
    }

    static boolean validate(Map<Integer, Sale> sales, List<Return> refunds) {
        if (refunds.isEmpty()) return true;
        Map<LineKey, SaleItem> lines = new HashMap<>();
        for (Sale sale : sales.values()) {
            for (SaleItem item : sale.getItems()) {
                lines.put(new LineKey(sale.getTransactionId(), item.getSaleLineId()), item);
            }
        }

        // File order may differ from the order in which rounding was applied.
        List<Return> chronological = new ArrayList<>(refunds);
        chronological.sort(new Comparator<Return>() {
            @Override
            public int compare(Return first, Return second) {
                int result = first.getTimestamp().compareTo(second.getTimestamp());
                if (result != 0) {
                    return result;
                }
                return Integer.compare(first.getTransactionId(), second.getTransactionId());
            }
        });
        Map<LineKey, ReturnItem> totals = new HashMap<>();
        ReturnService service = new ReturnService();
        for (Return refund : chronological) {
            for (ReturnItem item : refund.getItems()) {
                LineKey key = new LineKey(refund.getOriginalSaleId(), item.getOriginalSaleLineId());
                SaleItem sold = lines.get(key);
                if (sold == null) return false;

                ReturnItem previous = totals.get(key);
                BigDecimal quantity = item.getReturnedQuantity();
                BigDecimal net = item.getRefundAmountBeforeTax();
                BigDecimal tax = item.getReversedTax();
                if (previous != null) {
                    quantity = quantity.add(previous.getReturnedQuantity());
                    net = net.add(previous.getRefundAmountBeforeTax());
                    tax = tax.add(previous.getReversedTax());
                }
                if (quantity.compareTo(sold.getQuantity()) > 0) return false;

                // Use the service's cumulative rounding rule without replaying payments.
                ReturnItem expected = service.calculateReturnItem(sold, List.of(), quantity, false);
                if (net.compareTo(expected.getRefundAmountBeforeTax()) != 0
                        || tax.compareTo(expected.getReversedTax()) != 0) return false;
                totals.put(key, expected);
            }
        }
        return true;
    }
}

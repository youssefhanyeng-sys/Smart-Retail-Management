package Shifts;

import business_errors.BusinessException;
import business_errors.BusinessException.BusinessCode;
import transaction.Transaction;
import transaction.returns.Return;
import transaction.sale.Sale;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class Shift {
    private final String shiftId;
    private final String employeeId;
    private final LocalDateTime startTime;
    private final LocalDateTime endTime;
    private final BigDecimal openingCash;
    private final BigDecimal closingCash;

    /** Represents a legacy snapshot row that held only its position. */
    public Shift() {
        shiftId = null;
        employeeId = null;
        startTime = null;
        endTime = null;
        openingCash = null;
        closingCash = null;
    }

    public Shift(String shiftId, String employeeId, BigDecimal cash, LocalDateTime now) {
        this(shiftId, employeeId, cash, now, null, null);
    }

    private Shift(String shiftId, String employeeId, BigDecimal openingCash,
                  LocalDateTime startTime, BigDecimal closingCash, LocalDateTime endTime) {
        if (startTime == null) {
            throw new BusinessException(BusinessCode.INVALID_INPUT);
        }
        this.shiftId = BusinessException.validateId(shiftId);
        this.employeeId = BusinessException.validateId(employeeId);
        this.openingCash = BusinessException.validateAmount(openingCash);
        this.startTime = startTime;
        this.closingCash = closingCash;
        this.endTime = endTime;
    }

    public String getShiftId() { return shiftId; }
    public String getEmployeeId() { return employeeId; }
    public boolean isClosed() { return shiftId == null || endTime != null; }
    public LocalDateTime getStartTime() { return startTime; }
    public LocalDateTime getEndTime() { return endTime; }
    public BigDecimal getOpeningCash() { return openingCash; }
    public BigDecimal getClosingCash() { return closingCash; }

    public Shift closeShift(BigDecimal actualCash, LocalDateTime now) {
        if (isClosed()) {
            throw new BusinessException(BusinessCode.SHIFT_CLOSED);
        }
        if (now == null || now.isBefore(startTime)) {
            throw new BusinessException(BusinessCode.INVALID_INPUT);
        }
        return new Shift(shiftId, employeeId, openingCash, startTime,
                BusinessException.validateAmount(actualCash), now);
    }

    public long getWorkedMinutes() {
        if (shiftId == null) {
            return 0;
        }
        LocalDateTime end = endTime;
        if (end == null) {
            end = LocalDateTime.now();
        }
        return Math.max(0, Duration.between(startTime, end).toMinutes());
    }

    public BigDecimal calculateExpectedCash(List<Transaction> transactions) {
        if (transactions == null || shiftId == null) {
            throw new BusinessException(BusinessCode.INVALID_INPUT);
        }
        BigDecimal expected = openingCash;
        Set<Integer> seen = new HashSet<>();
        int numericShiftId = Integer.parseInt(shiftId);
        for (Transaction transaction : transactions) {
            if (transaction == null) {
                throw new BusinessException(BusinessCode.INVALID_INPUT);
            }
            BigDecimal change;
            if (transaction instanceof Sale) {
                Sale sale = (Sale) transaction;
                if (sale.getShiftId() != numericShiftId
                        || !"CASH".equalsIgnoreCase(sale.getPayment().getPaymentMethod())) {
                    continue;
                }
                change = sale.getTotal();
            } else if (transaction instanceof Return) {
                Return refund = (Return) transaction;
                if (refund.getShiftId() != numericShiftId
                        || !"CASH".equalsIgnoreCase(refund.getRefundResult().getPaymentMethod())) {
                    continue;
                }
                change = refund.getTotal().negate();
            } else {
                continue;
            }
            if (!seen.add(transaction.getTransactionId())) {
                throw new BusinessException(BusinessCode.INVALID_INPUT);
            }
            expected = expected.add(change);
        }
        return expected;
    }

    public BigDecimal calculateCashDifference(List<Transaction> transactions) {
        if (shiftId == null) {
            throw new BusinessException(BusinessCode.INVALID_INPUT);
        }
        if (!isClosed()) {
            throw new BusinessException(BusinessCode.SHIFT_OPEN);
        }
        return closingCash.subtract(calculateExpectedCash(transactions));
    }
}

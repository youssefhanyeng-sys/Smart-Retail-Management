package transaction.returns;

import authentication_and_security.Employee;
import authentication_and_security.Permission;
import inventory.InventoryManager;
import kitchen.KitchenService;
import order.Order;
import order.OrderItem;
import order.POSService;
import transaction.sale.Sale;
import transaction.sale.SaleItem;

import java.math.BigDecimal;
import java.util.Objects;

public final class POSReturnContext
        implements ReturnService.Context {

    /** Finds the open shift of an employee. Returns zero when there is none. */
    public interface ActiveShift {
        int findShiftId(int employeeId);
    }

    // ================= ATTRIBUTES =================

    private final POSService pos;

    private final InventoryManager inventory;

    private final KitchenService.StaffAccess
            authorization;

    private final ActiveShift activeShift;

    // ================= CONSTRUCTOR =================

    public POSReturnContext(
            POSService pos,
            InventoryManager inventory,
            KitchenService.StaffAccess authorization,
            ActiveShift activeShift) {

        this.pos = Objects.requireNonNull(pos);

        this.inventory =
                Objects.requireNonNull(inventory);

        this.authorization =
                Objects.requireNonNull(authorization);

        this.activeShift =
                Objects.requireNonNull(activeShift);
    }

    // ================= FIND ORIGINAL SALE =================

    @Override
    public Sale findSale(int saleId) {

        if (saleId <= 0) {

            throw new IllegalArgumentException(
                    "Invalid sale ID"
            );
        }

        for (Sale sale : pos.getPostedSales()) {

            if (sale.getTransactionId() == saleId) {

                return sale;
            }
        }

        return null;
    }

    // ================= AUTHORIZE EMPLOYEE =================

    @Override
    public int authorizedId(
            Employee employee,
            Permission permission) {

        if (employee == null || permission == null) {

            throw new SecurityException(
                    "Employee and permission are required"
            );
        }

        int employeeId =
                authorization.authorizedId(
                        employee,
                        permission
                );

        if (employeeId <= 0) {

            throw new SecurityException(
                    "Employee is not authorized"
            );
        }

        return employeeId;
    }

    // ================= VALIDATE ACTIVE SHIFT =================

    @Override
    public int currentShiftId(int employeeId) {

        if (employeeId <= 0) {

            throw new IllegalArgumentException(
                    "Invalid employee ID"
            );
        }

        int shiftId =
                activeShift.findShiftId(employeeId);

        if (shiftId <= 0) {

            throw new IllegalStateException(
                    "An active shift is required"
            );
        }

        return shiftId;
    }

    // ================= VALIDATE RETURN QUANTITY =================

    @Override
    public boolean validReturnQuantity(
            SaleItem item,
            BigDecimal quantity) {

        if (item == null
                || quantity == null
                || quantity.signum() <= 0) {

            return false;
        }

        if (quantity.compareTo(
                item.getQuantity()) > 0) {

            return false;
        }

        // Locate the sale containing this exact sale item.

        for (Sale sale : pos.getPostedSales()) {

            if (!sale.getItems().contains(item)) {

                continue;
            }

            Order originalOrder;

            try {

                originalOrder =
                        pos.findOrder(sale.getOrderId());

            } catch (IllegalArgumentException exception) {

                return false;
            }

            // Find the corresponding original order line.

            for (OrderItem line : originalOrder.getItems()) {

                if (line.getLineId()
                        != item.getSaleLineId()) {

                    continue;
                }

                if (line.getQuantity().compareTo(
                        item.getQuantity()) != 0) {

                    return false;
                }

                // Use the original product's quantity rules.

                return line.getProduct()
                        .validateQuantity(quantity);
            }

            return false;
        }

        return false;
    }

    // ================= CHECK RESTOCK ELIGIBILITY =================

    @Override
    public boolean canRestock(
            Sale sale,
            SaleItem item,
            BigDecimal quantity) {

        if (sale == null
                || item == null
                || !sale.getItems().contains(item)) {

            return false;
        }

        if (!validReturnQuantity(item, quantity)) {

            return false;
        }

        return inventory.canRestock(
                sale,
                item,
                quantity
        );
    }

    // ================= RESTORE INVENTORY =================

    @Override
    public void restoreInventory(
            Sale sale,
            Return transaction) {

        if (sale == null || transaction == null) {

            throw new IllegalArgumentException(
                    "Original sale and return are required"
            );
        }

        inventory.restoreInventory(
                sale,
                transaction
        );
    }
}

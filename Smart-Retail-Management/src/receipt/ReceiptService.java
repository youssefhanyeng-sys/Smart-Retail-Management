package receipt;

import order.Order;
import transaction.sale.Sale;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.awt.Font;
import java.awt.print.Printable;
import javax.swing.JTextArea;

public class ReceiptService {

    // ================= CREATE RECEIPT =================

    public Receipt createReceipt(
            int receiptId,
            Sale sale,
            Order order,
            String cashierName,
            String storeName,
            String storeAddress,
            String currency) {

        // Validate receipt identifier

        if (receiptId <= 0) {

            throw new IllegalArgumentException(
                    "Invalid receipt ID");
        }

        // Validate sale

        if (sale == null) {

            throw new IllegalArgumentException(
                    "Sale is required");
        }

        // Validate order

        if (order == null) {

            throw new IllegalArgumentException(
                    "Order is required");
        }

        // Verify that the sale belongs to the order

        if (sale.getOrderId() != order.getOrderId()) {

            throw new IllegalArgumentException(
                    "Sale does not belong to this order");
        }

        // Verify cashier consistency

        if (sale.getEmployeeId() != order.getCashierId()) {

            throw new IllegalArgumentException(
                    "Sale and order cashier mismatch");
        }

        // Verify customer consistency

        if (sale.getCustomerId() != order.getCustomerId()) {

            throw new IllegalArgumentException(
                    "Sale and order customer mismatch");
        }

        // Verify financial consistency

        if (sale.getTotal().compareTo(
                order.calculateTotal()) != 0) {

            throw new IllegalArgumentException(
                    "Sale and order totals do not match");
        }

        // Create immutable receipt snapshot

        return new Receipt(
                receiptId,
                sale,
                order.getOrderNumber(),
                order.getPickupName(),
                cashierName,
                storeName,
                storeAddress,
                currency,
                sale.getTimestamp()
        );
    }

    // ================= PRINT RECEIPT =================

    public void printReceipt(Receipt receipt) {

        validateReceipt(receipt);

        System.out.print(
                receipt.formatReceipt());
    }

    /** Build a separate print document on the Swing event thread so navigation cannot change it. */
    public Printable printableReceipt(Receipt receipt) {
        validateReceipt(receipt);
        JTextArea document = new JTextArea(receipt.formatReceipt());
        document.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 10));
        document.setLineWrap(true);
        return document.getPrintable(null, null);
    }

    // ================= EXPORT RECEIPT =================

    public void exportReceipt(
            Receipt receipt,
            Path file) throws IOException {

        validateReceipt(receipt);

        if (file == null) {

            throw new IllegalArgumentException(
                    "Export file path is required");
        }

        Files.writeString(
                file,
                receipt.formatReceipt(),
                StandardCharsets.UTF_8,
                StandardOpenOption.CREATE_NEW,
                StandardOpenOption.WRITE
        );
    }

    // ================= VALIDATE RECEIPT =================

    private void validateReceipt(Receipt receipt) {

        if (receipt == null) {

            throw new IllegalArgumentException(
                    "Receipt is required");
        }
    }
}

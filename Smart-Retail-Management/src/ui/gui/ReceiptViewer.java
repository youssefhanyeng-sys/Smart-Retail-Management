package ui.gui;

import receipt.Receipt;

/** Shows a printed receipt. */
public interface ReceiptViewer {
    void showReceipt(Receipt receipt);
}

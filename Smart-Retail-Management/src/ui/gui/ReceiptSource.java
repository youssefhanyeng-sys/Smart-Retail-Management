package ui.gui;

import receipt.Receipt;

import java.util.List;

/** Gives the issued receipts, newest first. */
public interface ReceiptSource {
    List<Receipt> get();
}

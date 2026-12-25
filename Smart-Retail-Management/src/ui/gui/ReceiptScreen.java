package ui.gui;

import receipt.Receipt;
import receipt.ReceiptService;
import ui.gui.ScreenController.Screen;

import java.awt.*;
import java.awt.print.PrinterAbortException;
import java.awt.print.PrinterException;
import java.awt.print.PrinterJob;
import java.io.File;
import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Path;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.concurrent.ExecutionException;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.filechooser.FileNameExtensionFilter;

/** Read-only history. The source supplies issued receipts, newest first. */
public final class ReceiptScreen extends JPanel {
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd MMM  HH:mm", Locale.ENGLISH);
    private static final Color INK = new Color(24, 55, 49);
    private final ReceiptSource source;
    private final ReceiptService service;
    private final ScreenController controller;
    private final JComboBox<String> field = new JComboBox<>(new String[]{"Receipt #", "Order #", "Sale #", "Customer"});
    private final JTextField query = new JTextField(10);
    private final DefaultListModel<Receipt> model = new DefaultListModel<>();
    private final JList<Receipt> history = new JList<>(model);
    private final JTextArea preview = new JTextArea();
    private final JLabel title = new JLabel();
    private final JLabel message = new JLabel(" ");
    private final JButton print = new JButton("Print…");
    private final JButton console = new JButton("Print to console");
    private final JButton save = new JButton("Save text…");
    private boolean busy;

    ReceiptScreen(ReceiptSource source, ReceiptService service, ScreenController controller) {
        super(new BorderLayout(14, 10));
        this.source = source;
        this.service = service;
        this.controller = controller;
        setOpaque(false);
        add(historyPanel(), BorderLayout.WEST);
        add(previewPanel(), BorderLayout.CENTER);
        message.setForeground(INK);
        add(message, BorderLayout.SOUTH);
        displayReceipt(null);
    }

    private JPanel historyPanel() {
        JPanel panel = new JPanel(new BorderLayout(0, 10));
        panel.setOpaque(false);
        panel.setPreferredSize(new Dimension(270, 340));
        JPanel search = new JPanel(new GridLayout(2, 2, 6, 6));
        search.setOpaque(false);
        query.getAccessibleContext().setAccessibleName("Receipt search");
        JButton find = new JButton("Search");
        JButton reset = new JButton("Show all");
        query.addActionListener(e -> search());
        find.addActionListener(e -> search());
        reset.addActionListener(e -> refresh());
        search.add(field);
        search.add(query);
        search.add(find);
        search.add(reset);
        panel.add(search, BorderLayout.NORTH);
        history.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        history.setCellRenderer((list, receipt, index, selected, focus) -> {
            JPanel row = new JPanel(new GridLayout(2, 1, 0, 5));
            row.setBorder(new EmptyBorder(10, 12, 10, 12));
            row.setBackground(selected ? INK : Color.WHITE);
            JLabel id = new JLabel("Receipt #" + receipt.getReceiptNumber() + "    ·    Order #"
                    + receipt.getOrderNumber());
            JLabel detail = new JLabel(DATE.format(receipt.getIssuedAt()) + "     "
                    + receipt.getTotal().toPlainString() + " " + receipt.getCurrency());
            id.setForeground(selected ? Color.WHITE : INK);
            detail.setForeground(selected ? Color.WHITE : Color.DARK_GRAY);
            row.add(id);
            row.add(detail);
            return row;
        });
        history.addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) displayReceipt(history.getSelectedValue());
        });
        panel.add(new JScrollPane(history), BorderLayout.CENTER);
        JButton back = new JButton("Back to POS");
        back.addActionListener(e -> controller.navigateTo("pos"));
        panel.add(back, BorderLayout.SOUTH);
        return panel;
    }

    private JPanel previewPanel() {
        JPanel panel = new JPanel(new BorderLayout(0, 10));
        panel.setOpaque(false);
        title.setFont(title.getFont().deriveFont(Font.BOLD, 17f));
        title.setForeground(INK);
        panel.add(title, BorderLayout.NORTH);
        preview.setEditable(false);
        preview.setLineWrap(true);
        preview.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 13));
        preview.setMargin(new Insets(12, 16, 12, 16));
        preview.getAccessibleContext().setAccessibleName("Original receipt");
        panel.add(new JScrollPane(preview), BorderLayout.CENTER);
        JPanel actions = new JPanel(new GridLayout(1, 3, 6, 0));
        actions.setOpaque(false);
        print.addActionListener(e -> printReceipt());
        console.addActionListener(e -> {
            Receipt selected = selection();
            if (selected != null) output(selected, () -> {
                service.printReceipt(selected);
                if (System.out.checkError()) throw new IOException("Console output failed");
            }, "Printed to console");
        });
        save.addActionListener(e -> saveReceipt());
        actions.add(print);
        actions.add(console);
        actions.add(save);
        panel.add(actions, BorderLayout.SOUTH);
        return panel;
    }

    private boolean authorized() {
        if (controller.currentScreen() != Screen.RECEIPTS) return false;
        if (controller.checkAccess("receipts")) return true;
        controller.refreshCurrentScreen();
        model.clear();
        return false;
    }

    public void refresh() {
        query.setText("");
        search();
    }

    void openReceipt(int number) {
        controller.navigateTo("receipts");
        if (!authorized()) return;
        field.setSelectedIndex(0);
        query.setText(Integer.toString(number));
        search();
    }

    private void search() {
        if (!authorized()) return;
        String term = query.getText().strip().toLowerCase(Locale.ROOT);
        model.clear();
        if (!busy) message.setText(" ");
        for (Receipt receipt : source.get()) {
            if (term.isEmpty() || matches(receipt, term)) model.addElement(receipt);
        }
        if (model.isEmpty()) displayReceipt(null);
        else {
            history.setSelectedIndex(0);
            history.ensureIndexIsVisible(0);
        }
    }

    /** Compares the search text with the field chosen in the drop-down list. */
    private boolean matches(Receipt receipt, String term) {
        switch (field.getSelectedIndex()) {
            case 0:
                return term.equals(Integer.toString(receipt.getReceiptNumber()));
            case 1:
                return term.equals(Integer.toString(receipt.getOrderNumber()));
            case 2:
                return term.equals(Integer.toString(receipt.getSaleId()));
            default:
                return receipt.getCustomerName().toLowerCase(Locale.ROOT).contains(term);
        }
    }

    private void displayReceipt(Receipt receipt) {
        if (receipt != null && !authorized()) return;
        title.setText(receipt == null ? "Receipt preview" : "Training receipt #" + receipt.getReceiptNumber());
        preview.setText(receipt != null ? receipt.formatReceipt() : query.getText().isBlank()
                ? "No sales yet. Complete a checkout to see its receipt." : "No matching receipts.");
        preview.setCaretPosition(0);
        enableActions();
    }

    private void enableActions() {
        boolean enabled = !busy && history.getSelectedValue() != null;
        print.setEnabled(enabled);
        console.setEnabled(enabled);
        save.setEnabled(enabled);
    }

    private Receipt selection() {
        return !busy && authorized() ? history.getSelectedValue() : null;
    }

    public void printReceipt() {
        Receipt receipt = selection();
        if (receipt == null) return;
        try {
            PrinterJob job = PrinterJob.getPrinterJob();
            if (job.getPrintService() == null && PrinterJob.lookupPrintServices().length == 0) {
                message.setText("No printer was found. Save a text copy instead.");
                return;
            }
            job.setJobName("Training receipt " + receipt.getReceiptNumber());
            job.setPrintable(service.printableReceipt(receipt));
            if (job.printDialog()) sendToPrinter(receipt, () -> job.print());
            else message.setText("Printing cancelled.");
        } catch (SecurityException unavailable) {
            message.setText("Printing unavailable. Save a text copy instead.");
        } catch (HeadlessException unavailable) {
            message.setText("Printing unavailable. Save a text copy instead.");
        }
    }

    void sendToPrinter(Receipt receipt, Output printJob) {
        output(receipt, printJob, "Sent to printer");
    }

    public void saveReceipt() {
        Receipt receipt = selection();
        if (receipt == null) return;
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("Save a new receipt file");
        chooser.setSelectedFile(new File("training-receipt-" + receipt.getReceiptNumber() + ".txt"));
        chooser.setFileFilter(new FileNameExtensionFilter("Text files", "txt"));
        if (chooser.showSaveDialog(this) == JFileChooser.APPROVE_OPTION) {
            Path file = chooser.getSelectedFile().toPath();
            if (!file.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".txt"))
                file = file.resolveSibling(file.getFileName() + ".txt");
            saveCopy(receipt, file);
        }
    }

    void saveCopy(Receipt receipt, Path file) {
        output(receipt, () -> service.exportReceipt(receipt, file), "Saved text copy");
    }

    boolean isBusy() { return busy; }

    interface Output {
        void run() throws IOException, PrinterException;
    }

    private void output(Receipt receipt, Output work, String success) {
        if (receipt == null || receipt != selection()) return;
        busy = true;
        enableActions();
        message.setText("Processing receipt #" + receipt.getReceiptNumber() + "…");
        new SwingWorker<Void, Void>() {
            protected Void doInBackground() throws IOException, PrinterException {
                work.run();
                return null;
            }

            protected void done() {
                busy = false;
                enableActions();
                try {
                    get();
                    message.setText(success + " for receipt #" + receipt.getReceiptNumber() + ".");
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    message.setText("Output interrupted. Check the destination before retrying.");
                } catch (ExecutionException failure) {
                    Throwable cause = failure.getCause();
                    String feedback;
                    if (cause instanceof FileAlreadyExistsException) {
                        feedback = "File already exists. Choose another name.";
                    } else if (cause instanceof PrinterAbortException) {
                        feedback = "Printing cancelled.";
                    } else if (cause instanceof PrinterException) {
                        feedback = "Printing failed. Check the printer or save a text copy.";
                    } else {
                        feedback = "Receipt output failed. Check the destination and try again.";
                    }
                    message.setText(feedback);
                }
            }
        }.execute();
    }
}

package ui.gui;

import authentication_and_security.Permission;
import payment.CashPayment;
import receipt.Receipt;
import receipt.ReceiptService;
import transaction.sale.Sale;
import transaction.sale.SaleItem;

import javax.swing.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.awt.print.PageFormat;
import java.awt.print.Printable;
import java.awt.print.PrinterAbortException;
import java.awt.print.PrinterException;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

public class ReceiptScreenTest {
    private final ReceiptService service = new ReceiptService();
    private final List<Receipt> issued = new ArrayList<>();
    private final AtomicBoolean allowed = new AtomicBoolean(true);
    private final ScreenController controller = new ScreenController(false, true, new ScreenController.Session() {
        public boolean signedIn() { return true; }
        public boolean allows(Permission p) { return allowed.get() && p == Permission.PROCESS_SALE; }
        public void logout() { allowed.set(false); }
    }, message -> {});
    private ReceiptScreen screen;
    private JTextArea preview;
    private Printable printable;

    public static void main(String[] args) throws Exception {
        Path root = Files.createTempDirectory("receipt screen ");
        try {
            new ReceiptScreenTest().run(root);
            System.out.println("Receipt screen checks passed");
        } finally {
            try (var files = Files.walk(root)) {
                for (Path file : files.sorted(Comparator.reverseOrder()).toList()) Files.delete(file);
            }
        }
    }

    private static Receipt receipt(int number, String customer) {
        var time = LocalDateTime.of(2026, 12, 18, 15, 30);
        var item = new SaleItem(number, 1, "Coffee", "Large", "", BigDecimal.ONE,
                BigDecimal.TEN, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ONE);
        var sale = new Sale(number + 20, 1, time, number + 30, 0, 0, List.of(item),
                new CashPayment(BigDecimal.TEN).pay(BigDecimal.TEN));
        return new Receipt(number, sale, number + 10, customer, "Demo", "Cafe", "", "EGP", time);
    }

    private void run(Path root) throws Exception {
        Receipt first = receipt(1, "محمد");
        Receipt latest = receipt(2, "Andrew");
        Path file = root.resolve("copy.txt");
        SwingUtilities.invokeAndWait(() -> {
            screen = new ReceiptScreen(() -> List.copyOf(issued), service, controller);
            controller.register(ScreenController.Screen.HOME, () -> {});
            controller.register(ScreenController.Screen.RECEIPTS, screen::refresh);
            controller.navigateTo("receipts");
            preview = find(screen, JTextArea.class).getFirst();
            check(!preview.isEditable() && !button("Print…").isEnabled(), "Empty history");
            issued.addAll(List.of(latest, first));
            controller.refreshCurrentScreen();
            check(preview.getText().equals(latest.formatReceipt()), "Newest first");
            search(0, "999");
            check(!button("Save text…").isEnabled() && preview.getText().contains("No matching"), "No result");
            search(3, "AnDr");
            check(preview.getText().equals(latest.formatReceipt()), "Case insensitive name");
            search(1, "11");
            check(preview.getText().equals(first.formatReceipt()), "Order lookup");
            search(2, "22");
            check(preview.getText().equals(latest.formatReceipt()), "Sale lookup");
            search(0, "1");
            check(preview.getText().equals(first.formatReceipt()), "Receipt lookup");
            printable = service.printableReceipt(first);
            screen.saveCopy(first, file);
            check(screen.isBusy() && !button("Print…").isEnabled(), "Busy actions");
            screen.saveCopy(first, root.resolve("duplicate.txt"));
            button("Show all").doClick(0);
        });
        waitFor("Saved text copy");
        check(!Files.exists(root.resolve("duplicate.txt")), "Duplicate output");
        check(Files.readString(file).equals(first.formatReceipt()), "Changed selection affected export");
        SwingUtilities.invokeAndWait(() -> screen.saveCopy(latest, file));
        waitFor("already exists");
        check(Files.readString(file).equals(first.formatReceipt()), "Overwrote previous file");
        SwingUtilities.invokeAndWait(() -> screen.saveCopy(latest, root.resolve("missing/file.txt")));
        waitFor("output failed");
        SwingUtilities.invokeAndWait(() -> screen.sendToPrinter(latest, () -> { throw new PrinterException(); }));
        waitFor("Printing failed");
        SwingUtilities.invokeAndWait(() -> screen.sendToPrinter(latest, () -> { throw new PrinterAbortException(); }));
        waitFor("Printing cancelled");
        var page = new BufferedImage(620, 810, BufferedImage.TYPE_INT_RGB);
        var graphics = page.createGraphics();
        try {
            check(printable.print(graphics, new PageFormat(), 0) == Printable.PAGE_EXISTS, "Printer rendering");
            check(printable.print(graphics, new PageFormat(), 10) == Printable.NO_SUCH_PAGE, "Pagination");
        } finally {
            graphics.dispose();
        }
        var saved = System.out;
        var bytes = new ByteArrayOutputStream();
        try (var stream = new PrintStream(bytes, true, StandardCharsets.UTF_8)) {
            System.setOut(stream);
            SwingUtilities.invokeAndWait(() -> button("Print to console").doClick(0));
            waitFor("Printed to console");
        } finally {
            System.setOut(saved);
        }
        check(bytes.toString(StandardCharsets.UTF_8).equals(latest.formatReceipt()), "Console reprint");
        SwingUtilities.invokeAndWait(() -> {
            allowed.set(false);
            screen.saveCopy(latest, root.resolve("blocked.txt"));
            check(controller.currentScreen() == ScreenController.Screen.HOME, "Revoked access");
            check(!screen.isBusy() && !preview.getText().contains("Andrew"), "Receipt remained available");
            controller.close();
        });
        check(!Files.exists(root.resolve("blocked.txt")), "Unauthorized export");
    }

    private void waitFor(String feedback) throws Exception {
        AtomicBoolean done = new AtomicBoolean();
        for (int i = 0; i < 200; i++) {
            SwingUtilities.invokeAndWait(() -> {
                if (screen.isBusy()) return;
                check(find(screen, JLabel.class).stream().anyMatch(l -> l.getText() != null
                        && l.getText().contains(feedback)), "Missing feedback: " + feedback);
                done.set(true);
            });
            if (done.get()) return;
            Thread.sleep(25);
        }
        throw new AssertionError("Output timed out");
    }

    private void search(int field, String query) {
        find(screen, JComboBox.class).getFirst().setSelectedIndex(field);
        find(screen, JTextField.class).getFirst().setText(query);
        button("Search").doClick(0);
    }

    private JButton button(String text) {
        return find(screen, JButton.class).stream().filter(b -> text.equals(b.getText())).findFirst().orElseThrow();
    }

    private static <T> List<T> find(Container root, Class<T> type) {
        List<T> matches = new ArrayList<>();
        for (Component child : root.getComponents()) {
            if (type.isInstance(child)) matches.add(type.cast(child));
            if (child instanceof Container nested) matches.addAll(find(nested, type));
        }
        return matches;
    }

    private static void check(boolean valid, String message) {
        if (!valid) throw new AssertionError(message);
    }
}

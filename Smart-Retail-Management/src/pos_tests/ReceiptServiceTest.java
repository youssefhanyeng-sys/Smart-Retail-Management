package pos_tests;

import receipt.Receipt;
import receipt.ReceiptService;
import payment.CashPayment;
import payment.PaymentResult;
import transaction.sale.Sale;
import transaction.sale.SaleItem;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.FileAlreadyExistsException;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;

public class ReceiptServiceTest {

    private static int passed = 0;

    public static void main(String[] args) throws IOException {

        ReceiptService service = new ReceiptService();

        Receipt receipt = createSampleReceipt();

        String expected = receipt.formatReceipt();

        // Test console printing

        ByteArrayOutputStream output =
                new ByteArrayOutputStream();

        PrintStream originalOutput = System.out;

        try (PrintStream testOutput = new PrintStream(
                output, true, StandardCharsets.UTF_8)) {

            System.setOut(testOutput);

            service.printReceipt(receipt);

        } finally {

            System.setOut(originalOutput);
        }

        check(
                output.toString(StandardCharsets.UTF_8)
                        .equals(expected),
                "Print complete receipt"
        );

        // Create a temporary test directory

        Path directory =
                Files.createTempDirectory("receipt-tests-");

        Path exportFile =
                directory.resolve("receipt.txt");

        Path rejectedFile =
                directory.resolve("rejected.txt");

        try {

            // Test successful export

            service.exportReceipt(receipt, exportFile);

            check(
                    Files.exists(exportFile),
                    "Receipt file created"
            );

            check(
                    Files.readString(
                            exportFile,
                            StandardCharsets.UTF_8
                    ).equals(expected),
                    "Exported receipt matches original"
            );

            check(
                    Arrays.equals(
                            Files.readAllBytes(exportFile),
                            expected.getBytes(StandardCharsets.UTF_8)
                    ),
                    "Correct UTF-8 encoding"
            );

            // Test protection against overwriting

            expectException(
                    FileAlreadyExistsException.class,
                    () -> service.exportReceipt(
                            receipt, exportFile),
                    "Reject overwriting existing receipt"
            );

            check(
                    Files.readString(
                            exportFile,
                            StandardCharsets.UTF_8
                    ).equals(expected),
                    "Preserve existing receipt file"
            );

            // Test invalid inputs

            expectException(
                    IllegalArgumentException.class,
                    () -> service.printReceipt(null),
                    "Reject missing receipt during printing"
            );

            expectException(
                    IllegalArgumentException.class,
                    () -> service.exportReceipt(
                            null, rejectedFile),
                    "Reject missing receipt during export"
            );

            check(
                    !Files.exists(rejectedFile),
                    "Invalid receipt creates no file"
            );

            expectException(
                    IllegalArgumentException.class,
                    () -> service.exportReceipt(
                            receipt, null),
                    "Reject missing export path"
            );

            expectException(
                    IOException.class,
                    () -> service.exportReceipt(
                            receipt,
                            directory.resolve(
                                    "missing/receipt.txt")
                    ),
                    "Reject unavailable destination"
            );

            check(
                    receipt.formatReceipt().equals(expected),
                    "Original receipt remains unchanged"
            );

        } finally {

            Files.deleteIfExists(exportFile);

            Files.deleteIfExists(rejectedFile);

            Files.deleteIfExists(directory);
        }

        System.out.println("------------------------------");

        System.out.println(
                "ALL " + passed +
                        " RECEIPT SERVICE TESTS PASSED"
        );
    }

    private static Receipt createSampleReceipt() {

        LocalDateTime timestamp =
                LocalDateTime.of(2026, 12, 18, 14, 30);

        SaleItem item = new SaleItem(
                "LINE-001",
                "PROD-001",
                "Cappuccino",
                "Large",
                "Extra milk",
                new BigDecimal("2"),
                new BigDecimal("100.00"),
                new BigDecimal("20.00"),
                new BigDecimal("25.20"),
                new BigDecimal("80.00")
        );

        CashPayment paymentMethod =
                new CashPayment(new BigDecimal("250.00"));

        PaymentResult payment =
                paymentMethod.pay(
                        new BigDecimal("205.20")
                );

        Sale sale = new Sale(
                "SALE-001",
                "EMP-001",
                timestamp,
                "",
                "ORDER-001",
                "CUS-001",
                "SHIFT-001",
                List.of(item),
                payment
        );

        return new Receipt(
                "REC-001",
                sale,
                "ORDER-001",
                "محمد",
                "Ahmed",
                "Smart Coffee",
                "Cairo, Egypt",
                "EGP",
                timestamp
        );
    }

    private static void check(
            boolean condition,
            String testName) {

        if (!condition) {

            throw new AssertionError(
                    "FAIL: " + testName);
        }

        passed++;

        System.out.println("PASS: " + testName);
    }

    private static void expectException(
            Class<? extends Exception> expectedType,
            TestAction action,
            String testName) {

        try {

            action.run();

        } catch (Exception exception) {

            check(
                    expectedType.isInstance(exception),
                    testName
            );

            return;
        }

        throw new AssertionError(
                "FAIL: " + testName +
                        " - No exception thrown"
        );
    }

    @FunctionalInterface
    private interface TestAction {

        void run() throws Exception;
    }
}

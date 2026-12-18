package persistence;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

/** Version 1 table layout. The first columns of child tables are their parent keys. */
final class SnapshotTables {
    enum Table {
        COUNTERS("kind key value"),
        CATEGORIES("categoryId name description active"),
        RECIPES("recipeId name"),
        RECIPE_ITEMS("recipeId stockId requiredQuantity"),
        PRODUCTS("productId type sku name description categoryId basePrice imagePath stockId active available sellingUnit preparationMinutes"),
        VARIANTS("productId variantId sizeName price available recipeId recipeName"),
        VARIANT_ITEMS("productId variantId stockId requiredQuantity"),
        OPTION_GROUPS("productId groupId groupName minSelections maxSelections required"),
        OPTIONS("productId groupId optionId name extraPrice maxSelection available"),
        ADJUSTMENTS("productId groupId optionId stockId quantityDelta"),
        STOCK_ITEMS("stockId name baseUnit reorderLevel targetLevel perishable"),
        STOCK_BATCHES("batchId stockId purchaseId initialQuantity unitCost receivedDate expiryDate remainingQuantity"),
        STOCK_MOVEMENTS("movementId batchId transactionId saleLineId employeeId type quantityChange recordedUnitCost timestamp reason"),
        SUPPLIERS("supplierId companyName contactPerson phone email address notes active"),
        CUSTOMERS("customerId fullName phone email registrationDate active"),
        LOYALTY_ACCOUNTS("customerId createdDate pointsBalance tier"),
        LOYALTY_MOVEMENTS("movementId customerId transactionId pointsChange reason timestamp"),
        DISCOUNTS("policyId name type discountValue minimumOrder validFrom validTo requiresApproval active"),
        ORDERS("orderId orderNumber pickupName cashierId type taxRatePercent createdAt customerId tableSessionId customerNotes discountPolicyId discountApproverId discountAmount redeemedPoints taxAmount status paidAt completedAt"),
        ORDER_ITEMS("orderId lineId productId quantity specialInstructions priceSnapshot variantId"),
        SELECTED_OPTIONS("orderId lineId optionId quantity"),
        KITCHEN_TICKETS("ticketId orderId orderNumber pickupName tableNumber queuedAt assignedBaristaId startedAt readyAt status"),
        TRANSACTIONS("transactionId type employeeId timestamp"),
        PAYMENTS("transactionId paymentId paymentMethod status requestedAmount receivedAmount change externalReference timestamp"),
        SALES("transactionId orderId customerId shiftId"),
        SALE_ITEMS("transactionId saleLineId productId productName variantDescription selectedOptions quantity originalUnitPrice allocatedDiscount allocatedTax recordedCost netAmount"),
        RETURNS("transactionId originalSaleId approverId reason shiftId"),
        RETURN_ITEMS("transactionId originalSaleLineId returnedQuantity refundAmountBeforeTax reversedTax restock"),
        RECEIPTS("receiptNumber saleId orderNumber customerName cashierName storeName storeAddress currency issuedAt"),
        SHIFTS("position"),
        AUDIT_LOGS("position");

        final List<String> header;
        final String file;

        Table(String names) {
            header = List.of(names.split(" "));
            file = name().toLowerCase(Locale.ROOT) + ".csv";
        }
    }

    private final Map<Table, List<List<String>>> data = new EnumMap<>(Table.class);

    SnapshotTables() {
        for (Table table : Table.values()) {
            var records = new ArrayList<List<String>>();
            records.add(table.header);
            data.put(table, records);
        }
    }

    // Reserve \N for null. Escape a leading backslash so empty strings and literal \N survive.
    private static String format(Object value) {
        if (value == null) return "\\N";
        String text = value instanceof BigDecimal decimal ? decimal.toPlainString() : value.toString();
        return text.startsWith("\\") ? "\\" + text : text;
    }

    void add(Table table, Object... values) {
        if (values.length != table.header.size()) throw new IllegalArgumentException("Width of " + table);
        data.get(table).add(Arrays.stream(values).map(SnapshotTables::format).toList());
    }

    List<Row> rows(Table table) {
        return data.get(table).stream().skip(1).map(fields -> new Row(table, fields)).toList();
    }

    static final class Row {
        private final Table table;
        private final List<String> fields;

        Row(Table table, List<String> fields) {
            this.table = table;
            this.fields = fields;
        }

        String text(String key) {
            String value = fields.get(table.header.indexOf(key));
            if (value.equals("\\N")) return null;
            return value.startsWith("\\\\") ? value.substring(1) : value;
        }

        int number(String key) { return Integer.parseInt(text(key)); }
        BigDecimal decimal(String key) {
            String value = text(key);
            if (!value.matches("-?[0-9]+(?:\\.[0-9]+)?")) throw new IllegalArgumentException("Invalid " + key);
            return new BigDecimal(value);
        }
        boolean flag(String key) {
            return switch (text(key)) {
                case "true" -> true;
                case "false" -> false;
                default -> throw new IllegalArgumentException("Invalid " + key);
            };
        }
        LocalDate date(String key) { return text(key) == null ? null : LocalDate.parse(text(key)); }
        LocalDateTime time(String key) { return text(key) == null ? null : LocalDateTime.parse(text(key)); }
    }

    /** Index children once; a missing parent cannot silently discard rows (see verifyRoundTrip). */
    Map<List<String>, List<Row>> index(Table table, int columns) {
        Map<List<String>, List<Row>> result = new HashMap<>();
        for (Row row : rows(table)) {
            var key = table.header.subList(0, columns).stream().map(row::text).toList();
            result.computeIfAbsent(key, ignored -> new ArrayList<>()).add(row);
        }
        return result;
    }

    void write(Path directory, CsvFileHandler csv, Properties manifest) throws IOException {
        for (Table table : Table.values()) {
            Path file = directory.resolve(table.file);
            csv.writeRows(file, data.get(table));
            manifest.setProperty("rows." + table.file, Integer.toString(data.get(table).size() - 1));
            manifest.setProperty("sha256." + table.file, BackupManager.sha256(file));
        }
    }

    static SnapshotTables read(Path directory, CsvFileHandler csv, Properties manifest) throws IOException {
        SnapshotTables tables = new SnapshotTables();
        for (Table table : Table.values()) {
            var rows = csv.readRows(directory.resolve(table.file));
            if (!rows.get(0).equals(table.header)
                    || !Integer.toString(rows.size() - 1).equals(manifest.getProperty("rows." + table.file))) {
                throw new IOException("Wrong header or row count in " + table.file);
            }
            tables.data.put(table, rows);
        }
        return tables;
    }

    void verifyRoundTrip(SnapshotTables rebuilt) throws IOException {
        for (Table table : Table.values()) {
            if (!data.get(table).equals(rebuilt.data.get(table))) {
                throw new IOException("Inconsistent or orphaned records in " + table.file);
            }
        }
    }
}

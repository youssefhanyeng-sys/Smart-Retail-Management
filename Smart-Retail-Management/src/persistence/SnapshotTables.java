package persistence;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

/** Version 3 table layout. The first columns of child tables are their parent keys. */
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
        SHIFTS("position shiftId employeeId startTime openingCash endTime closingCash"),
        EMPLOYEES("employeeId role fullName phone email username salary hireDate active verifier"),
        AUDIT_LOGS("position logId employeeId action entityId timestamp"),
        PURCHASES(4, "transactionId supplierId invoiceNumber receivedDate amountPaid paymentReference shiftId"),
        PURCHASE_ITEMS(4, "transactionId position stockId quantity unitCost expiryDate"),
        STOCK_ADJUSTMENTS(4, "transactionId stockId batchId quantityChange reason movementType recordedCost"),
        EXPENSES(4, "transactionId category description amount date paymentReference");

        final List<String> header;
        final String file;
        /** The first schema version that has this file; older snapshots load it as empty. */
        final int sinceSchema;

        Table(String names) {
            this(1, names);
        }

        Table(int sinceSchema, String names) {
            this.sinceSchema = sinceSchema;
            header = List.of(names.split(" "));
            file = name().toLowerCase(Locale.ROOT) + ".csv";
        }

        boolean presentIn(int schema) {
            return schema >= sinceSchema;
        }

        static int countIn(int schema) {
            int count = 0;
            for (Table table : values()) if (table.presentIn(schema)) count++;
            return count;
        }
    }

    private final Map<Table, List<List<String>>> data = new EnumMap<>(Table.class);

    SnapshotTables() {
        for (Table table : Table.values()) {
            ArrayList<List<String>> records = new ArrayList<List<String>>();
            records.add(table.header);
            data.put(table, records);
        }
    }

    // Reserve \N for null. Escape a leading backslash so empty strings and literal \N survive.
    private static String format(Object value) {
        if (value == null) return "\\N";
        String text = value instanceof BigDecimal ? ((BigDecimal) value).toPlainString() : value.toString();
        return text.startsWith("\\") ? "\\" + text : text;
    }

    void add(Table table, Object... values) {
        if (values.length != table.header.size()) throw new IllegalArgumentException("Width of " + table);
        List<String> fields = new ArrayList<>();
        for (Object value : values) {
            fields.add(format(value));
        }
        data.get(table).add(fields);
    }

    List<Row> rows(Table table) {
        List<List<String>> lines = data.get(table);
        List<Row> rows = new ArrayList<>();
        for (int i = 1; i < lines.size(); i++) { // line 0 is the header
            rows.add(new Row(table, lines.get(i)));
        }
        return Collections.unmodifiableList(rows);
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
            switch (text(key)) {
                case "true":
                    return true;
                case "false":
                    return false;
                default:
                    throw new IllegalArgumentException("Invalid " + key);
            }
        }
        LocalDate date(String key) { return text(key) == null ? null : LocalDate.parse(text(key)); }
        LocalDateTime time(String key) { return text(key) == null ? null : LocalDateTime.parse(text(key)); }
    }

    /** Index children once; a missing parent cannot silently discard rows (see verifyRoundTrip). */
    Map<List<String>, List<Row>> index(Table table, int columns) {
        Map<List<String>, List<Row>> result = new HashMap<>();
        for (Row row : rows(table)) {
            List<String> key = new ArrayList<>();
            for (String text : table.header.subList(0, columns)) {
                key.add(row.text(text));
            }
            if (!result.containsKey(key)) {
                result.put(key, new ArrayList<>());
            }
            result.get(key).add(row);
        }
        return result;
    }

    void write(Path directory, CsvFileHandler csv, Properties manifest) throws IOException {
        for (Table table : Table.values()) {
            Path file = directory.resolve(table.file);
            csv.writeRows(file, data.get(table), table == Table.EMPLOYEES);
            manifest.setProperty("rows." + table.file, Integer.toString(data.get(table).size() - 1));
            manifest.setProperty("sha256." + table.file, BackupManager.sha256(file));
        }
    }

    static SnapshotTables read(Path directory, CsvFileHandler csv, Properties manifest) throws IOException {
        SnapshotTables tables = new SnapshotTables();
        String schema = manifest.getProperty("schemaVersion");
        boolean legacy = "1".equals(schema);
        int schemaNumber = Integer.parseInt(schema);
        for (Table table : Table.values()) {
            if (legacy && table == Table.EMPLOYEES) continue;
            if (!table.presentIn(schemaNumber)) continue;
            List<List<String>> rows = csv.readRows(directory.resolve(table.file));
            boolean positionsOnly = (legacy && table == Table.AUDIT_LOGS)
                    || ((legacy || "2".equals(schema)) && table == Table.SHIFTS);
            if (!rows.get(0).equals(positionsOnly ? List.of("position") : table.header)
                    || !Integer.toString(rows.size() - 1).equals(manifest.getProperty("rows." + table.file))) {
                throw new IOException("Wrong header or row count in " + table.file);
            }
            if (positionsOnly) {
                for (int i = 1; i < rows.size(); i++) {
                    Object[] slot = new Object[table.header.size()];
                    slot[0] = rows.get(i).getFirst();
                    tables.add(table, slot);
                }
            } else {
                tables.data.put(table, rows);
            }
        }
        return tables;
    }

    /** Test helper: turns a current snapshot into an older schema by dropping newer files. */
    static void dropTablesNewerThan(Path directory, Properties manifest, int schema) throws IOException {
        for (Table table : Table.values()) {
            if (table.presentIn(schema)) continue;
            manifest.remove("sha256." + table.file);
            manifest.remove("rows." + table.file);
            java.nio.file.Files.deleteIfExists(directory.resolve(table.file));
        }
    }

    void verifyRoundTrip(SnapshotTables rebuilt) throws IOException {
        for (Table table : Table.values()) {
            if (!data.get(table).equals(rebuilt.data.get(table))) {
                throw new IOException("Inconsistent or orphaned records in " + table.file);
            }
        }
    }
}

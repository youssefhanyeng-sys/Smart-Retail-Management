package pos_tests;

import persistence.CsvFileHandler;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

public class CsvFileHandlerTest {
    private static final CsvFileHandler CSV = new CsvFileHandler();
    private static final List<String> HEADER = List.of("id", "name", "notes", "price");

    public static void main(String[] args) throws IOException {
        Path directory = Files.createTempDirectory("smart-coffee-csv-");
        Path file = directory.resolve("products.csv");
        try {
            try {
                CSV.validateColumns(file, HEADER);
                throw new AssertionError("Missing files must raise an I/O error");
            } catch (NoSuchFileException expected) {
                // A missing file is different from a malformed one.
            }
            roundTrip(file);
            readExternalCsv(file);
            invalidFiles(file);
            failedWrite(file);
            generatedRows(file);
            System.out.println("CSV tests passed");
        } finally {
            Files.deleteIfExists(file);
            Files.delete(directory);
        }
    }

    private static void roundTrip(Path file) throws IOException {
        var rows = List.of(HEADER,
                List.of("001", "قهوة ☕", "Large, \"extra\"\r\nmilk", "49.900"),
                List.of("2", "  Café  ", "", ""));
        CSV.writeRows(file, rows);
        check(Files.readString(file).equals("id,name,notes,price\r\n"
                + "001,قهوة ☕,\"Large, \"\"extra\"\"\r\nmilk\",49.900\r\n"
                + "2,  Café  ,,\r\n"), "UTF-8 output and escaping");
        check(CSV.readRows(file).equals(rows), "Exact round trip");
        check(CSV.validateColumns(file, HEADER), "Expected header");
        check(!CSV.validateColumns(file, List.of("name", "id", "notes", "price")), "Column order");
        CSV.writeRows(file, List.of(HEADER));
        check(CSV.readRows(file).equals(List.of(HEADER)), "Header-only replacement");
        var single = List.of(List.of("note"), List.of(""), List.of(""), List.of("\""));
        CSV.writeRows(file, single);
        check(CSV.readRows(file).equals(single), "Empty single-column records and literal quote");
    }

    private static void readExternalCsv(Path file) throws IOException {
        Files.writeString(file, "\uFEFFid,name,notes,price\r1,\"A,B\",\"one\ntwo\",1.00\n2,,\"\",");
        check(CSV.readRows(file).equals(List.of(HEADER, List.of("1", "A,B", "one\ntwo", "1.00"),
                List.of("2", "", "", ""))), "BOM, mixed newlines and trailing empty field at EOF");
        Files.writeString(file, "value\r\n\"a\"\"b\"");
        check(CSV.readRows(file).get(1).equals(List.of("a\"b")), "Closing quote at EOF");
        Files.writeString(file, "value\rdata\r");
        check(CSV.readRows(file).size() == 2, "Final bare CR");
    }

    private static void invalidFiles(Path file) throws IOException {
        for (String bad : List.of("", "a,b\n1", "a,b\n1,2,3", "a,b\n\"open,2",
                "a,b\nx\"y,2", "a,b\n\"a\"x,2", "a,b\n\"a\" ,2")) {
            Files.writeString(file, bad);
            try {
                CSV.readRows(file);
                throw new AssertionError("Accepted invalid CSV: " + bad);
            } catch (IOException expected) {
                check(expected.getMessage().contains("record"), "Report malformed record");
            }
            check(!CSV.validateColumns(file, List.of("a", "b")), "Reject corrupt table");
        }
        Files.write(file, new byte[]{'a', '\n', (byte) 0xFF});
        check(!CSV.validateColumns(file, List.of("a")), "Reject malformed UTF-8");
    }

    private static void failedWrite(Path file) throws IOException {
        CSV.writeRows(file, List.of(HEADER));
        try {
            CSV.writeRows(file, List.of(HEADER, List.of("too", "short")));
            throw new AssertionError("Accepted mismatched widths");
        } catch (IllegalArgumentException expected) {
            check(CSV.readRows(file).equals(List.of(HEADER)), "Failed write preserves existing file");
        }
    }

    private static void generatedRows(Path file) throws IOException {
        Random random = new Random(42);
        String alphabet = "A, \"\r\n\téق\uFEFF";
        List<List<String>> rows = new ArrayList<>();
        rows.add(HEADER);
        for (int i = 0; i < 1000; i++) {
            List<String> row = new ArrayList<>();
            for (int j = 0; j < HEADER.size(); j++) {
                StringBuilder field = new StringBuilder();
                for (int n = random.nextInt(30); n > 0; n--) {
                    field.append(alphabet.charAt(random.nextInt(alphabet.length())));
                }
                row.add(field.toString());
            }
            rows.add(row);
        }
        CSV.writeRows(file, rows);
        check(CSV.readRows(file).equals(rows), "1,000 generated rows");
    }

    private static void check(boolean valid, String description) {
        if (!valid) throw new AssertionError(description);
    }
}

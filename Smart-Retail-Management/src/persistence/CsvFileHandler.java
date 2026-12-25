package persistence;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** UTF-8 snapshot tables. The first row is the header and all values stay as text. */
public class CsvFileHandler {
    private enum State { START, UNQUOTED, QUOTED, AFTER_QUOTE }

    private static final class InvalidCsvException extends IOException {
        private static final long serialVersionUID = 1L;

        InvalidCsvException(int row, String reason) {
            super("CSV record " + row + ": " + reason);
        }
    }

    /** Includes the header. A quoted field can span several physical lines. */
    public List<List<String>> readRows(Path file) throws IOException {
        List<List<String>> rows = new ArrayList<>();
        List<String> row = new ArrayList<>();
        StringBuilder field = new StringBuilder();
        State state = State.START;
        BufferedReader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8);
        try {
            int ch = reader.read();
            if (ch == '\uFEFF') ch = reader.read(); // Optional UTF-8 byte order mark.
            while (ch != -1) {
                if (state == State.QUOTED) {
                    if (ch == '"') state = State.AFTER_QUOTE;
                    else field.append((char) ch);
                } else if (ch == ',' || ch == '\r' || ch == '\n') {
                    row.add(field.toString());
                    field.setLength(0);
                    state = State.START;
                    if (ch != ',') {
                        addRow(rows, row);
                        row = new ArrayList<>();
                        if (ch == '\r') {
                            ch = reader.read();
                            if (ch != '\n') continue;
                        }
                    }
                } else if (ch == '"') {
                    if (state == State.UNQUOTED) {
                        throw new InvalidCsvException(rows.size() + 1, "quote inside unquoted field");
                    }
                    if (state == State.AFTER_QUOTE) field.append('"');
                    state = State.QUOTED;
                } else {
                    if (state == State.AFTER_QUOTE) {
                        throw new InvalidCsvException(rows.size() + 1, "unexpected text after closing quote");
                    }
                    field.append((char) ch);
                    state = State.UNQUOTED;
                }
                ch = reader.read();
            }
        } finally {
            reader.close();
        }
        if (state == State.QUOTED) {
            throw new InvalidCsvException(rows.size() + 1, "unclosed quoted field");
        }
        // A trailing comma adds an empty field. A final line break adds no extra row.
        if (state != State.START || !row.isEmpty()) {
            row.add(field.toString());
            addRow(rows, row);
        }
        if (rows.isEmpty()) throw new InvalidCsvException(1, "missing header");
        return rows;
    }

    private static void addRow(List<List<String>> rows, List<String> row) throws InvalidCsvException {
        if (!rows.isEmpty() && row.size() != rows.get(0).size()) {
            throw new InvalidCsvException(rows.size() + 1,
                    "expected " + rows.get(0).size() + " columns, found " + row.size());
        }
        rows.add(row);
    }

    /** Write a complete table before replacing the target. Snapshot publication belongs to FileDataStore. */
    public void writeRows(Path file, List<List<String>> rows) throws IOException {
        writeRows(file, rows, false);
    }

    void writeRows(Path file, List<List<String>> rows, boolean confidential) throws IOException {
        if (rows.isEmpty() || rows.get(0).isEmpty()) {
            throw new IllegalArgumentException("A CSV header is required");
        }
        int width = rows.get(0).size();
        Path target = file.toAbsolutePath();
        Path temp = Files.createTempFile(target.getParent(), ".csv-", ".tmp");
        try {
            if (confidential) PrivateFile.restrict(temp);
            BufferedWriter writer = Files.newBufferedWriter(temp, StandardCharsets.UTF_8);
            try {
                int record = 0;
                for (List<String> row : rows) {
                    record++;
                    if (row.size() != width) {
                        throw new IllegalArgumentException("CSV record " + record + " must have " + width + " columns");
                    }
                    boolean first = true;
                    for (String value : row) {
                        if (!first) writer.write(',');
                        writer.write(escapeField(value));
                        first = false;
                    }
                    writer.write("\r\n");
                }
            } finally {
                writer.close();
            }
            Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    public String escapeField(String value) {
        Objects.requireNonNull(value, "Use an empty string for a missing CSV value");
        if (value.indexOf(',') >= 0 || value.indexOf('"') >= 0 || value.indexOf('\r') >= 0
                || value.indexOf('\n') >= 0 || value.startsWith("\uFEFF")) {
            return "\"" + value.replace("\"", "\"\"") + "\"";
        }
        return value;
    }

    /** Invalid content returns false. Missing or inaccessible files still raise an I/O error. */
    public boolean validateColumns(Path file, List<String> expected) throws IOException {
        try {
            return readRows(file).get(0).equals(expected);
        } catch (InvalidCsvException invalid) {
            return false;
        } catch (CharacterCodingException invalid) {
            return false;
        }
    }
}

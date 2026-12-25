package persistence;

import Setup.StoreSettings;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.util.Properties;

/** Reads and writes business.properties inside a candidate snapshot. */
public class SettingsFileHandler {

    public StoreSettings loadSettings(Path file) throws IOException {
        Properties values = readProperties(file);
        try {
            return new StoreSettings(required(values, "currency"),
                    time(values, "openingTime"), time(values, "closingTime"),
                    rate(values, "taxRate"), rate(values, "maxCashierDiscount"),
                    Integer.parseInt(required(values, "expiryWarningDays")),
                    required(values, "receiptFooter"), flag(values, "loyaltyEnabled"));
        } catch (IllegalArgumentException invalid) {
            throw new IOException("Invalid settings in " + file + ": " + invalid.getMessage(), invalid);
        }
    }

    public void saveSettings(Path file, StoreSettings settings) throws IOException {
        if (settings == null || !settings.validateSettings()) {
            throw new IllegalArgumentException("Complete settings are required");
        }
        // Business identity fields share this file with settings.
        Properties values;
        try {
            values = readProperties(file);
        } catch (NoSuchFileException missing) {
            values = new Properties();
        }
        values.setProperty("currency", settings.getCurrency());
        values.setProperty("openingTime", settings.getOpeningTime().toString());
        values.setProperty("closingTime", settings.getClosingTime().toString());
        values.setProperty("taxRate", settings.getTaxRate().toPlainString());
        values.setProperty("maxCashierDiscount", settings.getMaxCashierDiscount().toPlainString());
        values.setProperty("expiryWarningDays", Integer.toString(settings.getExpiryWarningDays()));
        values.setProperty("receiptFooter", settings.getReceiptFooter());
        values.setProperty("loyaltyEnabled", Boolean.toString(settings.isLoyaltyEnabled()));
        writeProperties(file, values);
    }

    private static Properties readProperties(Path file) throws IOException {
        Properties properties = new Properties();
        try {
            Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8);
            try {
                properties.load(reader);
            } finally {
                reader.close();
            }
        } catch (IllegalArgumentException badEscape) {
            throw new IOException("Malformed properties in " + file, badEscape);
        }
        return properties;
    }

    private static void writeProperties(Path file, Properties properties) throws IOException {
        Path target = file.toAbsolutePath();
        Path temp = Files.createTempFile(target.getParent(), ".settings-", ".tmp");
        try {
            Writer writer = Files.newBufferedWriter(temp, StandardCharsets.UTF_8);
            try {
                properties.store(writer, "Smart Coffee business settings");
            } finally {
                writer.close();
            }
            Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    private static String required(Properties properties, String key) {
        String value = properties.getProperty(key);
        if (value == null) throw new IllegalArgumentException("Missing setting " + key);
        return value;
    }

    private static LocalTime time(Properties properties, String key) {
        try {
            return LocalTime.parse(required(properties, key));
        } catch (DateTimeParseException invalid) {
            throw new IllegalArgumentException("Invalid ISO time for " + key, invalid);
        }
    }

    private static BigDecimal rate(Properties properties, String key) {
        String value = required(properties, key);
        if (!value.matches("[0-9]+(?:\\.[0-9]+)?")) {
            throw new IllegalArgumentException("Expected plain decimal for " + key);
        }
        return new BigDecimal(value);
    }

    private static boolean flag(Properties properties, String key) {
        String value = required(properties, key);
        if ("true".equalsIgnoreCase(value)) return true;
        if ("false".equalsIgnoreCase(value)) return false;
        throw new IllegalArgumentException("Expected true or false for " + key);
    }
}

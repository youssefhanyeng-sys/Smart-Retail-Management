package pos_tests;

import Setup.StoreSettings;
import persistence.SettingsFileHandler;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.time.LocalTime;
import java.util.List;

public class SettingsFileHandlerTest {
    private static final SettingsFileHandler HANDLER = new SettingsFileHandler();
    private static final String VALID = """
            businessId=shop-1
            currency=EGP
            openingTime=18:30
            closingTime=02:00
            taxRate=0.1400
            maxCashierDiscount=0.05
            expiryWarningDays=7
            receiptFooter=
            loyaltyEnabled=true
            """;

    public static void main(String[] args) throws IOException {
        Path directory = Files.createTempDirectory("smart-coffee-settings-");
        Path file = directory.resolve("business.properties");
        try {
            try {
                HANDLER.loadSettings(file);
                throw new AssertionError("Missing file accepted");
            } catch (NoSuchFileException expected) {
                // Missing setup is distinct from corrupt settings.
            }
            roundTrip(file);
            for (String bad : List.of("currency=ZZZ", "openingTime=24:00", "closingTime=2pm",
                    "taxRate=1.01", "taxRate=14%", "taxRate=1e-2", "maxCashierDiscount=-1",
                    "maxCashierDiscount=2", "expiryWarningDays=-1", "expiryWarningDays=1.5",
                    "loyaltyEnabled=yes", "receiptFooter=\\uXXXX")) {
                String key = bad.substring(0, bad.indexOf('='));
                String start = VALID.substring(0, VALID.indexOf(key + "="));
                String end = VALID.substring(VALID.indexOf('\n', start.length()));
                reject(file, start + bad + end);
            }
            reject(file, VALID.replace("receiptFooter=\n", ""));
            reject(file, "");
            System.out.println("Settings file checks passed");
        } finally {
            Files.deleteIfExists(file);
            Files.delete(directory);
        }
    }

    private static void roundTrip(Path file) throws IOException {
        String footer = "  شكراً ☕\nCoffee = 1\\2: Café!";
        StoreSettings initial = new StoreSettings("EGP", LocalTime.of(8, 0), LocalTime.of(21, 30),
                BigDecimal.ZERO, BigDecimal.ONE, 0, footer, false);
        HANDLER.saveSettings(file, initial);
        StoreSettings loaded = HANDLER.loadSettings(file);
        check(loaded.getReceiptFooter().equals(footer), "UTF-8 footer with escapes");
        check(!loaded.isLoyaltyEnabled() && loaded.getExpiryWarningDays() == 0, "Disabled and zero");
        check(loaded.getTaxRate().signum() == 0 && loaded.getMaxCashierDiscount().equals(BigDecimal.ONE),
                "Inclusive rate bounds");

        Files.writeString(file, VALID);
        StoreSettings overnight = HANDLER.loadSettings(file);
        check(overnight.getOpeningTime().equals(LocalTime.of(18, 30))
                && overnight.getClosingTime().equals(LocalTime.of(2, 0)), "Overnight hours");
        check(overnight.getReceiptFooter().isEmpty() && overnight.isLoyaltyEnabled(), "Empty footer and true");
        check(overnight.getCurrency().equals("EGP") && overnight.getExpiryWarningDays() == 7, "Store rules");
        try {
            overnight.updateSettings("USD", LocalTime.NOON, LocalTime.MIDNIGHT, BigDecimal.ONE,
                    BigDecimal.ZERO, -1, footer, false);
            throw new AssertionError("Invalid update accepted");
        } catch (IllegalArgumentException expected) {
            check(overnight.getCurrency().equals("EGP"), "Invalid update must leave settings intact");
        }
        HANDLER.saveSettings(file, overnight);
        String saved = Files.readString(file);
        check(saved.contains("businessId=shop-1"), "Preserve business details");
        check(saved.contains("taxRate=0.1400"), "Preserve decimal scale");
        check(HANDLER.loadSettings(file).getMaxCashierDiscount().equals(new BigDecimal("0.05")), "Exact rate");
        try {
            HANDLER.saveSettings(file, new StoreSettings());
            throw new AssertionError("Unconfigured settings accepted");
        } catch (IllegalArgumentException expected) {
            check(saved.equals(Files.readString(file)), "Failed save preserves earlier file");
        }
    }

    private static void reject(Path file, String contents) throws IOException {
        Files.writeString(file, contents);
        try {
            HANDLER.loadSettings(file);
            throw new AssertionError("Invalid settings accepted: " + contents);
        } catch (NoSuchFileException missing) {
            throw new AssertionError("Corruption reported as missing file", missing);
        } catch (IOException expected) {
            check(Files.readString(file).equals(contents), "Corrupt input must remain unchanged");
        }
    }

    private static void check(boolean valid, String description) {
        if (!valid) throw new AssertionError(description);
    }
}

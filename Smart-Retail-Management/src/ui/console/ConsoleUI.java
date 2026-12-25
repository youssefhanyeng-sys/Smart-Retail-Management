package ui.console;

import Setup.StoreSettings;
import missing_values.InputValidator;
import ui.StoreSetup;

import java.io.IOException;
import java.util.Locale;
import java.util.NoSuchElementException;

/** Console entry: first-run store settings, then the staff console on the saved store. */
public class ConsoleUI {
    public static void start(StoreSetup setup) throws IOException {
        try {
            if (setup.isFirstRun() && !configure(setup)) return;
            StoreSettings settings = setup.currentSettings();
            if (settings == null) {
                System.out.println("Existing snapshot has no store settings. Setup skipped to protect saved data.");
                return;
            }
            System.out.printf("Store loaded | %s | %s%n", settings.getCurrency(), StoreSetup.formatHours(settings));
        } catch (NoSuchElementException endOfInput) {
            System.out.println("Setup cancelled. Nothing saved.");
            return;
        }
        new StaffConsole(setup).run();
    }

    private static boolean configure(StoreSetup setup) throws IOException {
        System.out.println("First run | Store settings");
        while (yes("Configure store now? (y/n): ")) {
            try {
                StoreSettings settings = StoreSetup.parse(read("Currency code (e.g. EGP): "),
                        read("Opening time (24-hour, e.g. 8:00): "),
                        read("Closing time (24-hour, 24:00 = midnight): "),
                        read("Tax (%): "), read("Maximum cashier discount (%): "),
                        read("Expiry warning days: "), read("Receipt footer (optional): "),
                        yes("Enable loyalty? (y/n): "));
                if (!yes("Save settings? (y/n): ")) return false;
                setup.save(settings);
                System.out.println("Store settings saved.");
                return true;
            } catch (StoreSetup.InvalidSetting invalid) {
                System.out.println(invalid.getMessage() + " Nothing was saved; enter the settings again.");
            } catch (IllegalArgumentException invalid) {
                System.out.println("Invalid store settings. Nothing was saved; enter the settings again.");
            } catch (ArithmeticException invalid) {
                System.out.println("Invalid store settings. Nothing was saved; enter the settings again.");
            }
        }
        return false;
    }

    private static String read(String prompt) {
        return InputValidator.readLine(prompt).strip();
    }

    private static boolean yes(String prompt) {
        while (true) {
            switch (read(prompt).toLowerCase(Locale.ROOT)) {
                case "y":
                case "yes":
                    return true;
                case "n":
                case "no":
                    return false;
                default:
                    System.out.println("Enter y or n.");
                    break;
            }
        }
    }
}

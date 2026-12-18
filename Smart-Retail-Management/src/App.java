import authentication_and_security.StaffPasswordRecovery;
import customer_loyalty.CustomerManager;
import customer_loyalty.LoyaltyService;
import persistence.FileDataStore;
import persistence.StateCoordinator;
import ui.StoreSetup;
import ui.console.ConsoleUI;
import ui.console.DemoShop;
import ui.gui.MainFrame;
import ui.gui.StaffRecoveryDialog;
import util.IdGenerator;

import javax.swing.SwingUtilities;
import java.awt.GraphicsEnvironment;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;

public class App {
    public static void main(String[] args) {
        try {
            boolean guiDemo = args.length == 2 && args[0].equals("--gui") && args[1].equals("--demo");
            if (guiDemo || (args.length == 1 && args[0].equals("--demo"))) {
                if (guiDemo && GraphicsEnvironment.isHeadless())
                    throw new IllegalArgumentException("No display available. Use --demo.");
                runDemo(guiDemo);
                return;
            }
            String mode = args.length == 0 ? "--console" : args[0];
            if ((!mode.equals("--console") && !mode.equals("--gui") && !mode.equals("--staff-recovery"))
                    || (args.length > 1 && (args.length != 3 || !args[1].equals("--data-dir")
                    || args[2].isBlank()))) {
                throw new IllegalArgumentException("Usage: App [--console | --gui | --staff-recovery] [--data-dir PATH] or App [--gui] --demo");
            }
            if (mode.equals("--gui") && GraphicsEnvironment.isHeadless()) {
                throw new IllegalArgumentException("No display available. Use --console.");
            }
            Path directory = args.length == 3 ? Path.of(args[2]) : Path.of("data");
            if (mode.equals("--staff-recovery")) {
                if (GraphicsEnvironment.isHeadless()) {
                    throw new IllegalArgumentException("Staff recovery needs a graphical display.");
                }
                StateCoordinator state = new StateCoordinator(new FileDataStore(directory));
                SwingUtilities.invokeLater(() -> StaffRecoveryDialog.show(new StaffPasswordRecovery(state)));
                return;
            }
            loadApplication(directory, mode.equals("--gui"));
        } catch (IOException | UncheckedIOException failure) {
            System.err.println("Storage error: " + failure.getMessage());
            System.err.println("Check the data directory and verified backups before retrying.");
            System.exit(1);
        } catch (IllegalArgumentException invalid) {
            System.err.println(invalid.getMessage());
            System.exit(2);
        }
    }

    private static void loadApplication(Path directory, boolean gui) throws IOException {
        System.out.println("Smart Coffee | " + directory.toAbsolutePath().normalize());
        FileDataStore store = new FileDataStore(directory);
        StateCoordinator state = new StateCoordinator(store);
        // Even a version-zero snapshot can be a real, previously saved store.
        boolean firstRun = state.getCurrentState().getVersion() == 0 && !store.exists();
        StoreSetup setup = new StoreSetup(state, firstRun);
        if (gui) {
            var settings = setup.currentSettings();
            SwingUtilities.invokeLater(() -> new MainFrame(setup, settings).setVisible(true));
        } else {
            ConsoleUI.start(setup);
        }
    }

    private static void runDemo(boolean gui) {
        IdGenerator ids = new IdGenerator();
        CustomerManager customers = new CustomerManager(ids);
        var sample = customers.registerCustomer("Sample Customer", "01000000000", "sample@example.com");
        LoyaltyService loyalty = new LoyaltyService(customers, ids);
        loyalty.enrollCustomer(sample.getCustomerId());
        System.out.println("In-memory demo only. Sample phone: " + sample.getPhone());
        if (gui) {
            DemoShop shop = new DemoShop(ids, loyalty);
            SwingUtilities.invokeLater(() -> MainFrame.training(shop, customers, loyalty).setVisible(true));
        } else new ConsoleUI(customers, loyalty, ids).run();
    }
}

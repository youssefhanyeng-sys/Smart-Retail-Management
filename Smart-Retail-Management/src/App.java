import Setup.StoreSettings;
import authentication_and_security.StaffPasswordRecovery;
import persistence.FileDataStore;
import persistence.StateCoordinator;
import ui.StoreSetup;
import ui.console.ConsoleUI;
import ui.gui.MainFrame;
import ui.gui.StaffRecoveryDialog;

import java.awt.GraphicsEnvironment;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import javax.swing.SwingUtilities;

public class App {
    public static void main(String[] args) {
        try {
            // --demo runs the real store on its own folder, filled with sample data on first use,
            // so trying the app never touches the shop's real records.
            boolean demo = args.length == 2 && args[1].equals("--demo")
                    || args.length == 1 && args[0].equals("--demo");
            if (demo) {
                boolean gui = args[0].equals("--gui");
                if (args.length == 2 && !gui && !args[0].equals("--console"))
                    throw new IllegalArgumentException("Usage: App [--console | --gui] --demo");
                if (gui && GraphicsEnvironment.isHeadless())
                    throw new IllegalArgumentException("No display available. Use --demo.");
                Path directory = Path.of("demo-data");
                if (store.SampleData.seedIfEmpty(directory)) {
                    System.out.println("Sample shop created in " + directory.toAbsolutePath().normalize());
                }
                System.out.println(store.SampleData.SIGN_IN_HELP);
                loadApplication(directory, gui);
                return;
            }
            String mode = args.length == 0 ? "--console" : args[0];
            if ((!mode.equals("--console") && !mode.equals("--gui") && !mode.equals("--staff-recovery"))
                    || (args.length > 1 && (args.length != 3 || !args[1].equals("--data-dir")
                    || args[2].isBlank()))) {
                throw new IllegalArgumentException("Usage: App [--console | --gui | --staff-recovery] [--data-dir PATH] or App [--console | --gui] --demo");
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
                ui.gui.Theme.install();
                SwingUtilities.invokeLater(() -> StaffRecoveryDialog.show(new StaffPasswordRecovery(state)));
                return;
            }
            loadApplication(directory, mode.equals("--gui"));
        } catch (IOException failure) {
            System.err.println("Storage error: " + failure.getMessage());
            System.err.println("Check the data directory and verified backups before retrying.");
            System.exit(1);
        } catch (UncheckedIOException failure) {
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
            ui.gui.Theme.install();
            StoreSettings settings = setup.currentSettings();
            SwingUtilities.invokeLater(() -> ui.gui.SplashIntro.play(
                    () -> new MainFrame(setup, settings).setVisible(true)));
        } else {
            ConsoleUI.start(setup);
        }
    }
}

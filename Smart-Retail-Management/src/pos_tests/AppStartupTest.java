package pos_tests;

import persistence.AppState;
import persistence.FileDataStore;
import persistence.StateCoordinator;
import ui.StoreSetup;
import ui.gui.SetupScreen;
import javax.swing.*;
import java.util.concurrent.CountDownLatch;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.concurrent.TimeUnit;

/** Launch real JVMs so each run gets a fresh scanner and store. Compile App.java too. */
public class AppStartupTest {
    public static void main(String[] args) throws Exception {
        Path root = Files.createTempDirectory("coffee startup ");
        try {
            swingSetup(root.resolve("swing"));
            Path data = root.resolve("data");
            String setup = "y\nEGP\n08:00\n22:00\n14\n10\n5\nWelcome\ny\n";
            run(root, setup + "n\n", 0, "First run");
            run(root, "y\nEGP\n", 0, "cancelled");
            run(root, setup.replace("08:00", "26:00") + "n\n", 0, "24-hour");
            run(root, "0\n", 0, "Sample sign-ins", "--demo");
            if (!Files.exists(root.resolve("demo-data"))) throw new AssertionError("Demo data not created");
            if (Files.exists(data)) throw new AssertionError("Unexpected data before setup");
            run(root, setup + "y\n", 0, "settings saved");
            run(root, "", 0, "Store loaded", "--console", "--data-dir", data.toString());
            AppState saved = new FileDataStore(data).load();
            if (saved.getVersion() != 1 || saved.getCoffeeShop().getSettings()
                    .getTaxRate().compareTo(new BigDecimal("0.14")) != 0) throw new AssertionError();
            Path pointer = data.resolve("current_snapshot.properties");
            Files.writeString(pointer, "broken");
            run(root, setup + "y\n", 1, "Storage error");
            if (!Files.readString(pointer).equals("broken")) throw new AssertionError("Overwrote data");
            Path existing = root.resolve("existing");
            new FileDataStore(existing).save(new AppState());
            run(root, setup + "y\n", 0, "Setup skipped", "--console", "--data-dir", existing.toString());
            run(root, "", 2, "Usage", "--unknown");
            run(root, "", 2, "No display", "--gui");
            run(root, "", 2, "No display", "--gui", "--demo");
            run(root, "", 2, "Usage", "--gui", "--demo", "--data-dir", data.toString());
            System.out.println("App startup checks passed");
        } finally {
            try (var files = Files.walk(root)) {
                for (Path file : files.sorted(Comparator.reverseOrder()).toList()) Files.delete(file);
            }
        }
    }

    private static void swingSetup(Path data) throws Exception {
        FileDataStore store = new FileDataStore(data);
        StoreSetup setup = new StoreSetup(new StateCoordinator(store), true);
        CountDownLatch saved = new CountDownLatch(1);
        SwingUtilities.invokeAndWait(() -> {
            SetupScreen form = new SetupScreen(setup, saved::countDown);
            String[] fields = {"egp", "08:00", "22:00", "14", "10", "5", "Welcome", "", "", "", ""};
            int index = 0;
            for (var component : form.getComponents()) {
                if (component instanceof JTextField field) field.setText(fields[index++]);
                if (component instanceof JCheckBox box) box.setSelected(true);
                if (component instanceof JButton button) button.doClick();
            }
        });
        if (!saved.await(10, TimeUnit.SECONDS) || setup.isFirstRun()
                || !store.load().getCoffeeShop().getSettings().isLoyaltyEnabled()) {
            throw new AssertionError("Swing setup did not publish settings");
        }
    }

    static String run(Path root, String input, int code, String expected, String... args)
            throws Exception {
        String classes = Path.of(AppStartupTest.class.getProtectionDomain().getCodeSource()
                .getLocation().toURI()).toString();
        ProcessBuilder command = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin",
                "java").toString(), "-Djava.awt.headless=true", "-cp", classes, "App");
        command.command().addAll(java.util.List.of(args));
        Path log = root.resolve("console-output.txt");
        Process child = command.directory(root.toFile()).redirectErrorStream(true)
                .redirectOutput(log.toFile()).start();
        try {
            try (var pipe = child.getOutputStream()) {
                pipe.write(input.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            }
            if (!child.waitFor(15, TimeUnit.SECONDS)) throw new AssertionError("Startup timed out");
            String output = Files.readString(log);
            if (child.exitValue() != code || !output.contains(expected)) throw new AssertionError(output);
            return output;
        } finally {
            child.destroyForcibly();
        }
    }
}

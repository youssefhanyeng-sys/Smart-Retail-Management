package ui.gui;

import dining_table_session.TableManager;
import dining_table_session.TableManager.Availability;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.table.DefaultTableModel;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridLayout;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.prefs.Preferences;

public class TableManagementScreen extends ManagementScreen {
    private static final String CAMERA_APP_NAME = "Table-Camera.app";
    private static final String CAMERA_BUNDLE_ID = "com.smartcoffee.tablecamera";
    private static final String CAMERA_PATH_KEY = "tableCameraAppPath";
    private static final int MIN_CAMERA_BUILD = 3;

    private final TableManager tableManager;
    private final boolean cameraControls;
    private final JLabel count = new JLabel();
    private final JLabel feedStatus = new JLabel();
    private final DefaultTableModel model = new DefaultTableModel(new Object[]{"Table", "Camera status"}, 0) {
        @Override
        public boolean isCellEditable(int row, int column) {
            return false;
        }
    };
    private final Timer timer = new Timer(750, event -> refresh());
    private Availability displayed;

    public TableManagementScreen() {
        this(new TableManager());
    }

    public TableManagementScreen(TableManager tableManager) {
        this(tableManager, true);
    }

    TableManagementScreen(TableManager tableManager, boolean cameraControls) {
        this.tableManager = tableManager;
        this.cameraControls = cameraControls;
        setLayout(new BorderLayout(0, 12));
        setBorder(BorderFactory.createEmptyBorder(18, 18, 18, 18));
        setPreferredSize(new Dimension(530, 390));

        var heading = new JPanel(new GridLayout(0, 1, 0, 6));
        count.setFont(count.getFont().deriveFont(Font.BOLD, 23f));
        heading.add(count);
        heading.add(feedStatus);
        JButton openCamera = new JButton("Open Table Camera");
        openCamera.addActionListener(event -> openTableCamera());
        var buttonPanel = new JPanel();
        buttonPanel.add(openCamera);
        var header = new JPanel(new BorderLayout(12, 0));
        header.add(heading, BorderLayout.CENTER);
        // The camera helper is a macOS app bundle; other systems cannot open it.
        boolean mac = System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT).contains("mac");
        if (cameraControls && mac) header.add(buttonPanel, BorderLayout.EAST);
        add(header, BorderLayout.NORTH);

        JTable table = new JTable(model);
        table.setRowHeight(28);
        table.getTableHeader().setReorderingAllowed(false);
        add(new JScrollPane(table), BorderLayout.CENTER);
        addHierarchyListener(event -> {
            if ((event.getChangeFlags() & java.awt.event.HierarchyEvent.SHOWING_CHANGED) != 0) {
                if (isShowing()) {
                    refresh();
                    timer.start();
                } else timer.stop();
            }
        });
        refresh();
    }

    private void openTableCamera() {
        Preferences preferences = Preferences.userNodeForPackage(TableManagementScreen.class);
        Path home = Path.of(System.getProperty("user.home"));
        Path app = findCameraApp(home, Path.of(System.getProperty("user.dir")),
                preferences.get(CAMERA_PATH_KEY, ""));
        if (app == null) {
            JFileChooser chooser = new JFileChooser(home.resolve("Downloads").toFile());
            chooser.setDialogTitle("Select Table Camera 1.2 or newer");
            chooser.setFileSelectionMode(JFileChooser.FILES_AND_DIRECTORIES);
            if (chooser.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) {
                return;
            }
            app = chooser.getSelectedFile().toPath();
            if (!supportsJavaFeed(app)) {
                showCameraError("Select the extracted Table-Camera.app, version 1.2 or newer.");
                return;
            }
        }

        Path selectedApp = app.toAbsolutePath();
        try {
            Process process = new ProcessBuilder("/usr/bin/open", selectedApp.toString()).start();
            process.onExit().thenAccept(result -> SwingUtilities.invokeLater(() -> {
                if (result.exitValue() == 0) {
                    preferences.put(CAMERA_PATH_KEY, selectedApp.toString());
                } else {
                    showCameraError("macOS could not open Table Camera. Try opening the app in Finder.");
                }
            }));
        } catch (IOException e) {
            showCameraError("Table Camera could not be opened: " + e.getMessage());
        }
    }

    static Path findCameraApp(Path home, Path workingDirectory, String savedPath) {
        List<Path> candidates = new ArrayList<>();
        if (!savedPath.isBlank()) {
            candidates.add(Path.of(savedPath));
        }
        candidates.add(home.resolve("Applications").resolve(CAMERA_APP_NAME));
        candidates.add(Path.of("/Applications", CAMERA_APP_NAME));
        candidates.add(home.resolve("Desktop").resolve(CAMERA_APP_NAME));
        candidates.add(home.resolve("Downloads").resolve(CAMERA_APP_NAME));
        for (Path folder = workingDirectory.toAbsolutePath(); folder != null; folder = folder.getParent()) {
            candidates.add(folder.resolve("outputs").resolve(CAMERA_APP_NAME));
        }
        return candidates.stream().filter(TableManagementScreen::supportsJavaFeed).findFirst().orElse(null);
    }

    static boolean supportsJavaFeed(Path app) {
        if (!Files.isExecutable(app.resolve("Contents/MacOS/TableCamera"))) {
            return false;
        }
        try {
            Process plist = new ProcessBuilder("/usr/libexec/PlistBuddy",
                    "-c", "Print :CFBundleIdentifier", "-c", "Print :CFBundleVersion",
                    app.resolve("Contents/Info.plist").toString()).redirectErrorStream(true).start();
            List<String> fields;
            try (var output = plist.getInputStream()) {
                fields = new String(output.readAllBytes(), StandardCharsets.UTF_8).lines().toList();
            }
            return plist.waitFor() == 0 && fields.size() == 2 && CAMERA_BUNDLE_ID.equals(fields.get(0))
                    && Integer.parseInt(fields.get(1)) >= MIN_CAMERA_BUILD;
        } catch (IOException | NumberFormatException e) {
            return false;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private void showCameraError(String message) {
        JOptionPane.showMessageDialog(this, message, "Open Table Camera", JOptionPane.WARNING_MESSAGE);
    }

    @Override
    public void removeNotify() {
        timer.stop();
        super.removeNotify();
    }

    void refresh() {
        Availability current = tableManager.getAvailability();
        if (current.equals(displayed)) {
            return;
        }
        displayed = current;
        count.setText(current.live()
                ? current.availableCount() + " of " + current.tables().size() + " tables available"
                : "Availability unknown");
        feedStatus.setText(current.live()
                ? "Live camera status"
                : cameraControls ? "Open Table Camera and click Start monitoring."
                : "The live feed is unavailable. Please ask a staff member.");

        model.setRowCount(0);
        current.tables().forEach((number, status) -> model.addRow(new Object[]{
                "Table " + number,
                switch (status) {
                    case AVAILABLE -> "Available";
                    case OCCUPIED -> "Occupied";
                    case CHECKING -> "Checking";
                }
        }));
    }

    public static void showWindow() {
        SwingUtilities.invokeLater(() -> {
            JFrame window = new JFrame("Smart Coffee · Table availability");
            window.setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
            window.setContentPane(new TableManagementScreen());
            window.pack();
            window.setLocationByPlatform(true);
            window.setVisible(true);
        });
    }

    public static void main(String[] args) {
        showWindow();
    }
}

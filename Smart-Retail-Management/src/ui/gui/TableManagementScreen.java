package ui.gui;

import dining_table_session.TableManager.Availability;
import dining_table_session.TableManager;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridLayout;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.prefs.Preferences;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.table.DefaultTableModel;

public class TableManagementScreen extends ManagementScreen {
    private static final String CAMERA_APP_NAME = "Table-Camera.app";
    private static final String CAMERA_BUNDLE_ID = "com.smartcoffee.tablecamera";
    private static final String CAMERA_PATH_KEY = "tableCameraAppPath";
    private static final int MIN_CAMERA_BUILD = 3;

    private final TableManager tableManager;
    private final boolean cameraControls;
    private final JLabel count = new JLabel();
    private final JLabel feedStatus = new JLabel();
    private final Animations.PulsingDot statusDot = new Animations.PulsingDot(Theme.SUCCESS);
    private final JPanel summaryPills = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.LEFT, 8, 0));
    private final JPanel floorGrid = new JPanel(new GridLayout(0, 3, 14, 14));
    private final java.util.Map<Integer, TableManager.CameraStatus> manualTables = new java.util.TreeMap<>();
    private final JButton modeToggle = Theme.secondaryButton("Use live camera");
    private boolean manualMode = true;
    private long lastSelfWriteMs = 0L;
    private final DefaultTableModel model = new DefaultTableModel(new Object[]{"Table", "Camera status"}, 0) {
        @Override
        public boolean isCellEditable(int row, int column) {
            return false;
        }
    };
    private final Timer timer = new Timer(1500, event -> refresh());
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
        for (int i = 1; i <= 6; i++) manualTables.put(i, TableManager.CameraStatus.AVAILABLE);

        setOpaque(false);
        setLayout(new BorderLayout(0, 14));
        setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 0));
        setPreferredSize(new Dimension(560, 420));

        JPanel heading = new JPanel(new GridLayout(0, 1, 0, 5));
        heading.setOpaque(false);
        count.setFont(Theme.font(java.awt.Font.BOLD, 21f));
        count.setForeground(Theme.INK);
        heading.add(count);
        JPanel statusRow = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.LEFT, 6, 0));
        statusRow.setOpaque(false);
        statusRow.add(statusDot);
        feedStatus.setFont(Theme.font(java.awt.Font.PLAIN, 12.5f));
        feedStatus.setForeground(Theme.MUTED);
        statusRow.add(feedStatus);
        heading.add(statusRow);
        summaryPills.setOpaque(false);
        heading.add(summaryPills);

        JPanel buttonPanel = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.RIGHT, 8, 0));
        buttonPanel.setOpaque(false);
        JButton addTable = Theme.secondaryButton("Add table");
        addTable.setIcon(Icons.of(Icons.Glyph.PLUS, 14, Theme.INK));
        addTable.setIconTextGap(6);
        addTable.addActionListener(e -> addTable());
        JButton removeTable = Theme.secondaryButton("Remove");
        removeTable.setIcon(Icons.of(Icons.Glyph.MINUS, 14, Theme.INK));
        removeTable.setIconTextGap(6);
        removeTable.addActionListener(e -> removeTable());
        buttonPanel.add(removeTable);
        buttonPanel.add(addTable);
        modeToggle.setIcon(Icons.of(Icons.Glyph.REFRESH, 14, Theme.INK));
        modeToggle.setIconTextGap(6);
        modeToggle.addActionListener(e -> {
            manualMode = !manualMode;
            displayed = null;
            refresh();
        });
        buttonPanel.add(modeToggle);

        // The camera helper is a macOS app bundle; other systems cannot open it.
        boolean mac = System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT).contains("mac");
        if (cameraControls && mac) {
            JButton openCamera = Theme.primaryButton("Open Table Camera");
            openCamera.addActionListener(event -> openTableCamera());
            buttonPanel.add(openCamera);
        }

        JPanel header = Theme.card(new BorderLayout(12, 0), 18, 22);
        header.add(heading, BorderLayout.CENTER);
        header.add(buttonPanel, BorderLayout.EAST);
        add(header, BorderLayout.NORTH);

        floorGrid.setOpaque(false);
        JPanel gridWrap = new JPanel(new BorderLayout());
        gridWrap.setOpaque(false);
        gridWrap.add(floorGrid, BorderLayout.NORTH);
        JScrollPane scroll = new JScrollPane(gridWrap);
        scroll.setBorder(null);
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        scroll.getVerticalScrollBar().setUnitIncrement(18);
        add(scroll, BorderLayout.CENTER);

        JLabel hint = Theme.muted("Click any table card to toggle status: Available → Occupied → Checking. Syncs with Joe's table-availability.tsv protocol.", 12f);
        hint.setBorder(BorderFactory.createEmptyBorder(2, 4, 0, 4));
        add(hint, BorderLayout.SOUTH);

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

    private void addTable() {
        int next = manualTables.isEmpty() ? 1 : ((java.util.TreeMap<Integer, TableManager.CameraStatus>) manualTables).lastKey() + 1;
        manualTables.put(next, TableManager.CameraStatus.AVAILABLE);
        manualMode = true;
        persistManualSnapshot();
        displayed = null;
        refresh();
    }

    private void removeTable() {
        if (manualTables.size() <= 1) return;
        int last = ((java.util.TreeMap<Integer, TableManager.CameraStatus>) manualTables).lastKey();
        manualTables.remove(last);
        manualMode = true;
        persistManualSnapshot();
        displayed = null;
        refresh();
    }

    private void cycleTable(int tableNumber) {
        manualMode = true;
        TableManager.CameraStatus current = manualTables.getOrDefault(tableNumber, TableManager.CameraStatus.AVAILABLE);
        TableManager.CameraStatus next;
        switch (current) {
            case AVAILABLE:
                next = TableManager.CameraStatus.OCCUPIED;
                break;
            case OCCUPIED:
                next = TableManager.CameraStatus.CHECKING;
                break;
            case CHECKING:
                next = TableManager.CameraStatus.AVAILABLE;
                break;
            default:
                throw new IllegalStateException("Unexpected value: " + (current));
        }
        manualTables.put(tableNumber, next);
        persistManualSnapshot();
        displayed = null;
        refresh();
    }

    private void persistManualSnapshot() {
        try {
            lastSelfWriteMs = System.currentTimeMillis();
            tableManager.writeAvailability(manualTables, true);
        } catch (IOException ignored) {
            // Keep UI interactive even if the snapshot directory is read-only.
        }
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
        for (Path path : candidates) {
            if (TableManagementScreen.supportsJavaFeed(path)) {
                return path;
            }
        }
        return null;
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
            InputStream output = plist.getInputStream();
            try {
                fields = new String(output.readAllBytes(), StandardCharsets.UTF_8).lines().toList();
            } finally {
                output.close();
            }
            return plist.waitFor() == 0 && fields.size() == 2 && CAMERA_BUNDLE_ID.equals(fields.get(0))
                    && Integer.parseInt(fields.get(1)) >= MIN_CAMERA_BUILD;
        } catch (IOException e) {
            return false;
        } catch (NumberFormatException e) {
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
        Availability external = tableManager.getAvailability();
        boolean freshExternal = external.isLive() && !external.getTables().isEmpty();
        // Auto-switch to live camera mode when an external process writes a fresh snapshot
        if (freshExternal && manualMode && (System.currentTimeMillis() - lastSelfWriteMs > 3_500)) {
            manualMode = false;
        }
        boolean showLiveCamera = freshExternal && !manualMode;
        Availability current;
        if (showLiveCamera) {
            current = external;
            manualTables.clear();
            manualTables.putAll(external.getTables());
        } else {
            current = new Availability(manualTables, true);
        }
        modeToggle.setText(showLiveCamera ? "Switch to manual" : "Use live camera");
        if (current.equals(displayed) && !showLiveCamera) {
            return;
        }
        displayed = current;

        long available = current.availableCount();
        long occupied = 0;
        for (TableManager.CameraStatus cameraStatus : current.getTables().values()) {
            if (cameraStatus == TableManager.CameraStatus.OCCUPIED) {
                occupied++;
            }
        }
        long checking = 0;
        for (TableManager.CameraStatus cameraStatus : current.getTables().values()) {
            if (cameraStatus == TableManager.CameraStatus.CHECKING) {
                checking++;
            }
        }

        count.setText(available + " of " + current.getTables().size() + " tables available");
        feedStatus.setText(showLiveCamera
                ? "Live camera active  ·  " + tableManager.getCameraFile().getFileName()
                : "Manual floor control  ·  Synced to table-availability.tsv");
        statusDot.setColor(showLiveCamera ? Theme.SUCCESS : (available > 0 ? Theme.SUCCESS : Theme.WARNING));

        summaryPills.removeAll();
        summaryPills.add(Theme.pill(available + " Available", Theme.SUCCESS, Theme.SUCCESS_BG));
        summaryPills.add(Theme.pill(occupied + " Occupied", Theme.DANGER, Theme.DANGER_BG));
        if (checking > 0) summaryPills.add(Theme.pill(checking + " Checking", Theme.MUTED, Theme.SURFACE_ALT));
        summaryPills.revalidate();
        summaryPills.repaint();

        model.setRowCount(0);
        floorGrid.removeAll();
        for (Map.Entry<Integer, TableManager.CameraStatus> entry : current.getTables().entrySet()) {
            int number = entry.getKey();
            String labelText;
            Color textColor;
            Color background;
            Color hoverColor;
            switch (entry.getValue()) {
                case AVAILABLE:
                    labelText = "Available";
                    textColor = Theme.SUCCESS;
                    background = Theme.SUCCESS_BG;
                    hoverColor = new Color(240, 250, 244);
                    break;
                case OCCUPIED:
                    labelText = "Occupied";
                    textColor = Theme.DANGER;
                    background = Theme.DANGER_BG;
                    hoverColor = new Color(254, 244, 243);
                    break;
                default:
                    labelText = "Checking";
                    textColor = Theme.MUTED;
                    background = Theme.SURFACE_ALT;
                    hoverColor = Theme.GOLD_SOFT;
                    break;
            }
            model.addRow(new Object[]{"Table " + number, labelText});
            JPanel card = Theme.card(new BorderLayout(0, 12), 20, 22);
            JPanel top = new JPanel(new BorderLayout());
            top.setOpaque(false);
            top.add(Theme.heading("Table " + number, 17.5f, Theme.INK), BorderLayout.WEST);
            top.add(new JLabel(Icons.of(Icons.Glyph.TABLES, 18, textColor)), BorderLayout.EAST);
            card.add(top, BorderLayout.NORTH);

            JPanel badgeRow = new JPanel(new BorderLayout());
            badgeRow.setOpaque(false);
            JPanel pillWrap = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.LEFT, 0, 0));
            pillWrap.setOpaque(false);
            pillWrap.add(Theme.pill(labelText, textColor, background));
            badgeRow.add(pillWrap, BorderLayout.WEST);
            badgeRow.add(Theme.muted("Tap to switch", 11f), BorderLayout.EAST);
            card.add(badgeRow, BorderLayout.CENTER);

            Animations.installCardHover(card, Theme.SURFACE, hoverColor, () -> cycleTable(number));
            floorGrid.add(card);
        }
        floorGrid.revalidate();
        floorGrid.repaint();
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

package ui.gui;

import reporting.training.TrainingReports;

import javax.swing.*;
import java.awt.*;
import java.nio.file.*;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

public class ReportsScreenTest {
    private static ReportsScreen screen;

    public static void main(String[] args) throws Exception {
        Path dir = Files.createTempDirectory("report-screen-");
        Path csv = dir.resolve("training.csv");
        try {
            SwingUtilities.invokeAndWait(() -> {
                var controller = ScreenController.training(error -> { throw new AssertionError(error); });
                screen = new ReportsScreen(new TrainingReports(List::of, controller::allows));
                controller.register(ScreenController.Screen.REPORTS, screen::displayFinancialReport);
                controller.navigateTo("Reports");
                var controls = (JPanel) screen.getComponent(0);
                var from = (JTextField) controls.getComponent(1);
                var to = (JTextField) controls.getComponent(3);
                var apply = (JButton) controls.getComponent(4);
                var today = (JButton) controls.getComponent(5);
                var export = (JButton) controls.getComponent(6);
                assert export.isEnabled();
                from.setText("2026-02-29");
                assert !export.isEnabled();
                apply.doClick(0);
                assert status().contains("YYYY-MM-DD");
                from.setText("2026-03-01");
                to.setText("2026-02-28");
                from.postActionEvent();
                assert status().contains("on or before");
                today.doClick(0);
                assert export.isEnabled() && from.getText().equals(to.getText());
                screen.exportTo(csv);
                assert screen.isBusy() && !export.isEnabled();
                screen.exportTo(dir.resolve("duplicate.csv"));
            });
            awaitExport();
            assert Files.readString(csv).contains("Summary,,,Orders,0");
            assert !Files.exists(dir.resolve("duplicate.csv"));
            SwingUtilities.invokeAndWait(() -> screen.exportTo(csv));
            awaitExport();
            SwingUtilities.invokeAndWait(() -> {
                assert status().contains("already exists");
                var access = new AtomicBoolean(true);
                screen = new ReportsScreen(new TrainingReports(List::of, p -> access.get()));
                screen.displayFinancialReport();
                access.set(false);
                screen.exportTo(csv);
                assert !screen.isBusy() && status().contains("denied");
                assert ((Container) screen.getComponent(1)).getComponentCount() == 0;
            });
        } finally {
            Files.deleteIfExists(csv);
            Files.delete(dir);
        }
        System.out.println("Reports screen passed");
    }

    private static String status() { return ((JLabel) screen.getComponent(2)).getText(); }

    private static void awaitExport() throws Exception {
        AtomicBoolean busy = new AtomicBoolean(true);
        for (int i = 0; i < 250; i++) {
            SwingUtilities.invokeAndWait(() -> busy.set(screen.isBusy()));
            if (!busy.get()) return;
            Thread.sleep(20);
        }
        throw new AssertionError("Export timed out");
    }
}

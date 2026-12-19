package ui.gui;

import javax.swing.UIManager;
import java.util.Map;

/**
 * The modern look. FlatLaf (lib/flatlaf-3.8.jar) is loaded by name, so the console, the
 * tests and a run without the jar keep working: they fall back to the system look.
 */
public final class Theme {
    /** The shop's dark green (MainFrame INK) for buttons, focus rings and selections. */
    static final String ACCENT = "#183731";

    private Theme() { }

    /** Call once, before the first window is built. Returns true when FlatLaf is in use. */
    public static boolean install() {
        try {
            Class<?> flat = Class.forName("com.formdev.flatlaf.FlatLaf");
            flat.getMethod("setGlobalExtraDefaults", Map.class).invoke(null, Map.of("@accentColor", ACCENT));
            UIManager.setLookAndFeel("com.formdev.flatlaf.FlatLightLaf");
            UIManager.put("Button.arc", 10);
            UIManager.put("Component.arc", 10);
            UIManager.put("TextComponent.arc", 8);
            UIManager.put("ScrollBar.showButtons", false);
            UIManager.put("Table.showHorizontalLines", true);
            UIManager.put("TabbedPane.showTabSeparators", true);
            return true;
        } catch (ReflectiveOperationException | LinkageError | javax.swing.UnsupportedLookAndFeelException missing) {
            try {
                UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
            } catch (ReflectiveOperationException | javax.swing.UnsupportedLookAndFeelException ignored) {
                // Keep Swing's default look.
            }
            return false;
        }
    }
}

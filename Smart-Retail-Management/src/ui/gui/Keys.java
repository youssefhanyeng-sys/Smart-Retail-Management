package ui.gui;

import javax.swing.*;
import java.awt.event.KeyEvent;

/** Keyboard habits shared by the till's dialogs. */
final class Keys {
    private Keys() { }

    /** Escape closes the dialog without doing anything, like its Cancel button. */
    static void closeOnEscape(JDialog dialog) {
        JRootPane root = dialog.getRootPane();
        root.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW)
                .put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "close-dialog");
        root.getActionMap().put("close-dialog", new AbstractAction() {
            @Override public void actionPerformed(java.awt.event.ActionEvent event) { dialog.dispose(); }
        });
    }
}

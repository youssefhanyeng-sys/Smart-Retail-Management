package ui.gui;

import Setup.StoreSettings;

/** Told when the first store settings are saved. */
public interface SettingsListener {
    void settingsSaved(StoreSettings settings);
}

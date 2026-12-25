package ui.gui;

import Setup.StoreSettings;

/** Gives a screen the store settings as they are now. */
public interface SettingsSource {
    StoreSettings get();
}

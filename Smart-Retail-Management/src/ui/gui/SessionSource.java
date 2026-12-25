package ui.gui;

import store.StaffSession;

/** Gives a screen the employee who is signed in now. */
public interface SessionSource {
    StaffSession get();
}

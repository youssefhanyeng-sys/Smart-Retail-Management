package ui.gui;

/** Asks a yes or no question. Returns true for yes. */
public interface ConfirmQuestion {
    boolean ask(String question);
}

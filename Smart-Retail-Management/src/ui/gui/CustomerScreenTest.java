package ui.gui;

import authentication_and_security.Permission;
import customer_loyalty.CustomerManager;
import customer_loyalty.LoyaltyService;
import ui.console.DemoShop;
import util.IdGenerator;

import javax.swing.*;
import java.awt.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

public final class CustomerScreenTest {
    public static void main(String[] args) throws Exception {
        SwingUtilities.invokeAndWait(CustomerScreenTest::accessChanges);
        System.out.println("Customer access checks passed");
    }

    private static void accessChanges() {
        var ids = new IdGenerator();
        var customers = new CustomerManager(ids);
        var loyalty = new LoyaltyService(customers, ids);
        var shop = new DemoShop(ids, loyalty);
        var allowed = new AtomicBoolean(false);
        var selections = new AtomicInteger();
        var session = new ScreenController.Session() {
            public boolean signedIn() { return true; }
            public boolean allows(Permission p) { return allowed.get() && p == Permission.PROCESS_SALE; }
            public void logout() { allowed.set(false); }
        };
        var controller = new ScreenController(false, true, session, message -> {});
        var screen = new CustomerScreen(customers, loyalty, shop, controller, id -> selections.incrementAndGet());
        controller.register(ScreenController.Screen.HOME, () -> {});
        controller.register(ScreenController.Screen.POS, () -> {});
        controller.register(ScreenController.Screen.CUSTOMERS, screen::refresh);
        controller.start();
        controller.navigateTo("customers");
        check(controller.currentScreen() == ScreenController.Screen.HOME, "Denied access");
        allowed.set(true);
        controller.navigateTo("customers");
        JButton use = button(screen, "Use for order");
        check(!use.isEnabled(), "Empty directory");
        var customer = customers.saveProfile(null, "Taylor", "01000000000", "sample@example.com");
        controller.refreshCurrentScreen();
        check(use.isEnabled(), "Registration refresh");
        button(screen, "Use guest").doClick(0);
        check(selections.get() == 1, "Guest order");
        allowed.set(false);
        button(screen, "Enroll in loyalty").doClick(0);
        check(loyalty.findAccount(1) == null && controller.currentScreen() == ScreenController.Screen.HOME,
                "Revoked enrollment");
        allowed.set(true);
        controller.navigateTo("customers");
        customer.deactivate();
        use.doClick(0);
        check(selections.get() == 1 && !use.isEnabled(), "Inactive profile selected");
        controller.close();
    }

    private static JButton button(Container root, String text) {
        for (Component child : root.getComponents()) {
            if (child instanceof JButton b && text.equals(b.getText())) return b;
            if (child instanceof Container nested) {
                JButton result = button(nested, text);
                if (result != null) return result;
            }
        }
        return null;
    }

    private static void check(boolean valid, String message) {
        if (!valid) throw new AssertionError(message);
    }
}

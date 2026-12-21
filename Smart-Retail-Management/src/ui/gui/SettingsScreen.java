package ui.gui;

import Setup.StoreSettings;
import store.BackOffice;
import store.BackOffice.ShopDetails;
import store.StaffSession;
import ui.StoreSetup;

import javax.swing.*;
import java.awt.*;
import java.math.BigDecimal;
import java.util.function.Supplier;

/** The shop's name and contact details, printed on every new receipt. The owner edits them. */
public class SettingsScreen extends BackOfficeScreen {
    private final BackOffice office;
    private final Supplier<StaffSession> session;
    private final Supplier<StoreSettings> settings;
    final JTextField shopName = new JTextField(22);
    final JTextField address = new JTextField(22);
    final JTextField phone = new JTextField(22);
    final JTextField email = new JTextField(22);
    private final JLabel rules = new JLabel();
    final JTextField pointValue = new JTextField(8);
    private final JLabel pointNote = new JLabel(" ");

    SettingsScreen(BackOffice office, Supplier<StaffSession> session, Supplier<StoreSettings> settings) {
        this.office = office;
        this.session = session;
        this.settings = settings;
        JPanel details = section("Shop details");
        details.add(form("Shop name", shopName, "Address", address, "Phone", phone, "Email", email),
                BorderLayout.CENTER);
        JPanel south = new JPanel(new BorderLayout(0, 10));
        south.setOpaque(false);
        south.add(button("Save shop details", this::saveDetails), BorderLayout.NORTH);
        south.add(rules, BorderLayout.CENTER);
        details.add(south, BorderLayout.SOUTH);
        JPanel holder = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        holder.setOpaque(false);
        details.setPreferredSize(new Dimension(520, 330));
        holder.add(details);
        JPanel points = section("Loyalty points");
        points.add(form("One point is worth", pointValue), BorderLayout.CENTER);
        JPanel pointFoot = new JPanel(new BorderLayout(0, 8));
        pointFoot.setOpaque(false);
        pointFoot.add(button("Save point value", this::savePointValue), BorderLayout.NORTH);
        pointFoot.add(pointNote, BorderLayout.CENTER);
        points.add(pointFoot, BorderLayout.SOUTH);
        points.setPreferredSize(new Dimension(340, 230));
        holder.add(Box.createHorizontalStrut(16));
        holder.add(points);
        add(holder, BorderLayout.CENTER);
    }

    @Override
    public void refresh() {
        ShopDetails current = office.shopDetails(session.get());
        shopName.setText(current.name());
        address.setText(current.address());
        phone.setText(current.phone());
        email.setText(current.email());
        StoreSettings rule = settings.get();
        rules.setText("<html><div style='width:440px'>Receipts show these details. Store rules from setup: " + rule.getCurrency() + ", open "
                + StoreSetup.formatHours(rule) + ", tax " + percent(rule.getTaxRate()) + ".</div></html>");
        BigDecimal value = office.pointValue(session.get());
        pointValue.setText(value == null ? "0.00" : Money.money(value));
        pointNote.setText("<html><div style='width:280px'>Customers earn 1 point for every 10 "
                + rule.getCurrency() + " spent and can pay with them at the till. "
                + (value == null ? "Points cannot be spent now; enter a value to turn this on."
                : "100 points take " + Money.money(value.multiply(BigDecimal.valueOf(100))) + " " + rule.getCurrency()
                + " off an order.") + " 0 stops spending.</div></html>");
        if (current.name().isEmpty()) report("Add the shop's details so receipts show your name and address.", false);
    }

    private static String percent(BigDecimal fraction) {
        return fraction.movePointRight(2).stripTrailingZeros().toPlainString() + "%";
    }

    void savePointValue() {
        save("Point value saved. The till uses it from the next sale.",
                () -> office.setPointValue(session.get(), Money.parse(pointValue.getText())));
    }

    private void saveDetails() {
        save("Shop details saved. New receipts use them.", () -> office.saveShopDetails(session.get(),
                new ShopDetails(shopName.getText(), address.getText(), phone.getText(), email.getText())));
    }
}

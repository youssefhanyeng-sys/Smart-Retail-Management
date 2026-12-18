package ui.gui;

import Setup.StoreSettings;
import customer_loyalty.CustomerManager;
import customer_loyalty.LoyaltyService;
import ui.console.DemoShop;
import receipt.ReceiptService;
import dining_table_session.TableManager;
import ui.StoreSetup;
import ui.gui.ScreenController.Screen;
import authentication_and_security.Permission;
import business_errors.BusinessException;
import kitchen.KitchenService.PreparationTicket;
import order.OrderStatus;
import store.BackOffice;
import store.LiveStore;
import store.StaffSession;
import java.io.IOException;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.EnumMap;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.function.Predicate;

public final class MainFrame extends JFrame {
    private static final Color INK = new Color(24, 55, 49);
    private static final Color PAPER = new Color(248, 246, 239);
    private static final Color ACCENT = new Color(226, 184, 123);
    private final CardLayout layout = new CardLayout();
    private final JPanel cards = new JPanel(layout);
    private final EnumMap<Screen, JButton> links = new EnumMap<>(Screen.class);
    private final JLabel heading = label("", 25, INK);
    private final JLabel status = new JLabel(" ");
    private final JLabel hours = label("", 21, INK);
    private final JLabel welcome = new JLabel();
    private final JTextField query = new JTextField(22);
    private final JList<String> menu = new JList<>();
    private final StoreSetup setup;
    private final ScreenController controller;
    private final SetupScreen form;
    private final TableManagementScreen tables;
    private final POSScreen pos;
    private final CustomerScreen customerScreen;
    private final ReceiptScreen receipts;
    private final ReportsScreen reports;
    private final DemoShop trainingShop;
    private final Predicate<String> confirmExit;
    private StoreSettings settings;
    private SwingWorker<List<String>, Void> menuLoad;
    // The saved store and the employee signed in at this window. Null in training.
    private final LiveStore live;
    private final StaffHolder staff = new StaffHolder();
    private final JButton signOut = button("Sign out", this::signOut);
    private final JButton firstOwner = new JButton("Create the owner account");
    private LivePOSScreen till;

    /** Login runs on a worker thread, so the signed-in employee is published safely. */
    private static final class StaffHolder implements ScreenController.Session {
        private volatile StaffSession current;
        public boolean signedIn() { return current != null; }
        public boolean allows(Permission permission) {
            StaffSession session = current;
            return session != null && session.allows(permission);
        }
        public void logout() { current = null; }
        StaffSession get() {
            StaffSession session = current;
            if (session == null) throw new SecurityException("Sign in first.");
            return session;
        }
    }

    public MainFrame(StoreSetup setup, StoreSettings settings) {
        this(setup, settings, null);
    }

    MainFrame(StoreSetup setup, StoreSettings settings, Predicate<String> confirmExit) {
        this(setup, settings, confirmExit, null, null, null);
    }

    public static MainFrame training(DemoShop shop, CustomerManager customers, LoyaltyService loyalty) {
        return new MainFrame(null, null, null, shop, customers, loyalty);
    }

    private MainFrame(StoreSetup setup, StoreSettings settings, Predicate<String> confirmExit,
                      DemoShop trainingShop, CustomerManager customers, LoyaltyService loyalty) {
        super(trainingShop == null ? "Smart Coffee" : "Smart Coffee • Training only");
        if (!SwingUtilities.isEventDispatchThread())
            throw new IllegalStateException("Create MainFrame on the Swing event dispatch thread");
        this.setup = setup;
        this.confirmExit = confirmExit != null ? confirmExit : prompt ->
                JOptionPane.showConfirmDialog(this, prompt, "Smart Coffee", JOptionPane.YES_NO_OPTION,
                        JOptionPane.QUESTION_MESSAGE) == JOptionPane.YES_OPTION;
        this.settings = settings;
        this.trainingShop = trainingShop;
        boolean firstRun = setup != null && setup.isFirstRun();
        live = trainingShop == null && setup != null ? setup.liveStore() : null;
        controller = trainingShop == null
                ? new ScreenController(firstRun, settings != null,
                        live == null ? ScreenController.Session.GUEST : staff, status::setText)
                : ScreenController.training(status::setText);
        pos = trainingShop == null ? null : new POSScreen(trainingShop, customers, controller);
        reports = trainingShop == null ? null : new ReportsScreen(trainingShop.reports(controller::allows));
        customerScreen = trainingShop == null ? null
                : new CustomerScreen(customers, loyalty, trainingShop, controller, pos::selectCustomer);
        receipts = trainingShop == null ? null
                : new ReceiptScreen(trainingShop::receipts, new ReceiptService(), controller);
        form = firstRun ? new SetupScreen(setup, saved -> {
            this.settings = saved;
            controller.setupSaved();
        }) : null;
        tables = pos == null ? new TableManagementScreen(new TableManager(), false) : null;
        initializeWindow();
    }

    private void initializeWindow() {
        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
        addWindowListener(new WindowAdapter() {
            public void windowClosing(WindowEvent event) { closeApplication(); }
        });
        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(PAPER);
        setContentPane(root);
        JPanel body = new JPanel(new BorderLayout(0, 16));
        body.setOpaque(false);
        body.setBorder(new EmptyBorder(26, 26, 16, 26));
        body.add(heading, BorderLayout.NORTH);
        body.add(cards, BorderLayout.CENTER);
        status.setForeground(INK);
        status.putClientProperty("html.disable", true);
        body.add(status, BorderLayout.SOUTH);
        root.add(body, BorderLayout.CENTER);

        JPanel rail = new JPanel(new BorderLayout(0, 30));
        rail.setBackground(INK);
        rail.setBorder(new EmptyBorder(28, 18, 20, 18));
        rail.add(label("Smart Coffee", 21, ACCENT), BorderLayout.NORTH);
        // GridBagLayout leaves no gap for links hidden from the signed-in role.
        JPanel actions = new JPanel(new GridBagLayout());
        actions.setOpaque(false);
        JPanel top = new JPanel(new BorderLayout());
        top.setOpaque(false);
        top.add(actions, BorderLayout.NORTH);
        rail.add(top, BorderLayout.CENTER);
        JPanel bottom = new JPanel(new GridLayout(0, 1, 0, 9));
        bottom.setOpaque(false);
        signOut.setVisible(false);
        bottom.add(signOut);
        bottom.add(button("Exit", this::closeApplication));
        rail.add(bottom, BorderLayout.SOUTH);
        root.add(rail, BorderLayout.WEST);

        if (form != null) register(actions, Screen.SETUP, "Store setup", form, () -> {});
        register(actions, Screen.HOME, "Home", homePanel(), this::updateHome);
        if (pos == null) {
            register(actions, Screen.MENU, "Menu", menuPanel(), this::loadMenu);
            register(actions, Screen.TABLES, "Tables", tables, tables::refresh);
            if (live != null) registerStaffScreens(actions);
        } else {
            register(actions, Screen.POS, "Training POS", pos, pos::refresh);
            var returns = new ReturnManagementScreen(trainingShop, controller);
            var orders = new OrderManagementScreen(controller, pos::orderHistory, pos::cancelDraft,
                    receipts::openReceipt, returns::openReceipt);
            register(actions, Screen.ORDERS, "Orders", orders, orders::displayRecords);
            register(actions, Screen.CUSTOMERS, "Customers", customerScreen, customerScreen::refresh);
            register(actions, Screen.RECEIPTS, "Receipts", receipts, receipts::refresh);
            register(actions, Screen.RETURNS, "Returns", returns, returns::displayRecords);
            KitchenScreen kitchen = new KitchenScreen(trainingShop, controller);
            register(actions, Screen.KITCHEN, "Kitchen", kitchen, kitchen::refresh);
            register(actions, Screen.REPORTS, "Reports", reports, reports::displayFinancialReport);
        }
        controller.start();
        if (pos != null) showScreen("pos");
        setMinimumSize(pos == null ? new Dimension(820, 530) : new Dimension(990, 650));
        pack();
        setSize(Math.max(940, getWidth()), Math.max(600, getHeight()));
        setLocationRelativeTo(null);
    }

    /** Sign-in, the till, the kitchen queue and refunds, all on the saved store. */
    private void registerStaffScreens(JPanel actions) {
        firstOwner.addActionListener(event -> createOwner());
        LoginScreen login = new LoginScreen(new LoginScreen.Authenticator() {
            public String login(String username, char[] password) {
                StaffSession session = live.login(username, password);
                staff.current = session;
                return session.getRole();
            }
            public void logout() { staff.logout(); }
        }, controller, firstOwner);
        register(actions, Screen.LOGIN, "Staff sign in", login, () -> {
            login.clearFields();
            firstOwner.setVisible(!live.hasStaff());
        });
        till = new LivePOSScreen(live, staff::get, controller);
        register(actions, Screen.POS, "Till", till, till::refresh);
        KitchenScreen kitchen = new KitchenScreen(new KitchenScreen.Board() {
            public List<PreparationTicket> preparationBoard() { return live.kitchenBoard(staff.get()); }
            public OrderStatus advance(int ticketId, OrderStatus shown) {
                try {
                    return live.advanceTicket(staff.get(), ticketId, shown);
                } catch (IOException failure) {
                    throw new IllegalStateException("Could not save. Check the data folder.");
                }
            }
        }, "Live queue", controller);
        register(actions, Screen.KITCHEN, "Kitchen", kitchen, kitchen::refresh);
        LiveRefundScreen refunds = new LiveRefundScreen(live, staff::get, controller);
        register(actions, Screen.RETURNS, "Refunds", refunds, refunds::refresh);

        BackOffice office = live.backOffice();
        registerManagement(actions, Screen.PRODUCTS, "Menu setup",
                new ProductManagementScreen(office, staff::get, () -> settings.getCurrency()));
        registerManagement(actions, Screen.INVENTORY, "Stock", new InventoryManagementScreen(office, staff::get));
        registerManagement(actions, Screen.EMPLOYEES, "Staff", new EmployeeManagementScreen(office, staff::get));
        registerManagement(actions, Screen.SETTINGS, "Shop details",
                new SettingsScreen(office, staff::get, () -> settings));
    }

    private void registerManagement(JPanel actions, Screen screen, String title, BackOfficeScreen panel) {
        register(actions, screen, title, panel, () -> {
            panel.report(" ", false);
            panel.refresh();
        });
    }

    private void signOut() {
        if (till != null && till.hasDraft() && !confirmExit.test("Discard the unpaid basket and sign out?")) return;
        controller.logout();
        status.setText("Signed out.");
    }

    private void createOwner() {
        if (controller.currentScreen() != Screen.LOGIN || live.hasStaff()) return;
        JTextField name = new JTextField(18);
        JTextField phone = new JTextField(18);
        JTextField email = new JTextField(18);
        JTextField username = new JTextField(18);
        JPasswordField password = new JPasswordField(18);
        JPasswordField repeat = new JPasswordField(18);
        JPanel form = new JPanel(new GridLayout(0, 2, 8, 6));
        for (var field : new Object[][]{{"Full name", name}, {"Phone", phone}, {"Email", email},
                {"Username", username}, {"Password", password}, {"Repeat password", repeat}}) {
            form.add(new JLabel((String) field[0]));
            form.add((JComponent) field[1]);
        }
        while (JOptionPane.showConfirmDialog(this, form, "Create the owner account", JOptionPane.OK_CANCEL_OPTION,
                JOptionPane.PLAIN_MESSAGE) == JOptionPane.OK_OPTION) {
            char[] secret = password.getPassword();
            char[] again = repeat.getPassword();
            try {
                if (secret.length == 0 || !java.util.Arrays.equals(secret, again)) {
                    JOptionPane.showMessageDialog(this, "The passwords are empty or do not match.");
                    continue;
                }
                live.createOwner(name.getText(), phone.getText(), email.getText(), username.getText(), secret);
                firstOwner.setVisible(false);
                status.setText("Owner account created. Sign in with " + username.getText().strip() + ".");
                return;
            } catch (BusinessException invalid) {
                JOptionPane.showMessageDialog(this, "Check the name, phone, email (name@example.com) and username.");
            } catch (IOException | RuntimeException failure) {
                JOptionPane.showMessageDialog(this, "Could not create the account. Check the data folder.");
                return;
            } finally {
                java.util.Arrays.fill(secret, '\0');
                java.util.Arrays.fill(again, '\0');
                password.setText("");
                repeat.setText("");
            }
        }
    }

    private void register(JPanel actions, Screen screen, String title, JPanel panel, Runnable refresh) {
        panel.setName(screen.name());
        cards.add(panel, screen.name());
        JButton link = button(title, () -> showScreen(screen.name()));
        links.put(screen, link);
        GridBagConstraints slot = new GridBagConstraints();
        slot.gridx = 0;
        slot.gridy = GridBagConstraints.RELATIVE;
        slot.weightx = 1;
        slot.fill = GridBagConstraints.HORIZONTAL;
        slot.insets = new Insets(0, 0, 8, 0);
        actions.add(link, slot);
        controller.register(screen, () -> {
            cancelLoad();
            status.setText(" ");
            heading.setText(title);
            signOut.setVisible(live != null && staff.signedIn());
            links.forEach((id, button) -> {
                button.setVisible(controller.checkAccess(id.name()));
                button.setBackground(id == screen ? ACCENT : PAPER);
                button.setToolTipText(id == screen ? "Refresh this screen" : null);
            });
            layout.show(cards, screen.name());
            refresh.run();
        });
    }

    private JPanel homePanel() {
        JPanel home = new JPanel();
        home.setLayout(new BoxLayout(home, BoxLayout.Y_AXIS));
        home.setBorder(new EmptyBorder(36, 32, 28, 32));
        home.setBackground(Color.WHITE);
        home.add(label("Welcome to Smart Coffee", 28, INK));
        home.add(Box.createVerticalStrut(10));
        welcome.setFont(welcome.getFont().deriveFont(Font.PLAIN, 16f));
        home.add(welcome);
        home.add(Box.createVerticalStrut(32));
        home.add(hours);
        home.add(Box.createVerticalGlue());
        home.add(label(pos == null ? (live == null ? "Staff sign-in is not available." : "Staff: choose Staff sign in.")
                : "Simulated sales are discarded on exit.", 14, INK));
        return home;
    }

    private void updateHome() {
        if (trainingShop != null) {
            hours.setText("Training session");
            welcome.setText(trainingShop.report());
        } else if (settings == null) {
            hours.setText("Store settings are missing");
            welcome.setText("Check the existing store and backups before continuing.");
        } else {
            hours.setText("Hours   " + StoreSetup.formatHours(settings));
            welcome.setText("Browse the menu in " + settings.getCurrency() + " or check table availability.");
        }
    }

    private JPanel menuPanel() {
        JPanel panel = new JPanel(new BorderLayout(0, 12));
        panel.setOpaque(false);
        JPanel search = new JPanel(new BorderLayout(8, 0));
        search.setOpaque(false);
        query.getAccessibleContext().setAccessibleName("Search menu by name");
        query.addActionListener(event -> controller.refreshCurrentScreen());
        search.add(query, BorderLayout.CENTER);
        search.add(button("Search", controller::refreshCurrentScreen), BorderLayout.EAST);
        search.add(button("Show all", () -> {
            query.setText("");
            controller.refreshCurrentScreen();
        }), BorderLayout.WEST);
        panel.add(search, BorderLayout.NORTH);
        menu.setFixedCellHeight(38);
        menu.setFont(menu.getFont().deriveFont(16f));
        menu.setCellRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                           boolean selected, boolean focus) {
                putClientProperty("html.disable", true);
                return super.getListCellRendererComponent(list, value, index, selected, focus);
            }
        });
        panel.add(new JScrollPane(menu), BorderLayout.CENTER);
        return panel;
    }

    private void loadMenu() {
        String keyword = query.getText();
        status.setText("Loading menu…");
        menu.setListData(new String[0]);
        menuLoad = new SwingWorker<>() {
            protected List<String> doInBackground() { return setup.menu(keyword); }

            protected void done() {
                if (menuLoad != this || isCancelled()) return;
                menuLoad = null;
                try {
                    menu.setListData(get().toArray(String[]::new));
                    status.setText("Ask staff to confirm availability.");
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                } catch (ExecutionException failure) {
                    controller.showError("Could not load the menu. Select Show all to retry.");
                }
            }
        };
        menuLoad.execute();
    }

    private void cancelLoad() {
        if (menuLoad != null) {
            menuLoad.cancel(true);
            menuLoad = null;
        }
    }

    public void showScreen(String name) {
        controller.navigateTo(name);
    }

    public void closeApplication() {
        if (!SwingUtilities.isEventDispatchThread()) {
            SwingUtilities.invokeLater(this::closeApplication);
            return;
        }
        if (!isDisplayable()) return;
        if (reports != null && reports.isBusy()) {
            controller.showError("Please wait for report export to finish before exiting.");
            return;
        }
        if (receipts != null && receipts.isBusy()) {
            controller.showError("Please wait for receipt output to finish before exiting.");
            return;
        }
        boolean inSetup = controller.currentScreen() == Screen.SETUP;
        if (inSetup && form.isSaving()) {
            controller.showError("Saving settings. Please wait before exiting.");
            return;
        }
        String prompt = pos != null && pos.hasDraft() ? "Discard the unpaid order and exit training?"
                : till != null && till.hasDraft() ? "Discard the unpaid basket and exit?"
                : inSetup && form.hasDraft()
                ? "Discard unsaved store settings and exit?" : "Exit Smart Coffee?";
        if (confirmExit.test(prompt)) dispose();
    }

    @Override
    public void dispose() {
        cancelLoad();
        controller.close();
        super.dispose();
    }

    private static JLabel label(String text, int size, Color color) {
        JLabel label = new JLabel(text);
        label.setFont(label.getFont().deriveFont(Font.BOLD, (float) size));
        label.setForeground(color);
        return label;
    }

    private static JButton button(String text, Runnable action) {
        JButton button = new JButton(text);
        button.setBackground(PAPER);
        button.setForeground(INK);
        button.setFont(button.getFont().deriveFont(Font.BOLD, 14f));
        button.setBorder(new EmptyBorder(9, 15, 9, 15));
        button.addActionListener(event -> action.run());
        return button;
    }
}

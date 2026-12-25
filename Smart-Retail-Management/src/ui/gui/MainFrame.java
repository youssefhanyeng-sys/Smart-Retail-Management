package ui.gui;

import Setup.StoreSettings;
import authentication_and_security.Permission;
import business_errors.BusinessException;
import dining_table_session.TableManager;
import kitchen.KitchenService.PreparationTicket;
import order.OrderStatus;
import store.BackOffice;
import store.LiveStore;
import store.StaffSession;
import ui.StoreSetup;
import ui.gui.ScreenController.Screen;

import java.awt.*;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.IOException;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import javax.swing.*;
import javax.swing.border.EmptyBorder;

public final class MainFrame extends JFrame {
    private static final int MAX_FEATURED = 4;
    private static final Color INK = Theme.INK;
    private static final Color PAPER = Theme.CANVAS;
    private static final Color ACCENT = Theme.GOLD;
    private final CardLayout layout = new CardLayout();
    private final Animations.FadeLayer cards = new Animations.FadeLayer(layout);
    private final EnumMap<Screen, JButton> links = new EnumMap<>(Screen.class);
    private final JLabel heading = label("", 24, INK);
    private final JLabel status = new JLabel(" ");
    private final JLabel hours = label("", 13, Color.WHITE);
    private final JLabel welcome = new JLabel();
    private final JLabel homeHoursValue = new JLabel("—");
    private final JLabel homeCurrencyValue = new JLabel("—");
    private final JPanel featuredList = new JPanel(new GridLayout(0, 1, 0, 8));
    private final JTextField query = new JTextField(22);
    private final JComboBox<String> menuSort = new JComboBox<>(new String[]{
            "Sort: Category", "Name: A to Z", "Price: Low to High", "Price: High to Low"
    });
    private final JPanel menuBoard = new JPanel();
    private final JList<String> menu = new JList<>();
    private List<String> lastMenuRows = List.of();
    private final StoreSetup setup;
    private final ScreenController controller;
    private final SetupScreen form;
    private final TableManagementScreen tables;
    private final ConfirmQuestion confirmExit;
    private StoreSettings settings;
    private SwingWorker<List<String>, Void> menuLoad;
    // The saved store and the employee signed in at this window. Null in training.
    private final LiveStore live;
    private final StaffHolder staff = new StaffHolder();
    private final JButton signOut = navFooterButton("Sign out", Icons.Glyph.LOGOUT, () -> signOut());
    private final JButton firstOwner = new JButton("Create the owner account");
    private POSScreen till;

    /** Login runs on a worker thread, so the signed-in employee is published safely. */
    private static final class StaffHolder implements ScreenController.Session, SessionSource {
        private volatile StaffSession current;
        public boolean signedIn() { return current != null; }
        public boolean allows(Permission permission) {
            StaffSession session = current;
            return session != null && session.allows(permission);
        }
        public void logout() { current = null; }
        public StaffSession get() {
            StaffSession session = current;
            if (session == null) throw new SecurityException("Sign in first.");
            return session;
        }
    }

    public MainFrame(StoreSetup setup, StoreSettings settings) {
        this(setup, settings, null);
    }

    MainFrame(StoreSetup setup, StoreSettings settings, ConfirmQuestion confirmExit) {
        super("Smart Coffee");
        if (!SwingUtilities.isEventDispatchThread())
            throw new IllegalStateException("Create MainFrame on the Swing event dispatch thread");
        this.setup = setup;
        this.confirmExit = confirmExit != null ? confirmExit : prompt ->
                JOptionPane.showConfirmDialog(this, prompt, "Smart Coffee", JOptionPane.YES_NO_OPTION,
                        JOptionPane.QUESTION_MESSAGE) == JOptionPane.YES_OPTION;
        this.settings = settings;
        boolean firstRun = setup != null && setup.isFirstRun();
        live = setup != null ? setup.liveStore() : null;
        controller = new ScreenController(firstRun, settings != null,
                live == null ? ScreenController.Session.GUEST : staff, message -> status.setText(message));
        form = firstRun ? new SetupScreen(setup, saved -> {
            this.settings = saved;
            controller.setupSaved();
        }) : null;
        tables = new TableManagementScreen(new TableManager(), false);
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
        cards.setOpaque(false);

        JPanel body = new JPanel(new BorderLayout(0, 16));
        body.setOpaque(false);
        body.setBorder(new EmptyBorder(22, 28, 16, 28));

        JPanel headerBar = new JPanel(new BorderLayout());
        headerBar.setOpaque(false);
        headerBar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.BORDER),
                new EmptyBorder(0, 0, 12, 0)));
        headerBar.add(heading, BorderLayout.WEST);
        body.add(headerBar, BorderLayout.NORTH);

        body.add(cards, BorderLayout.CENTER);

        status.setFont(Theme.font(Font.PLAIN, 12.5f));
        status.setForeground(Theme.MUTED);
        status.setBorder(new EmptyBorder(4, 2, 0, 2));
        status.putClientProperty("html.disable", true);
        body.add(status, BorderLayout.SOUTH);
        root.add(body, BorderLayout.CENTER);

        JPanel rail = new JPanel(new BorderLayout(0, 18)) {
            @Override protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setPaint(new GradientPaint(0, 0, new Color(27, 62, 55), 0, getHeight(), new Color(15, 36, 32)));
                g2.fillRect(0, 0, getWidth(), getHeight());
                // Subtle vertical hairline edge separating sidebar from workspace
                g2.setColor(new Color(255, 255, 255, 22));
                g2.fillRect(getWidth() - 1, 0, 1, getHeight());
                g2.dispose();
            }
        };
        rail.setOpaque(false);
        rail.setPreferredSize(new Dimension(238, 0));
        rail.setBorder(new EmptyBorder(24, 14, 16, 14));

        JPanel brand = new JPanel(new BorderLayout(12, 0));
        brand.setOpaque(false);
        brand.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, new Color(255, 255, 255, 26)),
                new EmptyBorder(0, 6, 18, 6)));
        JLabel emblem = new JLabel(Icons.of(Icons.Glyph.BRAND_CUP, 20, ACCENT), SwingConstants.CENTER) {
            @Override protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(new Color(212, 163, 89, 36));
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), 12, 12);
                g2.setColor(new Color(212, 163, 89, 120));
                g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 12, 12);
                g2.dispose();
                super.paintComponent(g);
            }
        };
        emblem.setPreferredSize(new Dimension(40, 40));
        brand.add(emblem, BorderLayout.WEST);
        JPanel brandText = new JPanel(new GridLayout(0, 1, 0, 1));
        brandText.setOpaque(false);
        brandText.add(label("Smart Coffee", 18, Color.WHITE));
        JLabel subBrand = Theme.muted("ARTISAN POS", 10f);
        subBrand.setFont(Theme.font(Font.BOLD, 10f));
        subBrand.setForeground(ACCENT);
        brandText.add(subBrand);
        brand.add(brandText, BorderLayout.CENTER);
        rail.add(brand, BorderLayout.NORTH);

        // GridBagLayout leaves no gap for links hidden from the signed-in role.
        JPanel actions = new JPanel(new GridBagLayout());
        actions.setOpaque(false);
        JPanel top = new JPanel(new BorderLayout());
        top.setOpaque(false);
        top.add(actions, BorderLayout.NORTH);
        // An owner sees every link; on a short window the list scrolls instead of hiding links.
        JScrollPane navScroll = new JScrollPane(top, ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
                ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        navScroll.setBorder(null);
        navScroll.setOpaque(false);
        navScroll.getViewport().setOpaque(false);
        navScroll.getVerticalScrollBar().setUnitIncrement(16);
        rail.add(navScroll, BorderLayout.CENTER);
        JPanel bottom = new JPanel(new GridLayout(0, 1, 0, 9));
        bottom.setOpaque(false);
        bottom.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, new Color(255, 255, 255, 24)),
                new EmptyBorder(12, 0, 0, 0)));
        signOut.setVisible(false);
        bottom.add(signOut);
        bottom.add(navFooterButton("Exit", Icons.Glyph.EXIT, () -> closeApplication()));
        rail.add(bottom, BorderLayout.SOUTH);
        root.add(rail, BorderLayout.WEST);

        if (form != null) register(actions, Screen.SETUP, "Store setup", form, () -> {});
        addNavCaption(actions, "EXPLORE", 0);
        register(actions, Screen.HOME, "Home", homePanel(), () -> updateHome());
        register(actions, Screen.MENU, "Menu", menuPanel(), () -> loadMenu());
        register(actions, Screen.TABLES, "Tables", tables, () -> tables.refresh());
        if (live != null) {
            addNavCaption(actions, "WORKSPACE", 12);
            registerStaffScreens(actions);
        }
        controller.start();
        setMinimumSize(new Dimension(920, 600));
        pack();
        setSize(Math.max(1080, getWidth()), Math.max(680, getHeight()));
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
        OwnerDashboard today = new OwnerDashboard(live, staff, controller);
        register(actions, Screen.TODAY, "Today", today, () -> {
            today.report(" ", false);
            try {
                today.refresh();
            } catch (RuntimeException failure) {
                today.report(POSScreen.message(failure), true);
            }
        });
        till = new POSScreen(live, staff, controller);
        register(actions, Screen.POS, "Till", till, () -> till.refresh());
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
        register(actions, Screen.KITCHEN, "Kitchen", kitchen, () -> kitchen.refresh());
        ReturnManagementScreen refunds = new ReturnManagementScreen(live, staff, controller);
        register(actions, Screen.RETURNS, "Receipts", refunds, () -> refunds.refresh());
        MyShiftScreen myShift = new MyShiftScreen(live, staff, controller);
        register(actions, Screen.MY_SHIFT, "My shift", myShift, () -> myShift.refresh());

        BackOffice office = live.backOffice();
        registerManagement(actions, Screen.PRODUCTS, "Menu setup",
                new ProductManagementScreen(office, staff, () -> settings));
        registerManagement(actions, Screen.INVENTORY, "Stock", new InventoryManagementScreen(office, staff));
        registerManagement(actions, Screen.SUPPLIERS, "Suppliers", new SupplierManagementScreen(office, staff));
        registerManagement(actions, Screen.EMPLOYEES, "Staff", new EmployeeManagementScreen(office, staff));
        registerManagement(actions, Screen.SHIFTS, "Staff shifts", new ShiftManagementScreen(live.accounts(), staff));
        registerManagement(actions, Screen.REPORTS, "Reports", new ReportsScreen(live.accounts(), staff));
        registerManagement(actions, Screen.SETTINGS, "Shop details",
                new SettingsScreen(office, staff, () -> settings));
    }

    private void registerManagement(JPanel actions, Screen screen, String title, BackOfficeScreen panel) {
        register(actions, screen, title, panel, () -> {
            panel.report(" ", false);
            panel.refresh();
        });
    }

    private void signOut() {
        if (till != null && till.hasDraft() && !confirmExit.ask("Discard the unpaid basket and sign out?")) return;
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
        for (Object[] field : new Object[][]{{"Full name", name}, {"Phone", phone}, {"Email", email},
                {"Username", username}, {"Password", password}, {"Repeat password", repeat}}) {
            form.add(new JLabel((String) field[0]));
            form.add((JComponent) field[1]);
        }
        while (JOptionPane.showConfirmDialog(this, form, "Create the owner account", JOptionPane.OK_CANCEL_OPTION,
                JOptionPane.PLAIN_MESSAGE) == JOptionPane.OK_OPTION) {
            char[] secret = password.getPassword();
            char[] again = repeat.getPassword();
            try {
                if (secret.length == 0 || !Arrays.equals(secret, again)) {
                    JOptionPane.showMessageDialog(this, "The passwords are empty or do not match.");
                    continue;
                }
                live.createOwner(name.getText(), phone.getText(), email.getText(), username.getText(), secret);
                firstOwner.setVisible(false);
                status.setText("Owner account created. Sign in with " + username.getText().strip() + ".");
                return;
            } catch (BusinessException invalid) {
                JOptionPane.showMessageDialog(this, "Check the name, phone, email (name@example.com) and username.");
            } catch (IOException failure) {
                JOptionPane.showMessageDialog(this, "Could not create the account. Check the data folder.");
                return;
            } catch (RuntimeException failure) {
                JOptionPane.showMessageDialog(this, "Could not create the account. Check the data folder.");
                return;
            } finally {
                Arrays.fill(secret, '\0');
                Arrays.fill(again, '\0');
                password.setText("");
                repeat.setText("");
            }
        }
    }

    private static Icons.Glyph iconFor(Screen screen) {
        switch (screen) {
            case HOME:
                return Icons.Glyph.HOME;
            case MENU:
                return Icons.Glyph.MENU;
            case TABLES:
                return Icons.Glyph.TABLES;
            case LOGIN:
                return Icons.Glyph.LOCK;
            case POS:
                return Icons.Glyph.TILL;
            case KITCHEN:
                return Icons.Glyph.KITCHEN;
            case RETURNS:
                return Icons.Glyph.REFUND;
            case PRODUCTS:
                return Icons.Glyph.PRODUCTS;
            case INVENTORY:
                return Icons.Glyph.STOCK;
            case EMPLOYEES:
                return Icons.Glyph.STAFF;
            case SETTINGS:
                return Icons.Glyph.SETTINGS;
            case SETUP:
                return Icons.Glyph.SETUP;
            default:
                return Icons.Glyph.ARROW_RIGHT;
        }
    }

    private static void addNavCaption(JPanel actions, String text, int topPad) {
        JLabel caption = new JLabel(text);
        caption.setFont(Theme.font(Font.BOLD, 10f));
        caption.setForeground(new Color(145, 172, 165));
        caption.setBorder(new EmptyBorder(topPad, 12, 4, 10));
        GridBagConstraints slot = new GridBagConstraints();
        slot.gridx = 0;
        slot.gridy = GridBagConstraints.RELATIVE;
        slot.weightx = 1;
        slot.fill = GridBagConstraints.HORIZONTAL;
        actions.add(caption, slot);
    }

    private void register(JPanel actions, Screen screen, String title, JPanel panel, Runnable refresh) {
        panel.setName(screen.name());
        cards.add(panel, screen.name());
        Icons.Glyph glyph = iconFor(screen);
        JButton link = navButton(title, glyph, () -> showScreen(screen.name()));
        links.put(screen, link);
        GridBagConstraints slot = new GridBagConstraints();
        slot.gridx = 0;
        slot.gridy = GridBagConstraints.RELATIVE;
        slot.weightx = 1;
        slot.fill = GridBagConstraints.HORIZONTAL;
        slot.insets = new Insets(0, 0, 3, 0);
        actions.add(link, slot);
        controller.register(screen, () -> {
            cancelLoad();
            status.setText(" ");
            heading.setText(title);
            signOut.setVisible(live != null && staff.signedIn());
            for (Screen id : links.keySet()) {
                JButton button = links.get(id);
                boolean visible = controller.checkAccess(id.name());
                button.setVisible(visible);
                boolean active = id == screen;
                button.putClientProperty("navActive", active);
                button.setForeground(active ? Color.WHITE : new Color(204, 218, 213));
                button.setIcon(Icons.of(iconFor(id), 17, active ? ACCENT : new Color(172, 194, 188)));
                button.setToolTipText(active ? "Refresh this screen" : null);
                button.repaint();
            }
            layout.show(cards, screen.name());
            cards.playFadeIn();
            refresh.run();
        });
    }

    private JPanel homePanel() {
        JPanel outer = new JPanel(new BorderLayout(0, 20));
        outer.setOpaque(false);

        // Editorial hero photo banner with forest-green gradient scrim
        JPanel hero = new Images.HeroPanel(Images.coffeeHero(), new BorderLayout(0, 12), 18);
        hero.setPreferredSize(new Dimension(0, 250));
        hero.setBorder(new EmptyBorder(32, 36, 28, 36));

        JPanel copy = new JPanel();
        copy.setOpaque(false);
        copy.setLayout(new BoxLayout(copy, BoxLayout.Y_AXIS));

        JPanel topBadgeRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        topBadgeRow.setOpaque(false);
        topBadgeRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        topBadgeRow.add(Theme.pill("ARTISAN COFFEE POS", INK, ACCENT));
        copy.add(topBadgeRow);
        copy.add(Box.createVerticalStrut(14));

        JLabel headline = label("Welcome to Smart Coffee", 32, Color.WHITE);
        headline.setAlignmentX(Component.LEFT_ALIGNMENT);
        copy.add(headline);
        copy.add(Box.createVerticalStrut(8));

        welcome.setFont(Theme.font(Font.PLAIN, 15.5f));
        welcome.setForeground(new Color(228, 235, 232));
        welcome.setAlignmentX(Component.LEFT_ALIGNMENT);
        copy.add(welcome);
        copy.add(Box.createVerticalStrut(18));

        // Tight, uniform rounded badge (no stretched oval)
        JPanel hoursRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        hoursRow.setOpaque(false);
        hoursRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        JPanel hoursBadge = Theme.tintedCard(new FlowLayout(FlowLayout.LEFT, 8, 0),
                new Color(18, 44, 39, 175), new Color(255, 255, 255, 85), 10, 6, 12);
        hoursBadge.add(new JLabel(Icons.of(Icons.Glyph.CLOCK, 14, ACCENT)));
        hours.setFont(Theme.font(Font.BOLD, 13f));
        hours.setForeground(Color.WHITE);
        hoursBadge.add(hours);
        hoursRow.add(hoursBadge);
        copy.add(hoursRow);

        hero.add(copy, BorderLayout.NORTH);
        outer.add(hero, BorderLayout.NORTH);

        JPanel lower = new JPanel(new BorderLayout(0, 18));
        lower.setOpaque(false);

        // Quick-access interactive cards
        JPanel quickRow = new JPanel(new GridLayout(1, 3, 16, 0));
        quickRow.setOpaque(false);
        quickRow.add(quickCard("Browse Menu", "Explore drinks, pastries & prices",
                Icons.Glyph.MENU, Theme.GOLD_SOFT, Theme.WARNING, () -> showScreen(Screen.MENU.name())));
        quickRow.add(quickCard("Table Availability", "Live seating & floor overview",
                Icons.Glyph.TABLES, Theme.SUCCESS_BG, Theme.SUCCESS, () -> showScreen(Screen.TABLES.name())));
        if (live != null) {
            quickRow.add(quickCard("Staff Workspace", "Open till, kitchen or back office",
                    Icons.Glyph.TILL, Theme.INFO_BG, Theme.INFO, () -> showScreen(Screen.LOGIN.name())));
        }
        lower.add(quickRow, BorderLayout.NORTH);

        // 2-column overview strip to fill the lower dashboard meaningfully
        JPanel overview = new JPanel(new GridLayout(1, 2, 16, 0));
        overview.setOpaque(false);

        JPanel featuredCard = Theme.card(new BorderLayout(0, 12), 20, 22);
        JPanel featuredHeader = new JPanel(new BorderLayout());
        featuredHeader.setOpaque(false);
        featuredHeader.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.BORDER),
                new EmptyBorder(0, 0, 10, 0)));
        featuredHeader.add(Theme.heading("Featured on the menu", 15.5f, INK), BorderLayout.WEST);
        JButton viewAll = Theme.secondaryButton("Full menu");
        viewAll.setIcon(Icons.of(Icons.Glyph.ARROW_RIGHT, 14, INK));
        viewAll.setIconTextGap(6);
        viewAll.setHorizontalTextPosition(SwingConstants.LEFT);
        viewAll.addActionListener(e -> showScreen(Screen.MENU.name()));
        featuredHeader.add(viewAll, BorderLayout.EAST);
        featuredCard.add(featuredHeader, BorderLayout.NORTH);
        featuredList.setOpaque(false);
        featuredCard.add(featuredList, BorderLayout.CENTER);
        overview.add(featuredCard);

        JPanel infoCard = Theme.card(new BorderLayout(0, 12), 20, 22);
        JPanel infoHeader = new JPanel(new BorderLayout());
        infoHeader.setOpaque(false);
        infoHeader.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.BORDER),
                new EmptyBorder(0, 0, 10, 0)));
        infoHeader.add(Theme.heading("Shop snapshot", 15.5f, INK), BorderLayout.WEST);
        JPanel livePill = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        livePill.setOpaque(false);
        livePill.add(new Animations.PulsingDot(Theme.SUCCESS));
        livePill.add(Theme.muted("Ready", 12.5f));
        infoHeader.add(livePill, BorderLayout.EAST);
        infoCard.add(infoHeader, BorderLayout.NORTH);

        JPanel rows = new JPanel(new GridLayout(0, 1, 0, 10));
        rows.setOpaque(false);
        rows.add(infoRow(Icons.Glyph.CLOCK, "Opening hours", homeHoursValue));
        rows.add(infoRow(Icons.Glyph.TILL, "Store currency", homeCurrencyValue));
        JLabel noteLbl = new JLabel("Live orders & kitchen queue sync automatically");
        noteLbl.setFont(Theme.font(Font.BOLD, 13f));
        noteLbl.setForeground(Theme.TEXT);
        rows.add(infoRow(Icons.Glyph.KITCHEN, "Kitchen sync", noteLbl));
        JLabel tipLbl = new JLabel("Sign in via the sidebar to open shifts & manage stock");
        tipLbl.setFont(Theme.font(Font.BOLD, 13f));
        tipLbl.setForeground(Theme.TEXT);
        rows.add(infoRow(Icons.Glyph.LOCK, "Staff access", tipLbl));
        infoCard.add(rows, BorderLayout.NORTH);
        // Keep header at top, rows right below
        JPanel infoStack = new JPanel(new BorderLayout(0, 14));
        infoStack.setOpaque(false);
        infoStack.add(infoHeader, BorderLayout.NORTH);
        infoStack.add(rows, BorderLayout.CENTER);
        infoCard.removeAll();
        infoCard.add(infoStack, BorderLayout.NORTH);
        overview.add(infoCard);

        lower.add(overview, BorderLayout.CENTER);
        outer.add(lower, BorderLayout.CENTER);
        return outer;
    }

    private static JPanel infoRow(Icons.Glyph glyph, String label, JLabel value) {
        JPanel row = Theme.tintedCard(new BorderLayout(12, 0), Theme.SURFACE_ALT, Theme.BORDER, 10, 10, 14);
        JLabel icon = new JLabel(Icons.of(glyph, 17, INK));
        row.add(icon, BorderLayout.WEST);
        JPanel copy = new JPanel(new GridLayout(0, 1, 0, 1));
        copy.setOpaque(false);
        copy.add(Theme.muted(label, 11.5f));
        value.setFont(Theme.font(Font.BOLD, 13f));
        value.setForeground(INK);
        copy.add(value);
        row.add(copy, BorderLayout.CENTER);
        return row;
    }

    private JPanel quickCard(String title, String subtitle, Icons.Glyph glyph,
                             Color iconBg, Color iconFg, Runnable onClick) {
        JPanel card = Theme.card(new BorderLayout(14, 0), 18, 20);
        JLabel iconBox = new JLabel(Icons.of(glyph, 22, iconFg), SwingConstants.CENTER) {
            @Override protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(iconBg);
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), 12, 12);
                g2.dispose();
                super.paintComponent(g);
            }
        };
        iconBox.setPreferredSize(new Dimension(48, 48));
        card.add(iconBox, BorderLayout.WEST);

        JPanel text = new JPanel(new GridLayout(0, 1, 0, 3));
        text.setOpaque(false);
        text.add(Theme.heading(title, 15f, INK));
        text.add(Theme.muted(subtitle, 12.5f));
        card.add(text, BorderLayout.CENTER);
        card.add(new JLabel(Icons.of(Icons.Glyph.ARROW_RIGHT, 16, Theme.MUTED)), BorderLayout.EAST);

        Animations.installCardHover(card, Theme.SURFACE, Theme.SURFACE_ALT, onClick);
        return card;
    }

    private void updateHome() {
        if (settings == null) {
            hours.setText("Store settings are missing");
            homeHoursValue.setText("Missing");
            homeCurrencyValue.setText("—");
            welcome.setText("Check the existing store and backups before continuing.");
        } else {
            String hrs = StoreSetup.formatHours(settings);
            hours.setText("Open " + hrs);
            homeHoursValue.setText(hrs);
            homeCurrencyValue.setText(settings.getCurrency());
            welcome.setText("Browse the menu in " + settings.getCurrency() + " or check live table availability.");
        }
        featuredList.removeAll();
        try {
            List<MenuEntry> entries = parseMenuEntries(setup.menu(""));
            if (entries.size() > MAX_FEATURED) {
                entries = entries.subList(0, MAX_FEATURED);
            }
            if (entries.isEmpty()) {
                featuredList.add(Theme.muted("No menu items added yet.", 13f));
            } else {
                for (MenuEntry entry : entries) {
                    JPanel row = Theme.tintedCard(new BorderLayout(12, 0), Theme.SURFACE_ALT, Theme.BORDER, 10, 8, 12);
                    row.add(new JLabel(Icons.productBadge(entry.name, true)), BorderLayout.WEST);
                    JPanel copy = new JPanel(new GridLayout(0, 1, 0, 1));
                    copy.setOpaque(false);
                    copy.add(Theme.heading(entry.name, 13.5f, INK));
                    copy.add(Theme.muted(entry.variant.isEmpty() ? entry.category : entry.variant, 11.5f));
                    row.add(copy, BorderLayout.CENTER);
                    JLabel price = Theme.heading(entry.priceLabel, 13.5f, Theme.SUCCESS);
                    row.add(price, BorderLayout.EAST);
                    Animations.installCardHover(row, Theme.SURFACE_ALT, Theme.GOLD_SOFT, () -> showScreen(Screen.MENU.name()));
                    featuredList.add(row);
                }
            }
        } catch (RuntimeException ignored) {
            featuredList.add(Theme.muted("Menu preview unavailable.", 13f));
        }
        featuredList.revalidate();
        featuredList.repaint();
    }

    private JPanel menuPanel() {
        JPanel panel = Theme.card(new BorderLayout(0, 14), 18, 20);
        JPanel toolbar = new JPanel(new BorderLayout(8, 0));
        toolbar.setOpaque(false);
        Theme.styleField(query);
        query.getAccessibleContext().setAccessibleName("Search menu by name");
        query.putClientProperty("JTextField.placeholderText", "Search drinks or pastries by name...");
        query.addActionListener(event -> controller.refreshCurrentScreen());

        JButton showAll = Theme.secondaryButton("Show all");
        showAll.addActionListener(e -> {
            query.setText("");
            controller.refreshCurrentScreen();
        });
        toolbar.add(showAll, BorderLayout.WEST);
        toolbar.add(query, BorderLayout.CENTER);

        JPanel rightTools = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        rightTools.setOpaque(false);
        menuSort.setFont(Theme.font(Font.BOLD, 12.5f));
        menuSort.addActionListener(e -> renderMenuBoard());
        rightTools.add(menuSort);
        JButton searchBtn = Theme.primaryButton("Search");
        searchBtn.setIcon(Icons.of(Icons.Glyph.SEARCH, 15, Color.WHITE));
        searchBtn.setIconTextGap(7);
        searchBtn.addActionListener(e -> controller.refreshCurrentScreen());
        rightTools.add(searchBtn);
        toolbar.add(rightTools, BorderLayout.EAST);
        panel.add(toolbar, BorderLayout.NORTH);

        menuBoard.setLayout(new BoxLayout(menuBoard, BoxLayout.Y_AXIS));
        menuBoard.setBackground(Theme.SURFACE);
        menuBoard.setBorder(new EmptyBorder(6, 4, 12, 4));
        JScrollPane scroll = new JScrollPane(menuBoard);
        scroll.setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, Theme.BORDER));
        scroll.getViewport().setBackground(Theme.SURFACE);
        scroll.getVerticalScrollBar().setUnitIncrement(20);
        panel.add(scroll, BorderLayout.CENTER);

        // Keep JList synchronized for compatibility with MainFrameTest (zero visual footprint).
        JPanel hidden = new JPanel();
        hidden.setPreferredSize(new Dimension(0, 0));
        hidden.setVisible(false);
        hidden.add(menu);
        panel.add(hidden, BorderLayout.SOUTH);
        return panel;
    }

    private void loadMenu() {
        String keyword = query.getText();
        status.setText("Loading menu…");
        menu.setListData(new String[0]);
        lastMenuRows = List.of();
        renderMenuBoard();
        menuLoad = new SwingWorker<>() {
            protected List<String> doInBackground() { return setup.menu(keyword); }

            protected void done() {
                if (menuLoad != this || isCancelled()) return;
                menuLoad = null;
                try {
                    lastMenuRows = get();
                    menu.setListData(lastMenuRows.toArray(new String[0]));
                    renderMenuBoard();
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

    private static class MenuEntry {
        private final String raw;
        private final String name;
        private final String variant;
        private final String priceLabel;
        private final BigDecimal priceValue;
        private final String category;

        private MenuEntry(String raw, String name, String variant, String priceLabel,
                BigDecimal priceValue, String category) {
            this.raw = raw;
            this.name = name;
            this.variant = variant;
            this.priceLabel = priceLabel;
            this.priceValue = priceValue;
            this.category = category;
        }

        public String getRaw() {
            return raw;
        }

        public String getName() {
            return name;
        }

        public String getVariant() {
            return variant;
        }

        public String getPriceLabel() {
            return priceLabel;
        }

        public BigDecimal getPriceValue() {
            return priceValue;
        }

        public String getCategory() {
            return category;
        }
    }

    private static List<MenuEntry> parseMenuEntries(List<String> rows) {
        List<MenuEntry> entries = new ArrayList<>();
        for (String row : rows) {
            if (row == null || row.isBlank() || row.toLowerCase(Locale.ROOT).contains("no matching")) {
                continue;
            }
            String[] parts = row.split("\\|");
            String name = parts[0].strip();
            String variant = parts.length >= 3 ? parts[1].strip() : "";
            String priceLabel = parts.length >= 2 ? parts[parts.length - 1].strip() : "";
            BigDecimal price = BigDecimal.ZERO;
            String numeric = priceLabel.replaceAll("[^0-9.]", "");
            if (!numeric.isEmpty()) {
                try { price = new BigDecimal(numeric); } catch (NumberFormatException ignored) { }
            }
            String lower = name.toLowerCase(Locale.ROOT);
            String category;
            if (lower.contains("croissant") || lower.contains("pastry") || lower.contains("cookie")
                    || lower.contains("brownie") || lower.contains("cake") || lower.contains("muffin")
                    || lower.contains("danish")) {
                category = "Pastries & Bakery";
            } else if (lower.contains("water") || lower.contains("iced") || lower.contains("cold")
                    || lower.contains("juice") || lower.contains("soda") || lower.contains("frappe")) {
                category = "Cold & Bottled Drinks";
            } else {
                category = "Hot Coffee & Drinks";
            }
            entries.add(new MenuEntry(row, name, variant, priceLabel, price, category));
        }
        return entries;
    }

    private void renderMenuBoard() {
        menuBoard.removeAll();
        List<MenuEntry> entries = parseMenuEntries(lastMenuRows);
        if (entries.isEmpty()) {
            JPanel empty = Theme.tintedCard(new BorderLayout(0, 4), Theme.SURFACE_ALT, Theme.BORDER, 12, 28, 24);
            empty.setMaximumSize(new Dimension(Integer.MAX_VALUE, 100));
            JLabel title = Theme.heading(lastMenuRows.isEmpty() ? "Loading menu..." : "No matching menu items", 15f, INK);
            title.setHorizontalAlignment(SwingConstants.CENTER);
            empty.add(title, BorderLayout.CENTER);
            menuBoard.add(Box.createVerticalStrut(12));
            menuBoard.add(empty);
            menuBoard.revalidate();
            menuBoard.repaint();
            return;
        }

        int sortIndex = menuSort.getSelectedIndex();
        if (sortIndex == 0) {
            // Grouped by café category
            Map<String, List<MenuEntry>> grouped = new LinkedHashMap<>();
            for (String cat : List.of("Hot Coffee & Drinks", "Cold & Bottled Drinks", "Pastries & Bakery")) {
                grouped.put(cat, new ArrayList<>());
            }
            for (MenuEntry entry : entries) {
                grouped.get(entry.category).add(entry);
            }
            for (String category : grouped.keySet()) {
                List<MenuEntry> items = grouped.get(category);
                if (!items.isEmpty()) addMenuSection(category, items);
            }
        } else {
            List<MenuEntry> sorted = new ArrayList<>(entries);
            if (sortIndex == 1) {
                sorted.sort(new Comparator<MenuEntry>() {
                    @Override
                    public int compare(MenuEntry first, MenuEntry second) {
                        return first.getName().compareToIgnoreCase(second.getName());
                    }
                });
            } else if (sortIndex == 2) {
                sorted.sort(new Comparator<MenuEntry>() {
                    @Override
                    public int compare(MenuEntry first, MenuEntry second) {
                        return first.getPriceValue().compareTo(second.getPriceValue());
                    }
                });
            } else if (sortIndex == 3) {
                sorted.sort(new Comparator<MenuEntry>() {
                    @Override
                    public int compare(MenuEntry first, MenuEntry second) {
                        return second.getPriceValue().compareTo(first.getPriceValue());
                    }
                });
            }
            String title = (String) menuSort.getSelectedItem();
            addMenuSection(title == null ? "Menu" : title, sorted);
        }

        menuBoard.add(Box.createVerticalGlue());
        menuBoard.revalidate();
        menuBoard.repaint();
    }

    private void addMenuSection(String title, List<MenuEntry> items) {
        JPanel header = new JPanel(new BorderLayout());
        header.setOpaque(false);
        header.setBorder(new EmptyBorder(14, 2, 8, 2));
        header.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
        header.add(Theme.heading(title, 15.5f, INK), BorderLayout.WEST);
        header.add(Theme.pill(items.size() + (items.size() == 1 ? " item" : " items"),
                Theme.MUTED, Theme.SURFACE_ALT), BorderLayout.EAST);
        menuBoard.add(header);

        JPanel grid = new JPanel(new GridLayout(0, 2, 12, 10)) {
            @Override public Dimension getMaximumSize() {
                return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
            }
        };
        grid.setOpaque(false);
        for (MenuEntry entry : items) {
            JPanel card = Theme.tintedCard(new BorderLayout(12, 0), Theme.SURFACE_ALT, Theme.BORDER, 12, 12, 14);
            card.add(new JLabel(Icons.productBadge(entry.name, true)), BorderLayout.WEST);

            JPanel center = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 2));
            center.setOpaque(false);
            JPanel stack = new JPanel(new GridLayout(0, 1, 0, 3));
            stack.setOpaque(false);
            stack.add(Theme.heading(entry.name, 14f, INK));
            if (!entry.variant.isEmpty()) {
                JPanel tagRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
                tagRow.setOpaque(false);
                tagRow.add(Theme.pill(entry.variant, Theme.INK, Theme.INK_SOFT));
                stack.add(tagRow);
            }
            center.add(stack);
            card.add(center, BorderLayout.CENTER);

            JLabel price = Theme.heading(entry.priceLabel, 14.5f, Theme.SUCCESS);
            card.add(price, BorderLayout.EAST);
            Animations.installCardHover(card, Theme.SURFACE_ALT, Theme.GOLD_SOFT, null);
            grid.add(card);
        }
        menuBoard.add(grid);
        menuBoard.add(Box.createVerticalStrut(6));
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
            SwingUtilities.invokeLater(() -> closeApplication());
            return;
        }
        if (!isDisplayable()) return;
        boolean inSetup = controller.currentScreen() == Screen.SETUP;
        if (inSetup && form.isSaving()) {
            controller.showError("Saving settings. Please wait before exiting.");
            return;
        }
        String prompt = till != null && till.hasDraft() ? "Discard the unpaid basket and exit?"
                : inSetup && form.hasDraft()
                ? "Discard unsaved store settings and exit?" : "Exit Smart Coffee?";
        if (confirmExit.ask(prompt)) dispose();
    }

    @Override
    public void dispose() {
        cancelLoad();
        controller.close();
        super.dispose();
    }

    private static JLabel label(String text, int size, Color color) {
        JLabel label = new JLabel(text);
        label.setFont(Theme.font(Font.BOLD, (float) size));
        label.setForeground(color);
        return label;
    }

    private static JButton navButton(String text, Icons.Glyph glyph, Runnable action) {
        JButton button = new JButton(text, Icons.of(glyph, 17, new Color(172, 194, 188))) {
            @Override protected void paintComponent(Graphics g) {
                boolean active = Boolean.TRUE.equals(getClientProperty("navActive"));
                boolean hover = Boolean.TRUE.equals(getClientProperty("navHover"));
                if (active || hover) {
                    Graphics2D g2 = (Graphics2D) g.create();
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    if (active) {
                        g2.setColor(new Color(255, 255, 255, 26));
                        g2.fillRoundRect(0, 0, getWidth(), getHeight(), 10, 10);
                        // Sleek gold active indicator bar on the left
                        g2.setColor(ACCENT);
                        g2.fillRoundRect(0, 8, 3, getHeight() - 16, 4, 4);
                    } else {
                        g2.setColor(new Color(255, 255, 255, 14));
                        g2.fillRoundRect(0, 0, getWidth(), getHeight(), 10, 10);
                    }
                    g2.dispose();
                }
                super.paintComponent(g);
            }
        };
        button.setIconTextGap(12);
        button.setHorizontalAlignment(SwingConstants.LEFT);
        button.setForeground(new Color(204, 218, 213));
        button.setFont(Theme.font(Font.BOLD, 13.5f));
        button.setFocusPainted(false);
        button.setContentAreaFilled(false);
        button.setOpaque(false);
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        button.setBorder(new EmptyBorder(10, 15, 10, 14));
        button.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override public void mouseEntered(java.awt.event.MouseEvent e) {
                button.putClientProperty("navHover", true);
                button.repaint();
            }
            @Override public void mouseExited(java.awt.event.MouseEvent e) {
                button.putClientProperty("navHover", false);
                button.repaint();
            }
        });
        button.addActionListener(event -> action.run());
        return button;
    }

    private static JButton navFooterButton(String text, Icons.Glyph glyph, Runnable action) {
        JButton button = new JButton(text, Icons.of(glyph, 16, new Color(214, 226, 222)));
        button.setIconTextGap(10);
        button.setHorizontalAlignment(SwingConstants.LEFT);
        button.setBackground(new Color(34, 72, 64));
        button.setForeground(new Color(232, 238, 235));
        button.setFont(Theme.font(Font.BOLD, 13f));
        button.setFocusPainted(false);
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        button.setBorder(new EmptyBorder(9, 14, 9, 14));
        button.putClientProperty("JButton.buttonType", "roundRect");
        Animations.installHoverFade(button, new Color(34, 72, 64), new Color(46, 92, 82));
        button.addActionListener(event -> action.run());
        return button;
    }
}

package com.kriyaniti.Expense.erp;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The screens of the ERP that are opened from the menu: custom orders have a row of their own, everything else of its web panel is under
 * "Advanced", in four groups.
 * Follows the ERP's own menu (apps/web/src/lib/nav.ts) and who may see what there. The ERP checks every step again.
 */
public final class ErpScreens {

    public static final String[] GROUPS = {"Sell and customers", "Stock", "Money and reports", "Admin and settings"};

    public static final class Screen {
        public final int group;
        public final String path, title;
        private final String roles;

        private Screen(int group, String path, String title, String roles) {
            this.group = group;
            this.path = path;
            this.title = title;
            this.roles = roles;
        }

        public boolean isFor(String role) { return roles.contains(role); }
    }

    private static final String ALL = "ADMIN OWNER STAFF", OWNER = "ADMIN OWNER", ADMIN = "ADMIN";

    /** Has its own row in the menu (nav_orders), because it is used every day. */
    public static final Screen ORDERS = new Screen(-1, "/orders", "Custom orders", ALL);

    private static final Screen[] SCREENS = {
            new Screen(0, "/pos", "Bill with all options", ALL),
            new Screen(0, "/invoices", "All bills", ALL),
            new Screen(0, "/customers", "Customer accounts", ALL),
            new Screen(0, "/dairy", "Dairy with all options", ALL),
            new Screen(0, "/loans", "Loans", OWNER),
            new Screen(0, "/gold", "Gold entitlements", OWNER),
            new Screen(0, "/raw-metal", "Raw metal", OWNER),
            new Screen(0, "/diamonds", "Diamonds", OWNER),
            new Screen(0, "/reminders", "Reminders", ALL),

            new Screen(1, "/inventory", "Stock by branch", ALL),
            new Screen(1, "/transfers", "Transfers between branches", OWNER),
            new Screen(1, "/suppliers", "Suppliers and purchases", OWNER),
            new Screen(1, "/karigar", "Karigars", OWNER),
            new Screen(1, "/products", "Products with all options", ALL),
            new Screen(1, "/categories", "Categories and pictures", OWNER),

            new Screen(2, "/", "Today's summary", ALL),
            new Screen(2, "/daybook", "Day book and cash", OWNER),
            new Screen(2, "/reports", "Reports", ALL),
            new Screen(2, "/rates", "Rates and rate history", ALL),
            new Screen(2, "/making-charge", "Making charge", OWNER),
            new Screen(2, "/discount-limit", "Staff discount limit", OWNER),
            new Screen(2, "/upi", "UPI ID of each branch", OWNER),

            new Screen(3, "/users", "Staff", ADMIN),
            new Screen(3, "/branches", "Branches", ADMIN),
            new Screen(3, "/templates", "Invoice template", OWNER),
            new Screen(3, "/messages", "Messages (SMS)", OWNER),
            new Screen(3, "/loyalty", "Loyalty points", ADMIN),
            new Screen(3, "/system", "Backups", ADMIN),
            new Screen(3, "/sync", "Sync review", OWNER),
            new Screen(3, "/audit", "Audit trail", ADMIN),
    };

    private ErpScreens() {}

    /** What the ERP has to say in /in-app.json before this page can be opened: 1 = it knows the app at all, 2 = it has custom orders. */
    public static int level(String path) { return path.startsWith(ORDERS.path) ? 2 : 1; }

    /** The screens of one group for this role; empty when the role has none there. */
    public static List<Screen> of(int group, String role) {
        List<Screen> out = new ArrayList<>();
        for (Screen s : SCREENS) if (s.group == group && s.isFor(role)) out.add(s);
        return Collections.unmodifiableList(out);
    }
}

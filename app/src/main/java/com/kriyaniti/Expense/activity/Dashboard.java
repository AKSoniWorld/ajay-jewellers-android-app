package com.kriyaniti.Expense.activity;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.LeadingMarginSpan;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.core.view.GravityCompat;
import androidx.drawerlayout.widget.DrawerLayout;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;

import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.android.material.navigation.NavigationView;
import com.kriyaniti.Expense.R;
import com.kriyaniti.Expense.erp.Erp;
import com.kriyaniti.Expense.erp.ErpScreens;
import com.kriyaniti.Expense.erp.Session;
import com.kriyaniti.Expense.fragment.FragmentBills;
import com.kriyaniti.Expense.fragment.FragmentCategory;
import com.kriyaniti.Expense.fragment.FragmentCustomer;
import com.kriyaniti.Expense.fragment.FragmentDairy;
import com.kriyaniti.Expense.fragment.FragmentHomeDashboard;
import com.kriyaniti.Expense.fragment.FragmentItem;
import com.kriyaniti.Expense.fragment.FragmentSalesDashboard;
import com.kriyaniti.Expense.utils.DialogUtils;
import com.kriyaniti.Expense.utils.ManageQR;
import com.kriyaniti.Expense.utils.RateNotice;
import com.kriyaniti.Expense.utils.RatesDialog;
import com.kriyaniti.Expense.utils.ShopPrinter;

import java.util.ArrayList;
import java.util.List;

public class Dashboard extends AppCompatActivity implements NavigationView.OnNavigationItemSelectedListener, Erp.SyncListener {

    private static final long SYNC_EVERY_MS = 60_000;

    /** Rows of the menu that are added here: the groups under "Advanced" and, from SCREEN + group * 100 on, the ERP screens in each. */
    private static final int GROUP = 5000, SCREEN = 6000;

    private DrawerLayout drawerLayout;
    private Menu menu;
    private boolean advancedOpen;
    private int openGroup = -1;
    private TextView title, syncStatus, rateNotice;
    private Erp erp;
    private boolean choosingBranch;

    /** While the app is open: sends waiting bills and picks up new stock and rates every minute, like the ERP's own till. */
    private final Handler timer = new Handler(Looper.getMainLooper());
    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            erp.syncNow();
            timer.postDelayed(this, SYNC_EVERY_MS);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (getSupportActionBar() != null) getSupportActionBar().hide();
        erp = Erp.get(this);
        if (!erp.session.isSignedIn()) {
            openLogin();
            return;
        }
        setContentView(R.layout.activity_dashboard);
        askPermissions();

        drawerLayout = findViewById(R.id.side_drawer);
        title = findViewById(R.id.status_bar_text);
        syncStatus = findViewById(R.id.sync_status);
        syncStatus.setOnClickListener(v -> {
            erp.syncNow();
            if (erp.session.pagesWaiting() > 0) openPagesWaiting();
        });
        rateNotice = findViewById(R.id.rate_notice);
        rateNotice.setOnClickListener(v -> RateNotice.open(this, erp));

        NavigationView side = findViewById(R.id.side_navigation);
        side.bringToFront();
        side.setNavigationItemSelectedListener(this);
        showUser(side);
        findViewById(R.id.sidebar_icon).setOnClickListener(v -> {
            if (drawerLayout.isDrawerVisible(GravityCompat.START)) drawerLayout.closeDrawer(GravityCompat.START);
            else drawerLayout.openDrawer(GravityCompat.START);
        });

        BottomNavigationView bottom = findViewById(R.id.bottom_navigation);
        bottom.setOnNavigationItemSelectedListener(this::onBottomItem);
        if (savedInstanceState == null) show(new FragmentHomeDashboard(), getString(R.string.homedashboardstatusbar));
    }

    private void showUser(NavigationView side) {
        View header = side.getHeaderView(0);
        if (header == null) return;
        TextView name = header.findViewById(R.id.customer_name), branch = header.findViewById(R.id.customer_business_name);
        Session.Branch b = erp.session.branch();
        if (name != null) name.setText(erp.session.userName());
        if (branch != null) branch.setText(b == null ? "" : b.name);
        menu = side.getMenu();
        menu.findItem(R.id.nav_set_upi).setVisible(erp.session.isOwnerOrAdmin());
        addAdvanced();
    }

    // ------------------------------------------------------------------ "Advanced": the other screens of the ERP

    private void addAdvanced() {
        int order = menu.findItem(R.id.nav_advanced).getOrder(), indent = Math.round(16 * getResources().getDisplayMetrics().density);
        for (int g = 0; g < ErpScreens.GROUPS.length; g++) {
            List<ErpScreens.Screen> screens = ErpScreens.of(g, erp.session.role());
            if (screens.isEmpty()) continue;
            menu.add(Menu.NONE, GROUP + g, ++order, ErpScreens.GROUPS[g]);
            for (int n = 0; n < screens.size(); n++) {
                SpannableString name = new SpannableString(screens.get(n).title);
                name.setSpan(new LeadingMarginSpan.Standard(indent), 0, name.length(), Spanned.SPAN_INCLUSIVE_EXCLUSIVE);
                menu.add(Menu.NONE, SCREEN + g * 100 + n, ++order, name);
            }
        }
        menu.add(Menu.NONE, Menu.NONE, 1000, "").setEnabled(false);          // room for the shop's name below the last row
        showAdvanced();
    }

    /** One group is open at a time, so the menu stays short. */
    private void showAdvanced() {
        menu.findItem(R.id.nav_advanced).setTitle(getString(R.string.nav_advanced) + (advancedOpen ? "  ▴" : "  ▾"));
        for (int g = 0; g < ErpScreens.GROUPS.length; g++) {
            MenuItem group = menu.findItem(GROUP + g);
            if (group == null) continue;
            boolean open = advancedOpen && openGroup == g;
            group.setIcon(open ? R.drawable.down_arrow_icon : R.drawable.ic_arrow_right);
            group.setVisible(advancedOpen);
            for (int n = 0; menu.findItem(SCREEN + g * 100 + n) != null; n++) menu.findItem(SCREEN + g * 100 + n).setVisible(open);
        }
    }

    /** true when the row belongs to "Advanced". The menu stays open while its groups are opened and closed. */
    private boolean onAdvanced(int id) {
        if (id == R.id.nav_advanced) {
            advancedOpen = !advancedOpen;
            openGroup = -1;
        } else if (id >= GROUP && id < GROUP + ErpScreens.GROUPS.length) {
            openGroup = openGroup == id - GROUP ? -1 : id - GROUP;
        } else if (id >= SCREEN && id < SCREEN + ErpScreens.GROUPS.length * 100) {
            ErpScreens.Screen s = ErpScreens.of((id - SCREEN) / 100, erp.session.role()).get((id - SCREEN) % 100);
            drawerLayout.closeDrawer(GravityCompat.START);
            ErpPageActivity.open(this, s.path, s.title);
            return true;
        } else return false;
        showAdvanced();
        return true;
    }

    private void openPagesWaiting() {
        ErpPageActivity.open(this, "/sync", getString(R.string.page_waiting_title));
    }

    private void askPermissions() {
        List<String> wanted = new ArrayList<>();
        wanted.add(Manifest.permission.CAMERA);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            wanted.add(Manifest.permission.BLUETOOTH_CONNECT);
        }
        List<String> missing = new ArrayList<>();
        for (String p : wanted) if (ContextCompat.checkSelfPermission(this, p) != PackageManager.PERMISSION_GRANTED) missing.add(p);
        if (!missing.isEmpty()) ActivityCompat.requestPermissions(this, missing.toArray(new String[0]), 1);
    }

    // ------------------------------------------------------------------ syncing

    @Override
    protected void onResume() {
        super.onResume();
        if (syncStatus == null) return;
        erp.addListener(this);
        onSyncChanged();
        timer.removeCallbacks(tick);
        timer.post(tick);
        if (erp.session.branch() == null) chooseBranch();
    }

    @Override
    protected void onPause() {
        super.onPause();
        timer.removeCallbacks(tick);
        erp.removeListener(this);
    }

    @Override
    public void onSyncChanged() {
        if (isFinishing()) return;
        if (!erp.session.isSignedIn()) {
            openLogin();
            return;
        }
        syncStatus.setText(erp.statusText());
        syncStatus.setBackgroundColor(ContextCompat.getColor(this, erp.statusIsWarning() ? R.color.red_100 : R.color.grey_10));
        String rate = RateNotice.text(erp, null);
        rateNotice.setVisibility(rate == null ? View.GONE : View.VISIBLE);
        rateNotice.setText(rate);
    }

    private void openLogin() {
        erp.removeListener(this);
        startActivity(new Intent(this, LoginActivity.class));
        finish();
    }

    // ------------------------------------------------------------------ branch

    private void chooseBranch() {
        final List<Session.Branch> branches = erp.session.branches();
        if (choosingBranch || branches.isEmpty()) return;
        final String[] names = new String[branches.size()];
        int current = 0;
        for (int i = 0; i < names.length; i++) {
            names[i] = branches.get(i).name;
            if (branches.get(i).id.equals(erp.session.branchId())) current = i;
        }
        final int[] picked = {current};
        choosingBranch = true;
        new AlertDialog.Builder(this)
                .setTitle("Which branch are you in?")
                .setSingleChoiceItems(names, current, (d, i) -> picked[0] = i)
                .setPositiveButton(R.string.ok, (d, i) -> {
                    erp.session.setBranchId(branches.get(picked[0]).id);
                    recreate();
                })
                .setCancelable(erp.session.branch() != null)
                .setOnDismissListener(d -> choosingBranch = false)
                .show();
    }

    // ------------------------------------------------------------------ navigation

    private void show(Fragment f, String text) {
        getSupportFragmentManager().popBackStack(null, FragmentManager.POP_BACK_STACK_INCLUSIVE);
        getSupportFragmentManager().beginTransaction().replace(R.id.frame_container, f).commit();
        title.setText(text);
    }

    private boolean onBottomItem(MenuItem item) {
        int id = item.getItemId();
        if (id == R.id.nav_home) show(new FragmentHomeDashboard(), getString(R.string.homedashboardstatusbar));
        else if (id == R.id.nav_group) show(new FragmentSalesDashboard(), getString(R.string.nav_sales));
        else if (id == R.id.nav_book) show(new FragmentBills(), getString(R.string.nav_transaction));
        return true;
    }

    @Override
    public boolean onNavigationItemSelected(@NonNull MenuItem item) {
        int id = item.getItemId();
        if (onAdvanced(id)) return true;
        if (id == R.id.nav_today_price) new RatesDialog(this).show();
        else if (id == R.id.nav_customer) show(new FragmentCustomer(), getString(R.string.nav_customer));
        else if (id == R.id.nav_orders) ErpPageActivity.open(this, ErpScreens.ORDERS.path, ErpScreens.ORDERS.title);
        else if (id == R.id.nav_dairy) show(new FragmentDairy(), getString(R.string.nav_dairy));
        else if (id == R.id.nav_entry) show(new FragmentItem(), getString(R.string.nav_entry));
        else if (id == R.id.nav_category) show(new FragmentCategory(), getString(R.string.nav_category));
        else if (id == R.id.nav_qrcode) new ManageQR(this).showUpiQR(0);
        else if (id == R.id.nav_set_upi) new ManageQR(this).askUpiId();
        else if (id == R.id.nav_printer) ShopPrinter.choose(this);
        else if (id == R.id.nav_sync) erp.syncNow();
        else if (id == R.id.nav_branch) chooseBranch();
        else if (id == R.id.nav_logout) signOut();
        else if (id == R.id.nav_share) {
            Intent send = new Intent(Intent.ACTION_SEND);
            send.putExtra(Intent.EXTRA_TEXT, "See our jewellery here: " + erp.session.baseUrl() + "/catalog");          // the ERP's public catalogue, without prices
            send.setType("text/plain");
            startActivity(Intent.createChooser(send, getString(R.string.nav_share)));
        }
        drawerLayout.closeDrawer(GravityCompat.START);
        return true;
    }

    private void signOut() {
        if (erp.session.pagesWaiting() > 0) {
            new AlertDialog.Builder(this).setTitle(R.string.page_waiting_title).setMessage(R.string.page_waiting_sign_out)
                    .setPositiveButton(R.string.page_show, (d, i) -> openPagesWaiting())
                    .setNegativeButton(R.string.cancel, null).show();
            return;
        }
        if (!erp.canSignOut()) {
            DialogUtils.showMessageDialog(this, "Bills or instalments are still on this phone",
                    "Open Bills and finish the waiting ones first. They can only be sent while you are signed in.", R.string.ok, 0);
            return;
        }
        new AlertDialog.Builder(this).setTitle("Log out?")
                .setPositiveButton(R.string.yes, (d, i) -> erp.signOut())
                .setNegativeButton(R.string.cancel, null).show();
    }

    @Override
    public void onBackPressed() {
        if (drawerLayout != null && drawerLayout.isDrawerVisible(GravityCompat.START)) {
            drawerLayout.closeDrawer(GravityCompat.START);
            return;
        }
        if (getSupportFragmentManager().popBackStackImmediate()) return;
        new AlertDialog.Builder(this).setTitle("Exit App").setMessage("Are you sure you want to exit?")
                .setPositiveButton(R.string.yes, (d, i) -> finishAffinity())
                .setNegativeButton(R.string.cancel, null).show();
    }
}

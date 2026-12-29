package com.kriyaniti.Expense.activity;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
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

    private DrawerLayout drawerLayout;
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
        syncStatus.setOnClickListener(v -> erp.syncNow());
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
        side.getMenu().findItem(R.id.nav_set_upi).setVisible(erp.session.isOwnerOrAdmin());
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
        if (id == R.id.nav_today_price) new RatesDialog(this).show();
        else if (id == R.id.nav_customer) show(new FragmentCustomer(), getString(R.string.nav_customer));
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

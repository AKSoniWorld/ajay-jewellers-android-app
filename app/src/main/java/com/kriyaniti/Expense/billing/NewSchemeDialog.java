package com.kriyaniti.Expense.billing;

import android.app.DatePickerDialog;
import android.app.Dialog;
import android.content.Context;
import android.view.View;
import android.widget.AutoCompleteTextView;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;

import com.kriyaniti.Expense.R;
import com.kriyaniti.Expense.erp.Dairy;
import com.kriyaniti.Expense.erp.Erp;
import com.kriyaniti.Expense.erp.Json;
import com.kriyaniti.Expense.erp.Money;
import com.kriyaniti.Expense.erp.NewScheme;
import com.kriyaniti.Expense.erp.Session;
import com.kriyaniti.Expense.model.Customer;
import com.kriyaniti.Expense.utils.ChoiceRow;
import com.kriyaniti.Expense.utils.DialogUtils;
import com.kriyaniti.Expense.utils.ListScreen;

import org.json.JSONObject;

import java.util.Calendar;
import java.util.GregorianCalendar;
import java.util.Locale;
import java.util.TimeZone;

/** Starts a dairy scheme (owner and admin). It needs internet, because the ERP gives the scheme its number. */
public final class NewSchemeDialog {

    public interface OnCreated { void created(String schemeId); }

    private static final String[] MONTHS = {"6", "11", "12"}, BONUS = {"0", "1", "2", "3"};

    private final Context ctx;
    private final Erp erp;
    private final OnCreated onCreated;

    private Dialog dialog;
    private CustomerBox customer;
    private EditText monthly;
    private ChoiceRow months, bonus;
    private Button start, create, cancel;
    private TextView total, error;
    private View progress;
    private Calendar day;
    private boolean busy;

    private NewSchemeDialog(Context ctx, OnCreated onCreated) {
        this.ctx = ctx;
        erp = Erp.get(ctx);
        this.onCreated = onCreated;
    }

    /** forWhom = null: the customer is asked for. */
    public static void open(Context ctx, Customer forWhom, OnCreated onCreated) {
        NewSchemeDialog d = new NewSchemeDialog(ctx, onCreated);
        NewScheme unsure = NewScheme.unsure(d.erp.db);
        if (d.erp.session.branch() == null) DialogUtils.showMessageDialog(ctx, "Choose a branch first", "Open the menu and tap Change branch.", R.string.ok, 0);
        else if (unsure == null) d.show(forWhom);
        else d.askAgain(unsure);
    }

    /** The last one never got a clear answer. Finish that first: another one could be the same scheme a second time. */
    private void askAgain(final NewScheme s) {
        new AlertDialog.Builder(ctx).setTitle("New scheme not confirmed")
                .setMessage("The scheme of " + s.customerName + ", " + Money.inr(s.monthlyPaise) + " a month for " + s.months + " months, got no clear answer from the ERP."
                        + "\n\nSend it again? If the ERP already has it, it will not be made twice.")
                .setPositiveButton("Send again", (d, w) -> erp.run(() -> s.send(erp.api, erp.db), new Erp.Callback<JSONObject>() {
                    @Override
                    public void onDone(JSONObject scheme) { finished(scheme); }

                    @Override
                    public void onError(String message) { notCreated(message); }
                })).setNegativeButton(R.string.cancel, null).show();
    }

    private void show(Customer forWhom) {
        dialog = DialogUtils.createDialog(ctx, R.layout.new_scheme_dialog);
        dialog.setCanceledOnTouchOutside(false);
        AutoCompleteTextView mobile = dialog.findViewById(R.id.scheme_mobile);
        customer = new CustomerBox(ctx, mobile, dialog.findViewById(R.id.scheme_name), dialog.findViewById(R.id.scheme_customer_note),
                "Existing customer", "New customer: will be saved in the ERP with this scheme", () -> error.setText(""));
        monthly = dialog.findViewById(R.id.scheme_monthly);
        start = dialog.findViewById(R.id.scheme_start);
        total = dialog.findViewById(R.id.scheme_total);
        error = dialog.findViewById(R.id.scheme_error);
        create = dialog.findViewById(R.id.scheme_create);
        cancel = dialog.findViewById(R.id.scheme_cancel);
        progress = dialog.findViewById(R.id.scheme_progress);
        months = new ChoiceRow(dialog.findViewById(R.id.scheme_months), MONTHS, v -> showTotal());
        bonus = new ChoiceRow(dialog.findViewById(R.id.scheme_bonus), BONUS, v -> showTotal());
        months.set("11");
        bonus.set("1");
        day = new GregorianCalendar(TimeZone.getTimeZone("Asia/Kolkata"));
        day.setTimeInMillis(erp.session.erpNow());
        if (forWhom != null) mobile.setText(forWhom.mobile);
        ListScreen.onType(monthly, text -> showTotal());
        start.setOnClickListener(v -> new DatePickerDialog(ctx, (view, y, m, d) -> {
            day.set(y, m, d);
            showTotal();
        }, day.get(Calendar.YEAR), day.get(Calendar.MONTH), day.get(Calendar.DAY_OF_MONTH)).show());
        cancel.setOnClickListener(v -> dialog.dismiss());
        create.setOnClickListener(v -> save());
        showTotal();
        dialog.show();
        DialogUtils.applyFullScreen(dialog);
    }

    private long monthlyPaise() { return Math.max(0, Money.rupeesToPaise(monthly.getText().toString())); }

    private void showTotal() {
        error.setText("");
        start.setText(String.format(Locale.ENGLISH, "Starts on %1$te %1$tb %1$tY", day));
        long amount = monthlyPaise(), extra = Integer.parseInt(bonus.value()) * amount;
        int n = Integer.parseInt(months.value());
        total.setText(amount == 0 ? "" : "The customer pays " + Money.inr(n * amount) + " in " + n + " months"
                + (extra == 0 ? "." : " and gets " + Money.inr(extra) + " more when everything is paid. Using the savings earlier cancels it."));
    }

    private void save() {
        if (busy) return;
        String missing = customer.problem();
        final long amount = monthlyPaise();
        if (missing == null && (amount < Dairy.LEAST_MONTHLY || amount % 100 != 0)) missing = "The monthly amount must be in whole rupees, at least " + Money.inr(Dairy.LEAST_MONTHLY);
        if (missing != null) { error.setText(missing); return; }
        final Session.Branch branch = erp.session.branch();
        final Customer known = customer.known();
        final String name = customer.name(), mobile = customer.mobile();
        final String startDay = String.format(Locale.US, "%1$tY-%1$tm-%1$td", day);
        final int n = Integer.parseInt(months.value()), extra = Integer.parseInt(bonus.value());
        setBusy(true);
        erp.run(() -> {
            String id = known != null ? known.erp_id : erp.api.ensureCustomer(name, mobile, null);
            if (known == null) erp.db.saveNewCustomer(id, name, mobile);
            return new NewScheme(id, name, branch.id, startDay, amount, n, extra).send(erp.api, erp.db);
        }, new Erp.Callback<JSONObject>() {
            @Override
            public void onDone(JSONObject scheme) {
                setBusy(false);
                dialog.dismiss();
                finished(scheme);
            }

            @Override
            public void onError(String message) {
                setBusy(false);
                if (NewScheme.unsure(erp.db) == null) {
                    error.setText(message);
                    return;
                }
                dialog.dismiss();
                notCreated(message);
            }
        });
    }

    private void finished(JSONObject scheme) {
        String number = Json.str(scheme, "schemeNo", "");
        if (Json.str(scheme, "savedEarlierAt") != null)
            DialogUtils.showMessageDialog(ctx, "Scheme " + number, "The ERP already had this scheme. It was not made again.", R.string.ok, 0);
        else android.widget.Toast.makeText(ctx, "Scheme " + number + " created", android.widget.Toast.LENGTH_LONG).show();
        erp.syncNow();
        onCreated.created(Json.str(scheme, "_id"));
    }

    private void notCreated(String message) {
        boolean unsure = NewScheme.unsure(erp.db) != null;
        DialogUtils.showMessageDialog(ctx, unsure ? "New scheme not confirmed" : "Scheme not created",
                message + (unsure ? "\n\nIt may already be in the ERP. Tap + again when the internet is back: it will not be made twice." : ""), R.string.ok, 0);
    }

    private void setBusy(boolean on) {
        busy = on;
        dialog.setCancelable(!on);
        create.setEnabled(!on);
        cancel.setEnabled(!on);
        progress.setVisibility(on ? View.VISIBLE : View.GONE);
        error.setText("");
    }
}

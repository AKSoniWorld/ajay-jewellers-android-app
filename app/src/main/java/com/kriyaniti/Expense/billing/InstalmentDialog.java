package com.kriyaniti.Expense.billing;

import android.content.Context;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;

import com.kriyaniti.Expense.R;
import com.kriyaniti.Expense.erp.Billing;
import com.kriyaniti.Expense.erp.Dairy;
import com.kriyaniti.Expense.erp.Erp;
import com.kriyaniti.Expense.erp.Instalment;
import com.kriyaniti.Expense.erp.Money;
import com.kriyaniti.Expense.erp.Session;
import com.kriyaniti.Expense.utils.DialogUtils;
import com.kriyaniti.Expense.utils.ManageQR;
import com.kriyaniti.Expense.utils.PrintText;
import com.kriyaniti.Expense.utils.Sharing;
import com.kriyaniti.Expense.utils.ShopPrinter;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Takes one or more instalments of a dairy scheme, with or without internet. Paying ahead is fine. */
public final class InstalmentDialog {

    private final Context ctx;
    private final Erp erp;
    private final String schemeId;
    private final Runnable onSaved;

    private Dairy.Scheme scheme;
    private AlertDialog dialog;
    private Spinner count;
    private PayModeChoice pay;
    private TextView error;
    private boolean busy;

    private InstalmentDialog(Context ctx, Dairy.Scheme scheme, Runnable onSaved) {
        this.ctx = ctx;
        erp = Erp.get(ctx);
        this.scheme = scheme;
        schemeId = scheme.id;
        this.onSaved = onSaved;
    }

    public static void open(Context ctx, Dairy.Scheme scheme, Runnable onSaved) {
        String why = whyNot(ctx, scheme);
        if (why == null) new InstalmentDialog(ctx, scheme, onSaved).show();
        else DialogUtils.showMessageDialog(ctx, scheme.number, why, R.string.ok, 0);
    }

    /** Why no instalment can be taken here, or null. */
    public static String whyNot(Context ctx, Dairy.Scheme s) {
        if (s.monthsLeft() == 0) return "All instalments of this scheme are paid.";
        return branchOf(ctx, s) == null ? "This scheme belongs to another branch. Its instalments are taken there. The savings can be used on a bill here." : null;
    }

    /** The branch of the scheme, or null when this user does not work there. */
    public static Session.Branch branchOf(Context ctx, Dairy.Scheme s) {
        for (Session.Branch b : Erp.get(ctx).session.branches()) if (b.id != null && b.id.equals(s.branchId)) return b;
        return null;
    }

    private void show() {
        int pad = (int) (20 * ctx.getResources().getDisplayMetrics().density);
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(pad, pad / 2, pad, 0);
        TextView who = new TextView(ctx);
        who.setText(scheme.number + "\n" + scheme.paidMonths() + " of " + scheme.months + " instalments paid");
        box.addView(who);
        count = new Spinner(ctx);
        List<String> rows = new ArrayList<>();
        for (int n = 1; n <= scheme.monthsLeft(); n++) rows.add((n == 1 ? "1 instalment: " : n + " instalments: ") + Money.inr(n * scheme.monthlyPaise));
        ArrayAdapter<String> adapter = new ArrayAdapter<>(ctx, android.R.layout.simple_spinner_item, rows);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        count.setAdapter(adapter);
        count.setMinimumHeight((int) (48 * ctx.getResources().getDisplayMetrics().density));
        box.addView(count);
        final Button qr = new Button(ctx);
        final PayModeChoice[] made = new PayModeChoice[1];
        pay = made[0] = new PayModeChoice(box, () -> qr.setVisibility("UPI".equals(made[0].mode()) ? View.VISIBLE : View.GONE));
        qr.setText(R.string.show_upi_qr);
        qr.setVisibility(View.GONE);
        qr.setOnClickListener(v -> new ManageQR(ctx).showUpiQR(amount()));
        box.addView(qr);
        error = new TextView(ctx);
        error.setTextColor(ContextCompat.getColor(ctx, R.color.validationerror));
        box.addView(error);

        ScrollView scroll = new ScrollView(ctx);                 // small phones, with the keyboard open
        scroll.addView(box);
        dialog = new AlertDialog.Builder(ctx).setTitle(scheme.customerName.isEmpty() ? scheme.number : scheme.customerName).setView(scroll)
                .setPositiveButton(R.string.collect, null).setNegativeButton(R.string.cancel, null).create();
        dialog.setCanceledOnTouchOutside(false);
        dialog.setOnShowListener(d -> {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> save());
            count.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
                @Override
                public void onItemSelected(AdapterView<?> parent, View view, int position, long id) { showAmount(); }

                @Override
                public void onNothingSelected(AdapterView<?> parent) {}
            });
            showAmount();
        });
        dialog.show();
    }

    private int instalments() { return count.getSelectedItemPosition() + 1; }

    private long amount() { return instalments() * scheme.monthlyPaise; }

    private void showAmount() {
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setText("Receive " + Money.inr(amount()));
    }

    private void save() {
        if (busy) return;
        final Dairy.Scheme now = erp.db.getScheme(schemeId);         // another till may have taken one while this was open
        if (now == null || instalments() > now.monthsLeft()) {
            error.setText(now == null ? "This scheme is not on this phone any more. Sync and try again."
                    : now.monthsLeft() == 0 ? "All instalments have been paid meanwhile." : "Only " + now.monthsLeft() + " instalments are left now.");
            return;
        }
        final Instalment i = new Instalment();
        i.clientUuid = UUID.randomUUID().toString();
        i.provisionalNo = erp.session.nextProvisionalNo();
        i.schemeId = now.id;
        i.schemeNo = now.number;
        i.branchId = now.branchId;
        i.customerName = now.customerName;
        i.customerMobile = now.customerMobile;
        i.count = instalments();
        i.amountPaise = i.count * now.monthlyPaise;
        i.madeAt = erp.session.erpNow();
        i.mode = pay.mode();
        i.ref = pay.ref();
        i.paidMonths = now.paidMonths() + i.count;
        i.months = now.months;
        i.depositedPaise = now.paidPaise + i.amountPaise;
        setBusy(true);
        erp.collect(i, new Erp.Callback<Instalment.Result>() {
            @Override
            public void onDone(Instalment.Result r) {
                setBusy(false);
                if (r.outcome == Billing.Outcome.REJECTED) {
                    error.setText(r.message);
                    return;
                }
                dialog.dismiss();
                showSaved(i, r);
                onSaved.run();
            }

            @Override
            public void onError(String message) {
                setBusy(false);
                dialog.dismiss();
                DialogUtils.showMessageDialog(ctx, "Check this instalment",
                        message + "\n\nOpen the scheme and see whether it is there before taking it again.", R.string.ok, 0);
                onSaved.run();
            }
        });
    }

    private void setBusy(boolean on) {
        busy = on;
        dialog.setCancelable(!on);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(!on);
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setEnabled(!on);
        if (on) dialog.getButton(AlertDialog.BUTTON_POSITIVE).setText("Saving…");
        else showAmount();
        error.setText("");
    }

    private void showSaved(final Instalment i, final Instalment.Result r) {
        if (DialogUtils.isGone(ctx)) return;                     // it is on the scheme's page
        final boolean done = r.outcome == Billing.Outcome.DONE;
        String message = Money.inr(i.amountPaise) + " received" + (i.customerName.isEmpty() ? "" : " from " + i.customerName) + "\n" + i.paidMonths + " of " + i.months + " instalments are paid."
                + (r.complete ? "\n\nThe scheme is complete." + (r.bonusPaise > 0 ? " The bonus of " + Money.inr(r.bonusPaise) + " has been added to the savings." : "") : "")
                + (done ? "" : "\n\nThe ERP could not be reached. Provisional number: " + i.provisionalNo
                + "\nIt will be sent, and get its receipt number, when the app is open and the internet is back.");
        AlertDialog.Builder b = new AlertDialog.Builder(ctx).setTitle(done ? "Receipt " + r.receiptNo : "Saved on this phone").setMessage(message).setCancelable(false)
                .setPositiveButton(R.string.done, null).setNeutralButton("Print", null);
        if (done) b.setNegativeButton("Share PDF", null);
        final AlertDialog saved = b.create();
        saved.setOnShowListener(d -> {                           // printing or sharing keeps this message open
            saved.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> print(ctx, i, scheme, done ? r.receiptNo : null));
            if (done) saved.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener(v -> Sharing.dairyReceipt(ctx, r.receiptNo, true));
        });
        saved.show();
    }

    /** The slip of the small printer. receiptNo = null: not in the ERP yet. */
    public static void print(Context ctx, Instalment i, Dairy.Scheme s, String receiptNo) {
        Session.Branch b = branchOf(ctx, s);
        ShopPrinter.print(ctx, PrintText.instalment(i, PayModeChoice.name(ctx, i.mode), b == null ? "" : b.name, b == null ? "" : b.address, receiptNo));
    }
}

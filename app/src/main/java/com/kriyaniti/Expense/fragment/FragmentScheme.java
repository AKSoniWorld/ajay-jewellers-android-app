package com.kriyaniti.Expense.fragment;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;

import com.kriyaniti.Expense.R;
import com.kriyaniti.Expense.adapter.SchemeAdapter;
import com.kriyaniti.Expense.billing.InstalmentDialog;
import com.kriyaniti.Expense.billing.PayModeChoice;
import com.kriyaniti.Expense.erp.Dairy;
import com.kriyaniti.Expense.erp.Erp;
import com.kriyaniti.Expense.erp.Instalment;
import com.kriyaniti.Expense.erp.Json;
import com.kriyaniti.Expense.erp.Money;
import com.kriyaniti.Expense.erp.Sale;
import com.kriyaniti.Expense.model.WaitingBill;
import com.kriyaniti.Expense.utils.Sharing;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

/** One dairy scheme: its figures from this phone, payments and balance history from the ERP. */
public class FragmentScheme extends Fragment implements Erp.SyncListener {

    private Erp erp;
    private String id, shown = "";
    private JSONObject details;                 // null: not loaded
    private String loading;                     // what is said in place of the lists
    private int request;

    public static FragmentScheme newInstance(String schemeId) {
        FragmentScheme f = new FragmentScheme();
        Bundle b = new Bundle();
        b.putString("scheme", schemeId);
        f.setArguments(b);
        return f;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle state) {
        View root = inflater.inflate(R.layout.fragment_scheme, container, false);
        erp = Erp.get(requireContext());
        id = requireArguments().getString("scheme");
        shown = "";
        return root;
    }

    // ------------------------------------------------------------------ figures

    private void refresh() {
        View root = getView();
        if (root == null || !isAdded()) return;
        final Dairy.Scheme s = erp.db.getScheme(id);
        root.findViewById(R.id.scheme_content).setVisibility(s == null ? View.GONE : View.VISIBLE);
        root.findViewById(R.id.scheme_missing).setVisibility(s == null ? View.VISIBLE : View.GONE);
        if (s == null) return;
        long now = erp.session.erpNow();
        text(R.id.scheme_customer, s.customerName.isEmpty() ? s.number : s.customerName);
        text(R.id.scheme_about, s.number + "\n" + Money.inr(s.monthlyPaise) + " a month for " + s.months + " months, " + (s.bonus ? "with bonus" : "no bonus")
                + "\n" + day(s.startAt) + " to " + day(s.endsAt()));
        View call = root.findViewById(R.id.scheme_call);
        call.setVisibility(s.customerMobile.isEmpty() ? View.GONE : View.VISIBLE);
        call.setOnClickListener(v -> startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + s.customerMobile))));

        String note = SchemeAdapter.note(s, now);
        TextView status = root.findViewById(R.id.scheme_status);
        status.setText(note.isEmpty() ? "Running" : note);
        status.setTextColor(ContextCompat.getColor(requireContext(), SchemeAdapter.isBehind(s, now) ? R.color.validationerror : R.color.grey_80));
        text(R.id.scheme_paid, Money.inr(s.paidPaise));
        text(R.id.scheme_balance, Money.inr(s.balancePaise));
        text(R.id.scheme_count, s.paidMonths() + " of " + s.months);
        text(R.id.scheme_due, String.valueOf(s.due(now)));
        text(R.id.scheme_bonus_note, !s.bonus ? "" : s.bonusLost ? "The bonus was cancelled because the savings were used before the scheme was complete."
                : s.bonusAdded ? "The bonus has been added to the balance." : "The bonus is added when every instalment is paid. Using the savings earlier cancels it.");
        root.findViewById(R.id.scheme_bonus_note).setVisibility(s.bonus ? View.VISIBLE : View.GONE);

        String why = InstalmentDialog.whyNot(requireContext(), s);
        View collect = root.findViewById(R.id.scheme_collect);
        collect.setVisibility(why == null ? View.VISIBLE : View.GONE);
        collect.setOnClickListener(v -> InstalmentDialog.open(requireContext(), s, this::changed));
        text(R.id.scheme_collect_note, why == null || s.monthsLeft() == 0 ? "" : why);
        root.findViewById(R.id.scheme_collect_note).setVisibility(why == null || s.monthsLeft() == 0 ? View.GONE : View.VISIBLE);
        showLists(s);

        String figures = s.paidPaise + "/" + s.balancePaise + "/" + s.waitingPaise;
        if (!figures.equals(shown)) {                            // also the first time
            shown = figures;
            load(s);
        }
    }

    private void changed() { refresh(); }

    private void text(int view, String text) { ((TextView) requireView().findViewById(view)).setText(text); }

    private static String day(long ms) { return format("d MMM yyyy", ms); }

    private static String format(String pattern, long ms) {
        SimpleDateFormat f = new SimpleDateFormat(pattern, Locale.ENGLISH);
        f.setTimeZone(TimeZone.getTimeZone("Asia/Kolkata"));
        return ms <= 0 ? "" : f.format(new Date(ms));
    }

    // ------------------------------------------------------------------ payments and history

    private void load(final Dairy.Scheme s) {
        if (InstalmentDialog.branchOf(requireContext(), s) == null) {
            loading = "Payments and history are shown at the scheme's own branch.";
            showLists(s);
            return;
        }
        final int mine = ++request;
        if (details == null) loading = "Loading…";
        showLists(s);
        erp.run(() -> erp.api.get("/dairy/schemes/" + id), new Erp.Callback<JSONObject>() {
            @Override
            public void onDone(JSONObject o) {
                if (mine != request || !isAdded() || getView() == null) return;
                details = o;
                loading = null;
                showLists(erp.db.getScheme(id));
                if (o.optLong("paidPaise") != s.paidPaise - s.waitingPaise) erp.syncNow();       // paid at another till a moment ago
            }

            @Override
            public void onError(String message) {
                if (mine != request || !isAdded() || getView() == null) return;
                if (details == null) loading = message;
                showLists(erp.db.getScheme(id));
            }
        });
    }

    private void showLists(final Dairy.Scheme s) {
        View root = getView();
        if (root == null || s == null) return;
        LinearLayout payments = root.findViewById(R.id.scheme_payments), history = root.findViewById(R.id.scheme_history);
        payments.removeAllViews();
        history.removeAllViews();
        for (WaitingBill w : erp.db.getWaitingInstalments(id)) {
            boolean refused = "FAILED".equals(w.status);
            row(payments, w.provisional_no, count(w.item_count), format("d MMM yyyy, h:mm a", w.made_at), Money.inr(w.amount_paise),
                    refused ? "Refused by the ERP: " + w.error + "\nSee Bills." : "Waiting to be sent", refused, null);
        }
        JSONArray paid = Json.arr(details, "payments"), ledger = Json.arr(details, "ledger");
        for (int i = 0; i < paid.length(); i++) {
            final JSONObject p = paid.optJSONObject(i);
            if (p == null) continue;
            row(payments, Json.str(p, "receiptNo", ""), PayModeChoice.name(requireContext(), Json.str(p, "mode", "")) + ", " + count(p.optInt("monthsCovered", 1)),
                    format("d MMM yyyy, h:mm a", Sale.fromIso(Json.str(p, "at"))), Money.inr(p.optLong("amountPaise")), "", false, () -> open(p, s));
        }
        for (int i = 0; i < ledger.length(); i++) {
            JSONObject e = ledger.optJSONObject(i);
            if (e == null) continue;
            boolean out = "DEBIT".equals(Json.str(e, "direction"));
            row(history, kind(Json.str(e, "kind", "")), Json.str(e, "invoiceNumber", Json.str(e, "note", "")), format("d MMM yyyy, h:mm a", Sale.fromIso(Json.str(e, "at"))),
                    (out ? "-" : "+") + Money.inr(e.optLong("amountPaise")), "Balance " + Money.inr(e.optLong("balanceAfter")), false, null);
        }
        ((TextView) root.findViewById(R.id.scheme_payments_note)).setText(loading != null ? loading : payments.getChildCount() == 0 ? "No payments yet" : paid.length() > 0 ? "Tap a payment to share or print its receipt." : "");
        root.findViewById(R.id.scheme_history_title).setVisibility(history.getChildCount() == 0 ? View.GONE : View.VISIBLE);
    }

    private static String count(int n) { return n == 1 ? "1 instalment" : n + " instalments"; }

    private static String kind(String k) {
        switch (k) {
            case "PAYMENT": return "Instalment paid";
            case "BONUS": return "Bonus added";
            case "INVOICE": return "Used on a bill";
            case "MANUAL": return "Correction";
            case "GOLD_CONVERSION": return "Converted to gold";
            case "GOLD_REVERSAL": return "Gold conversion reversed";
            default: return k;
        }
    }

    /** The row of the bills list, used here as well. */
    private void row(LinearLayout list, String title, String sub, String date, String amount, String note, boolean red, final Runnable onTap) {
        View v = LayoutInflater.from(requireContext()).inflate(R.layout.bill_row, list, false);
        ((TextView) v.findViewById(R.id.bill_number)).setText(title);
        ((TextView) v.findViewById(R.id.bill_customer)).setText(sub);
        ((TextView) v.findViewById(R.id.bill_date)).setText(date);
        ((TextView) v.findViewById(R.id.bill_amount)).setText(amount);
        TextView n = v.findViewById(R.id.bill_note);
        n.setText(note);
        n.setVisibility(note.isEmpty() ? View.GONE : View.VISIBLE);
        n.setTextColor(ContextCompat.getColor(requireContext(), red ? R.color.validationerror : R.color.grey_60));
        if (onTap != null) v.setOnClickListener(x -> onTap.run());
        list.addView(v);
    }

    private void open(final JSONObject p, final Dairy.Scheme s) {
        final String no = Json.str(p, "receiptNo", "");
        new AlertDialog.Builder(requireContext()).setTitle(no + "  " + Money.inr(p.optLong("amountPaise")))
                .setItems(new String[]{"Share PDF", "Open or print PDF", "Print on the small printer"}, (d, which) -> {
                    if (which < 2) Sharing.dairyReceipt(requireContext(), no, which == 0);
                    else InstalmentDialog.print(requireContext(), slip(p, s), s, no);
                }).show();
    }

    private static Instalment slip(JSONObject p, Dairy.Scheme s) {
        Instalment i = new Instalment();
        i.schemeNo = s.number;
        i.customerName = s.customerName;
        i.customerMobile = s.customerMobile;
        i.count = p.optInt("monthsCovered", 1);
        i.amountPaise = p.optLong("amountPaise");
        i.madeAt = Sale.fromIso(Json.str(p, "at"));
        i.mode = Json.str(p, "mode", "CASH");
        i.ref = Json.str(p, "ref", "");
        i.months = s.months;
        i.depositedPaise = p.optLong("paidPaiseAfter");
        i.paidMonths = p.optInt("paidMonthsAfter");
        return i;
    }

    // ------------------------------------------------------------------

    @Override
    public void onSyncChanged() {
        if (isAdded() && !erp.isSyncing()) refresh();
    }

    @Override
    public void onResume() {
        super.onResume();
        erp.addListener(this);
        refresh();
    }

    @Override
    public void onPause() {
        erp.removeListener(this);
        super.onPause();
    }
}

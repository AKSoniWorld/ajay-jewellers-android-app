package com.kriyaniti.Expense.billing;

import android.app.Dialog;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.kriyaniti.Expense.R;
import com.kriyaniti.Expense.erp.Dairy;
import com.kriyaniti.Expense.erp.Erp;
import com.kriyaniti.Expense.erp.Money;
import com.kriyaniti.Expense.erp.Sale;
import com.kriyaniti.Expense.model.Customer;
import com.kriyaniti.Expense.utils.ListScreen;

import java.util.ArrayList;
import java.util.List;

/** Dairy savings on a bill (bill_dialog.xml): the customer's schemes that hold money, from any branch, and how much to use of each. */
final class DairyFields {

    /** What the bill can still take from savings when this much comes from other schemes. */
    interface Room { long left(long usedFromOthers); }

    private static class Row {
        Dairy.Scheme scheme;
        View view;
        TextView balance;
        EditText amount;
        CheckBox agree;

        long paise() { return Math.max(0, Money.rupeesToPaise(amount.getText().toString())); }
    }

    private final Erp erp;
    private final View box;
    private final LinearLayout list;
    private final Runnable onChange;
    private final Room room;
    private final List<Row> rows = new ArrayList<>();
    private String customerId;

    DairyFields(Dialog dialog, Runnable onChange, Room room) {
        erp = Erp.get(dialog.getContext());
        box = dialog.findViewById(R.id.bill_dairy);
        list = dialog.findViewById(R.id.bill_dairy_rows);
        this.onChange = onChange;
        this.room = room;
    }

    /** customer = null: not known yet, so there is nothing saved. */
    void show(Customer customer) {
        customerId = customer == null ? null : customer.erp_id;
        rows.clear();
        list.removeAllViews();
        refresh();
    }

    /** The savings may have changed with a sync. What was typed stays. */
    void refresh() {
        List<Dairy.Scheme> now = customerId == null ? new ArrayList<Dairy.Scheme>() : erp.db.getSchemesOf(customerId);
        for (Dairy.Scheme s : now) {
            Row row = null;
            for (Row r : rows) if (r.scheme.id.equals(s.id)) row = r;
            if (row == null && s.balancePaise <= 0) continue;
            if (row == null) row = add(s);
            row.scheme = s;
            row.balance.setText(s.number + "\nBalance " + Money.inr(s.balancePaise) + (s.waitingPaise > 0 ? ", with " + Money.inr(s.waitingPaise) + " not sent yet" : ""));
            showAgree(row);
        }
        box.setVisibility(rows.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private Row add(Dairy.Scheme s) {
        final Row r = new Row();
        r.scheme = s;
        r.view = LayoutInflater.from(list.getContext()).inflate(R.layout.bill_dairy_row, list, false);
        r.balance = r.view.findViewById(R.id.dairy_balance);
        r.amount = r.view.findViewById(R.id.dairy_use);
        r.agree = r.view.findViewById(R.id.dairy_agree);
        ListScreen.onType(r.amount, text -> {
            showAgree(r);
            onChange.run();
        });
        r.agree.setOnCheckedChangeListener((b, on) -> onChange.run());
        r.view.findViewById(R.id.dairy_use_all).setOnClickListener(v -> {
            long all = Math.min(r.scheme.balancePaise, room.left(sum() - r.paise()));
            r.amount.setText(all <= 0 ? "" : Money.input(all));
        });
        rows.add(r);
        list.addView(r.view);
        return r;
    }

    private void showAgree(Row r) {
        boolean ask = r.paise() > 0 && r.scheme.losesBonusIfUsed();
        r.agree.setVisibility(ask ? View.VISIBLE : View.GONE);
        if (!ask && r.agree.isChecked()) r.agree.setChecked(false);
    }

    private long sum() {
        long sum = 0;
        for (Row r : rows) sum += r.paise();
        return sum;
    }

    List<Sale.DairyUse> used() {
        List<Sale.DairyUse> out = new ArrayList<>();
        for (Row r : rows) if (r.paise() > 0) out.add(new Sale.DairyUse(r.scheme.id, r.scheme.number, r.paise(), r.scheme.losesBonusIfUsed() && r.agree.isChecked()));
        return out;
    }

    /** More than there is, or null. Said while typing. */
    String tooMuch() {
        if (used().size() > Dairy.MAX_ON_BILL) return "A bill can use at most " + Dairy.MAX_ON_BILL + " dairy schemes";
        for (Row r : rows) if (r.paise() > 0 && r.paise() > r.scheme.balancePaise) return "Dairy scheme " + r.scheme.number + " has only " + Money.inr(Math.max(0, r.scheme.balancePaise));
        return null;
    }

    /** Why the bill cannot be finished like this, or null. */
    String problem() {
        String tooMuch = tooMuch();
        if (tooMuch != null) return tooMuch;
        for (Row r : rows) {
            if (r.paise() > 0 && r.scheme.losesBonusIfUsed() && !r.agree.isChecked()) return "Using " + r.scheme.number + " now cancels its bonus. Tick the box if the customer agrees.";
        }
        return null;
    }
}

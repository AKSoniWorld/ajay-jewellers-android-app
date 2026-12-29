package com.kriyaniti.Expense.utils;

import android.content.Context;
import android.text.InputType;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;

import com.kriyaniti.Expense.R;
import com.kriyaniti.Expense.erp.Erp;
import com.kriyaniti.Expense.erp.Json;
import com.kriyaniti.Expense.erp.Money;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Today's rates of this branch: selling, and buying old gold and silver. Everyone can see them.
 * The admin changes head office's rates, which every branch without a rate of its own follows.
 * A branch owner changes the branch's own selling rates. Buying rates are the same in all branches.
 */
public class RatesDialog {

    private static final String[][] ROWS = {{"SALE", "GOLD_24K", "Gold 24K"}, {"SALE", "GOLD_22K", "Gold 22K"}, {"SALE", "GOLD_18K", "Gold 18K"}, {"SALE", "SILVER", "Silver"},
            {"EXCHANGE", "GOLD_22K", "Old gold, 22K"}, {"EXCHANGE", "SILVER", "Old silver"}};

    /** One rate as it is shown, and what it was before. */
    private static class Row {
        String kind, grade;
        long now;                   // what this user may change: head office's rate for the admin, the branch's for its owner. 0 = none
        boolean own;                // the branch has its own rate
        EditText box;               // null when it can only be read
    }

    private static class Change {
        String path;
        JSONObject body;
    }

    private final Context ctx;
    private final Erp erp;
    private final boolean admin;
    private final List<Row> rows = new ArrayList<>();

    public RatesDialog(Context context) {
        ctx = context;
        erp = Erp.get(context);
        admin = erp.session.isAdmin();
    }

    public void show() {
        boolean owner = !admin && erp.session.isOwnerOrAdmin() && erp.session.branch() != null;
        int pad = (int) (20 * ctx.getResources().getDisplayMetrics().density);
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(pad, pad / 2, pad, 0);
        Map<String, Long> sale = erp.session.rates("SALE"), buy = erp.session.rates("EXCHANGE");

        for (String[] r : ROWS) {
            Row row = new Row();
            row.kind = r[0];
            row.grade = r[1];
            boolean selling = "SALE".equals(row.kind);
            Long used = (selling ? sale : buy).get(row.grade), headOffice = selling ? erp.session.headOfficeRateIfDifferent(row.grade) : null;
            row.own = headOffice != null;
            long usedNow = used == null ? 0 : used;
            row.now = admin && row.own ? headOffice : usedNow;
            boolean canEdit = admin || (owner && selling);

            if (row.grade.equals("GOLD_24K") || (!selling && row.grade.equals("GOLD_22K"))) heading(box, selling ? "Selling, ₹ per gram" : "Buying old gold and silver, ₹ per gram", pad);
            TextView label = new TextView(ctx);
            label.setTextSize(16);
            label.setPadding(0, pad / 4, 0, pad / 4);
            box.addView(label);
            if (canEdit) {
                label.setText(r[2] + (!row.own ? "" : admin ? "\nHead office's rate. This branch has its own: " + Money.inr(usedNow)
                        : "\nThis branch's own rate. Empty = head office's" + (headOffice > 0 ? ", " + Money.inr(headOffice) : "")));
                row.box = new EditText(ctx);
                row.box.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
                row.box.setText(row.now == 0 ? "" : Money.input(row.now));
                box.addView(row.box);
            } else {
                label.setText(r[2] + ":  " + (usedNow == 0 ? "not set" : Money.inr(usedNow) + (row.own ? " (this branch's own rate)" : "")));
            }
            rows.add(row);
        }
        ScrollView scroll = new ScrollView(ctx);
        scroll.addView(box);
        AlertDialog.Builder b = new AlertDialog.Builder(ctx).setTitle("Today's rate").setView(scroll);
        if (admin || owner) b.setPositiveButton("Save", (d, w) -> save(false)).setNegativeButton(R.string.cancel, null);
        else b.setPositiveButton(R.string.ok, null);
        b.show();
    }

    private void heading(LinearLayout box, String text, int pad) {
        TextView t = new TextView(ctx);
        t.setText(text);
        t.setTextSize(13);
        t.setPadding(0, pad / 2, 0, 0);
        box.addView(t);
    }

    private void save(final boolean confirmed) {
        final List<Change> changes = new ArrayList<>();
        boolean bigChange = false;
        for (Row r : rows) {
            if (r.box == null) continue;
            String typed = r.box.getText().toString().trim();
            long now = Money.rupeesToPaise(typed);
            boolean gold = r.grade.startsWith("GOLD_");
            JSONObject body = Json.obj("metal", gold ? "GOLD" : "SILVER");
            if (gold) Json.put(body, "karat", Integer.parseInt(r.grade.substring(5, 7)));
            Change c = new Change();
            c.body = body;
            c.path = admin ? "/rates" : "/rates/branch/" + erp.session.branchId();
            if (typed.isEmpty() && !admin && r.own) c.path += "/clear";           // back to head office's rate
            else {
                if (now <= 0 || now == r.now) continue;
                if (r.now > 0 && Math.abs(now - r.now) * 10 > r.now) bigChange = true;
                if (admin) Json.put(body, "kind", r.kind);
                Json.put(body, "ratePerGramPaise", now);
                Json.put(body, "reason", "Daily rate from the phone app");
                if (confirmed) Json.put(body, "confirmLargeChange", true);
            }
            changes.add(c);
        }
        if (changes.isEmpty()) return;
        if (bigChange && !confirmed) {
            new AlertDialog.Builder(ctx).setTitle("Change of more than 10%")
                    .setMessage("A rate is changing by more than 10%. Is it typed correctly?")
                    .setPositiveButton("Yes, save", (d, w) -> save(true))
                    .setNegativeButton(R.string.cancel, null).show();
            return;
        }
        erp.run(() -> {
            for (Change c : changes) erp.api.post(c.path, c.body);
            return true;
        }, new Erp.Callback<Boolean>() {
            @Override
            public void onDone(Boolean ok) {
                Toast.makeText(ctx, "Rates saved in the ERP", Toast.LENGTH_SHORT).show();
                erp.syncNow();
            }

            @Override
            public void onError(String message) {
                Toast.makeText(ctx, message, Toast.LENGTH_LONG).show();
                erp.syncNow();
            }
        });
    }
}

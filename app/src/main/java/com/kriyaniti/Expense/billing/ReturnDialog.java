package com.kriyaniti.Expense.billing;

import android.app.Dialog;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;

import com.kriyaniti.Expense.R;
import com.kriyaniti.Expense.erp.Erp;
import com.kriyaniti.Expense.erp.ItemReturn;
import com.kriyaniti.Expense.erp.Json;
import com.kriyaniti.Expense.erp.Money;
import com.kriyaniti.Expense.utils.DialogUtils;
import com.kriyaniti.Expense.utils.ListScreen;
import com.kriyaniti.Expense.utils.Sharing;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** Takes all or some items of a finished bill back. What they are worth is worked out by the ERP, from the bill itself. */
public class ReturnDialog {

    private final Context ctx;
    private final Erp erp;
    private final String billId, number;
    private final Runnable onChanged;
    private final Handler later = new Handler(Looper.getMainLooper());

    private Dialog dialog;
    private LinearLayout rows;
    private View money, dueBox, progress;
    private TextView amountsView, totalView, errorView;
    private EditText dueView, advanceView, reasonView;
    private Button saveButton, closeButton;
    private PayFields pay;

    private List<ItemReturn.Item> items;
    private ItemReturn.Quote quote;
    private JSONArray quotedLines;                       // what the amounts on screen are for
    private int asked;
    private boolean filling, busy;

    /** onChanged: the bill list should be loaded again. */
    public ReturnDialog(Context context, String billId, String number, Runnable onChanged) {
        ctx = context;
        erp = Erp.get(context);
        this.billId = billId;
        this.number = number;
        this.onChanged = onChanged;
    }

    public void open() {
        final JSONObject unsure = ItemReturn.unsure(erp.db, billId);
        if (unsure != null) {
            // The last return of this bill never got a clear answer. Finish that one first: a new one could take the same pieces back again.
            new AlertDialog.Builder(ctx).setTitle("Return not confirmed")
                    .setMessage(Json.str(unsure, "text", "A return of this bill") + "\n\nThis got no clear answer from the ERP. Send it again? If the ERP already has it, it will not be recorded twice.")
                    .setPositiveButton("Send again", (d, w) -> send(unsure.optJSONObject("body"), Json.str(unsure, "text", ""), unsure.optLong("madeAt")))
                    .setNegativeButton(R.string.cancel, null).show();
            return;
        }
        erp.run(() -> erp.api.post("/pos/invoices/" + billId + "/return-quote", new JSONObject()), new Erp.Callback<JSONObject>() {
            @Override
            public void onDone(JSONObject answer) {
                if (answer.isNull("quote")) DialogUtils.showMessageDialog(ctx, "Bill " + number, "Everything on this bill has been returned already.", R.string.ok, 0);
                else show(answer);
            }

            @Override
            public void onError(String message) {
                DialogUtils.showMessageDialog(ctx, "Not possible now", message, R.string.ok, 0);
            }
        });
    }

    private void show(JSONObject answer) {
        if (DialogUtils.isGone(ctx)) return;
        items = ItemReturn.items(answer);
        dialog = DialogUtils.createDialog(ctx, R.layout.return_dialog);
        dialog.setCanceledOnTouchOutside(false);
        ((TextView) dialog.findViewById(R.id.return_title)).setText("Return items of " + number);
        rows = dialog.findViewById(R.id.return_items);
        money = dialog.findViewById(R.id.return_money);
        amountsView = dialog.findViewById(R.id.return_amounts);
        dueBox = dialog.findViewById(R.id.return_due_box);
        dueView = dialog.findViewById(R.id.return_due);
        advanceView = dialog.findViewById(R.id.return_advance);
        reasonView = dialog.findViewById(R.id.return_reason);
        totalView = dialog.findViewById(R.id.return_total);
        errorView = dialog.findViewById(R.id.return_error);
        progress = dialog.findViewById(R.id.return_progress);
        saveButton = dialog.findViewById(R.id.return_save);
        closeButton = dialog.findViewById(R.id.return_close);
        pay = new PayFields(dialog, this::recalculate);
        ListScreen.onType(dueView, text -> recalculate());
        ListScreen.onType(advanceView, text -> recalculate());
        Button all = dialog.findViewById(R.id.return_all);
        all.setVisibility(items.size() > 1 || items.get(0).left > 1 ? View.VISIBLE : View.GONE);
        all.setOnClickListener(v -> {
            if (busy) return;
            for (ItemReturn.Item i : items) {
                i.qty = i.left;
                i.huids.clear();
            }
            picksChanged();
        });
        closeButton.setOnClickListener(v -> dialog.dismiss());
        saveButton.setOnClickListener(v -> check());
        dialog.setOnDismissListener(d -> later.removeCallbacksAndMessages(null));
        picksChanged();
        dialog.show();
        DialogUtils.applyFullScreen(dialog);
    }

    // ------------------------------------------------------------------ what came back

    private void showItems() {
        rows.removeAllViews();
        for (final ItemReturn.Item i : items) {
            View row = LayoutInflater.from(ctx).inflate(R.layout.return_row, rows, false);
            ((TextView) row.findViewById(R.id.return_row_name)).setText(i.name + "\n" + i.sku + ", " + i.left + " of " + i.sold + " with the customer");
            ((TextView) row.findViewById(R.id.return_row_qty)).setText(String.valueOf(i.qty));
            Button less = row.findViewById(R.id.return_row_less), more = row.findViewById(R.id.return_row_more);
            less.setEnabled(i.qty > 0);
            more.setEnabled(i.qty < i.left);
            less.setOnClickListener(v -> change(i, i.qty - 1));
            more.setOnClickListener(v -> change(i, i.qty + 1));
            TextView huids = row.findViewById(R.id.return_row_huids);
            huids.setVisibility(i.needsHuid() ? View.VISIBLE : View.GONE);
            huids.setText("HUID: " + (i.huids.isEmpty() ? "tap to choose" : android.text.TextUtils.join(", ", i.huids)) + "  (" + i.huids.size() + " of " + i.qty + ")");
            huids.setOnClickListener(v -> chooseHuids(i));
            rows.addView(row);
        }
    }

    private void change(ItemReturn.Item i, int qty) {
        if (busy || qty < 0 || qty > i.left) return;
        i.qty = qty;
        while (i.huids.size() > qty) i.huids.remove(i.huids.size() - 1);
        picksChanged();
    }

    private void chooseHuids(final ItemReturn.Item i) {
        if (busy) return;
        final String[] names = i.huidsLeft.toArray(new String[0]);
        final boolean[] checked = new boolean[names.length];
        final List<String> picked = new ArrayList<>(i.huids);                   // in the order they were tapped
        for (int at = 0; at < names.length; at++) checked[at] = picked.contains(names[at]);
        new AlertDialog.Builder(ctx).setTitle("Which HUID came back?")
                .setMultiChoiceItems(names, checked, (d, at, on) -> {
                    picked.remove(names[at]);
                    if (!on) return;
                    picked.add(names[at]);
                    if (picked.size() > i.qty) {                                // one per piece: the first one makes room
                        int first = i.huidsLeft.indexOf(picked.remove(0));
                        checked[first] = false;
                        ((AlertDialog) d).getListView().setItemChecked(first, false);
                    }
                })
                .setPositiveButton(R.string.ok, (d, w) -> {
                    i.huids.clear();
                    i.huids.addAll(picked);
                    picksChanged();
                })
                .setNegativeButton(R.string.cancel, null).show();
    }

    /** The amounts on screen no longer fit what is chosen: ask the ERP again, a moment after the last tap. */
    private void picksChanged() {
        showItems();
        quote = null;
        asked++;
        progress.setVisibility(View.GONE);
        later.removeCallbacksAndMessages(null);
        recalculate();
        final JSONArray lines = ItemReturn.lines(items);
        if (lines != null) later.postDelayed(() -> ask(lines), 350);
    }

    private void ask(final JSONArray lines) {
        final int mine = ++asked;
        progress.setVisibility(View.VISIBLE);
        erp.run(() -> erp.api.post("/pos/invoices/" + billId + "/return-quote", Json.obj("lines", lines)), new Erp.Callback<JSONObject>() {
            @Override
            public void onDone(JSONObject answer) {
                if (mine != asked || !dialog.isShowing()) return;
                progress.setVisibility(View.GONE);
                quote = ItemReturn.quote(answer);
                quotedLines = lines;
                if (quote == null) {
                    errorView.setText("Everything on this bill has been returned already.");
                    return;
                }
                filling = true;
                dueView.setText(quote.suggestedDue == 0 ? "" : Money.input(quote.suggestedDue));
                advanceView.setText(quote.suggestedAdvance == 0 ? "" : Money.input(quote.suggestedAdvance));
                pay.reset();
                filling = false;
                recalculate();
            }

            @Override
            public void onError(String message) {
                if (mine != asked || !dialog.isShowing()) return;
                progress.setVisibility(View.GONE);
                errorView.setText(message);
            }
        });
    }

    // ------------------------------------------------------------------ how the value is given back

    private long due() { return Math.max(0, Money.rupeesToPaise(dueView.getText().toString())); }
    private long advance() { return Math.max(0, Money.rupeesToPaise(advanceView.getText().toString())); }

    private void recalculate() {
        if (filling) return;
        money.setVisibility(quote == null ? View.GONE : View.VISIBLE);
        saveButton.setEnabled(false);
        if (quote == null) {
            totalView.setText("");
            boolean huidMissing = false;
            for (ItemReturn.Item i : items) huidMissing |= !i.isComplete();
            errorView.setText(huidMissing ? "Choose the HUID of each piece that came back" : "");
            return;
        }
        StringBuilder b = new StringBuilder("Items: ").append(Money.inr(quote.itemsAmount));
        if (quote.discount > 0) b.append("\nTheir share of the discount").append(quote.gst > 0 ? ", without GST" : "").append(": -").append(Money.inr(quote.discount));
        if (quote.gst > 0) b.append("\nGST on them: ").append(Money.inr(quote.gst));
        long roundOff = quote.value - quote.itemsAmount + quote.discount - quote.gst;
        if (roundOff != 0) b.append("\nRound off: ").append(Money.inr(roundOff));
        if (quote.points > 0) b.append("\nGoes back as ").append(quote.points).append(" loyalty points: -").append(Money.inr(quote.pointsValue));
        if (quote.customerDue > 0) b.append("\nThe customer owes ").append(Money.inr(quote.customerDue)).append(quote.billDue > 0 ? ", of which " + Money.inr(quote.billDue) + " is from this bill" : "");
        amountsView.setText(b.toString());
        dueBox.setVisibility(quote.customerDue > 0 ? View.VISIBLE : View.GONE);
        filling = true;
        pay.fill(quote.money - due() - advance());
        filling = false;
        totalView.setText("To give back " + Money.inr(quote.money));
        String problem = quote.problem(due(), advance(), pay.sum());
        errorView.setText(problem == null ? "" : problem);
        saveButton.setEnabled(!busy && problem == null);
    }

    private void check() {
        if (busy || quote == null || quote.problem(due(), advance(), pay.sum()) != null) return;
        String reason = reasonView.getText().toString().trim();
        if (reason.length() < 3) {
            errorView.setText("Enter the reason");
            return;
        }
        int pieces = 0;
        for (ItemReturn.Item i : items) pieces += i.qty;
        final String text = "Return on bill " + number + ": " + (pieces == 1 ? "1 piece" : pieces + " pieces") + ", " + Money.inr(quote.value);
        final JSONObject body = ItemReturn.body(reason, quotedLines, pay.toJson(), advance(), due());
        String how = pay.text() + (advance() > 0 ? "\nKept as advance: " + Money.inr(advance()) : "") + (due() > 0 ? "\nOff the due: " + Money.inr(due()) : "")
                + (quote.points > 0 ? "\nLoyalty points back: " + quote.points : "");
        new AlertDialog.Builder(ctx).setTitle(pieces == 1 ? "Take 1 piece back?" : "Take " + pieces + " pieces back?").setMessage(how.trim() + "\n\nThis cannot be undone.")
                .setPositiveButton(R.string.return_save, (d, w) -> send(body, text, System.currentTimeMillis())).setNegativeButton(R.string.back, null).show();
    }

    private void send(final JSONObject body, final String text, final long madeAt) {
        if (busy || body == null) return;
        setBusy(true);
        erp.run(() -> ItemReturn.send(erp.api, erp.db, billId, body, text, madeAt), new Erp.Callback<JSONObject>() {
            @Override
            public void onDone(JSONObject note) {
                setBusy(false);
                if (dialog != null) dialog.dismiss();
                erp.syncNow();                                                   // the pieces are in stock again
                onChanged.run();
                showSaved(note);
            }

            @Override
            public void onError(String message) {
                setBusy(false);
                if (ItemReturn.unsure(erp.db, billId) != null) {
                    if (dialog != null) dialog.dismiss();
                    DialogUtils.showMessageDialog(ctx, "Return not confirmed", message + "\n\nIt may already be in the ERP. Open this bill and tap Return items again when the internet is back: it will not be recorded twice.", R.string.ok, 0);
                    onChanged.run();
                    return;
                }
                DialogUtils.showMessageDialog(ctx, "Not returned", message, R.string.ok, 0);
                if (dialog != null && dialog.isShowing()) picksChanged();        // the bill or the due may have changed meanwhile: show the figures of now
            }
        });
    }

    private void showSaved(JSONObject note) {
        if (DialogUtils.isGone(ctx)) return;
        final String noteNumber = Json.str(note, "number", ""), noteId = Json.str(note, "_id");
        JSONObject s = note.optJSONObject("settlement");
        StringBuilder b = new StringBuilder(Json.str(note, "savedEarlierAt") != null ? "The ERP already had this return. It was not recorded again.\n\n" : "");
        b.append("The items are in stock again.");
        if (s != null) {
            if (s.optLong("refundPaise") > 0) b.append("\nPay back: ").append(Money.inr(s.optLong("refundPaise")));
            if (s.optLong("advancePaise") > 0) b.append("\nKept as advance: ").append(Money.inr(s.optLong("advancePaise")));
            if (s.optLong("duePaise") > 0) b.append("\nOff the due: ").append(Money.inr(s.optLong("duePaise")));
            if (s.optLong("points") > 0) b.append("\nLoyalty points back: ").append(s.optLong("points"));
        }
        AlertDialog.Builder saved = new AlertDialog.Builder(ctx).setTitle("Credit note " + noteNumber).setMessage(b.toString()).setPositiveButton(R.string.done, null);
        if (noteId != null) saved.setNeutralButton("Share PDF", (d, w) -> Sharing.billPdf(ctx, noteId, noteNumber, true));
        saved.show();
    }

    private void setBusy(boolean on) {
        busy = on;
        if (dialog == null) return;                                              // sending an earlier return again: no window is open
        dialog.setCancelable(!on);
        closeButton.setEnabled(!on);
        progress.setVisibility(on ? View.VISIBLE : View.GONE);
        saveButton.setEnabled(!on);
        errorView.setText("");
    }
}

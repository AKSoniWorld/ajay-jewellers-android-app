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

import com.kriyaniti.Expense.R;
import com.kriyaniti.Expense.erp.Erp;
import com.kriyaniti.Expense.model.Customer;
import com.kriyaniti.Expense.utils.ListScreen;
import com.kriyaniti.Expense.utils.Mobile;

import java.util.List;

/**
 * Chooses a customer by name or mobile, or adds a new one (new_scheme_dialog.xml), like the customer box in the ERP.
 * This phone's own list is searched first; the ERP is asked only for somebody who is not in it.
 */
final class CustomerPicker {

    private static final int ROWS = 8, LEAST = 2, LEAST_ERP = 3;
    private static final long PAUSE = 350;                      // ms after the last letter before the ERP is asked

    private final Context ctx;
    private final Dialog dialog;
    private final Erp erp;
    private final Runnable onChange;
    private final Handler later = new Handler(Looper.getMainLooper());
    private final EditText search;
    private final LinearLayout results;
    private final TextView note;
    private final Button add;
    private Customer chosen;
    private int request;

    /** onChange runs when a customer is chosen, and when the choice is taken back. */
    CustomerPicker(Context ctx, Dialog dialog, Runnable onChange) {
        this.ctx = ctx;
        this.dialog = dialog;
        this.onChange = onChange;
        erp = Erp.get(ctx);
        search = dialog.findViewById(R.id.customer_search);
        results = dialog.findViewById(R.id.customer_results);
        note = dialog.findViewById(R.id.customer_note);
        add = dialog.findViewById(R.id.customer_add);
        ListScreen.onType(search, this::find);
        add.setOnClickListener(v -> addNew());
        dialog.findViewById(R.id.customer_change).setOnClickListener(v -> choose(null));
        choose(null);
    }

    /** null: nobody yet. */
    Customer chosen() { return chosen; }

    /** null: take the choice back and search again. */
    void choose(Customer c) {
        chosen = c;
        if (c != null) erp.db.saveNewCustomer(c);               // one found in the ERP or just added
        dialog.findViewById(R.id.customer_find_box).setVisibility(c == null ? View.VISIBLE : View.GONE);
        dialog.findViewById(R.id.customer_chosen_box).setVisibility(c == null ? View.GONE : View.VISIBLE);
        if (c != null) {
            ((TextView) dialog.findViewById(R.id.customer_chosen_name)).setText(c.name);
            ((TextView) dialog.findViewById(R.id.customer_chosen_details)).setText(details(c));
        }
        search.setText("");                                     // empties the results too
        onChange.run();
    }

    private static String details(Customer c) {
        return c.address == null || c.address.isEmpty() ? c.mobile : c.mobile + "\n" + c.address;
    }

    // ------------------------------------------------------------------ search

    private void find(String typed) {
        final String text = Mobile.isNumber(typed) ? Mobile.clean(typed) : typed.trim();       // a number may be pasted with +91 or spaces
        final int mine = ++request;                             // an older answer of the ERP is not wanted any more
        later.removeCallbacksAndMessages(null);
        add.setText(Mobile.ok(text) && erp.db.getCustomerByMobile(text) == null ? "+ Add " + text + " as a new customer" : ctx.getString(R.string.customer_add));
        if (text.length() < LEAST) {
            show(null, "");
            return;
        }
        List<Customer> found = erp.db.searchCustomers(text, ROWS + 1);
        if (!found.isEmpty()) {
            show(found, "");
            return;
        }
        if (text.length() < LEAST_ERP) {
            show(null, "No customer found");
            return;
        }
        show(null, "Searching in the ERP…");
        later.postDelayed(() -> askErp(text, mine), PAUSE);
    }

    private void askErp(final String text, final int mine) {
        erp.run(() -> erp.api.findCustomers(text, ROWS + 1), new Erp.Callback<List<Customer>>() {
            @Override
            public void onDone(List<Customer> found) {
                if (mine == request) show(found, found.isEmpty() ? "No customer found. Tap the button to add a new one." : "");
            }

            @Override
            public void onError(String message) {
                if (mine == request) show(null, "Not found on this phone, and the ERP could not be asked: " + message);
            }
        });
    }

    private void show(List<Customer> found, String text) {
        results.removeAllViews();
        for (int i = 0; found != null && i < Math.min(ROWS, found.size()); i++) {
            final Customer c = found.get(i);
            View row = LayoutInflater.from(results.getContext()).inflate(R.layout.customer_pick_row, results, false);
            ((TextView) row.findViewById(R.id.pick_name)).setText(c.name);
            ((TextView) row.findViewById(R.id.pick_details)).setText(details(c));
            row.setOnClickListener(v -> choose(c));
            results.addView(row);
        }
        note.setText(found != null && found.size() > ROWS ? "More customers match. Type more of the name or number." : text);
        note.setVisibility(note.getText().length() == 0 ? View.GONE : View.VISIBLE);
    }

    // ------------------------------------------------------------------ somebody new

    private void addNew() {
        String text = search.getText().toString().trim();
        boolean number = Mobile.isNumber(text);
        NewCustomerDialog.open(ctx, number ? "" : text, number ? Mobile.clean(text) : "", this::choose);
    }
}

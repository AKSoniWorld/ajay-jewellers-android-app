package com.kriyaniti.Expense.billing;

import android.content.Context;
import android.widget.ArrayAdapter;
import android.widget.AutoCompleteTextView;
import android.widget.EditText;
import android.widget.TextView;

import com.kriyaniti.Expense.erp.Erp;
import com.kriyaniti.Expense.model.Customer;
import com.kriyaniti.Expense.utils.ListScreen;
import com.kriyaniti.Expense.utils.Mobile;

import java.util.ArrayList;
import java.util.List;

/** Who a bill is for: the mobile number, with suggestions from this phone's copy of the ERP, and the name. */
final class CustomerBox {

    private final Erp erp;
    private final AutoCompleteTextView mobileView;
    private final EditText nameView;
    private final TextView note;
    private final String whenKnown, whenNew;
    private final Runnable onChange;
    private Customer known;

    /** onChange runs when another customer is recognised, or none any more. */
    CustomerBox(Context ctx, AutoCompleteTextView mobileView, EditText nameView, TextView note, String whenKnown, String whenNew, Runnable onChange) {
        erp = Erp.get(ctx);
        this.mobileView = mobileView;
        this.nameView = nameView;
        this.note = note;
        this.whenKnown = whenKnown;
        this.whenNew = whenNew;
        this.onChange = onChange;
        List<String> rows = new ArrayList<>();
        for (Customer c : erp.db.searchCustomers("", 20000)) rows.add(c.mobile + "  " + c.name);
        mobileView.setAdapter(new ArrayAdapter<>(ctx, android.R.layout.simple_dropdown_item_1line, rows));
        mobileView.setThreshold(3);
        mobileView.setOnItemClickListener((parent, view, position, id) -> {
            String row = String.valueOf(parent.getItemAtPosition(position));
            mobileView.setText(row.substring(0, Math.min(10, row.length())), false);
            mobileView.setSelection(mobileView.getText().length());
        });
        ListScreen.onType(mobileView, this::lookUp);
    }

    private void lookUp(String typed) {
        String mobile = Mobile.clean(typed);
        Customer before = known, now = Mobile.ok(mobile) ? erp.db.getCustomerByMobile(mobile) : null;
        if (now != null) nameView.setText(now.name);
        else if (before != null) nameView.setText("");
        note.setText(now != null ? whenKnown : Mobile.ok(mobile) ? whenNew : Mobile.early(mobile));
        known = now;
        nameView.setEnabled(now == null);                        // names are corrected in the ERP, not here
        if (before == null ? now != null : now == null || !before.erp_id.equals(now.erp_id)) onChange.run();
    }

    /** The ERP's customer with this mobile number, or null when this phone does not know him. */
    Customer known() { return known; }

    String mobile() { return Mobile.clean(mobileView.getText().toString()); }

    String name() { return known != null ? known.name : nameView.getText().toString().trim(); }

    /** What is missing, or null. */
    String problem() {
        if (mobile().isEmpty()) return "Enter the customer's mobile number";
        if (!Mobile.ok(mobile())) return Mobile.problem(mobile());
        return name().length() < 2 ? "Enter the customer's name" : null;
    }
}

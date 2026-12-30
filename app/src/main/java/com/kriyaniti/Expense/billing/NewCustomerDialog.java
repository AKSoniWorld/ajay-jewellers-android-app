package com.kriyaniti.Expense.billing;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;

import com.kriyaniti.Expense.R;
import com.kriyaniti.Expense.erp.Erp;
import com.kriyaniti.Expense.erp.ErpException;
import com.kriyaniti.Expense.model.Customer;
import com.kriyaniti.Expense.utils.DialogUtils;
import com.kriyaniti.Expense.utils.ListScreen;
import com.kriyaniti.Expense.utils.Mobile;

/** Adds a customer to the ERP: name, mobile number, address and remarks, as on its Customers page. Needs internet. */
public final class NewCustomerDialog {

    public interface OnSaved { void saved(Customer customer); }

    private final Context ctx;
    private final Erp erp;
    private final OnSaved onSaved;
    private final AlertDialog dialog;
    private final EditText name, mobile, address, remarks;
    private final TextView error;
    private boolean busy;

    /** What was typed in a search already can be passed on. */
    public static void open(Context ctx, String name, String mobile, OnSaved onSaved) {
        new NewCustomerDialog(ctx, name, mobile, onSaved).dialog.show();
    }

    private NewCustomerDialog(Context ctx, String nameNow, String mobileNow, OnSaved onSaved) {
        this.ctx = ctx;
        this.onSaved = onSaved;
        erp = Erp.get(ctx);
        View form = LayoutInflater.from(ctx).inflate(R.layout.new_customer_dialog, null);
        name = form.findViewById(R.id.new_customer_name);
        mobile = form.findViewById(R.id.new_customer_mobile);
        address = form.findViewById(R.id.new_customer_address);
        remarks = form.findViewById(R.id.new_customer_remarks);
        error = form.findViewById(R.id.new_customer_error);
        name.setText(nameNow);
        mobile.setText(mobileNow);
        ListScreen.onType(mobile, typed -> error.setText(Mobile.early(typed)));
        dialog = new AlertDialog.Builder(ctx).setTitle(R.string.customer_add_title).setView(form)
                .setPositiveButton(R.string.save_customer, null).setNegativeButton(R.string.cancel, null).create();
        dialog.setCanceledOnTouchOutside(false);
        dialog.setOnShowListener(d -> button(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> save()));
    }

    private Button button(int which) { return dialog.getButton(which); }

    private static String text(EditText e) { return e.getText().toString().trim(); }

    private void save() {
        if (busy) return;
        final String number = Mobile.clean(text(mobile)), wrong = Mobile.problem(number);
        final String who = text(name), where = text(address), remark = text(remarks);
        if (who.length() < 2) { error.setText("Enter the customer's name"); return; }
        if (wrong != null) { error.setText(wrong); return; }
        Customer here = erp.db.getCustomerByMobile(number);
        if (here != null) { alreadyThere(here); return; }
        setBusy(true);
        erp.run(() -> {
            try {
                return new Answer(erp.api.createCustomer(who, number, where, remark), false);
            } catch (ErpException e) {
                Customer known = e.status == 409 ? erp.api.customerByMobile(number) : null;
                if (known == null) throw e;
                return new Answer(known, true);
            }
        }, new Erp.Callback<Answer>() {
            @Override
            public void onDone(Answer a) {
                setBusy(false);
                if (a.wasThere) alreadyThere(a.customer);
                else done(a.customer);
            }

            @Override
            public void onError(String message) {
                setBusy(false);
                error.setText(message);
            }
        });
    }

    private static class Answer {
        final Customer customer;
        final boolean wasThere;

        Answer(Customer customer, boolean wasThere) {
            this.customer = customer;
            this.wasThere = wasThere;
        }
    }

    /** A mobile number belongs to one customer. It is also the case when saving worked but its answer got lost. */
    private void alreadyThere(final Customer c) {
        if (DialogUtils.isGone(ctx)) return;
        error.setText("");
        new AlertDialog.Builder(ctx).setTitle("Already in the ERP").setMessage(c.mobile + " is saved for " + c.name + (c.address == null || c.address.isEmpty() ? "" : ", " + c.address) + ".\n\nUse this customer?")
                .setPositiveButton("Use " + c.name, (d, w) -> done(c)).setNegativeButton(R.string.cancel, null).show();
    }

    private void done(Customer c) {
        dialog.dismiss();
        onSaved.saved(c);
    }

    private void setBusy(boolean on) {
        busy = on;
        dialog.setCancelable(!on);
        button(AlertDialog.BUTTON_POSITIVE).setEnabled(!on);
        button(AlertDialog.BUTTON_POSITIVE).setText(on ? "Saving…" : ctx.getString(R.string.save_customer));
        button(AlertDialog.BUTTON_NEGATIVE).setEnabled(!on);
        error.setText("");
    }
}

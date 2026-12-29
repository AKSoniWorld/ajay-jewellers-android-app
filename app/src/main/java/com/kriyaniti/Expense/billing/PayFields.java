package com.kriyaniti.Expense.billing;

import android.app.Dialog;
import android.view.View;
import android.widget.EditText;

import com.kriyaniti.Expense.R;
import com.kriyaniti.Expense.erp.Money;
import com.kriyaniti.Expense.erp.Sale;
import com.kriyaniti.Expense.utils.ListScreen;

import org.json.JSONArray;

/** The four amounts of a payment (pay_fields.xml). Until an amount is typed in Cash, it holds whatever the others leave. */
final class PayFields {

    private final EditText cash, upi, card, bank, ref;
    private final View refBox;
    private boolean cashTyped, filling;

    PayFields(Dialog dialog, final Runnable onChange) {
        cash = dialog.findViewById(R.id.pay_cash);
        upi = dialog.findViewById(R.id.pay_upi);
        card = dialog.findViewById(R.id.pay_card);
        bank = dialog.findViewById(R.id.pay_bank);
        ref = dialog.findViewById(R.id.pay_bank_ref);
        refBox = dialog.findViewById(R.id.pay_bank_ref_box);
        for (EditText e : new EditText[]{upi, card, bank}) ListScreen.onType(e, text -> onChange.run());
        ListScreen.onType(cash, text -> {
            if (filling) return;
            cashTyped = true;
            onChange.run();
        });
    }

    long cash() { return paise(cash); }
    long upi() { return paise(upi); }
    long card() { return paise(card); }
    long bank() { return paise(bank); }
    String bankRef() { return bank() > 0 ? ref.getText().toString().trim() : ""; }
    long sum() { return cash() + upi() + card() + bank(); }

    private static long paise(EditText e) { return Math.max(0, Money.rupeesToPaise(e.getText().toString())); }

    /** Call it whenever the amount to pay may have changed. */
    void fill(long total) {
        refBox.setVisibility(bank() > 0 ? View.VISIBLE : View.GONE);
        if (cashTyped) return;
        filling = true;
        long left = Math.max(0, total - upi() - card() - bank());
        cash.setText(left == 0 ? "" : Money.input(left));
        filling = false;
    }

    /** Empties everything, for a new amount to pay. */
    void reset() {
        filling = true;
        cashTyped = false;
        for (EditText e : new EditText[]{cash, upi, card, bank}) if (e.getText().length() > 0) e.setText("");
        filling = false;
    }

    JSONArray toJson() { return Sale.payments(cash(), upi(), card(), bank(), bankRef()); }

    /** "\nCash: ₹500\nBank / cheque: ₹1,000 (123456)" for a confirmation. */
    static String text(long cash, long upi, long card, long bank, String bankRef) {
        return (cash > 0 ? "\nCash: " + Money.inr(cash) : "") + (upi > 0 ? "\nUPI: " + Money.inr(upi) : "") + (card > 0 ? "\nCard: " + Money.inr(card) : "")
                + (bank > 0 ? "\nBank / cheque: " + Money.inr(bank) + (bankRef.isEmpty() ? "" : " (" + bankRef + ")") : "");
    }

    String text() { return text(cash(), upi(), card(), bank(), bankRef()); }
}

package com.kriyaniti.Expense.billing;

import android.content.Context;
import android.text.InputFilter;
import android.text.InputType;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;

import com.kriyaniti.Expense.R;

/** How one amount is paid: cash, UPI, card, or bank with an optional cheque or transfer number. */
public final class PayModeChoice {

    private static final String[] MODES = {"CASH", "UPI", "CARD", "BANK"};
    private static final int[] NAMES = {R.string.pay_cash, R.string.pay_upi, R.string.pay_card, R.string.pay_bank};

    private final EditText ref;
    private String mode = MODES[0];

    /** Adds the buttons to the box. onChange may be null. */
    PayModeChoice(LinearLayout box, final Runnable onChange) {
        Context ctx = box.getContext();
        RadioGroup group = new RadioGroup(ctx);
        final int[] ids = new int[MODES.length];
        for (int i = 0; i < MODES.length; i++) {
            RadioButton b = new RadioButton(ctx);
            b.setText(NAMES[i]);
            ids[i] = View.generateViewId();
            b.setId(ids[i]);
            group.addView(b);
        }
        box.addView(group);
        ref = new EditText(ctx);
        ref.setHint(R.string.pay_bank_ref);
        ref.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        ref.setFilters(new InputFilter[]{new InputFilter.LengthFilter(60)});
        ref.setVisibility(View.GONE);
        box.addView(ref);
        group.check(ids[0]);
        group.setOnCheckedChangeListener((g, id) -> {
            for (int i = 0; i < ids.length; i++) if (ids[i] == id) mode = MODES[i];
            ref.setVisibility("BANK".equals(mode) ? View.VISIBLE : View.GONE);
            if (onChange != null) onChange.run();
        });
    }

    String mode() { return mode; }

    /** Empty for other ways of paying than BANK. */
    String ref() { return "BANK".equals(mode) ? ref.getText().toString().trim() : ""; }

    /** "Bank / cheque" for BANK. */
    public static String name(Context ctx, String mode) {
        for (int i = 0; i < MODES.length; i++) if (MODES[i].equals(mode)) return ctx.getString(NAMES[i]);
        return mode;
    }
}

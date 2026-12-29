package com.kriyaniti.Expense.billing;

import android.content.Context;
import android.text.InputFilter;
import android.text.InputType;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;

import androidx.appcompat.app.AlertDialog;

import com.kriyaniti.Expense.R;
import com.kriyaniti.Expense.erp.Money;

/** Asks for an amount and how it is paid. */
public final class MoneyDialog {

    /** ref: number of the cheque or bank transfer, empty for other ways of paying. */
    public interface Answer { void onAmount(long paise, String mode, String ref); }

    private static final String[] MODES = {"CASH", "UPI", "CARD", "BANK"};
    private static final int[] NAMES = {R.string.pay_cash, R.string.pay_upi, R.string.pay_card, R.string.pay_bank};

    private MoneyDialog() {}

    /** "Bank / cheque" for BANK. */
    public static String modeName(Context ctx, String mode) {
        for (int i = 0; i < MODES.length; i++) if (MODES[i].equals(mode)) return ctx.getString(NAMES[i]);
        return mode;
    }

    public static void ask(Context ctx, String title, long suggested, final long max, final Answer answer) {
        int pad = (int) (20 * ctx.getResources().getDisplayMetrics().density);
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(pad, pad / 2, pad, 0);
        final EditText amount = new EditText(ctx);
        amount.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        amount.setText(Money.input(suggested));
        box.addView(amount);
        final RadioGroup group = new RadioGroup(ctx);
        final int[] ids = new int[MODES.length];
        for (int i = 0; i < MODES.length; i++) {
            RadioButton b = new RadioButton(ctx);
            b.setText(NAMES[i]);
            ids[i] = View.generateViewId();
            b.setId(ids[i]);
            group.addView(b);
        }
        box.addView(group);
        final EditText ref = new EditText(ctx);
        ref.setHint(R.string.pay_bank_ref);
        ref.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        ref.setFilters(new InputFilter[]{new InputFilter.LengthFilter(60)});
        ref.setVisibility(View.GONE);
        box.addView(ref);
        group.setOnCheckedChangeListener((g, id) -> ref.setVisibility(id == ids[3] ? View.VISIBLE : View.GONE));
        group.check(ids[0]);

        final AlertDialog ask = new AlertDialog.Builder(ctx).setTitle(title).setView(box)
                .setPositiveButton(R.string.ok, null).setNegativeButton(R.string.cancel, null).create();
        ask.setOnShowListener(d -> ask.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            long paise = Money.rupeesToPaise(amount.getText().toString());
            if (paise <= 0) { amount.setError("Enter an amount"); return; }
            if (paise > max) { amount.setError("At most " + Money.inr(max)); return; }
            String mode = MODES[0];
            for (int i = 0; i < ids.length; i++) if (group.getCheckedRadioButtonId() == ids[i]) mode = MODES[i];
            ask.dismiss();
            answer.onAmount(paise, mode, "BANK".equals(mode) ? ref.getText().toString().trim() : "");
        }));
        ask.show();
    }
}

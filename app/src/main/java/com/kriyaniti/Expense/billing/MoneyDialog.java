package com.kriyaniti.Expense.billing;

import android.content.Context;
import android.text.InputType;
import android.widget.EditText;
import android.widget.LinearLayout;

import androidx.appcompat.app.AlertDialog;

import com.kriyaniti.Expense.R;
import com.kriyaniti.Expense.erp.Money;

/** Asks for an amount and how it is paid. */
public final class MoneyDialog {

    /** ref: number of the cheque or bank transfer, empty for other ways of paying. */
    public interface Answer { void onAmount(long paise, String mode, String ref); }

    private MoneyDialog() {}

    public static void ask(Context ctx, String title, long suggested, final long max, final Answer answer) {
        int pad = (int) (20 * ctx.getResources().getDisplayMetrics().density);
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(pad, pad / 2, pad, 0);
        final EditText amount = new EditText(ctx);
        amount.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        amount.setText(Money.input(suggested));
        box.addView(amount);
        final PayModeChoice pay = new PayModeChoice(box, null);

        final AlertDialog ask = new AlertDialog.Builder(ctx).setTitle(title).setView(box)
                .setPositiveButton(R.string.ok, null).setNegativeButton(R.string.cancel, null).create();
        ask.setOnShowListener(d -> ask.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            long paise = Money.rupeesToPaise(amount.getText().toString());
            if (paise <= 0) { amount.setError("Enter an amount"); return; }
            if (paise > max) { amount.setError("At most " + Money.inr(max)); return; }
            ask.dismiss();
            answer.onAmount(paise, pay.mode(), pay.ref());
        }));
        ask.show();
    }
}

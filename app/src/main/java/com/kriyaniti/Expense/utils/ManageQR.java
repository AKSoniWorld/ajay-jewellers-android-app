package com.kriyaniti.Expense.utils;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.text.InputType;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.WriterException;
import com.journeyapps.barcodescanner.BarcodeEncoder;
import com.kriyaniti.Expense.R;
import com.kriyaniti.Expense.database.DatabaseHelper;
import com.kriyaniti.Expense.erp.Erp;
import com.kriyaniti.Expense.erp.Json;
import com.kriyaniti.Expense.erp.Money;
import com.kriyaniti.Expense.erp.Session;
import com.kriyaniti.Expense.erp.Upi;
import com.kriyaniti.Expense.model.QR;

import org.json.JSONObject;

/**
 * The payment QR of the branch. It is made from the UPI ID in the ERP, with the exact amount, so nobody can swap a picture on a phone.
 * A picture that was saved by an older version of the app is shown only while the branch has no UPI ID.
 */
public class ManageQR {

    private final Context ctx;
    private final Erp erp;

    public ManageQR(Context context) {
        ctx = context;
        erp = Erp.get(context);
    }

    /** amountPaise 0 = the customer types the amount. */
    public void showUpiQR(long amountPaise) {
        Session.Branch branch = erp.session.branch();
        String id = branch == null ? null : branch.upiId, note = "Check that the money has arrived before you finish the bill.";
        Bitmap picture = null;
        if (id != null) {
            try {
                picture = new BarcodeEncoder().encodeBitmap(Upi.link(id, branch.upiName, amountPaise), BarcodeFormat.QR_CODE, 700, 700);
            } catch (WriterException e) {
                note = "The QR could not be made. Use the UPI ID.";
            }
        } else {
            QR old = DatabaseHelper.get(ctx).getQR();
            picture = old == null ? null : BitmapFactory.decodeFile(old.upi_qr);
            if (picture != null) {
                id = old.upi_id;
                note = "This is the old picture saved on this phone. The owner should set the branch's UPI ID.";
            }
        }
        if (id == null) {
            DialogUtils.showMessageDialog(ctx, "No UPI ID yet", erp.session.isOwnerOrAdmin() ? "Open the menu and tap Set UPI ID." : "The owner or admin sets it for this branch.", R.string.ok, 0);
            return;
        }
        final Dialog dialog = DialogUtils.createDialog(ctx, R.layout.qr_display_dialog);
        if (picture != null) ((ImageView) dialog.findViewById(R.id.im_upi_qr)).setImageBitmap(picture);
        ((TextView) dialog.findViewById(R.id.tv_upi_id)).setText((branch != null && branch.upiId != null ? branch.upiName + "\n" : "") + id + "\n\n" + note);
        TextView amount = dialog.findViewById(R.id.tv_amount_to_pay);
        amount.setVisibility(amountPaise > 0 ? View.VISIBLE : View.GONE);
        amount.setText("Amount: " + Money.inr(amountPaise));
        dialog.findViewById(R.id.btn_done).setOnClickListener(v -> dialog.dismiss());
        dialog.show();
        DialogUtils.applyFullWidth(dialog);
    }

    /** Owner and admin only; the ERP checks it too and keeps it in the audit trail. */
    public void askUpiId() {
        final Session.Branch branch = erp.session.branch();
        if (branch == null || !erp.session.isOwnerOrAdmin()) return;
        int pad = (int) (20 * ctx.getResources().getDisplayMetrics().density);
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(pad, pad / 2, pad, 0);
        final EditText id = new EditText(ctx), name = new EditText(ctx);
        id.setHint("UPI ID, like shopname@bank");
        id.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        id.setText(branch.upiId == null ? "" : branch.upiId);
        name.setHint("Name the customer sees");
        name.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        name.setText(branch.upiName);
        box.addView(id);
        box.addView(name);
        final AlertDialog ask = new AlertDialog.Builder(ctx).setTitle("UPI ID of " + branch.name).setView(box)
                .setMessage("Customers of this branch pay to this ID. Type it exactly." + (branch.upiId == null ? "" : " Leave it empty to remove it."))
                .setPositiveButton("Save", null).setNegativeButton(R.string.cancel, null).create();
        ask.setOnShowListener(d -> ask.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            final String typed = id.getText().toString().trim(), shown = name.getText().toString().trim();
            if (typed.isEmpty() ? branch.upiId == null : !typed.matches(Upi.ID)) {
                id.setError("A UPI ID looks like shopname@bank");
                return;
            }
            if (shown.length() > 60) {
                name.setError("At most 60 letters");
                return;
            }
            ask.dismiss();
            save(branch, typed, shown);
        }));
        ask.show();
    }

    private void save(final Session.Branch branch, final String id, String name) {
        final JSONObject body = Json.obj("id", id.isEmpty() ? JSONObject.NULL : id, "name", name);
        erp.run(() -> {
            erp.api.put("/branches/" + branch.id + "/upi", body);
            erp.session.saveBranches(erp.api.getArray("/branches"));
            return true;
        }, new Erp.Callback<Boolean>() {
            @Override
            public void onDone(Boolean ok) {
                DialogUtils.showMessageDialog(ctx, id.isEmpty() ? "UPI ID removed" : "UPI ID saved",
                        id.isEmpty() ? null : "Now tap Show UPI QR and pay ₹1 with another phone, to check that it reaches the right account.", R.string.ok, 0);
            }

            @Override
            public void onError(String message) {
                DialogUtils.showMessageDialog(ctx, "Not saved", message, R.string.ok, 0);
            }
        });
    }
}

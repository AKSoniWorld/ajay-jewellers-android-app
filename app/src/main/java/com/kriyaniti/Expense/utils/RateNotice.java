package com.kriyaniti.Expense.utils;

import android.content.Context;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;

import com.kriyaniti.Expense.R;
import com.kriyaniti.Expense.erp.Erp;
import com.kriyaniti.Expense.erp.Money;
import com.kriyaniti.Expense.erp.OldRates;

import org.json.JSONObject;

import java.util.Collection;
import java.util.List;

/** "Today's rate is not set." A reminder only: bills can still be made. */
public final class RateNotice {

    private RateNotice() {}

    /** null when every rate is from today. grades null = all. */
    public static String text(Erp erp, Collection<String> grades) {
        List<OldRates.Rate> old = erp.session.oldRates(grades);
        return old.isEmpty() ? null : "Today's rate is not set. " + OldRates.text(old) + ". Tap here.";
    }

    public static void open(final Context ctx, final Erp erp) {
        List<OldRates.Rate> old = erp.session.oldRates(null);
        if (old.isEmpty()) return;
        final String branchId = erp.session.branchId();
        boolean own = false, headOffice = false;
        StringBuilder b = new StringBuilder();
        for (OldRates.Rate r : old) {
            b.append(r.label()).append(": ").append(Money.inr(r.paise)).append(" per gram, ").append(OldRates.text(java.util.Collections.singletonList(r)).replaceFirst("^.*: ", "")).append(r.ownRate ? " (this branch's own)" : "").append("\n");
            if (r.ownRate) own = true;
            else headOffice = true;
        }
        final boolean setOwn = own && branchId != null && erp.session.isOwnerOrAdmin(), setHeadOffice = headOffice && erp.session.isAdmin();
        if (!erp.hasNetwork()) b.append("\nThis phone has no internet. A newer rate may already be in the ERP.");
        else if (!setOwn && !setHeadOffice) b.append(erp.session.isStaff() ? "\nAsk the owner before you make a bill." : "\nThe admin sets this rate.");
        AlertDialog.Builder d = new AlertDialog.Builder(ctx).setTitle("Today's rate is not set").setMessage(b.toString().trim());
        if (erp.hasNetwork() && (setOwn || setHeadOffice)) {
            d.setPositiveButton("Same rate today", (x, w) -> same(ctx, erp, setHeadOffice, setOwn ? branchId : null));
            d.setNeutralButton("Set new rate", (x, w) -> new RatesDialog(ctx).show());
            d.setNegativeButton(R.string.cancel, null);
        } else d.setPositiveButton(R.string.ok, null);
        d.show();
    }

    /** The ERP writes today's date on its own old rates. A rate that somebody has set meanwhile is left alone. */
    private static void same(Context ctx, final Erp erp, final boolean headOffice, final String branchId) {
        final Context app = ctx.getApplicationContext();
        erp.run(() -> {
            if (headOffice) erp.api.post("/rates/same-today", new JSONObject());
            if (branchId != null) erp.api.post("/rates/branch/" + branchId + "/same-today", new JSONObject());
            return true;
        }, new Erp.Callback<Boolean>() {
            @Override
            public void onDone(Boolean ok) {
                Toast.makeText(app, "Rates confirmed for today", Toast.LENGTH_SHORT).show();
                erp.syncNow();
            }

            @Override
            public void onError(String message) {
                Toast.makeText(app, message, Toast.LENGTH_LONG).show();
                erp.syncNow();
            }
        });
    }
}

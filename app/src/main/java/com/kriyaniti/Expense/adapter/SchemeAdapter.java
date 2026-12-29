package com.kriyaniti.Expense.adapter;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.kriyaniti.Expense.R;
import com.kriyaniti.Expense.billing.InstalmentDialog;
import com.kriyaniti.Expense.erp.Dairy;
import com.kriyaniti.Expense.erp.Money;

import java.util.List;

/** Dairy schemes in a list, with a button to take an instalment. */
public class SchemeAdapter extends RecyclerView.Adapter<SchemeAdapter.Holder> {

    public interface Listener {
        void onOpen(Dairy.Scheme scheme);
        void onCollect(Dairy.Scheme scheme);
    }

    private final Context context;
    private final List<Dairy.Scheme> schemes;
    private final long now;
    private final Listener listener;

    public SchemeAdapter(Context context, List<Dairy.Scheme> schemes, long now, Listener listener) {
        this.context = context;
        this.schemes = schemes;
        this.now = now;
        this.listener = listener;
    }

    /** "2 instalments due", "All instalments paid"; empty for a scheme that simply runs. */
    public static String note(Dairy.Scheme s, long now) {
        int due = s.due(now);
        String text = due == 0 ? "" : due == 1 ? "1 instalment due" : due + " instalments due";
        switch (s.status(now)) {
            case "COMPLETED": text = "All instalments paid"; break;
            case "REDEEMED": text = "Fully used"; break;
            case "MATURED_SHORTFALL": text = "Past its end date, not fully paid"; break;
            default:
        }
        if (s.waitingPaise > 0) text += (text.isEmpty() ? "" : "\n") + Money.inr(s.waitingPaise) + " waiting to be sent";
        return text;
    }

    public static boolean isBehind(Dairy.Scheme s, long now) {
        String status = s.status(now);
        return "MATURED_SHORTFALL".equals(status) || "ACTIVE".equals(status) && s.due(now) > 0;
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new Holder(LayoutInflater.from(context).inflate(R.layout.dairy_row, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull Holder h, int position) {
        final Dairy.Scheme s = schemes.get(position);
        String note = note(s, now);
        h.name.setText(s.customerName.isEmpty() ? "Customer" : s.customerName);
        h.number.setText(s.customerMobile.isEmpty() ? s.number : s.customerMobile + "  ·  " + s.number);
        h.progress.setText(Money.inr(s.monthlyPaise) + " a month, " + s.paidMonths() + " of " + s.months + " paid");
        h.note.setText(note);
        h.note.setVisibility(note.isEmpty() ? View.GONE : View.VISIBLE);
        h.note.setTextColor(ContextCompat.getColor(context, isBehind(s, now) ? R.color.validationerror : R.color.grey_60));
        h.balance.setText(Money.inr(s.balancePaise));
        h.collect.setVisibility(InstalmentDialog.whyNot(context, s) == null ? View.VISIBLE : View.GONE);
        h.collect.setOnClickListener(v -> listener.onCollect(s));
        h.itemView.setOnClickListener(v -> listener.onOpen(s));
    }

    @Override
    public int getItemCount() { return schemes.size(); }

    static class Holder extends RecyclerView.ViewHolder {
        final TextView name, number, progress, note, balance;
        final View collect;

        Holder(@NonNull View v) {
            super(v);
            name = v.findViewById(R.id.dairy_name);
            number = v.findViewById(R.id.dairy_number);
            progress = v.findViewById(R.id.dairy_progress);
            note = v.findViewById(R.id.dairy_note);
            balance = v.findViewById(R.id.dairy_balance);
            collect = v.findViewById(R.id.dairy_collect);
        }
    }
}

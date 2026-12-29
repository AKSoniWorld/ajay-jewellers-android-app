package com.kriyaniti.Expense.adapter;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.kriyaniti.Expense.R;
import com.kriyaniti.Expense.erp.Erp;
import com.kriyaniti.Expense.erp.Json;
import com.kriyaniti.Expense.erp.Money;
import com.kriyaniti.Expense.model.Customer;

import org.json.JSONObject;

import java.util.List;

/** ERP customers. Opening one asks the ERP for its accounts, so due and advance are always the current figures. */
public class CustomerAdapter extends RecyclerView.Adapter<CustomerAdapter.Holder> {

    public interface Listener {
        void onCollectDue(Customer customer, long duePaise);
        void onDairy(Customer customer);
        void onChangeTaxIds(Customer customer, String panNow, String gstinNow);
    }

    private final Context context;
    private final List<Customer> customers;
    private final Listener listener;
    private String openId, accountText = "";
    private long openDue;
    private String openPan, openGstin;          // null: not loaded, "": the ERP has none

    public CustomerAdapter(Context context, List<Customer> customers, Listener listener) {
        this.context = context;
        this.customers = customers;
        this.listener = listener;
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new Holder(LayoutInflater.from(context).inflate(R.layout.customer_row, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull Holder h, int position) {
        final Customer c = customers.get(position);
        boolean open = c.erp_id.equals(openId);
        h.name.setText(c.name);
        h.mobile.setText(c.mobile);
        h.call.setOnClickListener(v -> context.startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + c.mobile))));
        h.open.setImageResource(open ? R.drawable.up_arrow_icon : R.drawable.down_arrow_icon);
        h.open.setOnClickListener(v -> toggle(c));
        h.itemView.setOnClickListener(v -> toggle(c));
        h.account.setVisibility(open ? View.VISIBLE : View.GONE);
        h.accountText.setText(open ? accountText : "");
        h.collect.setVisibility(open && openDue > 0 ? View.VISIBLE : View.GONE);
        h.collect.setOnClickListener(v -> listener.onCollectDue(c, openDue));
        final String pan = open ? openPan : null, gstin = openGstin;
        h.pan.setVisibility(pan == null ? View.GONE : View.VISIBLE);
        h.pan.setText(pan == null || (pan.isEmpty() && gstin.isEmpty()) ? R.string.add_pan : R.string.change_pan);
        h.dairy.setVisibility(open && openPan != null ? View.VISIBLE : View.GONE);
        h.dairy.setOnClickListener(v -> listener.onDairy(c));
        h.pan.setOnClickListener(v -> listener.onChangeTaxIds(c, pan, gstin));
    }

    private void toggle(Customer c) {
        if (c.erp_id.equals(openId)) {
            openId = null;
            notifyDataSetChanged();
        } else load(c.erp_id);
    }

    /** Also used after a payment, to show the new balance. */
    public void load(final String customerId) {
        openId = customerId;
        openDue = 0;
        openPan = null;
        accountText = "Loading…";
        notifyDataSetChanged();
        final Erp erp = Erp.get(context);
        erp.run(() -> {
            JSONObject account = erp.api.get("/customers/" + customerId + "/account");
            JSONObject customer = erp.api.get("/customers/" + customerId);
            Json.put(account, "gstin", Json.str(customer, "gstin", ""));
            return Json.put(account, "pan", Json.str(customer, "pan", ""));
        }, new Erp.Callback<JSONObject>() {
            @Override
            public void onDone(JSONObject a) {
                if (!customerId.equals(openId)) return;
                openDue = balance(a, "due");
                openPan = Json.str(a, "pan", "");
                openGstin = Json.str(a, "gstin", "");
                JSONObject purchases = a.optJSONObject("purchases");
                accountText = "Due: " + Money.inr(openDue) + "\nAdvance: " + Money.inr(balance(a, "advance")) + "\nDairy: " + Money.inr(balance(a, "dairy"))
                        + (purchases == null ? "" : "\nPurchases: " + Money.inr(purchases.optLong("totalPaise")) + " in " + purchases.optInt("invoiceCount") + " bills")
                        + (openPan.isEmpty() ? "" : "\nPAN: " + openPan) + (openGstin.isEmpty() ? "" : "\nGSTIN: " + openGstin);
                notifyDataSetChanged();
            }

            @Override
            public void onError(String message) {
                if (!customerId.equals(openId)) return;
                accountText = message;
                notifyDataSetChanged();
            }
        });
    }

    private static long balance(JSONObject account, String part) {
        JSONObject o = account.optJSONObject(part);
        return o == null ? 0 : o.optLong("balancePaise");
    }

    @Override
    public int getItemCount() {
        return customers.size();
    }

    static class Holder extends RecyclerView.ViewHolder {
        final TextView name, mobile, accountText;
        final ImageButton call, open;
        final View account;
        final Button collect, dairy, pan;

        Holder(@NonNull View v) {
            super(v);
            name = v.findViewById(R.id.customer_name);
            mobile = v.findViewById(R.id.customer_mobile);
            call = v.findViewById(R.id.customer_call);
            open = v.findViewById(R.id.customer_open);
            account = v.findViewById(R.id.account_layout);
            accountText = v.findViewById(R.id.account_text);
            collect = v.findViewById(R.id.collect_due);
            dairy = v.findViewById(R.id.customer_dairy);
            pan = v.findViewById(R.id.customer_pan);
        }
    }
}

package com.kriyaniti.Expense.adapter;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.kriyaniti.Expense.R;
import com.kriyaniti.Expense.billing.CartActions;
import com.kriyaniti.Expense.model.Item;

import java.util.List;

public class CartAdapter extends RecyclerView.Adapter<CartAdapter.Holder> {

    public interface Listener {
        void onQty(Item item, int qty);
        void onPhoto(Item item);
        /** An item that was typed for this bill. */
        void onDetails(Item item);
    }

    private final Context context;
    private final List<Item> items;
    private final Listener listener;

    public CartAdapter(Context context, List<Item> items, Listener listener) {
        this.context = context;
        this.items = items;
        this.listener = listener;
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new Holder(LayoutInflater.from(context).inflate(R.layout.cart_row, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull Holder h, int position) {
        final Item i = items.get(position);
        h.name.setText(i.name);
        h.details.setText((i.typed != null ? "Not in the system, tap to change" : i.sku) + " · " + i.purityName() + " · " + i.weightText()
                + (i.typed == null || i.typed.huids.isEmpty() ? "" : "\nHUID " + android.text.TextUtils.join(", ", i.typedHuids())) + (i.bill_photo == null ? "" : "\nNew photo for this bill"));
        View.OnClickListener change = i.typed == null ? null : v -> listener.onDetails(i);
        h.name.setOnClickListener(change);
        h.details.setOnClickListener(change);
        h.image.setOnClickListener(v -> listener.onPhoto(i));
        h.price.setText(CartActions.priceText(context, i));
        h.qty.setText(String.valueOf(i.cart_qty));
        h.less.setOnClickListener(v -> listener.onQty(i, i.cart_qty - 1));
        h.more.setOnClickListener(v -> listener.onQty(i, i.cart_qty + 1));
        h.more.setEnabled(i.cart_qty < i.stock_qty);
        Glide.with(h.image).load(i.mainImage()).placeholder(R.drawable.app_icon).into(h.image);
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class Holder extends RecyclerView.ViewHolder {
        final ImageView image;
        final TextView name, details, price, qty;
        final View less, more;

        Holder(@NonNull View v) {
            super(v);
            image = v.findViewById(R.id.item_image);
            name = v.findViewById(R.id.item_name);
            details = v.findViewById(R.id.item_details);
            price = v.findViewById(R.id.item_price);
            qty = v.findViewById(R.id.qty_text);
            less = v.findViewById(R.id.qty_less);
            more = v.findViewById(R.id.qty_more);
        }
    }
}

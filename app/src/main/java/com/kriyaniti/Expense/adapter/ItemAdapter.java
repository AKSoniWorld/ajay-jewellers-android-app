package com.kriyaniti.Expense.adapter;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.kriyaniti.Expense.R;
import com.kriyaniti.Expense.billing.CartActions;
import com.kriyaniti.Expense.model.Item;

import java.util.List;

public class ItemAdapter extends RecyclerView.Adapter<ItemAdapter.Holder> {

    public interface Listener { void onOpen(Item item); }

    private final Context context;
    private final List<Item> items;
    private final Listener listener;

    public ItemAdapter(Context context, List<Item> items, Listener listener) {
        this.context = context;
        this.items = items;
        this.listener = listener;
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new Holder(LayoutInflater.from(context).inflate(R.layout.item_row, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull Holder h, int position) {
        final Item i = items.get(position);
        h.name.setText(i.name);
        h.details.setText(i.sku + " · " + i.purityName() + " · " + i.weightText());
        h.price.setText(CartActions.priceText(context, i));
        h.stock.setText(CartActions.stockText(i));
        h.stock.setTextColor(ContextCompat.getColor(context, i.stock_qty > 0 ? R.color.grey_60 : R.color.validationerror));
        h.itemView.setOnClickListener(v -> listener.onOpen(i));
        h.cart.setOnClickListener(v -> CartActions.add(context, i.erp_id));
        Glide.with(h.image).load(i.mainImage()).placeholder(R.drawable.app_icon).error(R.drawable.app_icon).into(h.image);
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class Holder extends RecyclerView.ViewHolder {
        final ImageView image;
        final TextView name, details, price, stock;
        final View cart;

        Holder(@NonNull View v) {
            super(v);
            image = v.findViewById(R.id.item_image);
            name = v.findViewById(R.id.item_name);
            details = v.findViewById(R.id.item_details);
            price = v.findViewById(R.id.item_price);
            stock = v.findViewById(R.id.item_stock);
            cart = v.findViewById(R.id.item_cart);
        }
    }
}

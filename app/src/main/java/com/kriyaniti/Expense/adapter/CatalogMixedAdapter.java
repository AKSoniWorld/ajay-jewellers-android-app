package com.kriyaniti.Expense.adapter;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.kriyaniti.Expense.R;
import com.kriyaniti.Expense.billing.CartActions;
import com.kriyaniti.Expense.model.Category;
import com.kriyaniti.Expense.model.Item;

import java.util.List;

/** Catalogue list: picture cards for sub-categories and for items. */
public class CatalogMixedAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    private static final int TYPE_SUB_CATEGORY = 1, TYPE_ITEM = 2;

    public static class CatalogEntry {
        final Category subCategory;
        final Item item;

        private CatalogEntry(Category subCategory, Item item) {
            this.subCategory = subCategory;
            this.item = item;
        }

        public static CatalogEntry subCategory(Category c) { return new CatalogEntry(c, null); }
        public static CatalogEntry item(Item i) { return new CatalogEntry(null, i); }
    }

    public interface OnCatalogClickListener {
        void onSubCategoryClick(Category subCategory);
        void onAddToCart(Item item);
        void onShare(Item item);
        void onItemClick(Item item);
    }

    private final Context context;
    private final List<CatalogEntry> entries;
    private OnCatalogClickListener listener;

    public CatalogMixedAdapter(Context context, List<CatalogEntry> entries) {
        this.context = context;
        this.entries = entries;
    }

    public void setOnCatalogClickListener(OnCatalogClickListener listener) {
        this.listener = listener;
    }

    @Override
    public int getItemViewType(int position) {
        return entries.get(position).item == null ? TYPE_SUB_CATEGORY : TYPE_ITEM;
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        LayoutInflater inflater = LayoutInflater.from(context);
        return viewType == TYPE_ITEM ? new ItemHolder(inflater.inflate(R.layout.item_product_catalog, parent, false))
                : new SubCategoryHolder(inflater.inflate(R.layout.catalog_category_row, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        CatalogEntry entry = entries.get(position);
        if (holder instanceof SubCategoryHolder) {
            final Category c = entry.subCategory;
            SubCategoryHolder h = (SubCategoryHolder) holder;
            h.name.setText(c.name);
            Glide.with(h.image).load(c.img_url).placeholder(R.drawable.sample_image).error(R.drawable.sample_image)
                    .diskCacheStrategy(DiskCacheStrategy.ALL).into(h.image);
            h.itemView.setOnClickListener(v -> { if (listener != null) listener.onSubCategoryClick(c); });
            return;
        }
        final Item i = entry.item;
        ItemHolder h = (ItemHolder) holder;
        h.name.setText(i.name);
        h.weight.setText(i.purityName() + " · " + i.weightText() + " · " + CartActions.stockText(i));
        h.price.setText(CartActions.priceText(context, i));
        Glide.with(h.image).load(i.mainImage()).placeholder(R.drawable.app_icon).error(R.drawable.app_icon)
                .diskCacheStrategy(DiskCacheStrategy.ALL).into(h.image);
        h.itemView.setOnClickListener(v -> { if (listener != null) listener.onItemClick(i); });
        h.cart.setOnClickListener(v -> { if (listener != null) listener.onAddToCart(i); });
        h.share.setOnClickListener(v -> { if (listener != null) listener.onShare(i); });
    }

    @Override
    public int getItemCount() {
        return entries.size();
    }

    static class SubCategoryHolder extends RecyclerView.ViewHolder {
        final TextView name;
        final ImageView image;

        SubCategoryHolder(@NonNull View v) {
            super(v);
            name = v.findViewById(R.id.categoryTitle);
            image = v.findViewById(R.id.categoryImage);
        }
    }

    static class ItemHolder extends RecyclerView.ViewHolder {
        final ImageView image;
        final TextView name, weight, price;
        final ImageButton cart, share;

        ItemHolder(@NonNull View v) {
            super(v);
            image = v.findViewById(R.id.imgProduct);
            name = v.findViewById(R.id.txtName);
            weight = v.findViewById(R.id.txtWeight);
            price = v.findViewById(R.id.txtPrice);
            cart = v.findViewById(R.id.btn_cart);
            share = v.findViewById(R.id.btn_share);
        }
    }
}

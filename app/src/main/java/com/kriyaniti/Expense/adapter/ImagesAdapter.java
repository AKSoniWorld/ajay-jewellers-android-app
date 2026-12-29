package com.kriyaniti.Expense.adapter;

import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.kriyaniti.Expense.R;
import com.kriyaniti.Expense.erp.ItemPhotos;

import java.util.List;

/** The small photos in the item form. The first one is the main photo; tapping one offers to move or remove it. */
public class ImagesAdapter extends RecyclerView.Adapter<ImagesAdapter.Holder> {

    public interface OnTap { void tapped(int position); }

    private final List<ItemPhotos.Photo> photos;
    private final OnTap onTap;

    public ImagesAdapter(List<ItemPhotos.Photo> photos, OnTap onTap) {
        this.photos = photos;
        this.onTap = onTap;
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        float dp = parent.getResources().getDisplayMetrics().density;
        FrameLayout box = new FrameLayout(parent.getContext());
        RecyclerView.LayoutParams size = new RecyclerView.LayoutParams((int) (80 * dp), (int) (80 * dp));
        size.setMargins((int) (4 * dp), 0, (int) (4 * dp), 0);
        box.setLayoutParams(size);
        ImageView picture = new ImageView(parent.getContext());
        picture.setScaleType(ImageView.ScaleType.CENTER_CROP);
        picture.setContentDescription(parent.getContext().getString(R.string.item_photo));
        box.addView(picture, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        TextView main = new TextView(parent.getContext());
        main.setText(R.string.main_photo);
        main.setTextSize(12);
        main.setGravity(Gravity.CENTER);
        main.setTextColor(ContextCompat.getColor(parent.getContext(), R.color.black));
        main.setBackgroundColor(ContextCompat.getColor(parent.getContext(), R.color.amber_100));
        box.addView(main, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
        return new Holder(box, picture, main);
    }

    @Override
    public void onBindViewHolder(@NonNull final Holder holder, int position) {
        Glide.with(holder.picture).load(photos.get(position).picture).placeholder(R.drawable.app_icon).into(holder.picture);
        holder.main.setVisibility(position == 0 ? View.VISIBLE : View.GONE);
        holder.itemView.setOnClickListener(v -> {
            int at = holder.getAdapterPosition();
            if (at != RecyclerView.NO_POSITION) onTap.tapped(at);
        });
    }

    @Override
    public int getItemCount() {
        return photos.size();
    }

    static class Holder extends RecyclerView.ViewHolder {
        final ImageView picture;
        final TextView main;

        Holder(@NonNull View box, ImageView picture, TextView main) {
            super(box);
            this.picture = picture;
            this.main = main;
        }
    }
}

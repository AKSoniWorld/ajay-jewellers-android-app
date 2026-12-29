package com.kriyaniti.Expense.adapter;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.github.chrisbanes.photoview.PhotoView;
import com.kriyaniti.Expense.R;

import java.util.ArrayList;

public class ImagePagerAdapter extends RecyclerView.Adapter<ImagePagerAdapter.ImageViewHolder> {

    private Context context;
    private ArrayList<String> images;

    private ImagePagerAdapter.OnItemClickListener listener;

    public interface OnItemClickListener {
        void onShare(Integer position);
    }

    public void setOnItemClickListener(ImagePagerAdapter.OnItemClickListener listener) {
        this.listener = listener;
    }

    public ImagePagerAdapter(Context context, ArrayList<String> images) {
        this.context = context;
        this.images = images;
    }

    @NonNull
    @Override
    public ImageViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(context).inflate(R.layout.item_fullscreen_image, parent, false);
        return new ImageViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ImageViewHolder holder, int position) {
        holder.btn_share.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (listener != null) listener.onShare(position);
            }
        });

        Glide.with(holder.photoView)
                .load(images.get(position))
                .placeholder(R.drawable.app_icon)
                .diskCacheStrategy(DiskCacheStrategy.ALL)
                .into(holder.photoView);
    }

    @Override
    public int getItemCount() {
        return images.size();
    }

    static class ImageViewHolder extends RecyclerView.ViewHolder {
        PhotoView photoView;
        ImageView btn_share;

        ImageViewHolder(@NonNull View itemView) {
            super(itemView);
            photoView = itemView.findViewById(R.id.photoView);
            btn_share = itemView.findViewById(R.id.btnShare);
        }
    }
}


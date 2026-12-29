package com.kriyaniti.Expense.adapter;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.Animation;
import android.view.animation.AnimationUtils;
import android.widget.ImageView;
import android.widget.RelativeLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.kriyaniti.Expense.R;
import com.kriyaniti.Expense.model.Category;

import java.util.ArrayList;

public class CatalogCategoryAdapter extends RecyclerView.Adapter<CatalogCategoryAdapter.MyViewHolder> {

    Context context;
    ArrayList<Category> category;
    int lastPosition = -1;

    public interface OnItemClickListener {
        void onItemClick(Category item, int position);
    }

    private OnItemClickListener clickListener;

    public void setOnItemClickListener(OnItemClickListener listener) {
        this.clickListener = listener;
    }

    public CatalogCategoryAdapter(Context context, ArrayList<Category> category) {
        this.context = context;
        this.category = category;
    }

    @NonNull
    @Override
    public MyViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        LayoutInflater inflater = LayoutInflater.from(context);
        View view = inflater.inflate(R.layout.catalog_category_row,parent,false);
        return new MyViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull MyViewHolder holder, int position) {
        holder.category_name.setText(String.valueOf(this.category.get(position).name));

        Glide.with(holder.category_image)
                .load(this.category.get(position).img_url)
                .placeholder(R.drawable.sample_image).error(R.drawable.sample_image)
                .diskCacheStrategy(DiskCacheStrategy.ALL)
                .into(holder.category_image);

        holder.relativeLayout.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (clickListener != null)
                    clickListener.onItemClick(category.get(position) , position);
            }
        });

        setAnimation(holder.itemView,position);
    }

    private void setAnimation(View itemView, int position) {
        if(position > lastPosition){
            Animation animation = AnimationUtils.loadAnimation(context,android.R.anim.slide_in_left);
            itemView.setAnimation(animation);
            lastPosition = position;
        }
    }

    @Override
    public int getItemCount() {
        return category.size();
    }

    public class MyViewHolder extends RecyclerView.ViewHolder{

        RelativeLayout relativeLayout;
        TextView category_name;
        ImageView category_image;
        public MyViewHolder(@NonNull View itemView) {
            super(itemView);
            relativeLayout = itemView.findViewById(R.id.relativeLayout);
            category_image = itemView.findViewById(R.id.categoryImage);
            category_name = itemView.findViewById(R.id.categoryTitle);
        }
    }
}

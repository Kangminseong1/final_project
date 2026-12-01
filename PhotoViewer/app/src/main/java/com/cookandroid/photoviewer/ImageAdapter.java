package com.cookandroid.photoviewer;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;

public class ImageAdapter extends RecyclerView.Adapter<ImageAdapter.ImageViewHolder> {
    private List<PostItem> postList = new ArrayList<>();
    private final OnPostClickListener listener;

    public interface OnPostClickListener {
        void onPostClick(PostItem post);
    }

    public ImageAdapter(OnPostClickListener listener) {
        this.listener = listener;
    }

    void setPosts(List<PostItem> posts) {
        postList = posts;
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ImageViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_image, parent, false);
        return new ImageViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ImageViewHolder holder, int position) {
        PostItem post = postList.get(position);
        holder.imageView.setImageBitmap(post.image);
        holder.titleView.setText(post.title);
        Labels.bindBadge(holder.badgeView, post.status);
        holder.dateView.setText(Labels.time(post.publishedDate));
        holder.itemView.setOnClickListener(v -> listener.onPostClick(post));
    }

    @Override
    public int getItemCount() {
        return postList.size();
    }

    public static class ImageViewHolder extends RecyclerView.ViewHolder {
        ImageView imageView;
        TextView titleView;
        TextView badgeView;
        TextView dateView;

        public ImageViewHolder(View itemView) {
            super(itemView);
            imageView = itemView.findViewById(R.id.imageViewItem);
            titleView = itemView.findViewById(R.id.textTitleItem);
            badgeView = itemView.findViewById(R.id.textBadgeItem);
            dateView = itemView.findViewById(R.id.textDateItem);
        }
    }
}

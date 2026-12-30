package com.omni.filesearch;

import android.content.Context;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;

/** 结果列表适配器 */
public class ItemAdapter extends RecyclerView.Adapter<ItemAdapter.VH> {

    public interface OnItemClick {
        void onClick(FileItem item);

        void onLongClick(FileItem item);
    }

    private final List<FileItem> data = new ArrayList<>();
    private final Context ctx;
    private final OnItemClick cb;

    public ItemAdapter(Context c, OnItemClick cb) {
        this.ctx = c;
        this.cb = cb;
    }

    public void submit(List<FileItem> list) {
        data.clear();
        if (list != null) data.addAll(list);
        notifyDataSetChanged();
    }

    public int itemCount() {
        return data.size();
    }

    public FileItem get(int i) {
        return data.get(i);
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setPadding(Ui.dp(ctx, 12), Ui.dp(ctx, 10), Ui.dp(ctx, 12), Ui.dp(ctx, 10));
        card.setBackground(Ui.round(Ui.CARD, 12, ctx));

        FrameLayout iconBox = new FrameLayout(ctx);
        iconBox.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(ctx, 44), Ui.dp(ctx, 44)));

        TextView tag = new TextView(ctx);
        tag.setLayoutParams(new FrameLayout.LayoutParams(Ui.dp(ctx, 44), Ui.dp(ctx, 44)));
        tag.setGravity(Gravity.CENTER);
        tag.setTextSize(12);
        tag.setTextColor(0xFFFFFFFF);
        tag.setTypeface(null, Typeface.BOLD);

        ImageView thumb = new ImageView(ctx);
        thumb.setLayoutParams(new FrameLayout.LayoutParams(Ui.dp(ctx, 44), Ui.dp(ctx, 44)));
        thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
        thumb.setVisibility(View.GONE);

        iconBox.addView(thumb);
        iconBox.addView(tag);

        LinearLayout texts = new LinearLayout(ctx);
        texts.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.leftMargin = Ui.dp(ctx, 12);
        texts.setLayoutParams(tlp);

        TextView name = new TextView(ctx);
        name.setTextSize(14);
        name.setTextColor(Ui.TEXT);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        name.setTypeface(null, Typeface.BOLD);

        TextView meta = new TextView(ctx);
        meta.setTextSize(11.5f);
        meta.setTextColor(Ui.TEXT2);
        meta.setSingleLine(true);
        meta.setPadding(0, Ui.dp(ctx, 3), 0, 0);

        TextView path = new TextView(ctx);
        path.setTextSize(10.5f);
        path.setTextColor(0xFF6B7684);
        path.setSingleLine(true);
        path.setEllipsize(TextUtils.TruncateAt.START);
        path.setPadding(0, Ui.dp(ctx, 2), 0, 0);

        texts.addView(name);
        texts.addView(meta);
        texts.addView(path);

        card.addView(iconBox);
        card.addView(texts);

        FrameLayout wrapper = new FrameLayout(ctx);
        wrapper.setPadding(Ui.dp(ctx, 10), Ui.dp(ctx, 4), Ui.dp(ctx, 10), Ui.dp(ctx, 4));
        wrapper.addView(card, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        RecyclerView.LayoutParams rlp = new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        wrapper.setLayoutParams(rlp);

        return new VH(wrapper, tag, thumb, name, meta, path);
    }

    @Override
    public void onBindViewHolder(@NonNull VH h, int position) {
        FileItem it = data.get(position);
        h.name.setText(it.name);
        h.meta.setText(FileType.size(it.size) + " · " + FileType.time(it.mtime) + " · " + FileType.label(it.type));
        h.path.setText(it.path);
        h.tag.setText(FileType.tag(it.type));
        h.tag.setBackground(Ui.round(FileType.color(it.type), 10, ctx));
        h.tag.setVisibility(View.VISIBLE);
        h.thumb.setImageDrawable(null);
        h.thumb.setTag(null);
        if (it.type == FileType.IMAGE) {
            h.tag.setVisibility(View.GONE);
            h.thumb.setVisibility(View.VISIBLE);
            h.thumb.setBackground(Ui.round(FileType.color(it.type), 10, ctx));
            ThumbLoader.load(it.path, h.thumb);
        } else {
            h.thumb.setVisibility(View.GONE);
        }
        h.itemView.setOnClickListener(v -> cb.onClick(it));
        h.itemView.setOnLongClickListener(v -> {
            cb.onLongClick(it);
            return true;
        });
    }

    @Override
    public int getItemCount() {
        return data.size();
    }

    static class VH extends RecyclerView.ViewHolder {
        TextView tag, name, meta, path;
        ImageView thumb;

        VH(View v, TextView tag, ImageView thumb, TextView name, TextView meta, TextView path) {
            super(v);
            this.tag = tag;
            this.thumb = thumb;
            this.name = name;
            this.meta = meta;
            this.path = path;
        }
    }
}

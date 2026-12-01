package com.bonteh.dadtv;

import android.graphics.drawable.GradientDrawable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;

import java.util.ArrayList;
import java.util.List;

/** 大方块。遥控器移到哪一格，那一格会放大并加金框。 */
public class TileAdapter extends RecyclerView.Adapter<TileAdapter.VH> {

    public static final class Tile {
        public String title;
        public String subtitle;
        public int color = 0xFF5A3A22;
        public String imageUrl;
        public int heightDp = 200;
        public Runnable onClick;
        public Runnable onLongClick;
        public Object tag;

        public Tile(String title, String subtitle, int color, Runnable onClick) {
            this.title = title;
            this.subtitle = subtitle;
            this.color = color;
            this.onClick = onClick;
        }
    }

    public interface FocusListener {
        void onFocused(int position);
    }

    private final List<Tile> tiles = new ArrayList<>();
    private FocusListener focusListener;

    public void setFocusListener(FocusListener l) {
        focusListener = l;
    }

    public void setTiles(List<Tile> list) {
        tiles.clear();
        tiles.addAll(list);
        notifyDataSetChanged();
    }

    public void addTiles(List<Tile> list) {
        int start = tiles.size();
        tiles.addAll(list);
        notifyItemRangeInserted(start, list.size());
    }

    public List<Tile> getTiles() {
        return tiles;
    }

    @Override
    public int getItemCount() {
        return tiles.size();
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_tile, parent, false);
        return new VH(v);
    }

    @Override
    public void onBindViewHolder(@NonNull VH h, int position) {
        Tile t = tiles.get(position);
        float d = h.itemView.getResources().getDisplayMetrics().density;

        ViewGroup.LayoutParams lp = h.card.getLayoutParams();
        lp.height = (int) (t.heightDp * d);
        h.card.setLayoutParams(lp);

        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(14 * d);
        bg.setColor(t.color);
        h.card.setBackground(bg);
        h.card.setClipToOutline(true);

        h.name.setText(t.title);
        if (t.subtitle == null || t.subtitle.isEmpty()) {
            h.sub.setVisibility(View.GONE);
        } else {
            h.sub.setVisibility(View.VISIBLE);
            h.sub.setText(t.subtitle);
        }

        if (t.imageUrl != null) {
            h.thumb.setVisibility(View.VISIBLE);
            h.textBox.setBackgroundResource(R.drawable.text_scrim);
            h.name.setTextSize(24);
            Glide.with(h.thumb).load(t.imageUrl).centerCrop().into(h.thumb);
        } else {
            h.thumb.setVisibility(View.GONE);
            h.textBox.setBackground(null);
            h.name.setTextSize(t.heightDp >= 180 ? 34 : 28);
            Glide.with(h.thumb).clear(h.thumb);
        }

        h.card.setOnClickListener(v -> {
            if (t.onClick != null) {
                t.onClick.run();
            }
        });
        h.card.setOnLongClickListener(v -> {
            if (t.onLongClick != null) {
                t.onLongClick.run();
                return true;
            }
            return false;
        });
        h.card.setOnFocusChangeListener((v, has) -> {
            float s = has ? 1.07f : 1f;
            v.animate().scaleX(s).scaleY(s).setDuration(120).start();
            v.setElevation(has ? 12 * d : 0);
            if (has && focusListener != null) {
                focusListener.onFocused(h.getAdapterPosition());
            }
        });
    }

    static final class VH extends RecyclerView.ViewHolder {
        final View card;
        final ImageView thumb;
        final View textBox;
        final TextView name;
        final TextView sub;

        VH(View v) {
            super(v);
            card = v.findViewById(R.id.card);
            thumb = v.findViewById(R.id.thumb);
            textBox = v.findViewById(R.id.textBox);
            name = v.findViewById(R.id.name);
            sub = v.findViewById(R.id.sub);
        }
    }
}

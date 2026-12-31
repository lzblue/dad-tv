package com.bonteh.dadtv;

import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.DecodeFormat;

import java.util.ArrayList;
import java.util.List;

/** 大方块。遥控器移到哪一格，那一格会放大并加金框。 */
public class TileAdapter extends RecyclerView.Adapter<TileAdapter.VH> {

    public static final class Tile {
        public String title;
        public String subtitle;
        public int color = 0xFF5A3A22;
        public String imageUrl;
        public String badge; // 图片右下角：片长或集数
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

    private static final int CARD = 1;
    private int cardWidth = ViewGroup.LayoutParams.MATCH_PARENT;

    /** 横排用：每张卡片固定宽度（像素）。 */
    public void setCardWidth(int px) {
        cardWidth = px;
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

    @Override
    public int getItemViewType(int position) {
        return tiles.get(position).imageUrl != null || cardWidth > 0 ? CARD : 0;
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        if (viewType == CARD) {
            View c = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_card, parent, false);
            c.getLayoutParams().width = cardWidth;
            return new VH(c);
        }
        View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_tile, parent, false);
        return new VH(v);
    }

    @Override
    public void onBindViewHolder(@NonNull VH h, int position) {
        Tile t = tiles.get(position);
        float d = h.itemView.getResources().getDisplayMetrics().density;
        if (h.getItemViewType() == CARD) {
            bindCard(h, t);
            return;
        }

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

    /** YouTube 那种卡片：上面大图，下面片名。 */
    private void bindCard(VH h, Tile t) {
        float u = h.itemView.getResources().getDisplayMetrics().heightPixels / 540f;
        h.name.setTextSize(TypedValue.COMPLEX_UNIT_PX, 19 * u);
        h.sub.setTextSize(TypedValue.COMPLEX_UNIT_PX, 13 * u);
        h.badge.setTextSize(TypedValue.COMPLEX_UNIT_PX, 14 * u);
        h.big.setTextSize(TypedValue.COMPLEX_UNIT_PX, 24 * u);
        h.name.setText(t.title);
        h.sub.setText(t.subtitle == null ? "" : t.subtitle);
        h.badge.setVisibility(t.badge == null || t.badge.isEmpty() ? View.GONE : View.VISIBLE);
        h.badge.setText(t.badge);
        h.thumb.setBackgroundColor(t.color);
        if (t.imageUrl != null && !t.imageUrl.isEmpty()) {
            h.big.setVisibility(View.GONE);
            Glide.with(h.thumb).load(t.imageUrl).format(DecodeFormat.PREFER_RGB_565)
                    .override(320, 180).centerCrop().into(h.thumb);
        } else { // 没有图的（新闻、全部应用……）：色块加大字
            Glide.with(h.thumb).clear(h.thumb);
            h.big.setVisibility(View.VISIBLE);
            h.big.setText(t.title);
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
            v.animate().scaleX(has ? 1.06f : 1f).scaleY(has ? 1.06f : 1f).setDuration(100).start();
            h.name.setTextColor(has ? 0xFFFFFFFF : 0xFFCCCCCC);
            if (has && focusListener != null) {
                focusListener.onFocused(h.getAdapterPosition());
            }
        });
        h.name.setTextColor(h.card.isFocused() ? 0xFFFFFFFF : 0xFFCCCCCC);
    }

    static final class VH extends RecyclerView.ViewHolder {
        final View card;
        final ImageView thumb;
        final View textBox;
        final TextView name;
        final TextView sub;
        final TextView badge;
        final TextView big;

        VH(View v) {
            super(v);
            card = v.findViewById(R.id.card);
            thumb = v.findViewById(R.id.thumb);
            textBox = v.findViewById(R.id.textBox);
            name = v.findViewById(R.id.name);
            sub = v.findViewById(R.id.sub);
            badge = v.findViewById(R.id.badge);
            big = v.findViewById(R.id.big);
        }
    }
}

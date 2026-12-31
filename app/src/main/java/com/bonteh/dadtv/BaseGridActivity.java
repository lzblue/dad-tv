package com.bonteh.dadtv;

import android.app.Activity;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.TextView;

import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** 所有“方块画面”的共同部分：标题、时钟、提示文字、方块网格。 */
public abstract class BaseGridActivity extends Activity {

    protected TextView titleView;
    protected TextView statusView;
    protected TextView clockView;
    protected RecyclerView grid;
    protected TileAdapter adapter;
    protected final Handler ui = new Handler(Looper.getMainLooper());

    private final Runnable clockTick = new Runnable() {
        @Override
        public void run() {
            clockView.setText(clockText());
            ui.postDelayed(this, 20_000);
        }
    };

    static String clockText() {
        String[] week = {"日", "一", "二", "三", "四", "五", "六"};
        Date now = new Date();
        @SuppressWarnings("deprecation")
        int dow = now.getDay();
        return new SimpleDateFormat("M月d日", Locale.CHINA).format(now)
                + "  星期" + week[dow] + "   "
                + new SimpleDateFormat("HH:mm", Locale.CHINA).format(now);
    }

    protected abstract int columns();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_grid);
        titleView = findViewById(R.id.title);
        statusView = findViewById(R.id.status);
        clockView = findViewById(R.id.clock);
        grid = findViewById(R.id.grid);
        grid.setLayoutManager(new GridLayoutManager(this, columns()));
        grid.setItemAnimator(null);
        adapter = new TileAdapter();
        grid.setAdapter(adapter);
    }

    @Override
    protected void onResume() {
        super.onResume();
        ui.post(clockTick);
    }

    @Override
    protected void onPause() {
        super.onPause();
        ui.removeCallbacks(clockTick);
    }

    protected void showStatus(String text) {
        if (text == null) {
            statusView.setVisibility(View.GONE);
        } else {
            statusView.setVisibility(View.VISIBLE);
            statusView.setText(text);
        }
    }

    /** 把遥控器焦点放到第 position 格。 */
    protected void focusPosition(int position) {
        if (adapter.getItemCount() == 0) {
            return;
        }
        final int pos = Math.max(0, Math.min(position, adapter.getItemCount() - 1));
        grid.scrollToPosition(pos);
        grid.post(() -> {
            RecyclerView.ViewHolder vh = grid.findViewHolderForAdapterPosition(pos);
            if (vh != null) {
                View card = vh.itemView.findViewById(R.id.card);
                if (card != null) {
                    card.requestFocus();
                }
            }
        });
    }
}

package com.bonteh.dadtv;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

import java.util.ArrayList;
import java.util.List;

/** 一个分类里的各个节目，例如“经典好剧”里的包青天、济公、喜来乐。 */
public class ShowsActivity extends BaseGridActivity {

    private int catIndex;
    private int lastFocus = 0;

    public static void start(Activity a, int catIndex) {
        a.startActivity(new Intent(a, ShowsActivity.class).putExtra("cat", catIndex));
    }

    @Override
    protected int columns() {
        return 3;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        catIndex = getIntent().getIntExtra("cat", 0);
        adapter.setFocusListener(p -> lastFocus = p);
        Config cfg = Config.get(this);
        if (catIndex >= cfg.categories.size()) {
            finish();
            return;
        }
        Config.Category cat = cfg.categories.get(catIndex);
        titleView.setText(cat.name);

        List<TileAdapter.Tile> tiles = new ArrayList<>();
        for (int i = 0; i < cat.shows.size(); i++) {
            final int si = i;
            Config.Show s = cat.shows.get(i);
            String sub = s.note;
            if (Progress.getLastEpisode(this, s.key()) != null) {
                sub = "看过 · 会接着上次";
            }
            tiles.add(new TileAdapter.Tile(s.title, sub, shade(cat.color, i),
                    () -> EpisodesActivity.start(this, catIndex, si)));
        }
        adapter.setTiles(tiles);
        focusPosition(0);
    }

    @Override
    protected void onResume() {
        super.onResume();
        focusPosition(lastFocus);
    }

    /** 同一分类的方块，颜色稍微深浅不同，比较好分辨。 */
    private static int shade(int color, int i) {
        float f = 1f - (i % 3) * 0.12f;
        int r = (int) (((color >> 16) & 0xFF) * f);
        int g = (int) (((color >> 8) & 0xFF) * f);
        int b = (int) ((color & 0xFF) * f);
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }
}

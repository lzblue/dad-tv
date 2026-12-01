package com.bonteh.dadtv;

import android.content.Intent;
import android.os.Bundle;
import android.os.SystemClock;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/** 开机后的主画面（桌面）。 */
public class HomeActivity extends BaseGridActivity {

    private static final long REFRESH_EVERY_MS = 30 * 60 * 1000L;
    private static long lastRefresh = -REFRESH_EVERY_MS;
    private int lastFocus = 0;

    @Override
    protected int columns() {
        return 3;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        adapter.setFocusListener(p -> lastFocus = p);
        buildTiles();
        focusPosition(0);
    }

    @Override
    protected void onResume() {
        super.onResume();
        buildTiles();
        focusPosition(lastFocus);
        maybeRefreshConfig();
        Updater.checkAsync(this, false);
        Updater.promptIfReady(this);
        // 背景下载好了就跳出更新提示（只在首页问，不打扰看节目）
        ui.postDelayed(updatePoll, 30_000);
    }

    private final Runnable updatePoll = new Runnable() {
        @Override
        public void run() {
            if (Updater.isReady()) {
                Updater.promptIfReady(HomeActivity.this);
            } else {
                ui.postDelayed(this, 30_000);
            }
        }
    };

    @Override
    protected void onPause() {
        super.onPause();
        ui.removeCallbacks(updatePoll);
    }

    private void maybeRefreshConfig() {
        long now = SystemClock.elapsedRealtime();
        if (now - lastRefresh < REFRESH_EVERY_MS) {
            return;
        }
        lastRefresh = now;
        App.IO.execute(() -> {
            boolean changed = Config.refreshFromNetwork(getApplicationContext());
            if (changed) {
                ui.post(() -> {
                    if (!isFinishing()) {
                        buildTiles();
                        focusPosition(lastFocus);
                    }
                });
            }
        });
    }

    private void buildTiles() {
        Config cfg = Config.get(this);
        titleView.setText(cfg.title);
        List<TileAdapter.Tile> tiles = new ArrayList<>();

        // 1. 继续观看
        Progress.NowWatching now = Progress.getNowWatching(this);
        if (now != null) {
            String ep = now.index < now.titles.size() ? now.titles.get(now.index) : "";
            TileAdapter.Tile t = new TileAdapter.Tile("▶ 继续看：" + now.show, ep, 0xFF2E7D32, () ->
                    PlayerActivity.start(this, now.show, now.key, now.urls, now.titles, now.index));
            tiles.add(t);
        }

        // 2. 各个分类
        for (int i = 0; i < cfg.categories.size(); i++) {
            final int ci = i;
            Config.Category cat = cfg.categories.get(i);
            String sub = cat.subtitle.isEmpty() ? cat.shows.size() + " 个节目" : cat.subtitle;
            tiles.add(new TileAdapter.Tile(cat.name, sub, cat.color, () -> openCategory(ci)));
        }

        // 3. 家庭回忆（U 盘）
        tiles.add(new TileAdapter.Tile("家庭回忆", "全家的旅行照片和影片", 0xFFAD5A2E,
                () -> MemoriesActivity.start(this)));

        // 4. 马来西亚新闻
        TileAdapter.Tile news = new TileAdapter.Tile("📺 " + cfg.newsLabel,
                "长按 OK 可以换成别的 App", 0xFF1565C0, this::openNews);
        news.onLongClick = () -> AppsActivity.startPicker(this);
        tiles.add(news);

        // 5. 全部应用（也从这里进设置）
        tiles.add(new TileAdapter.Tile("全部应用", "设置也在里面", 0xFF455A64,
                () -> startActivity(new Intent(this, AppsActivity.class))));

        adapter.setTiles(tiles);
    }

    private void openCategory(int ci) {
        Config.Category cat = Config.get(this).categories.get(ci);
        if (cat.shows.size() == 1) {
            EpisodesActivity.start(this, ci, 0);
        } else {
            ShowsActivity.start(this, ci);
        }
    }

    private void openNews() {
        String pkg = Apps.findNewsApp(this, Config.get(this));
        if (pkg == null) {
            Toast.makeText(this, "找不到新闻 App，请选一个", Toast.LENGTH_LONG).show();
            AppsActivity.startPicker(this);
            return;
        }
        Apps.launch(this, pkg);
    }

    @Override
    public void onBackPressed() {
        // 桌面：按返回键不离开
    }
}

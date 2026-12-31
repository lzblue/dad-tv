package com.bonteh.dadtv;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.os.SystemClock;

import com.bonteh.dadtv.yt.VideoLister;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** 一个节目的所有集数 / 影片。 */
public class EpisodesActivity extends BaseGridActivity {

    /** 简单的记忆体快取：一小时内再进来不用重新搜。 */
    private static final class Cached {
        VideoLister lister;
        List<VideoLister.VideoItem> items;
        long time;
    }

    private static final Map<String, Cached> CACHE = new HashMap<>();
    private static final long CACHE_MS = 60 * 60 * 1000L;

    private Config.Show show;
    private VideoLister lister;
    private final List<VideoLister.VideoItem> items = new ArrayList<>();
    private boolean loadingMore;
    private boolean played;
    private int lastFocus = -1;

    public static void start(Activity a, int catIndex, int showIndex) {
        a.startActivity(new Intent(a, EpisodesActivity.class)
                .putExtra("cat", catIndex).putExtra("show", showIndex));
    }

    /** 直接打开某个播放清单（从“playlists”类型的节目点进来）。 */
    public static void startPlaylist(Activity a, String title, String url) {
        a.startActivity(new Intent(a, EpisodesActivity.class)
                .putExtra("pl_title", title).putExtra("pl_url", url));
    }

    @Override
    protected int columns() {
        return 4;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        String plUrl = getIntent().getStringExtra("pl_url");
        if (plUrl != null) {
            show = new Config.Show();
            show.type = "playlist";
            show.url = plUrl;
            show.title = getIntent().getStringExtra("pl_title");
            show.query = show.title;
        } else {
            Config cfg = Config.get(this);
            int ci = getIntent().getIntExtra("cat", 0);
            int si = getIntent().getIntExtra("show", 0);
            if (ci >= cfg.categories.size() || si >= cfg.categories.get(ci).shows.size()) {
                finish();
                return;
            }
            show = cfg.categories.get(ci).shows.get(si);
        }
        titleView.setText(Catalog.cleanTitle(show.title));
        if ("playlists".equals(show.type)) {
            loadPlaylists();
            return;
        }
        adapter.setFocusListener(this::onTileFocused);
        load();
    }

    /** “playlists” 类型：先列出一部部剧（每个播放清单一格）。 */
    private void loadPlaylists() {
        List<VideoLister.PlaylistRef> prepared = Catalog.playlists(show);
        if (!prepared.isEmpty()) {
            showPlaylists(prepared);
            return;
        }
        showStatus("正在找节目，请稍等……");
        VideoLister l = new VideoLister(show);
        App.IO.execute(() -> {
            try {
                List<VideoLister.PlaylistRef> lists = l.searchPlaylists(show.query, 3);
                ui.post(() -> {
                    if (isFinishing()) {
                        return;
                    }
                    showPlaylists(lists);
                });
            } catch (Exception e) {
                ui.post(() -> showStatus("载入失败（" + shortMsg(e) + "）。按返回键，稍后再试。"));
            }
        });
    }

    static TileAdapter.Tile playlistTile(Activity a, VideoLister.PlaylistRef r) {
        String raw = r.uploader != null && !Catalog.videos(
                Catalog.playlistShow(r.uploader, r.url), 1).isEmpty() ? r.uploader : r.title;
        TileAdapter.Tile t = new TileAdapter.Tile(r.title, "", 0xFF333333, () -> startPlaylist(a, raw, r.url));
        t.imageUrl = r.thumb == null ? "" : r.thumb;
        t.badge = r.count > 0 ? r.count + " 集" : null;
        return t;
    }

    private void showPlaylists(List<VideoLister.PlaylistRef> lists) {
        List<TileAdapter.Tile> tiles = new ArrayList<>();
        for (VideoLister.PlaylistRef r : lists) {
            if (r.count < 0 || r.count >= 2) {
                tiles.add(playlistTile(this, r));
            }
        }
        if (tiles.isEmpty()) {
            showStatus("暂时找不到节目。请检查网络，或稍后再试。");
            return;
        }
        showStatus(null);
        adapter.setTiles(tiles);
        focusPosition(lastFocus >= 0 ? lastFocus : 0);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (show != null && "playlists".equals(show.type)) {
            return;
        }
        if (!items.isEmpty()) {
            refreshTiles(); // 更新“上次看到这里”
            focusPosition(played ? lastWatchedIndex() : Math.max(lastFocus, 0));
            played = false;
        }
    }

    private void load() {
        List<VideoLister.VideoItem> prepared = Catalog.videos(show);
        if (!prepared.isEmpty()) { // 预先整理好的：立刻显示
            items.addAll(prepared);
            refreshTiles();
            lastFocus = lastWatchedIndex();
            focusPosition(lastFocus);
            return;
        }
        Cached c = CACHE.get(show.key());
        if (c != null && SystemClock.elapsedRealtime() - c.time < CACHE_MS) {
            lister = c.lister;
            items.addAll(c.items);
            refreshTiles();
            focusPosition(lastWatchedIndex());
            return;
        }
        showStatus("series".equals(show.type)
                ? "正在整理全部集数，第一次会比较久（约半分钟）……" : "正在载入，请稍等……");
        lister = new VideoLister(show);
        App.IO.execute(() -> {
            try {
                List<VideoLister.VideoItem> first = lister.loadFirst();
                ui.post(() -> {
                    if (isFinishing()) {
                        return;
                    }
                    items.clear();
                    items.addAll(first);
                    remember();
                    if (items.isEmpty()) {
                        showStatus("暂时找不到影片。请检查网络，或稍后再试。");
                        return;
                    }
                    showStatus(null);
                    refreshTiles();
                    focusPosition(lastWatchedIndex());
                });
            } catch (Exception e) {
                ui.post(() -> showStatus("载入失败（" + shortMsg(e) + "）。按返回键，稍后再试。"));
            }
        });
    }

    private void onTileFocused(int pos) {
        lastFocus = pos;
        if (!loadingMore && lister != null && lister.hasMore() && pos >= items.size() - 8) {
            loadingMore = true;
            App.IO.execute(() -> {
                try {
                    List<VideoLister.VideoItem> more = lister.loadMore();
                    ui.post(() -> {
                        if (isFinishing()) {
                            return;
                        }
                        int start = items.size();
                        items.addAll(more);
                        remember();
                        adapter.addTiles(makeTiles(start, items.size()));
                        loadingMore = false;
                    });
                } catch (Exception e) {
                    ui.post(() -> loadingMore = false);
                }
            });
        }
    }

    private void remember() {
        Cached c = new Cached();
        c.lister = lister;
        c.items = new ArrayList<>(items);
        c.time = SystemClock.elapsedRealtime();
        CACHE.put(show.key(), c);
    }

    private int lastWatchedIndex() {
        String last = Progress.getLastEpisode(this, show.key());
        if (last != null) {
            for (int i = 0; i < items.size(); i++) {
                if (last.equals(items.get(i).url)) {
                    return i;
                }
            }
        }
        return 0;
    }

    private void refreshTiles() {
        adapter.setTiles(makeTiles(0, items.size()));
    }

    private List<TileAdapter.Tile> makeTiles(int from, int to) {
        String last = Progress.getLastEpisode(this, show.key());
        List<TileAdapter.Tile> tiles = new ArrayList<>();
        for (int i = from; i < to; i++) {
            final int idx = i;
            VideoLister.VideoItem v = items.get(i);
            StringBuilder sub = new StringBuilder();
            if (v.url.equals(last)) {
                sub.append("▶ 上次看到这里");
            }
            TileAdapter.Tile t = new TileAdapter.Tile(v.title, sub.toString(), 0xFF3E2A1C,
                    () -> play(idx));
            t.imageUrl = v.thumb == null ? "" : v.thumb;
            t.badge = v.durationSec > 0 ? formatDuration(v.durationSec) : null;
            tiles.add(t);
        }
        return tiles;
    }

    private void play(int index) {
        played = true;
        Play.start(this, Catalog.cleanTitle(show.title), show.key(), items, index);
    }

    static String formatDuration(long sec) {
        long h = sec / 3600;
        long m = (sec % 3600) / 60;
        if (h > 0) {
            return h + "小时" + m + "分";
        }
        return Math.max(1, m) + "分钟";
    }

    static String shortMsg(Exception e) {
        String m = e.getClass().getSimpleName();
        if (e.getMessage() != null) {
            m += ": " + e.getMessage();
        }
        return m.length() > 80 ? m.substring(0, 80) : m;
    }
}

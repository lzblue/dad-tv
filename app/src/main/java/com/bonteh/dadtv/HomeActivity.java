package com.bonteh.dadtv;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.leanback.widget.HorizontalGridView;
import androidx.leanback.widget.OnChildViewHolderSelectedListener;
import androidx.leanback.widget.VerticalGridView;
import androidx.recyclerview.widget.RecyclerView;

import com.bonteh.dadtv.yt.VideoLister;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** 开机后的主画面（桌面）：像 YouTube 一样，一排一个分类，左右选影片，上下换分类。 */
public class HomeActivity extends Activity {

    private static final long REFRESH_EVERY_MS = 30 * 60 * 1000L;
    private static final int ROW_MAX = 40;
    private static long lastRefresh = -REFRESH_EVERY_MS;

    private static final class Row {
        String title;
        List<TileAdapter.Tile> tiles = new ArrayList<>();
    }

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final List<Row> rows = new ArrayList<>();
    private final Map<String, Integer> columns = new HashMap<>(); // 每一排停在第几格
    private VerticalGridView rowsView;
    private RowsAdapter adapter;
    private TextView clock;
    private float u; // 以 540 行高的画面为 1，不管盒子解析度都一样大
    private boolean ready;

    private final Runnable clockTick = new Runnable() {
        @Override
        public void run() {
            clock.setText(BaseGridActivity.clockText());
            ui.postDelayed(this, 20_000);
        }
    };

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
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_home);
        u = getResources().getDisplayMetrics().heightPixels / 540f;
        TextView title = findViewById(R.id.title);
        clock = findViewById(R.id.clock);
        title.setText(Config.get(this).title);
        title.setTextSize(TypedValue.COMPLEX_UNIT_PX, 24 * u);
        clock.setTextSize(TypedValue.COMPLEX_UNIT_PX, 18 * u);
        findViewById(R.id.bar).setPadding(px(36), px(18), px(36), px(4));

        rowsView = findViewById(R.id.rows);
        rowsView.setItemAnimator(null);
        rowsView.setPadding(0, px(6), 0, px(40));
        adapter = new RowsAdapter();
        rowsView.setAdapter(adapter);

        App.IO.execute(() -> {
            Catalog.load(getApplicationContext());
            ui.post(() -> {
                ready = true;
                rebuildAll();
            });
        });
    }

    private int px(float units) {
        return Math.round(units * u);
    }

    @Override
    protected void onResume() {
        super.onResume();
        ui.post(clockTick);
        if (ready && !rows.isEmpty()) { // 只换“继续看”那一排，其他不动，焦点也不会乱跳
            columns.put(rows.get(0).title, 0);
            rows.set(0, topRow());
            adapter.notifyItemChanged(0);
        }
        refresh();
        Updater.checkAsync(this, false);
        Updater.promptIfReady(this);
        ui.postDelayed(updatePoll, 30_000);
    }

    @Override
    protected void onPause() {
        super.onPause();
        ui.removeCallbacks(updatePoll);
        ui.removeCallbacks(clockTick);
    }

    private void refresh() {
        long now = SystemClock.elapsedRealtime();
        if (now - lastRefresh < REFRESH_EVERY_MS) {
            return;
        }
        lastRefresh = now;
        App.IO.execute(() -> {
            Catalog.load(getApplicationContext());
            String before = signature();
            Config.refreshFromNetwork(getApplicationContext());
            boolean newer = Catalog.refresh(getApplicationContext());
            if (newer || !before.equals(signature())) {
                ui.post(() -> {
                    if (!isFinishing() && ready) {
                        rebuildAll();
                    }
                });
            }
        });
    }

    private String signature() {
        StringBuilder sb = new StringBuilder();
        for (Config.Category c : Config.get(this).categories) {
            sb.append(c.name).append(c.mode);
            for (Config.Show s : c.shows) {
                sb.append(s.key());
            }
        }
        return sb.toString();
    }

    // ---------- 内容 ----------

    private void rebuildAll() {
        int at = Math.max(0, rowsView.getSelectedPosition());
        rows.clear();
        rows.add(topRow());
        List<Config.Category> cats = Config.get(this).categories;
        for (int i = 0; i < cats.size(); i++) {
            Row r = categoryRow(i, cats.get(i));
            if (!r.tiles.isEmpty()) {
                rows.add(r);
            }
        }
        rows.add(bottomRow());
        adapter.notifyDataSetChanged();
        rowsView.setSelectedPosition(Math.min(at, rows.size() - 1));
        rowsView.requestFocus();
    }

    /** 第一排：继续看 + 新闻。 */
    private Row topRow() {
        Row r = new Row();
        List<Progress.NowWatching> recents = Progress.getRecents(this);
        r.title = recents.isEmpty() ? "常用" : "继续看";
        for (Progress.NowWatching n : recents) {
            String ep = n.index < n.titles.size() ? n.titles.get(n.index) : "";
            TileAdapter.Tile t = new TileAdapter.Tile(ep, "▶ " + n.show, 0xFF333333, () ->
                    Play.start(this, n.show, n.key, n.urls, n.titles, n.secs, n.index));
            t.imageUrl = thumb(n.urls.get(n.index));
            r.tiles.add(t);
        }
        TileAdapter.Tile news = new TileAdapter.Tile(Config.get(this).newsLabel, "", 0xFF1565C0, this::openNews);
        news.onLongClick = () -> AppsActivity.startPicker(this);
        r.tiles.add(news);
        return r;
    }

    /** 最底下一排：其他应用和设置，不常用，所以放最后、颜色也淡。 */
    private Row bottomRow() {
        Row r = new Row();
        r.title = " ";
        TileAdapter.Tile t = new TileAdapter.Tile("", "其他应用、设置", 0xFF181818,
                () -> startActivity(new Intent(this, AppsActivity.class)));
        r.tiles.add(t);
        return r;
    }

    private static String thumb(String url) {
        int k = url.indexOf("v=");
        return k < 0 ? "" : "https://i.ytimg.com/vi/" + url.substring(k + 2).split("&")[0] + "/mqdefault.jpg";
    }

    private Row categoryRow(int ci, Config.Category cat) {
        Row r = new Row();
        r.title = cat.name;
        if ("videos".equals(cat.mode)) {
            directRow(r, cat, mix(cat));
        } else if ("songs".equals(cat.mode)) {
            List<VideoLister.VideoItem> songs = new ArrayList<>();
            for (Config.Show s : cat.shows) {
                VideoLister.VideoItem v = song(s);
                if (v != null) {
                    songs.add(v);
                }
            }
            directRow(r, cat, songs);
        }
        if (!r.tiles.isEmpty()) {
            r.tiles.add(new TileAdapter.Tile("全部 ›", "", cat.color, () -> ShowsActivity.start(this, ci)));
            return r;
        }
        // 节目：点进去看集数；大爱剧场、高僧传这种，把每一部剧直接摆出来
        List<List<TileAdapter.Tile>> many = new ArrayList<>();
        for (int i = 0; i < cat.shows.size(); i++) {
            final int si = i;
            Config.Show s = cat.shows.get(i);
            List<VideoLister.PlaylistRef> lists = "playlists".equals(s.type)
                    ? Catalog.playlists(s) : new ArrayList<>();
            if (lists.isEmpty()) {
                r.tiles.add(ShowsActivity.showTile(this, s, cat.color, () -> EpisodesActivity.start(this, ci, si)));
                continue;
            }
            List<TileAdapter.Tile> group = new ArrayList<>();
            for (VideoLister.PlaylistRef p : lists) {
                group.add(EpisodesActivity.playlistTile(this, p));
            }
            many.add(group);
        }
        for (int i = 0; r.tiles.size() < ROW_MAX * 2; i++) {
            boolean any = false;
            for (List<TileAdapter.Tile> g : many) {
                if (i < g.size()) {
                    r.tiles.add(g.get(i));
                    any = true;
                }
            }
            if (!any) {
                break;
            }
        }
        return r;
    }

    /** 影片直接排在首页，按一下就播，播完接着播右边那个。 */
    private void directRow(Row r, Config.Category cat, List<VideoLister.VideoItem> items) {
        for (int i = 0; i < items.size(); i++) {
            final int idx = i;
            VideoLister.VideoItem v = items.get(i);
            TileAdapter.Tile t = new TileAdapter.Tile(v.title, "", 0xFF333333,
                    () -> Play.start(this, cat.name, "row|" + cat.name, items, idx));
            t.imageUrl = v.thumb;
            t.badge = v.durationSec > 0 ? EpisodesActivity.formatDuration(v.durationSec) : null;
            r.tiles.add(t);
        }
    }

    /** 每个来源轮流拿一个，内容才不会都一样；每天换一批。 */
    private static List<VideoLister.VideoItem> mix(Config.Category cat) {
        int day = (int) (System.currentTimeMillis() / 86_400_000L);
        List<List<VideoLister.VideoItem>> src = new ArrayList<>();
        for (Config.Show s : cat.shows) {
            List<VideoLister.VideoItem> v = Catalog.videos(s);
            if (!v.isEmpty()) {
                src.add(v);
            }
        }
        List<VideoLister.VideoItem> out = new ArrayList<>();
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (int i = 0; i < ROW_MAX && out.size() < ROW_MAX; i++) {
            for (List<VideoLister.VideoItem> v : src) {
                if (i < v.size()) {
                    VideoLister.VideoItem x = v.get((day * 6 + i) % v.size());
                    if (seen.add(x.url)) {
                        out.add(x);
                    }
                }
            }
        }
        return out;
    }

    /** 一首歌选一个版本：优先正常歌曲长度，不要几小时的循环版。 */
    private static VideoLister.VideoItem song(Config.Show s) {
        List<VideoLister.VideoItem> v = Catalog.videos(s, 12);
        for (VideoLister.VideoItem x : v) {
            if (x.durationSec >= 100 && x.durationSec <= 1500) {
                return x;
            }
        }
        return v.isEmpty() ? null : v.get(0);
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
        rowsView.setSelectedPosition(0); // 桌面：按返回键回到最上面，不离开
    }

    // ---------- 画面 ----------

    private final class RowsAdapter extends RecyclerView.Adapter<RowHolder> {
        private final RecyclerView.RecycledViewPool pool = new RecyclerView.RecycledViewPool();

        @NonNull
        @Override
        public RowHolder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
            LinearLayout box = new LinearLayout(parent.getContext());
            box.setOrientation(LinearLayout.VERTICAL);
            box.setClipChildren(false);
            box.setLayoutParams(new ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            TextView t = new TextView(parent.getContext());
            t.setTextColor(0xFFF1F1F1);
            t.setTextSize(TypedValue.COMPLEX_UNIT_PX, 20 * u);
            t.setPadding(px(40), px(8), px(40), 0);
            box.addView(t);

            HorizontalGridView g = new HorizontalGridView(parent.getContext());
            int w = getResources().getDisplayMetrics().widthPixels;
            int card = (w - px(72)) * 10 / 43; // 一排看到四张多一点
            g.setItemAnimator(null);
            g.setClipToPadding(false);
            g.setClipChildren(false);
            g.setPadding(px(36), px(8), px(36), px(8));
            g.setHorizontalSpacing(px(8));
            g.setRecycledViewPool(pool);
            g.setRowHeight(ViewGroup.LayoutParams.WRAP_CONTENT);
            box.addView(g, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    card * 9 / 16 + px(98)));
            TileAdapter a = new TileAdapter();
            a.setCardWidth(card);
            g.setAdapter(a);
            RowHolder h = new RowHolder(box, t, g, a);
            g.addOnChildViewHolderSelectedListener(new OnChildViewHolderSelectedListener() {
                @Override
                public void onChildViewHolderSelected(RecyclerView p, RecyclerView.ViewHolder c, int pos, int sub) {
                    if (h.key != null && pos >= 0 && p.hasFocus()) {
                        columns.put(h.key, pos);
                    }
                }
            });
            return h;
        }

        @Override
        public void onBindViewHolder(@NonNull RowHolder h, int position) {
            Row r = rows.get(position);
            h.key = null;
            h.title.setText(r.title);
            h.adapter.setTiles(r.tiles);
            Integer col = columns.get(r.title);
            h.grid.setSelectedPosition(col == null ? 0 : Math.min(col, r.tiles.size() - 1));
            h.key = r.title;
        }

        @Override
        public int getItemCount() {
            return rows.size();
        }
    }

    private static final class RowHolder extends RecyclerView.ViewHolder {
        final TextView title;
        final HorizontalGridView grid;
        final TileAdapter adapter;
        String key;

        RowHolder(View v, TextView title, HorizontalGridView grid, TileAdapter adapter) {
            super(v);
            this.title = title;
            this.grid = grid;
            this.adapter = adapter;
        }
    }
}

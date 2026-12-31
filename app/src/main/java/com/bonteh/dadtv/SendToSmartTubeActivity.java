package com.bonteh.dadtv;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.widget.Toast;

import com.bonteh.dadtv.yt.VideoLister;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 给家人用：把节目单里的播放清单一个个在 SmartTube 打开，长按 OK 就能加到它的侧边栏。
 * 别的 App 不能直接改 SmartTube 的设置，所以最后那一下要人来按。
 */
public class SendToSmartTubeActivity extends BaseGridActivity {
    private static final String OPENED = "sent_to_smarttube";
    private static final long WARM_UP_MS = 12_000;
    private int lastFocus;
    private boolean warmed;

    @Override
    protected int columns() {
        return 4;
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        titleView.setText("送到 SmartTube");
        adapter.setFocusListener(p -> lastFocus = p);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (Play.smartTube(this) == null) {
            showStatus("盒子上找不到 SmartTube。");
            return;
        }
        showStatus("按 OK 在 SmartTube 打开清单 → 在里面任何一集长按 OK →「添加播放列表至侧边栏」→ 连按返回回来选下一个");
        App.IO.execute(() -> {
            Catalog.load(getApplicationContext());
            ui.post(() -> {
                if (!isFinishing()) {
                    build();
                }
            });
        });
    }

    private void build() {
        Set<String> opened = Config.prefs(this).getStringSet(OPENED, new HashSet<>());
        List<TileAdapter.Tile> tiles = new ArrayList<>();
        List<TileAdapter.Tile> more = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Config.Category c : Config.get(this).categories) {
            for (Config.Show s : c.shows) {
                if ("playlist".equals(s.type) && s.url != null && seen.add(s.url)) {
                    List<VideoLister.VideoItem> v = Catalog.videos(s, 1);
                    tiles.add(tile(s.title, s.url, v.isEmpty() ? "" : v.get(0).thumb,
                            Catalog.count(s), opened));
                } else if ("playlists".equals(s.type)) {
                    for (VideoLister.PlaylistRef r : Catalog.playlists(s)) {
                        if (seen.add(r.url)) {
                            more.add(tile(r.title, r.url, r.thumb, r.count, opened));
                        }
                    }
                }
            }
        }
        tiles.addAll(more); // 大爱剧场、高僧传的每一部剧排在后面
        adapter.setTiles(tiles);
        focusPosition(lastFocus);
    }

    private TileAdapter.Tile tile(String title, String url, String thumb, long count, Set<String> opened) {
        TileAdapter.Tile t = new TileAdapter.Tile(title, opened.contains(url) ? "✓ 打开过" : "",
                0xFF333333, () -> open(url));
        t.imageUrl = thumb == null ? "" : thumb;
        t.badge = count > 0 ? count + " 集" : null;
        return t;
    }

    private void open(String url) {
        Set<String> opened = new HashSet<>(Config.prefs(this).getStringSet(OPENED, new HashSet<>()));
        opened.add(url);
        Config.prefs(this).edit().putStringSet(OPENED, opened).apply();
        if (!warmed) {
            // SmartTube 的主画面没开过时，它会显示“已添加”却没有真的存下来，所以先开主画面
            warmed = true;
            if (Apps.launch(this, Play.smartTube(this))) {
                Toast.makeText(getApplicationContext(), "请等十几秒，清单会自动打开", Toast.LENGTH_LONG).show();
                ui.postDelayed(() -> openList(url), WARM_UP_MS);
                return;
            }
        }
        openList(url);
    }

    private void openList(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))
                    .setPackage(Play.smartTube(this))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception e) {
            Toast.makeText(this, "打不开 SmartTube", Toast.LENGTH_LONG).show();
        }
    }
}

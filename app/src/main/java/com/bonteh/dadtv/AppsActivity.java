package com.bonteh.dadtv;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/** 全部应用。也用来“选择新闻 App”。 */
public class AppsActivity extends BaseGridActivity {

    private static final String EX_PICK = "pick";

    public static void startPicker(Activity a) {
        a.startActivity(new Intent(a, AppsActivity.class).putExtra(EX_PICK, true));
    }

    @Override
    protected int columns() {
        return 4;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        boolean pick = getIntent().getBooleanExtra(EX_PICK, false);
        titleView.setText(pick ? "请选择新闻 App" : "全部应用");

        List<TileAdapter.Tile> tiles = new ArrayList<>();
        if (!pick) {
            TileAdapter.Tile s = new TileAdapter.Tile("本 App 设置", "节目单网址、画质、桌面", 0xFF6D4C41,
                    () -> startActivity(new Intent(this, SettingsActivity.class)));
            s.heightDp = 150;
            tiles.add(s);
            TileAdapter.Tile sys = new TileAdapter.Tile("系统设置", "网络、声音等", 0xFF546E7A, () -> {
                try {
                    startActivity(new Intent(Settings.ACTION_SETTINGS));
                } catch (Exception e) {
                    Toast.makeText(this, "打不开系统设置", Toast.LENGTH_LONG).show();
                }
            });
            sys.heightDp = 150;
            tiles.add(sys);
        }
        for (Apps.AppEntry e : Apps.launchable(this)) {
            TileAdapter.Tile t = new TileAdapter.Tile(e.label, null, 0xFF37474F, () -> {
                if (pick) {
                    Config.prefs(this).edit().putString("news_pkg", e.pkg).apply();
                    Toast.makeText(this, "已设定：" + e.label, Toast.LENGTH_LONG).show();
                    finish();
                } else {
                    Apps.launch(this, e.pkg);
                }
            });
            t.heightDp = 150;
            tiles.add(t);
        }
        adapter.setTiles(tiles);
        focusPosition(0);
    }
}

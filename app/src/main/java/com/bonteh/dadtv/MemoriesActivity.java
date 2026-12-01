package com.bonteh.dadtv;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/** 家庭回忆：每个相册一个方块。按下去就开始播（相片自动换，影片自动播）。 */
public class MemoriesActivity extends BaseGridActivity {

    /** 交给 SlideshowActivity 用（同一个进程，简单直接）。 */
    static List<Memories.Album> albums = new ArrayList<>();

    private static final int REQ_STORAGE = 7;
    private int lastFocus = 0;
    private boolean loading;
    private boolean askedPermission;

    public static void start(Activity a) {
        a.startActivity(new Intent(a, MemoriesActivity.class));
    }

    @Override
    protected int columns() {
        return 3;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        titleView.setText("家庭回忆");
        adapter.setFocusListener(p -> lastFocus = p);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE)
                != PackageManager.PERMISSION_GRANTED) {
            if (!askedPermission) {
                askedPermission = true;
                showStatus("第一次使用：请按“允许”，让 App 读取 U 盘里的照片和影片。");
                requestPermissions(new String[]{Manifest.permission.READ_EXTERNAL_STORAGE}, REQ_STORAGE);
            }
            return;
        }
        load();
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        super.onRequestPermissionsResult(code, perms, results);
        if (code == REQ_STORAGE && (results.length == 0
                || results[0] != PackageManager.PERMISSION_GRANTED)) {
            showStatus("没有读取权限，看不到 U 盘的内容。请按返回键再进来一次，然后按“允许”。");
        }
        // 允许之后 onResume 会再跑一次，自动载入
    }

    private void load() {
        if (loading) {
            return;
        }
        loading = true;
        if (adapter.getItemCount() == 0) {
            showStatus("正在读取 U 盘……");
        }
        App.IO.execute(() -> {
            List<File> roots = Memories.findRoots(getApplicationContext());
            List<Memories.Album> list = Memories.loadAlbums(roots);
            ui.post(() -> {
                loading = false;
                if (isFinishing()) {
                    return;
                }
                albums = list;
                if (list.isEmpty()) {
                    adapter.setTiles(new ArrayList<>());
                    showStatus("请插入 U 盘。\n\nU 盘里要有一个叫 “" + Memories.FOLDER
                            + "” 的文件夹，照片和影片放在里面（每次旅行可以放一个子文件夹）。");
                    return;
                }
                showStatus(null);
                List<TileAdapter.Tile> tiles = new ArrayList<>();
                for (int i = 0; i < list.size(); i++) {
                    final int ai = i;
                    Memories.Album a = list.get(i);
                    int photos = 0;
                    int videos = 0;
                    for (Memories.Item it : a.items) {
                        if (it.video) {
                            videos++;
                        } else {
                            photos++;
                        }
                    }
                    StringBuilder sub = new StringBuilder();
                    if (photos > 0) {
                        sub.append(photos).append(" 张照片");
                    }
                    if (videos > 0) {
                        sub.append(sub.length() > 0 ? "  " : "").append(videos).append(" 段影片");
                    }
                    TileAdapter.Tile t = new TileAdapter.Tile(a.name, sub.toString(), 0xFF4E342E,
                            () -> SlideshowActivity.start(this, ai));
                    t.imageUrl = a.cover != null ? a.cover.getAbsolutePath() : null;
                    t.heightDp = 230;
                    tiles.add(t);
                }
                adapter.setTiles(tiles);
                focusPosition(lastFocus);
            });
        });
    }
}

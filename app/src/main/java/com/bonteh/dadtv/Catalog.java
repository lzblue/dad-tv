package com.bonteh.dadtv;

import android.content.Context;

import com.bonteh.dadtv.yt.DownloaderImpl;
import com.bonteh.dadtv.yt.VideoLister;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import okhttp3.Request;
import okhttp3.Response;

/**
 * GitHub 每天预先整理好的全部集数。电视直接读这一个小档案，打开节目不用再现场搜 YouTube。
 * 来源：盒子上的副本 → App 内置的 assets/dadtv/catalog.json。
 */
public final class Catalog {
    private Catalog() { }

    private static final String FILE = "catalog.json";
    private static volatile JSONObject shows;
    private static volatile JSONObject lists;

    /** 背景线程调用一次即可；重复调用没有代价。 */
    public static synchronized void load(Context c) {
        if (shows != null) {
            return;
        }
        File f = new File(c.getFilesDir(), FILE);
        if (f.exists()) {
            try (InputStream in = new FileInputStream(f)) {
                use(new JSONObject(read(in)));
                return;
            } catch (Exception e) {
                //noinspection ResultOfMethodCallIgnored
                f.delete();
            }
        }
        try (InputStream in = c.getAssets().open("dadtv/catalog.json")) {
            use(new JSONObject(read(in)));
        } catch (Exception e) {
            shows = new JSONObject();
            lists = new JSONObject();
        }
    }

    private static void use(JSONObject o) throws Exception {
        JSONObject s = o.getJSONObject("shows");
        if (s.length() == 0) {
            throw new IllegalStateException("empty");
        }
        lists = o.getJSONObject("lists");
        shows = s;
    }

    /** 背景线程：有新的才下载（ETag）。有更新返回 true。 */
    public static boolean refresh(Context c) {
        try {
            File f = new File(c.getFilesDir(), FILE);
            Request.Builder b = new Request.Builder().url(BuildConfig.CATALOG_URL);
            String tag = Config.prefs(c).getString("catalog_etag", null);
            if (tag != null && f.exists()) {
                b.header("If-None-Match", tag);
            }
            try (Response r = DownloaderImpl.getInstance().getClient().newCall(b.build()).execute()) {
                if (!r.isSuccessful() || r.body() == null) {
                    return false; // 包括 304：没有变化
                }
                String text = r.body().string();
                use(new JSONObject(text));
                File tmp = new File(c.getFilesDir(), FILE + ".tmp");
                try (FileOutputStream out = new FileOutputStream(tmp)) {
                    out.write(text.getBytes(StandardCharsets.UTF_8));
                }
                if (tmp.renameTo(f)) {
                    Config.prefs(c).edit().putString("catalog_etag", r.header("ETag")).apply();
                }
                return true;
            }
        } catch (Exception e) {
            return false;
        }
    }

    /** 没有整理过的节目返回空清单（呼叫的人就改用现场搜索）。 */
    public static List<VideoLister.VideoItem> videos(Config.Show s) {
        return videos(s, Integer.MAX_VALUE);
    }

    public static List<VideoLister.VideoItem> videos(Config.Show s, int max) {
        List<VideoLister.VideoItem> out = new ArrayList<>();
        JSONArray a = shows == null ? null : shows.optJSONArray(s.key());
        for (int i = 0; a != null && i < a.length() && out.size() < max; i++) {
            JSONArray v = a.optJSONArray(i);
            if (v == null) {
                continue;
            }
            VideoLister.VideoItem it = new VideoLister.VideoItem();
            it.url = "https://www.youtube.com/watch?v=" + v.optString(0);
            it.title = v.optString(1);
            it.durationSec = v.optLong(2);
            it.thumb = "https://i.ytimg.com/vi/" + v.optString(0) + "/mqdefault.jpg";
            out.add(it);
        }
        return out;
    }

    public static int count(Config.Show s) {
        JSONArray a = shows == null ? null : shows.optJSONArray(s.key());
        return a == null ? 0 : a.length();
    }

    public static List<VideoLister.PlaylistRef> playlists(Config.Show s) {
        List<VideoLister.PlaylistRef> out = new ArrayList<>();
        JSONArray a = lists == null ? null : lists.optJSONArray(s.key());
        for (int i = 0; a != null && i < a.length(); i++) {
            JSONArray v = a.optJSONArray(i);
            if (v == null) {
                continue;
            }
            VideoLister.PlaylistRef r = new VideoLister.PlaylistRef();
            r.url = v.optString(0);
            r.title = cleanTitle(v.optString(1));
            r.count = v.optLong(2);
            List<VideoLister.VideoItem> first = videos(playlistShow(v.optString(1), r.url), 1);
            r.thumb = first.isEmpty() ? v.optString(3) : first.get(0).thumb;
            r.uploader = v.optString(1); // 原本的清单名（当 key 用）
            out.add(r);
        }
        return out;
    }

    public static Config.Show playlistShow(String rawTitle, String url) {
        Config.Show p = new Config.Show();
        p.type = "playlist";
        p.title = rawTitle;
        p.query = rawTitle;
        p.url = url;
        return p;
    }

    /** “《大愛街2巷》全集播映 #xx #yy” → “《大愛街2巷》” */
    static String cleanTitle(String t) {
        String s = t.replaceAll("#\\S+", " ").replaceAll("[｜|]?\\s*全集(播映|收看)?", " ")
                .replaceAll("\\s+", " ").trim();
        return s.isEmpty() ? t : s;
    }

    private static String read(InputStream in) throws Exception {
        ByteArrayOutputStream bos = new ByteArrayOutputStream(1 << 20);
        byte[] buf = new byte[32768];
        int n;
        while ((n = in.read(buf)) > 0) {
            bos.write(buf, 0, n);
        }
        return new String(bos.toByteArray(), StandardCharsets.UTF_8);
    }
}

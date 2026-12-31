package com.bonteh.dadtv;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;

import com.bonteh.dadtv.yt.DownloaderImpl;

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
 * 节目单。来源顺序：网上的 channels.json → 上次成功下载的副本 → App 内置的 assets/channels.json。
 */
public final class Config {

    public static final class Show {
        public String type;      // search | series | playlist | channel | video
        public String title;
        public String query;     // search / series 用
        public String url;       // playlist / channel / video 用
        public List<String> must = new ArrayList<>(); // series：标题必须包含这些字
        public List<String> exclude = new ArrayList<>(); // 标题有这些字就不要
        public int minMinutes;   // 太短的影片（短视频）不要
        public String note;

        /** 用来记住“看到第几集”的 key。 */
        public String key() {
            return type + "|" + title + "|" + (url != null ? url : query);
        }
    }

    public static final class Category {
        public String name;
        public String subtitle;
        public int color;
        /** 首页这一排怎么显示：shows（节目）、videos（直接列影片）、songs（每首歌一格，连续播） */
        public String mode = "shows";
        public List<Show> shows = new ArrayList<>();
    }

    public String title = "爸爸的频道";
    public String newsLabel = "马来西亚新闻";
    public String newsPackage = "";
    public List<String> newsMatch = new ArrayList<>();
    public List<Category> categories = new ArrayList<>();

    private static final String CACHE_FILE = "channels_cache.json";
    private static Config current;

    public static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("dadtv", Context.MODE_PRIVATE);
    }

    private static final String OLD_DEFAULT_URL = "https://buddhisma2z.com/dadtv/channels.json";

    public static String configUrl(Context c) {
        String saved = prefs(c).getString("config_url", null);
        if (saved == null || saved.trim().isEmpty() || OLD_DEFAULT_URL.equals(saved.trim())) {
            return BuildConfig.DEFAULT_CONFIG_URL; // 旧版的默认网址自动换成 GitHub
        }
        return saved.trim();
    }

    /** 立即可用的节目单（不连网）。 */
    public static synchronized Config get(Context c) {
        if (current == null) {
            current = loadLocal(c);
        }
        return current;
    }

    private static Config loadLocal(Context c) {
        File cache = new File(c.getFilesDir(), CACHE_FILE);
        if (cache.exists()) {
            try (InputStream in = new FileInputStream(cache)) {
                return parse(readAll(in));
            } catch (Exception ignored) {
                // 副本坏了就用内置的
            }
        }
        try (InputStream in = c.getAssets().open("dadtv/channels.json")) {
            return parse(readAll(in));
        } catch (Exception e) {
            return new Config();
        }
    }

    /** 在背景线程调用：下载最新节目单。成功返回 true。自订网址失败时，退回 GitHub 那一份。 */
    public static boolean refreshFromNetwork(Context c) {
        String url = configUrl(c);
        if (fetch(c, url)) {
            return true;
        }
        return !url.equals(BuildConfig.DEFAULT_CONFIG_URL) && fetch(c, BuildConfig.DEFAULT_CONFIG_URL);
    }

    private static boolean fetch(Context c, String url) {
        try {
            Request req = new Request.Builder().url(url)
                    .header("Cache-Control", "no-cache").build();
            try (Response resp = DownloaderImpl.getInstance().getClient().newCall(req).execute()) {
                if (!resp.isSuccessful() || resp.body() == null) {
                    return false;
                }
                String text = resp.body().string();
                Config cfg = parse(text); // 先确认格式正确
                if (cfg.categories.isEmpty()) {
                    return false;
                }
                try (FileOutputStream out = new FileOutputStream(new File(c.getFilesDir(), CACHE_FILE))) {
                    out.write(text.getBytes(StandardCharsets.UTF_8));
                }
                synchronized (Config.class) {
                    current = cfg;
                }
                return true;
            }
        } catch (Exception e) {
            return false;
        }
    }

    static Config parse(String text) throws Exception {
        JSONObject root = new JSONObject(text);
        Config cfg = new Config();
        cfg.title = root.optString("title", cfg.title);
        JSONObject news = root.optJSONObject("news_app");
        if (news != null) {
            cfg.newsLabel = news.optString("label", cfg.newsLabel);
            cfg.newsPackage = news.optString("package", "");
            cfg.newsMatch = strings(news.optJSONArray("match"));
        }
        JSONArray cats = root.optJSONArray("categories");
        if (cats != null) {
            for (int i = 0; i < cats.length(); i++) {
                JSONObject jc = cats.getJSONObject(i);
                Category cat = new Category();
                cat.name = jc.optString("name");
                cat.subtitle = jc.optString("subtitle", "");
                cat.mode = jc.optString("mode", "shows");
                cat.color = parseColor(jc.optString("color", "#8D5524"));
                JSONArray items = jc.optJSONArray("shows");
                if (items != null) {
                    for (int j = 0; j < items.length(); j++) {
                        JSONObject js = items.getJSONObject(j);
                        Show s = new Show();
                        s.type = js.optString("type", "search");
                        s.title = js.optString("title");
                        s.query = js.optString("query", s.title);
                        s.url = js.has("url") ? js.optString("url") : null;
                        s.must = strings(js.optJSONArray("must"));
                        s.exclude = strings(js.optJSONArray("exclude"));
                        s.minMinutes = js.optInt("min_minutes", 0);
                        s.note = js.optString("note", "");
                        cat.shows.add(s);
                    }
                }
                if (!cat.shows.isEmpty()) {
                    cfg.categories.add(cat);
                }
            }
        }
        return cfg;
    }

    private static List<String> strings(JSONArray a) {
        List<String> out = new ArrayList<>();
        if (a != null) {
            for (int i = 0; i < a.length(); i++) {
                out.add(a.optString(i));
            }
        }
        return out;
    }

    private static int parseColor(String s) {
        try {
            return Color.parseColor(s);
        } catch (Exception e) {
            return 0xFF8D5524;
        }
    }

    private static String readAll(InputStream in) throws Exception {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) {
            bos.write(buf, 0, n);
        }
        return new String(bos.toByteArray(), StandardCharsets.UTF_8);
    }
}

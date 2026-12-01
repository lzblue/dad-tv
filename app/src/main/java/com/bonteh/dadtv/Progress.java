package com.bonteh.dadtv;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;

/** 记住：每部影片看到哪里、每个节目看到第几集、最后在看什么。 */
public final class Progress {
    private Progress() { }

    private static SharedPreferences p(Context c) {
        return c.getSharedPreferences("progress", Context.MODE_PRIVATE);
    }

    public static void savePosition(Context c, String videoUrl, long posMs, long durMs) {
        SharedPreferences.Editor e = p(c).edit();
        // 快看完了（剩不到 1 分钟）就当作看完，下次从头
        if (durMs > 0 && durMs - posMs < 60_000) {
            e.remove("pos|" + videoUrl);
        } else if (posMs > 30_000) {
            e.putLong("pos|" + videoUrl, posMs);
        }
        e.apply();
    }

    public static long getPosition(Context c, String videoUrl) {
        return p(c).getLong("pos|" + videoUrl, 0);
    }

    public static void saveLastEpisode(Context c, String showKey, String videoUrl) {
        if (showKey != null) {
            p(c).edit().putString("last|" + showKey, videoUrl).apply();
        }
    }

    public static String getLastEpisode(Context c, String showKey) {
        return p(c).getString("last|" + showKey, null);
    }

    /** “继续观看” 用：把整份播放清单存下来。 */
    public static void saveNowWatching(Context c, String showTitle, String showKey,
                                       ArrayList<String> urls, ArrayList<String> titles, int index) {
        try {
            JSONObject o = new JSONObject();
            o.put("show", showTitle);
            o.put("key", showKey);
            o.put("index", index);
            o.put("urls", new JSONArray(urls));
            o.put("titles", new JSONArray(titles));
            p(c).edit().putString("now", o.toString()).apply();
        } catch (Exception ignored) {
            // 不影响播放
        }
    }

    public static final class NowWatching {
        public String show;
        public String key;
        public int index;
        public ArrayList<String> urls = new ArrayList<>();
        public ArrayList<String> titles = new ArrayList<>();
    }

    public static NowWatching getNowWatching(Context c) {
        String s = p(c).getString("now", null);
        if (s == null) {
            return null;
        }
        try {
            JSONObject o = new JSONObject(s);
            NowWatching n = new NowWatching();
            n.show = o.optString("show");
            n.key = o.optString("key");
            n.index = o.optInt("index");
            JSONArray u = o.getJSONArray("urls");
            JSONArray t = o.getJSONArray("titles");
            for (int i = 0; i < u.length(); i++) {
                n.urls.add(u.getString(i));
                n.titles.add(t.optString(i, ""));
            }
            return n.urls.isEmpty() ? null : n;
        } catch (Exception e) {
            return null;
        }
    }
}

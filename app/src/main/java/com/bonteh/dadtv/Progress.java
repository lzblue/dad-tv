package com.bonteh.dadtv;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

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

    private static final int MAX_RECENTS = 6;

    public static void saveNowWatching(Context c, String showTitle, String showKey,
                                       ArrayList<String> urls, ArrayList<String> titles, int index) {
        saveNowWatching(c, showTitle, showKey, urls, titles, null, index);
    }

    /** “继续看” 用：把播放清单存下来，最近看的 6 个节目各存一份。 */
    public static void saveNowWatching(Context c, String showTitle, String showKey, ArrayList<String> urls,
                                       ArrayList<String> titles, ArrayList<Integer> secs, int index) {
        try {
            JSONObject o = new JSONObject();
            o.put("show", showTitle);
            o.put("key", showKey);
            o.put("index", index);
            o.put("urls", new JSONArray(urls));
            o.put("titles", new JSONArray(titles));
            if (secs != null) {
                o.put("secs", new JSONArray(secs));
            }
            List<String> order = order(c);
            order.remove(showKey);
            order.add(0, showKey);
            SharedPreferences.Editor e = p(c).edit();
            while (order.size() > MAX_RECENTS) {
                e.remove("now|" + order.remove(order.size() - 1));
            }
            e.putString("now|" + showKey, o.toString());
            e.putString("recents", new JSONArray(order).toString()).apply();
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
        public ArrayList<Integer> secs;
    }

    private static List<String> order(Context c) {
        List<String> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(p(c).getString("recents", "[]"));
            for (int i = 0; i < a.length(); i++) {
                out.add(a.getString(i));
            }
        } catch (Exception ignored) {
            // 当作没有记录
        }
        return out;
    }

    public static List<NowWatching> getRecents(Context c) {
        List<NowWatching> out = new ArrayList<>();
        for (String key : order(c)) {
            NowWatching n = parse(p(c).getString("now|" + key, null));
            if (n != null) {
                out.add(n);
            }
        }
        if (out.isEmpty()) { // 旧版只存一个
            NowWatching n = parse(p(c).getString("now", null));
            if (n != null) {
                out.add(n);
            }
        }
        return out;
    }

    private static NowWatching parse(String s) {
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
            JSONArray d = o.optJSONArray("secs");
            for (int i = 0; i < u.length(); i++) {
                n.urls.add(u.getString(i));
                n.titles.add(t.optString(i, ""));
            }
            if (d != null) {
                n.secs = new ArrayList<>();
                for (int i = 0; i < d.length(); i++) {
                    n.secs.add(d.optInt(i));
                }
            }
            return n.index < n.urls.size() ? n : null;
        } catch (Exception e) {
            return null;
        }
    }
}

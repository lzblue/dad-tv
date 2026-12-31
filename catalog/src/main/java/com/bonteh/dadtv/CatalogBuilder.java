package com.bonteh.dadtv;

import com.bonteh.dadtv.yt.DownloaderImpl;
import com.bonteh.dadtv.yt.VideoLister;

import org.json.JSONArray;
import org.json.JSONObject;
import org.schabi.newpipe.extractor.NewPipe;
import org.schabi.newpipe.extractor.localization.ContentCountry;
import org.schabi.newpipe.extractor.localization.Localization;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

/**
 * 用法：CatalogBuilder channels.json 旧catalog.json 新catalog.json
 * 格式：shows[key] = [[影片id, 标题, 秒数], ...]；lists[key] = [[清单网址, 标题, 集数, 封面], ...]
 * 某个节目这次抓不到、或突然少了一大半，就沿用昨天的，绝不让电视上的节目变空。
 */
public final class CatalogBuilder {
    private static final int SEARCH_TARGET = 60;
    private static final int MAX_LISTS = 40;
    private static JSONObject oldShows = new JSONObject();
    private static JSONObject oldLists = new JSONObject();
    private static int fresh;
    private static int kept;
    private static int failed;

    public static void main(String[] a) throws Exception {
        NewPipe.init(DownloaderImpl.getInstance(), new Localization("zh", "TW"), new ContentCountry("MY"));
        JSONObject cfg = read(Paths.get(a[0]));
        Path old = Paths.get(a[1]);
        if (Files.exists(old) && Files.size(old) > 0) {
            JSONObject o = read(old);
            oldShows = o.optJSONObject("shows", new JSONObject());
            oldLists = o.optJSONObject("lists", new JSONObject());
        }
        JSONObject shows = new JSONObject();
        JSONObject lists = new JSONObject();
        JSONArray cats = cfg.getJSONArray("categories");
        for (int i = 0; i < cats.length(); i++) {
            JSONArray items = cats.getJSONObject(i).getJSONArray("shows");
            for (int j = 0; j < items.length(); j++) {
                JSONObject js = items.getJSONObject(j);
                Config.Show s = show(js);
                if ("playlists".equals(s.type)) {
                    playlists(s, js, lists, shows);
                } else {
                    put(shows, s, js.optBoolean("reverse"));
                }
            }
        }
        JSONObject out = new JSONObject();
        out.put("generated", System.currentTimeMillis());
        out.put("shows", shows);
        out.put("lists", lists);
        Files.write(Paths.get(a[2]), out.toString().getBytes(StandardCharsets.UTF_8));
        System.out.println("fresh=" + fresh + " kept=" + kept + " failed=" + failed);
        if (fresh == 0) {
            throw new IllegalStateException("全部抓不到（YouTube 可能挡了 GitHub）");
        }
    }

    /** queries：多个搜索字合在一起；uploader：上传者名字要含这些字（只要官方频道）。 */
    private static void playlists(Config.Show s, JSONObject js, JSONObject lists, JSONObject shows)
            throws Exception {
        List<String> queries = new ArrayList<>();
        add(queries, js.optJSONArray("queries"));
        if (queries.isEmpty()) {
            queries.add(s.query);
        }
        String uploader = js.optString("uploader", "");
        java.util.Set<String> seen = new java.util.HashSet<>();
        JSONArray arr = new JSONArray();
        for (String q : queries) {
            for (int t = 0; t < 3; t++) {
                try {
                    for (VideoLister.PlaylistRef r : new VideoLister(s).searchPlaylists(q, 3)) {
                        // 太大的是“全部影片”大杂烩，不是一部剧
                        if (r.count < 5 || r.count > 300 || arr.length() >= MAX_LISTS
                                || r.uploader == null || !r.uploader.contains(uploader) || !seen.add(r.url)) {
                            continue;
                        }
                        arr.put(new JSONArray().put(r.url).put(r.title).put(r.count)
                                .put(r.thumb == null ? "" : r.thumb));
                    }
                    break;
                } catch (Exception e) {
                    log(s.title, e);
                    Thread.sleep(3000L * (t + 1));
                }
            }
        }
        JSONArray use = choose(s.title, arr, oldLists.optJSONArray(s.key()));
        if (use == null) {
            return;
        }
        lists.put(s.key(), use);
        for (int i = 0; i < use.length(); i++) {
            Config.Show p = new Config.Show();
            p.type = "playlist";
            p.url = use.getJSONArray(i).getString(0);
            p.title = use.getJSONArray(i).getString(1);
            p.query = p.title;
            put(shows, p, false);
        }
    }

    private static void put(JSONObject shows, Config.Show s, boolean reverse) throws Exception {
        JSONArray arr = new JSONArray();
        for (int t = 0; t < 3 && arr.length() == 0; t++) {
            try {
                VideoLister l = new VideoLister(s);
                List<VideoLister.VideoItem> v = new ArrayList<>(l.loadFirst());
                boolean whole = "playlist".equals(s.type);
                for (int p = 1; p < (whole ? 20 : 6) && l.hasMore() && (whole || v.size() < SEARCH_TARGET); p++) {
                    v.addAll(l.loadMore());
                }
                if (reverse) { // 清单是从最后一集排起的
                    java.util.Collections.reverse(v);
                }
                for (VideoLister.VideoItem it : v) {
                    int k = it.url.indexOf("v=");
                    if (k > 0) {
                        String id = it.url.substring(k + 2).split("&")[0];
                        arr.put(new JSONArray().put(id).put(clean(it.title)).put(it.durationSec));
                    }
                }
            } catch (Exception e) {
                log(s.title, e);
                Thread.sleep(3000L * (t + 1));
            }
        }
        JSONArray use = choose(s.title, arr, oldShows.optJSONArray(s.key()));
        if (use != null) {
            shows.put(s.key(), use);
        }
        Thread.sleep(300);
    }

    /** “#佛心佛語 #AI佛心微短劇 #白龍君報恩 #善有善報” → “白龍君報恩 善有善報” */
    private static String clean(String t) {
        if (!t.contains("#")) {
            return t;
        }
        String s = t.replaceAll("#(佛心佛語|AI佛心微短劇|佛心AI微短劇|中國民間故事|佛心系列|FOXIN|感恩南無\\S*)\\s*", "")
                .replace("#", " ").replaceAll("\\s+", " ").trim();
        return s.isEmpty() ? t : s;
    }

    private static JSONArray choose(String name, JSONArray now, JSONArray before) {
        int b = before == null ? 0 : before.length();
        JSONArray use;
        if (now.length() > 0 && now.length() * 2 >= b) {
            fresh++;
            use = now;
        } else if (b > 0) {
            kept++;
            use = before;
        } else {
            failed++;
            use = null;
        }
        System.out.println(name + ": " + now.length() + " (old " + b + ")"
                + (now.length() > 0 ? "  e.g. " + now.getJSONArray(0).getString(1) : ""));
        return use;
    }

    private static Config.Show show(JSONObject js) {
        Config.Show s = new Config.Show();
        s.type = js.optString("type", "search");
        s.title = js.optString("title");
        s.query = js.optString("query", s.title);
        s.url = js.has("url") ? js.optString("url") : null;
        add(s.must, js.optJSONArray("must"));
        add(s.exclude, js.optJSONArray("exclude"));
        s.minMinutes = js.optInt("min_minutes", 0);
        return s;
    }

    private static void add(List<String> out, JSONArray a) {
        for (int i = 0; a != null && i < a.length(); i++) {
            out.add(a.optString(i));
        }
    }

    private static JSONObject read(Path p) throws Exception {
        return new JSONObject(new String(Files.readAllBytes(p), StandardCharsets.UTF_8));
    }

    private static void log(String name, Exception e) {
        System.out.println("  ! " + name + ": " + e);
    }
}

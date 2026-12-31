package com.bonteh.dadtv;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;

import com.bonteh.dadtv.yt.VideoLister;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** 决定用哪个播放器：盒子上有 SmartTube 就交给它（开播快），没有就用内置播放器。 */
public final class Play {
    private Play() { }

    private static final String[] KNOWN = {
            "org.smarttube.stable", "org.smarttube.beta", "app.smarttube", "app.smarttube.fdroid",
            "com.teamsmart.videomanager.tv", "com.liskovsoft.smarttubetv.beta",
    };

    public static void start(Context c, String showTitle, String showKey,
                             List<VideoLister.VideoItem> items, int index) {
        // Intent 能带的资料有限：太长的清单只带附近的 300 集
        int from = items.size() <= 300 ? 0 : Math.max(0, Math.min(index - 20, items.size() - 300));
        int to = Math.min(items.size(), from + 300);
        ArrayList<String> urls = new ArrayList<>();
        ArrayList<String> titles = new ArrayList<>();
        ArrayList<Integer> secs = new ArrayList<>();
        for (VideoLister.VideoItem v : items.subList(from, to)) {
            urls.add(v.url);
            titles.add(v.title);
            secs.add((int) v.durationSec);
        }
        start(c, showTitle, showKey, urls, titles, secs, index - from);
    }

    public static void start(Context c, String showTitle, String showKey, ArrayList<String> urls,
                             ArrayList<String> titles, ArrayList<Integer> secs, int index) {
        if (useSmartTube(c) && smartTube(c) != null) {
            SmartTubePlayActivity.start(c, showTitle, showKey, urls, titles, secs, index);
        } else {
            PlayerActivity.start(c, showTitle, showKey, urls, titles, index);
        }
    }

    public static boolean useSmartTube(Context c) {
        return Config.prefs(c).getBoolean("use_smarttube", true);
    }

    /** 盒子上的 SmartTube 包名；没装就是 null。 */
    public static String smartTube(Context c) {
        for (String p : KNOWN) {
            if (canOpen(c, p)) {
                return p;
            }
        }
        for (Apps.AppEntry e : Apps.launchable(c)) {
            if (e.label.toLowerCase(Locale.ROOT).contains("smarttube") && canOpen(c, e.pkg)) {
                return e.pkg;
            }
        }
        return null;
    }

    private static boolean canOpen(Context c, String pkg) {
        return intent(pkg, "https://www.youtube.com/watch?v=x").resolveActivity(c.getPackageManager()) != null;
    }

    static Intent intent(String pkg, String url) {
        return new Intent(Intent.ACTION_VIEW, Uri.parse(url))
                .setPackage(pkg)
                .putExtra("finish_on_ended", true) // 播完自动退回来，不会接着播别的推荐影片
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    }
}

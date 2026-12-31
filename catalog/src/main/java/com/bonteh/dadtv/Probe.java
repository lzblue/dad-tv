package com.bonteh.dadtv;

import com.bonteh.dadtv.yt.DownloaderImpl;
import com.bonteh.dadtv.yt.VideoLister;

import org.schabi.newpipe.extractor.NewPipe;
import org.schabi.newpipe.extractor.localization.ContentCountry;
import org.schabi.newpipe.extractor.localization.Localization;

import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.List;

/** 维护用：列出 probe.txt 每一行搜索到的播放清单，方便挑出正确、完整的那一个。 */
public final class Probe {
    public static void main(String[] a) throws Exception {
        NewPipe.init(DownloaderImpl.getInstance(), new Localization("zh", "TW"), new ContentCountry("MY"));
        for (String q : Files.readAllLines(Paths.get(a[0]))) {
            if (q.trim().isEmpty()) {
                continue;
            }
            System.out.println("@@ " + q);
            if (q.startsWith("v:")) { // 列影片，不列清单
                Config.Show s = new Config.Show();
                s.type = "search";
                s.query = q.substring(2);
                try {
                    VideoLister l = new VideoLister(s);
                    List<VideoLister.VideoItem> v = new java.util.ArrayList<>(l.loadFirst());
                    v.addAll(l.loadMore());
                    for (VideoLister.VideoItem i : v) {
                        System.out.println("@  " + i.durationSec / 60 + "分 | " + i.title + " | " + i.uploader);
                    }
                } catch (Exception e) {
                    System.out.println("@  ERR " + e);
                }
                continue;
            }
            Config.Show s = new Config.Show();
            s.type = "search";
            s.query = q;
            try {
                int n = 0;
                for (VideoLister.PlaylistRef r : new VideoLister(s).searchPlaylists(q, 2)) {
                    if (r.count < 5 || ++n > 14) {
                        continue;
                    }
                    String ex = "";
                    try {
                        Config.Show p = new Config.Show();
                        p.type = "playlist";
                        p.url = r.url;
                        List<VideoLister.VideoItem> v = new VideoLister(p).loadFirst();
                        ex = v.size() + "可播 " + cut(v, 0) + " / " + cut(v, 1) + " / " + cut(v, v.size() - 1);
                    } catch (Exception e) {
                        ex = "ERR";
                    }
                    System.out.println("@  " + r.count + " | " + r.title + " | " + r.uploader + " | "
                            + r.url.replaceAll(".*list=", "") + " | " + ex);
                }
            } catch (Exception e) {
                System.out.println("@  ERR " + e);
            }
        }
    }

    private static String cut(List<VideoLister.VideoItem> v, int i) {
        if (i < 0 || i >= v.size()) {
            return "";
        }
        String t = v.get(i).title;
        return (t.length() > 34 ? t.substring(0, 34) : t) + "(" + v.get(i).durationSec / 60 + ")";
    }
}

package com.bonteh.dadtv.yt;

import com.bonteh.dadtv.Config;

import org.schabi.newpipe.extractor.Image;
import org.schabi.newpipe.extractor.InfoItem;
import org.schabi.newpipe.extractor.ListExtractor;
import org.schabi.newpipe.extractor.Page;
import org.schabi.newpipe.extractor.ServiceList;
import org.schabi.newpipe.extractor.StreamingService;
import org.schabi.newpipe.extractor.channel.ChannelInfo;
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabInfo;
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabs;
import org.schabi.newpipe.extractor.linkhandler.ListLinkHandler;
import org.schabi.newpipe.extractor.playlist.PlaylistInfo;
import org.schabi.newpipe.extractor.playlist.PlaylistInfoItem;
import org.schabi.newpipe.extractor.search.SearchInfo;
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory;
import org.schabi.newpipe.extractor.linkhandler.SearchQueryHandler;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;
import org.schabi.newpipe.extractor.stream.StreamType;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 根据节目单里的一个“节目”，列出可以播放的影片。
 * 所有方法都会连网，必须在背景线程调用。
 */
public final class VideoLister {

    public static final class VideoItem {
        public String url;
        public String title;
        public String thumb;
        public long durationSec;
        public String uploader;
        public int episode = -1;
    }

    /** 搜索到的播放清单（一部剧通常就是一个清单）。 */
    public static final class PlaylistRef {
        public String url;
        public String title;
        public String thumb;
        public long count;
        public String uploader;
    }

    private static final int SERIES_MAX_PAGES = 8;
    private static final int PLAYLIST_MAX_PAGES = 20;

    private final Config.Show show;
    private final StreamingService yt = ServiceList.YouTube;
    private final Set<String> seen = new HashSet<>();

    private Page nextPage;
    private SearchQueryHandler searchHandler;
    private ListLinkHandler channelTab;
    private boolean finished;

    public VideoLister(Config.Show show) {
        this.show = show;
    }

    public boolean hasMore() {
        return !finished && nextPage != null;
    }

    /** 第一批。 */
    public List<VideoItem> loadFirst() throws Exception {
        seen.clear();
        switch (show.type) {
            case "video": {
                VideoItem v = new VideoItem();
                v.url = show.url;
                v.title = show.title;
                finished = true;
                return Collections.singletonList(v);
            }
            case "playlist": {
                PlaylistInfo info = PlaylistInfo.getInfo(yt, show.url);
                nextPage = info.hasNextPage() ? info.getNextPage() : null;
                return convert(new ArrayList<InfoItem>(info.getRelatedItems()), false);
            }
            case "channel": {
                ChannelInfo info = ChannelInfo.getInfo(yt, show.url);
                channelTab = null;
                for (ListLinkHandler tab : info.getTabs()) {
                    if (tab.getContentFilters().contains(ChannelTabs.VIDEOS)) {
                        channelTab = tab;
                        break;
                    }
                }
                if (channelTab == null) {
                    finished = true;
                    return new ArrayList<>();
                }
                ChannelTabInfo tabInfo = ChannelTabInfo.getInfo(yt, channelTab);
                nextPage = tabInfo.hasNextPage() ? tabInfo.getNextPage() : null;
                return convert(tabInfo.getRelatedItems());
            }
            case "series":
                return loadSeries();
            case "search":
            default: {
                searchHandler = yt.getSearchQHFactory().fromQuery(show.query,
                        Collections.singletonList(YoutubeSearchQueryHandlerFactory.VIDEOS), "");
                SearchInfo info = SearchInfo.getInfo(yt, searchHandler);
                nextPage = info.hasNextPage() ? info.getNextPage() : null;
                List<VideoItem> list = convert(info.getRelatedItems());
                // 第一页过滤后太少，就多拿一页
                if (list.size() < 8 && hasMore()) {
                    list.addAll(loadMore());
                }
                return list;
            }
        }
    }

    /** 下一批（往下滚到底时调用）。 */
    public List<VideoItem> loadMore() throws Exception {
        if (!hasMore()) {
            return new ArrayList<>();
        }
        ListExtractor.InfoItemsPage<? extends InfoItem> page;
        switch (show.type) {
            case "playlist":
                page = PlaylistInfo.getMoreItems(yt, show.url, nextPage);
                nextPage = page.hasNextPage() ? page.getNextPage() : null;
                return convert(new ArrayList<InfoItem>(page.getItems()), false);
            case "channel":
                page = ChannelTabInfo.getMoreItems(yt, channelTab, nextPage);
                break;
            default:
                page = SearchInfo.getMoreItems(yt, searchHandler, nextPage);
                break;
        }
        nextPage = page.hasNextPage() ? page.getNextPage() : null;
        return convert(new ArrayList<InfoItem>(page.getItems()));
    }

    /**
     * 连续剧：
     * 1) 先找 YouTube 上最完整的几个“全集播放清单”，整个清单拿下来；
     * 2) 再用一般搜索补上清单里缺的集数；
     * 3) 从标题认出“第 N 集”，去重后按集数排好。
     */
    private List<VideoItem> loadSeries() throws Exception {
        Map<Integer, VideoItem> byEpisode = new LinkedHashMap<>();
        List<VideoItem> unnumberedFromBest = null;

        // 1. 播放清单
        List<PlaylistRef> lists = searchPlaylists(baseQuery() + " 全集", 3);
        Collections.sort(lists, (a, b) -> Long.compare(b.count, a.count)); // 集数多的优先
        int used = 0;
        for (PlaylistRef pl : lists) {
            if (used >= 3 || pl.count < 5) {
                continue;
            }
            List<VideoItem> vids;
            try {
                vids = loadWholePlaylist(pl.url);
            } catch (Exception e) {
                continue;
            }
            used++;
            int numbered = 0;
            for (VideoItem v : vids) {
                v.episode = episodeNumber(v.title);
                if (v.episode > 0) {
                    numbered++;
                    if (!byEpisode.containsKey(v.episode)) {
                        byEpisode.put(v.episode, v);
                    }
                }
            }
            if (unnumberedFromBest == null && numbered * 10 < vids.size() * 3 && vids.size() >= 5) {
                // 这个清单的标题大多没有集数：直接用清单原本的顺序
                unnumberedFromBest = vids;
            }
        }
        if (byEpisode.isEmpty() && unnumberedFromBest != null) {
            finished = true;
            return unnumberedFromBest;
        }

        // 2. 一般搜索补缺集
        searchHandler = yt.getSearchQHFactory().fromQuery(show.query,
                Collections.singletonList(YoutubeSearchQueryHandlerFactory.VIDEOS), "");
        SearchInfo info = SearchInfo.getInfo(yt, searchHandler);
        nextPage = info.hasNextPage() ? info.getNextPage() : null;
        List<VideoItem> all = convert(info.getRelatedItems());
        int pages = byEpisode.isEmpty() ? SERIES_MAX_PAGES : 3;
        for (int i = 1; i < pages && hasMore(); i++) {
            all.addAll(loadMore());
        }
        finished = true;
        for (VideoItem v : all) {
            v.episode = episodeNumber(v.title);
            if (v.episode > 0 && !byEpisode.containsKey(v.episode)) {
                byEpisode.put(v.episode, v);
            }
        }
        if (byEpisode.isEmpty()) {
            return all;
        }
        List<VideoItem> out = new ArrayList<>(byEpisode.values());
        Collections.sort(out, (a, b) -> Integer.compare(a.episode, b.episode));
        return out;
    }

    /** 去掉 query 里的“第集”之类，拿来搜播放清单。 */
    private String baseQuery() {
        return show.query.replace("第集", "").replace("第 集", "").trim();
    }

    private List<VideoItem> loadWholePlaylist(String url) throws Exception {
        PlaylistInfo info = PlaylistInfo.getInfo(yt, url);
        List<VideoItem> out = convert(new ArrayList<InfoItem>(info.getRelatedItems()), false);
        Page p = info.hasNextPage() ? info.getNextPage() : null;
        for (int i = 1; i < PLAYLIST_MAX_PAGES && p != null; i++) {
            ListExtractor.InfoItemsPage<StreamInfoItem> more = PlaylistInfo.getMoreItems(yt, url, p);
            out.addAll(convert(new ArrayList<InfoItem>(more.getItems()), false));
            p = more.hasNextPage() ? more.getNextPage() : null;
        }
        return out;
    }

    /** 搜索播放清单（标题要符合 must）。pages = 最多看几页搜索结果。 */
    public List<PlaylistRef> searchPlaylists(String query, int pages) throws Exception {
        SearchQueryHandler h = yt.getSearchQHFactory().fromQuery(query,
                Collections.singletonList(YoutubeSearchQueryHandlerFactory.PLAYLISTS), "");
        SearchInfo info = SearchInfo.getInfo(yt, h);
        List<InfoItem> items = new ArrayList<>(info.getRelatedItems());
        Page p = info.hasNextPage() ? info.getNextPage() : null;
        for (int i = 1; i < pages && p != null; i++) {
            ListExtractor.InfoItemsPage<InfoItem> more = SearchInfo.getMoreItems(yt, h, p);
            items.addAll(more.getItems());
            p = more.hasNextPage() ? more.getNextPage() : null;
        }
        List<PlaylistRef> out = new ArrayList<>();
        Set<String> urls = new HashSet<>();
        for (InfoItem it : items) {
            if (!(it instanceof PlaylistInfoItem)) {
                continue;
            }
            PlaylistInfoItem pi = (PlaylistInfoItem) it;
            if (pi.getUrl() == null || !urls.add(pi.getUrl())) {
                continue;
            }
            if (!containsAll(pi.getName() == null ? "" : pi.getName(), show.must)) {
                continue;
            }
            PlaylistRef r = new PlaylistRef();
            r.url = pi.getUrl();
            r.title = pi.getName();
            r.count = pi.getStreamCount();
            r.uploader = pi.getUploaderName();
            r.thumb = pickThumb(pi.getThumbnails());
            out.add(r);
        }
        return out;
    }

    private List<VideoItem> convert(List<? extends InfoItem> items) {
        return convert(items, true);
    }

    /** applyMust = false：播放清单里的影片，标题不一定有剧名（清单名已经对了）。 */
    private List<VideoItem> convert(List<? extends InfoItem> items, boolean applyMust) {
        List<VideoItem> out = new ArrayList<>();
        for (InfoItem it : items) {
            if (!(it instanceof StreamInfoItem)) {
                continue;
            }
            StreamInfoItem s = (StreamInfoItem) it;
            if (s.getStreamType() == StreamType.LIVE_STREAM
                    || s.getStreamType() == StreamType.AUDIO_LIVE_STREAM) {
                continue;
            }
            String url = s.getUrl();
            if (url == null || url.contains("/shorts/") || !seen.add(url)) {
                continue;
            }
            long dur = s.getDuration();
            if (dur > 0 && dur < 90) {
                continue; // 短视频不要
            }
            if (show.minMinutes > 0 && dur > 0 && dur < show.minMinutes * 60L) {
                continue;
            }
            String title = s.getName() == null ? "" : s.getName();
            if (applyMust && !containsAll(title, show.must)) {
                continue;
            }
            VideoItem v = new VideoItem();
            v.url = url;
            v.title = title;
            v.durationSec = dur;
            v.uploader = s.getUploaderName();
            v.thumb = pickThumb(s.getThumbnails());
            out.add(v);
        }
        return out;
    }

    private static boolean containsAll(String title, List<String> words) {
        if (words == null || words.isEmpty()) {
            return true;
        }
        String t = Zh.toSimplified(title).toLowerCase();
        for (String w : words) {
            if (!t.contains(Zh.toSimplified(w).toLowerCase())) {
                return false;
            }
        }
        return true;
    }

    private static String pickThumb(List<Image> images) {
        if (images == null || images.isEmpty()) {
            return null;
        }
        // 选一张 200~400 高的，电视上够清楚又不会太慢
        Image best = images.get(0);
        for (Image img : images) {
            int h = img.getHeight();
            if (h >= 180 && h <= 480) {
                return img.getUrl();
            }
            if (h > best.getHeight()) {
                best = img;
            }
        }
        return best.getUrl();
    }

    private static final Pattern[] EP_PATTERNS = {
            Pattern.compile("第\\s*([0-9]{1,4})\\s*[集回話话]"),
            Pattern.compile("第\\s*([零〇一二三四五六七八九十百两]{1,6})\\s*[集回話话]"),
            Pattern.compile("(?i)\\bE[Pp]?\\.?\\s*([0-9]{1,4})\\b"),
            Pattern.compile("[\\(（【\\[]\\s*([0-9]{1,4})\\s*[\\)）】\\]]"),
            Pattern.compile("([0-9]{1,4})\\s*[集回]"),
    };

    static int episodeNumber(String title) {
        if (title == null) {
            return -1;
        }
        for (Pattern p : EP_PATTERNS) {
            Matcher m = p.matcher(title);
            if (m.find()) {
                String g = m.group(1);
                int n = Character.isDigit(g.charAt(0)) ? safeInt(g) : Zh.chineseNumber(g);
                if (n > 0 && n < 1000) {
                    return n;
                }
            }
        }
        return -1;
    }

    private static int safeInt(String s) {
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {
            return -1;
        }
    }
}

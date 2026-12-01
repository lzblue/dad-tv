package com.bonteh.dadtv.yt;

import android.net.Uri;

import com.google.android.exoplayer2.MediaItem;
import com.google.android.exoplayer2.source.MediaSource;
import com.google.android.exoplayer2.source.MergingMediaSource;
import com.google.android.exoplayer2.source.ProgressiveMediaSource;
import com.google.android.exoplayer2.source.dash.DashMediaSource;
import com.google.android.exoplayer2.source.dash.DefaultDashChunkSource;
import com.google.android.exoplayer2.source.dash.manifest.DashManifest;
import com.google.android.exoplayer2.source.dash.manifest.DashManifestParser;
import com.google.android.exoplayer2.source.hls.HlsMediaSource;
import com.google.android.exoplayer2.upstream.DataSource;

import org.schabi.newpipe.extractor.MediaFormat;
import org.schabi.newpipe.extractor.ServiceList;
import org.schabi.newpipe.extractor.services.youtube.dashmanifestcreators.YoutubeOtfDashManifestCreator;
import org.schabi.newpipe.extractor.services.youtube.dashmanifestcreators.YoutubeProgressiveDashManifestCreator;
import org.schabi.newpipe.extractor.stream.AudioStream;
import org.schabi.newpipe.extractor.stream.AudioTrackType;
import org.schabi.newpipe.extractor.stream.DeliveryMethod;
import org.schabi.newpipe.extractor.stream.Stream;
import org.schabi.newpipe.extractor.stream.StreamInfo;
import org.schabi.newpipe.extractor.stream.VideoStream;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;

/**
 * 把一个 YouTube 网址变成播放器能播的 MediaSource。
 * 做法参考 NewPipe：优先 “H.264 画面 + M4A 声音” 分开拿再合并，旧盒子硬解最稳。
 */
public final class StreamResolver {

    public static final class Resolved {
        public MediaSource source;
        public String title;
        public long durationSec;
        public String quality;
    }

    private final DataSource.Factory dashFactory = new YoutubeHttpDataSource.Factory()
            .setRangeParameterEnabled(true)
            .setRnParameterEnabled(true);
    private final DataSource.Factory progressiveFactory = new YoutubeHttpDataSource.Factory()
            .setRangeParameterEnabled(false)
            .setRnParameterEnabled(true);
    private final DataSource.Factory hlsFactory = new YoutubeHttpDataSource.Factory()
            .setRangeParameterEnabled(false)
            .setRnParameterEnabled(false);

    /** 背景线程调用。maxHeight：例如 720 或 480。 */
    public Resolved resolve(String url, int maxHeight) throws Exception {
        StreamInfo info = StreamInfo.getInfo(ServiceList.YouTube, url);
        Resolved r = new Resolved();
        r.title = info.getName();
        r.durationSec = info.getDuration();

        VideoStream video = pickVideoOnly(info, maxHeight);
        AudioStream audio = pickAudio(info);
        if (video != null && audio != null) {
            MediaSource v = buildYoutube(video, info);
            MediaSource a = buildYoutube(audio, info);
            if (v != null && a != null) {
                r.source = new MergingMediaSource(true, v, a);
                r.quality = video.getResolution();
                return r;
            }
        }

        VideoStream muxed = pickMuxed(info, maxHeight);
        if (muxed != null) {
            r.source = new ProgressiveMediaSource.Factory(progressiveFactory)
                    .createMediaSource(MediaItem.fromUri(Uri.parse(muxed.getContent())));
            r.quality = muxed.getResolution();
            return r;
        }

        String hls = info.getHlsUrl();
        if (hls != null && !hls.isEmpty()) {
            r.source = new HlsMediaSource.Factory(hlsFactory)
                    .createMediaSource(MediaItem.fromUri(Uri.parse(hls)));
            r.quality = "auto";
            return r;
        }
        throw new IllegalStateException("没有可以播放的格式");
    }

    private static VideoStream pickVideoOnly(StreamInfo info, int maxHeight) {
        VideoStream best = null;
        for (VideoStream v : info.getVideoOnlyStreams()) {
            if (v.getFormat() != MediaFormat.MPEG_4 || v.getItagItem() == null) {
                continue; // 只要 H.264 (mp4)，VP9/AV1 旧盒子吃不消
            }
            String codec = v.getCodec();
            if (codec != null && !codec.startsWith("avc")) {
                continue;
            }
            int h = height(v);
            if (h <= 0 || h > maxHeight) {
                continue;
            }
            if (best == null || h > height(best)
                    || (h == height(best) && v.getFps() < best.getFps())) {
                best = v; // 同样清晰度选 30fps，旧盒子比较顺
            }
        }
        return best;
    }

    private static VideoStream pickMuxed(StreamInfo info, int maxHeight) {
        VideoStream best = null;
        for (VideoStream v : info.getVideoStreams()) {
            if (!v.isUrl() || v.getFormat() != MediaFormat.MPEG_4) {
                continue;
            }
            int h = height(v);
            if (h > maxHeight) {
                continue;
            }
            if (best == null || h > height(best)) {
                best = v;
            }
        }
        return best;
    }

    private static AudioStream pickAudio(StreamInfo info) {
        AudioStream best = null;
        for (AudioStream a : info.getAudioStreams()) {
            if (a.getFormat() != MediaFormat.M4A || a.getItagItem() == null) {
                continue;
            }
            AudioTrackType t = a.getAudioTrackType();
            boolean original = t == null || t == AudioTrackType.ORIGINAL;
            if (best == null) {
                best = a;
                continue;
            }
            AudioTrackType bt = best.getAudioTrackType();
            boolean bestOriginal = bt == null || bt == AudioTrackType.ORIGINAL;
            if (original && !bestOriginal) {
                best = a;
            } else if (original == bestOriginal && a.getAverageBitrate() > best.getAverageBitrate()) {
                best = a;
            }
        }
        return best;
    }

    private static int height(VideoStream v) {
        int h = v.getHeight();
        if (h > 0) {
            return h;
        }
        try {
            String res = v.getResolution(); // 例如 "720p60"
            return Integer.parseInt(res.replaceAll("p.*$", ""));
        } catch (Exception e) {
            return -1;
        }
    }

    private MediaSource buildYoutube(Stream stream, StreamInfo info) {
        try {
            String manifest;
            if (stream.getDeliveryMethod() == DeliveryMethod.PROGRESSIVE_HTTP) {
                manifest = YoutubeProgressiveDashManifestCreator.fromProgressiveStreamingUrl(
                        stream.getContent(), stream.getItagItem(), info.getDuration());
            } else if (stream.getDeliveryMethod() == DeliveryMethod.DASH) {
                manifest = YoutubeOtfDashManifestCreator.fromOtfStreamingUrl(
                        stream.getContent(), stream.getItagItem(), info.getDuration());
            } else {
                return null;
            }
            String base = stream.getManifestUrl() == null ? "" : stream.getManifestUrl();
            DashManifest dash = new DashManifestParser().parse(Uri.parse(base),
                    new ByteArrayInputStream(manifest.getBytes(StandardCharsets.UTF_8)));
            return new DashMediaSource.Factory(
                    new DefaultDashChunkSource.Factory(dashFactory), dashFactory)
                    .createMediaSource(dash, new MediaItem.Builder()
                            .setUri(Uri.parse(stream.getContent()))
                            .build());
        } catch (Exception e) {
            if (stream.getDeliveryMethod() == DeliveryMethod.PROGRESSIVE_HTTP) {
                return new ProgressiveMediaSource.Factory(progressiveFactory)
                        .createMediaSource(MediaItem.fromUri(Uri.parse(stream.getContent())));
            }
            return null;
        }
    }
}

package com.bonteh.dadtv;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.View;
import android.widget.TextView;

import com.bonteh.dadtv.yt.StreamResolver;
import com.google.android.exoplayer2.C;
import com.google.android.exoplayer2.DefaultLoadControl;
import com.google.android.exoplayer2.ExoPlayer;
import com.google.android.exoplayer2.PlaybackException;
import com.google.android.exoplayer2.Player;
import com.google.android.exoplayer2.audio.AudioAttributes;
import com.google.android.exoplayer2.ui.StyledPlayerView;

import java.util.ArrayList;

/**
 * 播放画面。遥控器：
 * OK = 暂停 / 继续；左 = 退 10 秒；右 = 进 30 秒；上 / 下 = 显示片名与进度；
 * 频道 + / 下一首 = 下一集；频道 - / 上一首 = 上一集；返回 = 回列表（会记住看到哪里）。
 */
public class PlayerActivity extends Activity {

    private static final String EX_SHOW = "show";
    private static final String EX_KEY = "key";
    private static final String EX_URLS = "urls";
    private static final String EX_TITLES = "titles";
    private static final String EX_INDEX = "index";

    public static void start(Context c, String showTitle, String showKey,
                             ArrayList<String> urls, ArrayList<String> titles, int index) {
        c.startActivity(new Intent(c, PlayerActivity.class)
                .putExtra(EX_SHOW, showTitle)
                .putExtra(EX_KEY, showKey)
                .putStringArrayListExtra(EX_URLS, urls)
                .putStringArrayListExtra(EX_TITLES, titles)
                .putExtra(EX_INDEX, index));
    }

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final StreamResolver resolver = new StreamResolver();

    private ExoPlayer player;
    private StyledPlayerView playerView;
    private TextView overlayTitle;
    private TextView message;

    private String showTitle;
    private String showKey;
    private ArrayList<String> urls;
    private ArrayList<String> titles;
    private int index;
    private int generation;
    private boolean retriedLowQuality;
    private boolean prepared;

    private final Runnable hideTitle = () -> overlayTitle.setVisibility(View.GONE);
    private final Runnable autosave = new Runnable() {
        @Override
        public void run() {
            savePosition();
            ui.postDelayed(this, 15_000);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_player);
        playerView = findViewById(R.id.player);
        overlayTitle = findViewById(R.id.overlayTitle);
        message = findViewById(R.id.message);

        Intent in = getIntent();
        showTitle = in.getStringExtra(EX_SHOW);
        showKey = in.getStringExtra(EX_KEY);
        urls = in.getStringArrayListExtra(EX_URLS);
        titles = in.getStringArrayListExtra(EX_TITLES);
        index = in.getIntExtra(EX_INDEX, 0);
        if (urls == null || urls.isEmpty()) {
            finish();
            return;
        }
        if (titles == null) {
            titles = new ArrayList<>();
        }

        player = new ExoPlayer.Builder(this)
                .setLoadControl(new DefaultLoadControl.Builder()
                        .setBufferDurationsMs(20_000, 60_000, 1_000, 3_000).build()) // 缓冲 1 秒就开播
                .setSeekBackIncrementMs(10_000)
                .setSeekForwardIncrementMs(30_000)
                .build();
        player.setAudioAttributes(new AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                .build(), true);
        player.addListener(new Player.Listener() {
            @Override
            public void onPlaybackStateChanged(int state) {
                if (state == Player.STATE_ENDED) {
                    Progress.savePosition(PlayerActivity.this, currentUrl(), 0, 1);
                    playNext(true);
                } else if (state == Player.STATE_READY) {
                    message.setVisibility(View.GONE);
                }
            }

            @Override
            public void onPlayerError(PlaybackException error) {
                handleError(error);
            }
        });

        playerView.setPlayer(player);
        playerView.setControllerShowTimeoutMs(4000);
        playerView.setShowBuffering(StyledPlayerView.SHOW_BUFFERING_ALWAYS);
        playerView.setShowSubtitleButton(false);
        playerView.setShowNextButton(false);
        playerView.setShowPreviousButton(false);
        playerView.setShowShuffleButton(false);

        playIndex(index);
    }

    private String currentUrl() {
        return urls.get(index);
    }

    private String currentTitle() {
        return index < titles.size() ? titles.get(index) : "";
    }

    private int maxHeight() {
        return Config.prefs(this).getInt("max_height", 720);
    }

    private void playIndex(int i) {
        savePosition();
        index = i;
        prepared = false;
        retriedLowQuality = false;
        final int gen = ++generation;
        player.stop();
        showMessage("正在打开……\n" + currentTitle());
        showTitleOverlay();

        Progress.saveLastEpisode(this, showKey, currentUrl());
        Progress.saveNowWatching(this, showTitle, showKey, urls, titles, index);

        resolveAndPlay(gen, maxHeight());
    }

    private void resolveAndPlay(final int gen, final int height) {
        final String url = currentUrl();
        App.IO.execute(() -> {
            try {
                StreamResolver.Resolved r = resolver.resolve(url, height);
                ui.post(() -> {
                    if (gen != generation || isFinishing()) {
                        return;
                    }
                    if (r.title != null && !r.title.isEmpty() && index < titles.size()) {
                        titles.set(index, r.title);
                    }
                    player.setMediaSource(r.source);
                    long pos = Progress.getPosition(this, url);
                    if (pos > 0) {
                        player.seekTo(pos);
                        showMessageBriefly("从上次的地方继续播放");
                    }
                    player.prepare();
                    player.play();
                    prepared = true;
                });
            } catch (Exception e) {
                ui.post(() -> {
                    if (gen == generation && !isFinishing()) {
                        skipAfterFailure();
                    }
                });
            }
        });
    }

    private void handleError(PlaybackException error) {
        if (!retriedLowQuality) {
            // 先降低清晰度再试一次（网络慢或盒子吃不消）
            retriedLowQuality = true;
            long pos = player.getCurrentPosition();
            if (pos > 30_000) {
                Progress.savePosition(this, currentUrl(), pos, player.getDuration());
            }
            showMessage("网络不太顺，换成较低画质再试……");
            resolveAndPlay(generation, 360);
            return;
        }
        skipAfterFailure();
    }

    private void skipAfterFailure() {
        // 播不了常常是 YouTube 改版：顺便查一下有没有新版本
        Updater.checkAsync(this, true);
        if (Updater.isReady()) {
            Updater.promptIfReady(this);
        }
        if (index + 1 < urls.size()) {
            showMessage("这一集暂时播不了\n5 秒后自动播下一集");
            final int gen = generation;
            ui.postDelayed(() -> {
                if (gen == generation && !isFinishing()) {
                    playNext(false);
                }
            }, 5000);
        } else {
            showMessage("这一集暂时播不了\n请按返回键，稍后再试");
        }
    }

    private void playNext(boolean fromEnd) {
        if (index + 1 < urls.size()) {
            playIndex(index + 1);
        } else if (fromEnd) {
            showMessage("已经看完了，阿弥陀佛 🙏\n按返回键回到列表");
        }
    }

    private void playPrevious() {
        if (index > 0) {
            playIndex(index - 1);
        }
    }

    private void savePosition() {
        if (player != null && prepared && urls != null) {
            long dur = player.getDuration();
            Progress.savePosition(this, currentUrl(), player.getCurrentPosition(),
                    dur == C.TIME_UNSET ? 0 : dur);
        }
    }

    private void showTitleOverlay() {
        String t = showTitle != null ? showTitle : "";
        String ep = currentTitle();
        overlayTitle.setText(ep.isEmpty() ? t : ep);
        overlayTitle.setVisibility(View.VISIBLE);
        ui.removeCallbacks(hideTitle);
        ui.postDelayed(hideTitle, 6000);
    }

    private void showMessage(String text) {
        message.setText(text);
        message.setVisibility(View.VISIBLE);
    }

    private void showMessageBriefly(String text) {
        showMessage(text);
        ui.postDelayed(() -> {
            if (text.contentEquals(message.getText())) {
                message.setVisibility(View.GONE);
            }
        }, 3000);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        int code = event.getKeyCode();
        if (code == KeyEvent.KEYCODE_BACK || player == null) {
            return super.dispatchKeyEvent(event);
        }
        boolean handled = isOurKey(code);
        if (!handled) {
            return super.dispatchKeyEvent(event);
        }
        if (event.getAction() != KeyEvent.ACTION_DOWN) {
            return true;
        }
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER:
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
            case KeyEvent.KEYCODE_SPACE:
                if (event.getRepeatCount() == 0) {
                    if (player.isPlaying()) {
                        player.pause();
                        savePosition();
                    } else {
                        player.play();
                    }
                }
                playerView.showController();
                break;
            case KeyEvent.KEYCODE_MEDIA_PLAY:
                player.play();
                playerView.showController();
                break;
            case KeyEvent.KEYCODE_MEDIA_PAUSE:
                player.pause();
                playerView.showController();
                break;
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_MEDIA_REWIND:
                seekBy(event.getRepeatCount() > 3 ? -60_000 : -10_000);
                break;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
            case KeyEvent.KEYCODE_MEDIA_FAST_FORWARD:
                seekBy(event.getRepeatCount() > 3 ? 60_000 : 30_000);
                break;
            case KeyEvent.KEYCODE_CHANNEL_UP:
            case KeyEvent.KEYCODE_MEDIA_NEXT:
            case KeyEvent.KEYCODE_PAGE_DOWN:
                if (event.getRepeatCount() == 0) {
                    playNext(false);
                }
                break;
            case KeyEvent.KEYCODE_CHANNEL_DOWN:
            case KeyEvent.KEYCODE_MEDIA_PREVIOUS:
            case KeyEvent.KEYCODE_PAGE_UP:
                if (event.getRepeatCount() == 0) {
                    playPrevious();
                }
                break;
            default: // 上 / 下 / 菜单：显示资讯
                showTitleOverlay();
                playerView.showController();
                break;
        }
        return true;
    }

    private static boolean isOurKey(int code) {
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER:
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
            case KeyEvent.KEYCODE_SPACE:
            case KeyEvent.KEYCODE_MEDIA_PLAY:
            case KeyEvent.KEYCODE_MEDIA_PAUSE:
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_MEDIA_REWIND:
            case KeyEvent.KEYCODE_DPAD_RIGHT:
            case KeyEvent.KEYCODE_MEDIA_FAST_FORWARD:
            case KeyEvent.KEYCODE_CHANNEL_UP:
            case KeyEvent.KEYCODE_MEDIA_NEXT:
            case KeyEvent.KEYCODE_PAGE_DOWN:
            case KeyEvent.KEYCODE_CHANNEL_DOWN:
            case KeyEvent.KEYCODE_MEDIA_PREVIOUS:
            case KeyEvent.KEYCODE_PAGE_UP:
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_DPAD_DOWN:
            case KeyEvent.KEYCODE_MENU:
            case KeyEvent.KEYCODE_INFO:
                return true;
            default:
                return false;
        }
    }

    private void seekBy(long deltaMs) {
        if (!prepared) {
            return;
        }
        long dur = player.getDuration();
        long target = Math.max(0, player.getCurrentPosition() + deltaMs);
        if (dur != C.TIME_UNSET && dur > 0) {
            target = Math.min(target, dur - 2000);
        }
        player.seekTo(target);
        playerView.showController();
    }

    @Override
    protected void onResume() {
        super.onResume();
        ui.postDelayed(autosave, 15_000);
    }

    @Override
    protected void onPause() {
        super.onPause();
        ui.removeCallbacks(autosave);
        savePosition();
        if (player != null) {
            player.pause();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        ui.removeCallbacksAndMessages(null);
        generation++;
        if (player != null) {
            player.release();
            player = null;
        }
    }
}

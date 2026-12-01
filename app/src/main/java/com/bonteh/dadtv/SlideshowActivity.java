package com.bonteh.dadtv;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions;
import com.google.android.exoplayer2.C;
import com.google.android.exoplayer2.ExoPlayer;
import com.google.android.exoplayer2.MediaItem;
import com.google.android.exoplayer2.PlaybackException;
import com.google.android.exoplayer2.Player;
import com.google.android.exoplayer2.audio.AudioAttributes;
import com.google.android.exoplayer2.ui.StyledPlayerView;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * 家庭回忆播放：照片每张停 8 秒，影片播完自动下一个，整本看完从头再来。
 * 遥控器：左 / 右 = 上一张 / 下一张；OK = 暂停 / 继续；上 / 下 = 显示日期；返回 = 离开。
 */
public class SlideshowActivity extends Activity {

    private static final long PHOTO_MS = 8000;

    public static void start(Context c, int albumIndex) {
        c.startActivity(new Intent(c, SlideshowActivity.class).putExtra("album", albumIndex));
    }

    private final Handler ui = new Handler(Looper.getMainLooper());
    private Memories.Album album;
    private int index;
    private boolean paused;

    private ImageView photo;
    private StyledPlayerView videoView;
    private ExoPlayer player;
    private TextView info;
    private TextView message;

    private final Runnable nextPhoto = () -> go(index + 1);
    private final Runnable hideInfo = () -> info.setVisibility(View.GONE);
    private final Runnable hideMessage = () -> message.setVisibility(View.GONE);

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_slideshow);
        int ai = getIntent().getIntExtra("album", 0);
        if (ai >= MemoriesActivity.albums.size()) {
            finish();
            return;
        }
        album = MemoriesActivity.albums.get(ai);
        if (album.items.isEmpty()) {
            finish();
            return;
        }

        photo = findViewById(R.id.photo);
        videoView = findViewById(R.id.video);
        info = findViewById(R.id.info);
        message = findViewById(R.id.message);

        player = new ExoPlayer.Builder(this).build();
        player.setAudioAttributes(new AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                .build(), true);
        player.addListener(new Player.Listener() {
            @Override
            public void onPlaybackStateChanged(int state) {
                if (state == Player.STATE_ENDED && current().video) {
                    go(index + 1);
                }
            }

            @Override
            public void onPlayerError(PlaybackException error) {
                flash("这段影片播不了，跳到下一个");
                ui.postDelayed(() -> go(index + 1), 2500);
            }
        });
        videoView.setPlayer(player);
        videoView.setControllerShowTimeoutMs(3000);
        videoView.setShowNextButton(false);
        videoView.setShowPreviousButton(false);
        videoView.setShowSubtitleButton(false);
        videoView.setShowShuffleButton(false);

        // 接着上次看到的地方
        index = Config.prefs(this).getInt("mem|" + album.dir.getAbsolutePath(), 0);
        if (index >= album.items.size()) {
            index = 0;
        }
        show();
        flash(album.name);
    }

    private Memories.Item current() {
        return album.items.get(index);
    }

    private void go(int i) {
        int n = album.items.size();
        if (i >= n) {
            i = 0;
            flash("看完一遍了，从头再来");
        } else if (i < 0) {
            i = n - 1;
        }
        index = i;
        Config.prefs(this).edit().putInt("mem|" + album.dir.getAbsolutePath(), index).apply();
        show();
    }

    private void show() {
        ui.removeCallbacks(nextPhoto);
        paused = false;
        Memories.Item it = current();
        showInfo();
        if (it.video) {
            photo.setVisibility(View.GONE);
            videoView.setVisibility(View.VISIBLE);
            player.setMediaItem(MediaItem.fromUri(Uri.fromFile(it.file)));
            player.prepare();
            player.play();
        } else {
            player.stop();
            videoView.setVisibility(View.GONE);
            photo.setVisibility(View.VISIBLE);
            Glide.with(this).load(it.file)
                    .fitCenter()
                    .override(1920, 1080) // 大照片缩小到电视尺寸，省记忆体
                    .transition(DrawableTransitionOptions.withCrossFade(600))
                    .into(photo);
            ui.postDelayed(nextPhoto, PHOTO_MS);
        }
    }

    private void showInfo() {
        Memories.Item it = current();
        String date = it.time > 0
                ? new SimpleDateFormat("yyyy年M月d日", Locale.CHINA).format(new Date(it.time)) : "";
        info.setText(album.name + "   " + date + "   " + (index + 1) + " / " + album.items.size());
        info.setVisibility(View.VISIBLE);
        ui.removeCallbacks(hideInfo);
        ui.postDelayed(hideInfo, 4000);
    }

    private void flash(String text) {
        message.setText(text);
        message.setVisibility(View.VISIBLE);
        ui.removeCallbacks(hideMessage);
        ui.postDelayed(hideMessage, 2500);
    }

    private void togglePause() {
        Memories.Item it = current();
        if (it.video) {
            if (player.isPlaying()) {
                player.pause();
            } else {
                player.play();
            }
            videoView.showController();
            return;
        }
        paused = !paused;
        if (paused) {
            ui.removeCallbacks(nextPhoto);
            flash("暂停");
        } else {
            flash("继续");
            ui.postDelayed(nextPhoto, PHOTO_MS);
        }
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        int code = e.getKeyCode();
        if (code == KeyEvent.KEYCODE_BACK || album == null) {
            return super.dispatchKeyEvent(e);
        }
        boolean ours;
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER:
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_DPAD_RIGHT:
            case KeyEvent.KEYCODE_MEDIA_NEXT:
            case KeyEvent.KEYCODE_MEDIA_PREVIOUS:
            case KeyEvent.KEYCODE_CHANNEL_UP:
            case KeyEvent.KEYCODE_CHANNEL_DOWN:
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_DPAD_DOWN:
            case KeyEvent.KEYCODE_MENU:
                ours = true;
                break;
            default:
                ours = false;
        }
        if (!ours) {
            return super.dispatchKeyEvent(e);
        }
        if (e.getAction() != KeyEvent.ACTION_DOWN || e.getRepeatCount() > 0 && code != KeyEvent.KEYCODE_DPAD_LEFT
                && code != KeyEvent.KEYCODE_DPAD_RIGHT) {
            return true;
        }
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_MEDIA_PREVIOUS:
            case KeyEvent.KEYCODE_CHANNEL_DOWN:
                go(index - 1);
                break;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
            case KeyEvent.KEYCODE_MEDIA_NEXT:
            case KeyEvent.KEYCODE_CHANNEL_UP:
                go(index + 1);
                break;
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_DPAD_DOWN:
            case KeyEvent.KEYCODE_MENU:
                showInfo();
                if (current().video) {
                    videoView.showController();
                }
                break;
            default:
                togglePause();
                break;
        }
        return true;
    }

    @Override
    protected void onPause() {
        super.onPause();
        ui.removeCallbacks(nextPhoto);
        if (player != null) {
            player.pause();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (album != null && player != null) {
            if (current().video) {
                player.play();
            } else if (!paused) {
                ui.removeCallbacks(nextPhoto);
                ui.postDelayed(nextPhoto, PHOTO_MS);
            }
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        ui.removeCallbacksAndMessages(null);
        if (player != null) {
            player.release();
            player = null;
        }
    }
}

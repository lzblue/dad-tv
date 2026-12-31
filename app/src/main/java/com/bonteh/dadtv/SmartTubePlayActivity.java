package com.bonteh.dadtv;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.KeyEvent;
import android.widget.TextView;

import java.util.ArrayList;

/**
 * 把影片交给 SmartTube 播。播完 SmartTube 会退回这里，倒数几秒就接着播下一集；
 * 中途按返回则直接回到节目列表。
 */
public class SmartTubePlayActivity extends Activity {
    private static final int COUNTDOWN = 6;

    public static void start(Context c, String showTitle, String showKey, ArrayList<String> urls,
                             ArrayList<String> titles, ArrayList<Integer> secs, int index) {
        c.startActivity(new Intent(c, SmartTubePlayActivity.class)
                .putExtra("show", showTitle).putExtra("key", showKey)
                .putStringArrayListExtra("urls", urls).putStringArrayListExtra("titles", titles)
                .putIntegerArrayListExtra("secs", secs).putExtra("index", index));
    }

    private final Handler ui = new Handler(Looper.getMainLooper());
    private TextView text;
    private ArrayList<String> urls;
    private ArrayList<String> titles;
    private ArrayList<Integer> secs;
    private int index;
    private long startedAt;
    private boolean away;
    private int left;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (left <= 0) {
                launch(index + 1);
                return;
            }
            text.setText(left + " 秒后播放下一集\n\n" + title(index + 1) + "\n\n按 OK 马上播　·　按返回回列表");
            left--;
            ui.postDelayed(this, 1000);
        }
    };

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        text = new TextView(this);
        text.setGravity(Gravity.CENTER);
        text.setTextSize(30);
        text.setTextColor(getResources().getColor(R.color.text));
        text.setBackgroundColor(0xFF000000);
        int p = getResources().getDisplayMetrics().widthPixels / 12;
        text.setPadding(p, p / 2, p, p / 2);
        setContentView(text);

        Intent in = getIntent();
        urls = in.getStringArrayListExtra("urls");
        titles = in.getStringArrayListExtra("titles");
        secs = in.getIntegerArrayListExtra("secs");
        if (urls == null || urls.isEmpty()) {
            finish();
            return;
        }
        if (state != null) { // 记忆体不足时系统会先关掉这个画面，回来要接得上
            index = state.getInt("index");
            startedAt = state.getLong("startedAt");
            away = true;
        } else {
            launch(in.getIntExtra("index", 0));
        }
    }

    private String title(int i) {
        return titles != null && i < titles.size() ? titles.get(i) : "";
    }

    private void launch(int i) {
        ui.removeCallbacks(tick);
        index = i;
        away = false;
        startedAt = SystemClock.elapsedRealtime();
        text.setText("正在打开……\n\n" + title(i));
        String show = getIntent().getStringExtra("show");
        String key = getIntent().getStringExtra("key");
        Progress.saveLastEpisode(this, key, urls.get(i));
        Progress.saveNowWatching(this, show, key, urls, titles, secs, i);
        try {
            startActivity(Play.intent(Play.smartTube(this), urls.get(i)));
        } catch (Exception e) { // 刚被移除之类：改用内置播放器
            PlayerActivity.start(this, show, key, urls, titles, i);
            finish();
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        away = true;
        ui.removeCallbacks(tick);
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("index", index);
        out.putLong("startedAt", startedAt);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!away || urls == null) {
            return; // 刚打开，SmartTube 还没盖上来
        }
        away = false;
        long watched = (SystemClock.elapsedRealtime() - startedAt) / 1000;
        int dur = secs != null && index < secs.size() ? secs.get(index) : 0;
        boolean ended = dur > 0 && watched >= dur * 0.8;
        if (ended && index + 1 < urls.size()) {
            left = dur < 600 ? 3 : COUNTDOWN; // 短片接得快一点
            tick.run();
        } else {
            finish();
        }
    }

    @Override
    public boolean onKeyDown(int code, KeyEvent e) {
        if ((code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER)
                && left >= 0 && index + 1 < urls.size() && text.getText().toString().contains("秒后")) {
            launch(index + 1);
            return true;
        }
        return super.onKeyDown(code, e);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        ui.removeCallbacksAndMessages(null);
    }
}

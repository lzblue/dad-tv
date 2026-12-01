package com.bonteh.dadtv;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.SystemClock;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.content.FileProvider;

import com.bonteh.dadtv.yt.DownloaderImpl;

import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;

import okhttp3.Request;
import okhttp3.Response;

/**
 * 自动更新：去 GitHub 最新 Release 拿 version.json，有新版就在背景下载 APK，
 * 下载好了在首页（或播放失败时）跳出“有新版本，按 OK 更新”。
 * Android 7 不允许 App 自己安静安装，所以最后要在系统安装画面按一次“安装”。
 */
public final class Updater {
    private Updater() { }

    private static final long CHECK_EVERY_MS = 6 * 60 * 60 * 1000L;
    private static long lastCheck = -CHECK_EVERY_MS;
    private static volatile boolean running;
    private static volatile File readyApk;
    private static volatile int readyVersion;
    private static boolean dialogShowing;

    /** 背景检查（不会太频繁）。force = 播放失败时立刻再查一次。 */
    public static void checkAsync(Context ctx, boolean force) {
        long now = SystemClock.elapsedRealtime();
        if (running || readyApk != null || (!force && now - lastCheck < CHECK_EVERY_MS)) {
            return;
        }
        if (force && now - lastCheck < 2 * 60 * 1000L) {
            return; // 两分钟内查过就不再查
        }
        lastCheck = now;
        running = true;
        final Context c = ctx.getApplicationContext();
        App.IO.execute(() -> {
            try {
                check(c);
            } catch (Exception ignored) {
                // 没网或 GitHub 连不上：下次再试
            } finally {
                running = false;
            }
        });
    }

    private static void check(Context c) throws Exception {
        Request req = new Request.Builder().url(BuildConfig.UPDATE_URL)
                .header("Cache-Control", "no-cache").build();
        JSONObject v;
        try (Response resp = DownloaderImpl.getInstance().getClient().newCall(req).execute()) {
            if (!resp.isSuccessful() || resp.body() == null) {
                return;
            }
            v = new JSONObject(resp.body().string());
        }
        int code = v.optInt("versionCode", 0);
        String apkUrl = v.optString("apk", "");
        if (code <= BuildConfig.VERSION_CODE || apkUrl.isEmpty()) {
            return;
        }

        File dir = new File(c.getCacheDir(), "update");
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
        File apk = new File(dir, "DadTV-" + code + ".apk");
        if (!apk.exists() || apk.length() == 0) {
            File tmp = new File(dir, "download.tmp");
            Request dl = new Request.Builder().url(apkUrl).build();
            try (Response resp = DownloaderImpl.getInstance().getClient().newCall(dl).execute()) {
                if (!resp.isSuccessful() || resp.body() == null) {
                    return;
                }
                try (InputStream in = resp.body().byteStream();
                     FileOutputStream out = new FileOutputStream(tmp)) {
                    byte[] buf = new byte[64 * 1024];
                    int n;
                    while ((n = in.read(buf)) > 0) {
                        out.write(buf, 0, n);
                    }
                }
            }
            if (tmp.length() < 1_000_000 || !tmp.renameTo(apk)) {
                //noinspection ResultOfMethodCallIgnored
                tmp.delete();
                return;
            }
        }
        // 清掉旧的下载
        File[] old = dir.listFiles();
        if (old != null) {
            for (File f : old) {
                if (!f.equals(apk)) {
                    //noinspection ResultOfMethodCallIgnored
                    f.delete();
                }
            }
        }
        readyVersion = code;
        readyApk = apk;
    }

    public static boolean isReady() {
        return readyApk != null;
    }

    /** 如果新版已经下载好，跳出大大的确认框。 */
    public static void promptIfReady(Activity a) {
        final File apk = readyApk;
        if (apk == null || dialogShowing || a.isFinishing()) {
            return;
        }
        dialogShowing = true;
        TextView msg = new TextView(a);
        msg.setText("有新版本（1.0." + readyVersion + "）\n\n按 OK 更新，\n然后在下一个画面按“安装”。");
        msg.setTextSize(30);
        int pad = (int) (32 * a.getResources().getDisplayMetrics().density);
        msg.setPadding(pad, pad, pad, pad / 2);

        AlertDialog d = new AlertDialog.Builder(a)
                .setView(msg)
                .setPositiveButton("OK，更新", (dlg, w) -> install(a, apk))
                .setNegativeButton("以后再说", null)
                .create();
        d.setOnDismissListener(x -> dialogShowing = false);
        d.show();
        if (d.getButton(AlertDialog.BUTTON_POSITIVE) != null) {
            d.getButton(AlertDialog.BUTTON_POSITIVE).setTextSize(26);
            d.getButton(AlertDialog.BUTTON_NEGATIVE).setTextSize(22);
            d.getButton(AlertDialog.BUTTON_POSITIVE).requestFocus();
        }
    }

    private static void install(Activity a, File apk) {
        try {
            Uri uri = FileProvider.getUriForFile(a, a.getPackageName() + ".files", apk);
            Intent i = new Intent(Intent.ACTION_VIEW)
                    .setDataAndType(uri, "application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            a.startActivity(i);
        } catch (Exception e) {
            Toast.makeText(a, "无法打开安装画面：" + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }
}

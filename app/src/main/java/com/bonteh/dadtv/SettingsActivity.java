package com.bonteh.dadtv;

import android.app.Activity;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/** 给你（家人）用的设置页面。画面用程式产生，免得多一个版面档。 */
public class SettingsActivity extends Activity {

    private final android.os.Handler ui = new android.os.Handler(android.os.Looper.getMainLooper());
    private EditText urlInput;
    private TextView qualityText;
    private TextView playerText;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        float d = getResources().getDisplayMetrics().density;
        int pad = (int) (48 * d);

        ScrollView scroll = new ScrollView(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(pad, (int) (28 * d), pad, pad);
        scroll.addView(box);

        box.addView(label("设置", 40, true));
        box.addView(label("版本 " + BuildConfig.VERSION_NAME, 20, false));
        box.addView(button("检查更新", v -> {
            Updater.checkAsync(this, true);
            Toast.makeText(this, "正在检查……有新版本会自动下载，然后跳出更新提示", Toast.LENGTH_LONG).show();
            ui.postDelayed(new Runnable() {
                int tries;
                @Override
                public void run() {
                    if (Updater.isReady()) {
                        Updater.promptIfReady(SettingsActivity.this);
                    } else if (++tries < 20) {
                        ui.postDelayed(this, 3000);
                    }
                }
            }, 3000);
        }));

        box.addView(label("\n节目单网址（channels.json，默认读 GitHub）", 26, true));
        urlInput = new EditText(this);
        urlInput.setSingleLine(true);
        urlInput.setInputType(InputType.TYPE_TEXT_VARIATION_URI);
        urlInput.setTextSize(22);
        urlInput.setText(Config.configUrl(this));
        box.addView(urlInput);

        box.addView(button("保存并立即更新节目单", v -> saveAndRefresh()));
        box.addView(button("恢复默认网址", v -> {
            urlInput.setText(BuildConfig.DEFAULT_CONFIG_URL);
            saveAndRefresh();
        }));

        box.addView(label("\n用哪个播放器", 26, true));
        playerText = label("", 24, false);
        box.addView(playerText);
        LinearLayout players = new LinearLayout(this);
        players.addView(button("SmartTube（建议，较快）", v -> setPlayer(true)));
        players.addView(button("内置播放器", v -> setPlayer(false)));
        box.addView(players);
        updatePlayerText();

        box.addView(label("\nSmartTube 的侧边栏", 26, true));
        box.addView(label("把我们的播放清单加进去，直接打开 SmartTube 也看得到。", 22, false));
        box.addView(button("送到 SmartTube", v ->
                startActivity(new Intent(this, SendToSmartTubeActivity.class))));

        box.addView(label("\n内置播放器的画质（网络慢或卡顿就选低一点）", 26, true));
        qualityText = label("", 24, false);
        box.addView(qualityText);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.addView(button("1080p", v -> setQuality(1080)));
        row.addView(button("720p（建议）", v -> setQuality(720)));
        row.addView(button("480p", v -> setQuality(480)));
        row.addView(button("360p", v -> setQuality(360)));
        box.addView(row);
        updateQualityText();

        box.addView(label("\n开机直接进入本 App", 26, true));
        box.addView(label("按下面的按钮，在系统画面选择「" + getString(R.string.app_name)
                + "」，并选「始终 / Always」。", 22, false));
        box.addView(button("设定为默认桌面", v -> openHomeSettings()));

        box.addView(label("\n新闻 App", 26, true));
        box.addView(button("重新选择新闻 App", v -> AppsActivity.startPicker(this)));

        setContentView(scroll);
    }

    private TextView label(String text, int sp, boolean bold) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(sp);
        t.setTextColor(getResources().getColor(bold ? R.color.gold : R.color.text));
        if (bold) {
            t.setTypeface(t.getTypeface(), android.graphics.Typeface.BOLD);
        }
        return t;
    }

    private Button button(String text, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextSize(22);
        b.setAllCaps(false);
        b.setGravity(Gravity.CENTER);
        b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 8, 16, 8);
        b.setLayoutParams(lp);
        return b;
    }

    private void setPlayer(boolean smart) {
        Config.prefs(this).edit().putBoolean("use_smarttube", smart).apply();
        updatePlayerText();
    }

    private void updatePlayerText() {
        String pkg = Play.smartTube(this);
        playerText.setText(pkg == null ? "目前：内置播放器（盒子上找不到 SmartTube）"
                : Play.useSmartTube(this) ? "目前：SmartTube" : "目前：内置播放器");
    }

    private void setQuality(int h) {
        Config.prefs(this).edit().putInt("max_height", h).apply();
        updateQualityText();
    }

    private void updateQualityText() {
        qualityText.setText("目前：最高 " + Config.prefs(this).getInt("max_height", 720) + "p");
    }

    private void saveAndRefresh() {
        String url = urlInput.getText().toString().trim();
        Config.prefs(this).edit().putString("config_url", url).apply();
        Toast.makeText(this, "正在更新……", Toast.LENGTH_SHORT).show();
        App.IO.execute(() -> {
            boolean ok = Config.refreshFromNetwork(getApplicationContext());
            Catalog.refresh(getApplicationContext());
            runOnUiThread(() -> Toast.makeText(this,
                    ok ? "节目单已更新 ✓" : "更新失败：请检查网址或网络（会继续用旧的节目单）",
                    Toast.LENGTH_LONG).show());
        });
    }

    private void openHomeSettings() {
        Intent[] tries = {
                new Intent(Settings.ACTION_HOME_SETTINGS),
                Build.VERSION.SDK_INT >= 24 ? new Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS) : null,
                new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),
        };
        for (Intent i : tries) {
            if (i == null) {
                continue;
            }
            try {
                startActivity(i);
                return;
            } catch (Exception ignored) {
                // 试下一个
            }
        }
        Toast.makeText(this, "这台盒子不支持，请在系统设置里找“默认应用/桌面”", Toast.LENGTH_LONG).show();
    }
}

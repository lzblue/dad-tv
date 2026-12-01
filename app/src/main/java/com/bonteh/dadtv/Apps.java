package com.bonteh.dadtv;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** 找出盒子上装了哪些 App，以及打开它们。 */
public final class Apps {
    private Apps() { }

    public static final class AppEntry {
        public String label;
        public String pkg;
    }

    public static List<AppEntry> launchable(Context c) {
        PackageManager pm = c.getPackageManager();
        Set<String> seen = new HashSet<>();
        List<AppEntry> out = new ArrayList<>();
        String[] cats = {Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER};
        for (String cat : cats) {
            Intent i = new Intent(Intent.ACTION_MAIN).addCategory(cat);
            for (ResolveInfo ri : pm.queryIntentActivities(i, 0)) {
                String pkg = ri.activityInfo.packageName;
                if (pkg.equals(c.getPackageName()) || !seen.add(pkg)) {
                    continue;
                }
                AppEntry e = new AppEntry();
                e.pkg = pkg;
                e.label = String.valueOf(ri.loadLabel(pm));
                out.add(e);
            }
        }
        Collections.sort(out, (a, b) -> a.label.compareToIgnoreCase(b.label));
        return out;
    }

    public static boolean isInstalled(Context c, String pkg) {
        if (pkg == null || pkg.isEmpty()) {
            return false;
        }
        try {
            c.getPackageManager().getPackageInfo(pkg, 0);
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    public static boolean launch(Context c, String pkg) {
        PackageManager pm = c.getPackageManager();
        Intent i = pm.getLeanbackLaunchIntentForPackage(pkg);
        if (i == null) {
            i = pm.getLaunchIntentForPackage(pkg);
        }
        if (i == null) {
            Toast.makeText(c, "打不开这个应用", Toast.LENGTH_LONG).show();
            return false;
        }
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            c.startActivity(i);
            return true;
        } catch (ActivityNotFoundException e) {
            Toast.makeText(c, "打不开这个应用", Toast.LENGTH_LONG).show();
            return false;
        }
    }

    /** 新闻 App：手动选过的 → 节目单指定的 → 按名字自动找（例如含 “malaysia”）。 */
    public static String findNewsApp(Context c, Config cfg) {
        String chosen = Config.prefs(c).getString("news_pkg", null);
        if (isInstalled(c, chosen)) {
            return chosen;
        }
        if (isInstalled(c, cfg.newsPackage)) {
            return cfg.newsPackage;
        }
        List<String> words = cfg.newsMatch.isEmpty()
                ? Collections.singletonList("malaysia") : cfg.newsMatch;
        for (AppEntry e : launchable(c)) {
            String label = e.label.toLowerCase(Locale.ROOT);
            String pkg = e.pkg.toLowerCase(Locale.ROOT);
            boolean all = true;
            for (String w : words) {
                String lw = w.toLowerCase(Locale.ROOT);
                if (!label.contains(lw) && !pkg.contains(lw)) {
                    all = false;
                    break;
                }
            }
            if (all) {
                return e.pkg;
            }
        }
        return null;
    }
}

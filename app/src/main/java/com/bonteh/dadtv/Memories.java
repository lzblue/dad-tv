package com.bonteh.dadtv;

import android.content.Context;
import android.os.Environment;

import androidx.exifinterface.media.ExifInterface;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 家庭回忆：在 U 盘（或盒子本身）根目录找 “FamilyMemories” 文件夹。
 * 里面每个子文件夹 = 一个相册（例如 “2019 台湾”）；直接放在里面的档案归到“其他”。
 */
public final class Memories {
    private Memories() { }

    public static final String FOLDER = "FamilyMemories";

    private static final Set<String> PHOTO = set("jpg", "jpeg", "png", "webp", "gif", "bmp");
    private static final Set<String> VIDEO = set("mp4", "m4v", "mov", "mkv", "3gp", "avi", "mts", "m2ts", "ts", "webm");

    public static final class Item {
        public File file;
        public boolean video;
        public long time; // 拍摄时间（尽量准确）
    }

    public static final class Album {
        public String name;
        public File dir;
        public List<Item> items = new ArrayList<>();
        public File cover;
    }

    /** 找出所有可能的 FamilyMemories 文件夹（可能插了不只一个 U 盘）。 */
    public static List<File> findRoots(Context c) {
        Set<String> bases = new LinkedHashSet<>();
        for (String parent : new String[]{"/storage", "/mnt/usb_storage", "/mnt/media_rw", "/mnt"}) {
            File[] kids = new File(parent).listFiles();
            if (kids != null) {
                for (File k : kids) {
                    bases.add(k.getAbsolutePath());
                    // 有些盒子再多一层，例如 /mnt/usb_storage/USB_DISK0/udisk0
                    File[] grand = k.listFiles();
                    if (grand != null) {
                        for (File g : grand) {
                            if (g.isDirectory()) {
                                bases.add(g.getAbsolutePath());
                            }
                        }
                    }
                }
            }
        }
        bases.add(Environment.getExternalStorageDirectory().getAbsolutePath());
        File[] ext = c.getExternalFilesDirs(null);
        if (ext != null) {
            for (File f : ext) {
                if (f != null) {
                    // .../Android/data/包名/files → 取到存储根目录
                    String p = f.getAbsolutePath();
                    int i = p.indexOf("/Android/");
                    if (i > 0) {
                        bases.add(p.substring(0, i));
                    }
                }
            }
        }

        List<File> roots = new ArrayList<>();
        Set<String> seenCanonical = new LinkedHashSet<>();
        for (String b : bases) {
            File[] kids = new File(b).listFiles();
            if (kids == null) {
                continue;
            }
            for (File k : kids) {
                if (k.isDirectory() && k.getName().equalsIgnoreCase(FOLDER)) {
                    String canon;
                    try {
                        canon = k.getCanonicalPath();
                    } catch (Exception e) {
                        canon = k.getAbsolutePath();
                    }
                    if (seenCanonical.add(canon) && hasMedia(k, 0)) {
                        roots.add(k);
                    }
                }
            }
        }
        return roots;
    }

    private static boolean hasMedia(File dir, int depth) {
        File[] files = dir.listFiles();
        if (files == null || depth > 4) {
            return false;
        }
        for (File f : files) {
            if (f.isFile() && kind(f) != 0) {
                return true;
            }
        }
        for (File f : files) {
            if (f.isDirectory() && hasMedia(f, depth + 1)) {
                return true;
            }
        }
        return false;
    }

    /** 0 = 不是相片影片；1 = 相片；2 = 影片 */
    static int kind(File f) {
        String n = f.getName();
        if (n.startsWith(".")) {
            return 0; // Mac 的 ._ 隐藏档
        }
        int dot = n.lastIndexOf('.');
        if (dot < 0) {
            return 0;
        }
        String ext = n.substring(dot + 1).toLowerCase(Locale.ROOT);
        if (PHOTO.contains(ext)) {
            return 1;
        }
        if (VIDEO.contains(ext)) {
            return 2;
        }
        return 0;
    }

    /** 背景线程：列出相册。子文件夹里面的子文件夹也一起算进那个相册。 */
    public static List<Album> loadAlbums(List<File> roots) {
        List<Album> albums = new ArrayList<>();
        for (File root : roots) {
            File[] kids = root.listFiles();
            if (kids == null) {
                continue;
            }
            List<File> dirs = new ArrayList<>();
            Album loose = new Album();
            loose.name = "其他照片和影片";
            loose.dir = root;
            for (File k : kids) {
                if (k.isDirectory() && !k.getName().startsWith(".")) {
                    dirs.add(k);
                } else if (k.isFile() && kind(k) != 0) {
                    loose.items.add(item(k));
                }
            }
            Collections.sort(dirs, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
            for (File d : dirs) {
                Album a = new Album();
                a.name = d.getName();
                a.dir = d;
                collect(d, a.items, 0);
                if (!a.items.isEmpty()) {
                    albums.add(finish(a));
                }
            }
            if (!loose.items.isEmpty()) {
                albums.add(finish(loose));
            }
        }
        return albums;
    }

    private static void collect(File dir, List<Item> out, int depth) {
        File[] files = dir.listFiles();
        if (files == null || depth > 5) {
            return;
        }
        for (File f : files) {
            if (f.isDirectory() && !f.getName().startsWith(".")) {
                collect(f, out, depth + 1);
            } else if (f.isFile() && kind(f) != 0) {
                out.add(item(f));
            }
        }
    }

    private static Album finish(Album a) {
        Collections.sort(a.items, (x, y) -> {
            int c = Long.compare(x.time, y.time);
            return c != 0 ? c : x.file.getName().compareToIgnoreCase(y.file.getName());
        });
        for (Item it : a.items) {
            if (!it.video) {
                a.cover = it.file;
                break;
            }
        }
        if (a.cover == null && !a.items.isEmpty()) {
            a.cover = a.items.get(0).file; // 只有影片：Glide 会取影片画面当封面
        }
        return a;
    }

    private static final Map<String, Long> TIME_CACHE = new HashMap<>();
    private static final Pattern NAME_DATE = Pattern.compile(
            "(20\\d{2}|19\\d{2})[-_.]?([01]\\d)[-_.]?([0-3]\\d)[-_ T]?([0-2]\\d)?[-_.:]?([0-5]\\d)?[-_.:]?([0-5]\\d)?");

    private static Item item(File f) {
        Item it = new Item();
        it.file = f;
        it.video = kind(f) == 2;
        it.time = captureTime(f, it.video);
        return it;
    }

    /** 拍摄时间：先看档名（IMG_20190512_143000），再看相片 EXIF，最后用档案修改时间。 */
    private static long captureTime(File f, boolean video) {
        String key = f.getAbsolutePath() + "|" + f.lastModified();
        Long cached = TIME_CACHE.get(key);
        if (cached != null) {
            return cached;
        }
        long t = 0;
        Matcher m = NAME_DATE.matcher(f.getName());
        if (m.find()) {
            try {
                String s = m.group(1) + m.group(2) + m.group(3)
                        + (m.group(4) != null ? m.group(4) : "00")
                        + (m.group(5) != null ? m.group(5) : "00")
                        + (m.group(6) != null ? m.group(6) : "00");
                SimpleDateFormat fmt = new SimpleDateFormat("yyyyMMddHHmmss", Locale.ROOT);
                fmt.setLenient(false);
                t = fmt.parse(s).getTime();
            } catch (Exception ignored) {
                t = 0;
            }
        }
        if (t == 0 && !video) {
            try {
                ExifInterface exif = new ExifInterface(f.getAbsolutePath());
                String dt = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL);
                if (dt == null) {
                    dt = exif.getAttribute(ExifInterface.TAG_DATETIME);
                }
                if (dt != null && dt.length() >= 19) {
                    SimpleDateFormat fmt = new SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.ROOT);
                    t = fmt.parse(dt.substring(0, 19)).getTime();
                }
            } catch (Exception ignored) {
                // 不是标准 JPEG
            }
        }
        if (t == 0) {
            t = f.lastModified();
        }
        TIME_CACHE.put(key, t);
        return t;
    }

    private static Set<String> set(String... s) {
        Set<String> out = new LinkedHashSet<>();
        Collections.addAll(out, s);
        return out;
    }
}

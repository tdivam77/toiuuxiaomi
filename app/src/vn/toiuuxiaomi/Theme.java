package vn.toiuuxiaomi;

import android.content.Context;
import android.graphics.PixelFormat;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.ImageReader;
import android.os.Looper;
import android.os.SystemClock;

import java.io.File;
import java.util.LinkedHashMap;
import java.util.Map;

/** Language pack handling through the stock Themes app. Runs inside the daemon (shell uid). */
final class Theme {
    static final String STORE = "/sdcard/Android/data/com.android.thememanager/files/MIUI/theme/.data";
    private static final String STORE_PATH = "/storage/emulated/0/Android/data/com.android.thememanager/files/MIUI/theme/.data";
    private static final File LIVE = new File("/data/system/theme");
    private static final File KEEP = new File(Daemon.DIR, "staged"), PACK = new File(Daemon.DIR, "language.mtz");
    private static final String[] PROBES = {"com.android.settings", "com.android.systemui", "com.miui.securitycenter"};

    /** False while the app works by itself: a question of the Themes app must not wait on the user's screen. */
    static volatile boolean ask = true;

    private Theme() { }

    /** The pack recorded its module sizes when it was last applied; compare against those. */
    static boolean active() {
        String want = Daemon.conf.getProperty("themeSig", "");
        return !want.isEmpty() && want.equals(signature());
    }

    static String signature() {
        StringBuilder s = new StringBuilder();
        for (String p : PROBES) s.append(new File(LIVE, p).length()).append(':');
        return s.toString();
    }

    /** The user picked another theme on purpose: never overwrite it. */
    static boolean otherThemeActive() {
        for (String p : PROBES) if (new File(LIVE, p).length() > 0) return true;
        return new File(LIVE, "icons").length() > 0;
    }

    /** A language pack is a theme file that carries text only. */
    static final String NO_PACK = "choose a language pack first";

    /**
     * A build can carry a language pack and fonts (build.ps1). They go where chosen files go, once for each new file. A pack the user
     * has chosen has no sum here (setPack) and is never replaced. "ownNew" tells the app that a pack waits to be applied.
     */
    static void unpack() {
        try (java.util.zip.ZipFile z = new java.util.zip.ZipFile(System.getenv("CLASSPATH"))) {
            for (java.util.zip.ZipEntry e : java.util.Collections.list(z.entries())) {
                String n = e.getName();
                if (!n.startsWith("assets/own-")) continue;
                File f = n.endsWith(".mtz") ? PACK : new File(OWN_FONTS, n.substring(11));
                String sum = Long.toHexString(e.getCrc());
                String had = Daemon.conf.getProperty(n);
                if (f.isFile() && (sum.equals(had) || f == PACK && had == null)) continue;
                byte[] b = z.getInputStream(e).readAllBytes();
                if (f != PACK) remember(new File(f.getName()), b);
                else {
                    try (java.io.FileOutputStream o = new java.io.FileOutputStream(f)) { o.write(b); }
                    // again() applies what was merged last, so the new texts have to get in there too, on top of the user's theme.
                    if (NAMED.isFile()) try {
                        byte[] both = Merge.zip(Merge.merge(Merge.unzip(Merge.read(NAMED)), Merge.unzip(b)));
                        try (java.io.FileOutputStream o = new java.io.FileOutputStream(NAMED)) { o.write(both); }
                    } catch (Exception x) { Daemon.log("unpack " + x); NAMED.delete(); }
                    Daemon.conf.setProperty("ownNew", "1");
                }
                Daemon.conf.setProperty(n, sum);
                Daemon.saveConf();
            }
        } catch (Exception e) { Daemon.log("unpack " + e); }
    }

    static String setPack(String path) {
        try {
            byte[] b = Merge.read(new File(path));
            if (Merge.unzip(b).get("description.xml") == null) return "not a theme file";
            try (java.io.FileOutputStream o = new java.io.FileOutputStream(PACK)) { o.write(b); }
            Daemon.conf.remove("assets/own-pack.mtz");
            Daemon.conf.remove("ownNew");
            Daemon.saveConf();
            return "ok";
        } catch (Throwable e) {
            return "error " + e;
        }
    }

    /**
     * Apps whose texts are stored by resource number. Numbers change with every app version, so these are made on the phone
     * and made again after an update. Never add framework-res, SystemUI, phone or home: wrong texts there could stop the phone.
     */
    static final String[] NUMBERED = {"com.android.settings", "com.miui.securitycenter", "com.miui.voiceassist", "com.android.thememanager",
            "com.android.mms", "com.android.contacts", "com.milink.service", "com.miui.cloudservice", "com.xiaomi.misettings",
            "com.miui.bugreport", "com.xiaomi.aicr", "com.xiaomi.account", "com.android.storagemanager", "com.miui.backup", "com.xiaomi.mirror",
            "com.xiaomi.aiasst.vision", "com.miui.cloudbackup", "com.miui.mishare.connectivity", "com.android.updater", "com.miui.misound",
            "com.miui.securityadd", "com.miui.extraphoto", "com.miui.mediaviewer", "com.miui.screenshot", "com.miui.packageinstaller",
            "com.miui.personalassistant", "com.miui.notes", "com.android.calendar", "com.miui.player", "com.miui.mediaeditor",
            "com.xiaomi.market", "com.android.browser", "com.xiaomi.scanner", "com.miui.tsmclient", "com.miui.newhome"};
    private static final String FONT = "fonts/Roboto-Regular.ttf";
    /** The chosen font. A theme may bring its own, so this one is put back after every theme. */
    private static final File TYPE = new File(Daemon.DIR, "font.ttf");
    private static final File FONT_LIVE = new File(LIVE, FONT);
    private static final File NAMED = new File(Daemon.DIR, "merged.mtz");

    private static String stageAndApply(Map<String, byte[]> named, boolean keepWallpaper) throws Exception {
        Map<String, byte[]> m = new LinkedHashMap<>(named);
        android.content.pm.PackageManager pm = shellContext().getPackageManager();
        for (String p : NUMBERED) {
            byte[] b = m.get(p);
            if (b == null || b.length < 4 || b[0] != 'P') continue;
            try {
                android.content.res.Resources r = pm.getResourcesForApplication(p);
                m.put(p, Merge.number(b, p, (type, name, pkg) -> r.getIdentifier(name, type, pkg)));
            } catch (android.content.pm.PackageManager.NameNotFoundException e) { m.remove(p); }
        }
        // Only the newest theme of this app stays in the Themes app. What was staged last names every file of the one before.
        Daemon.sh("cd " + KEEP + " && find . -type f | while read f; do rm -f " + STORE + "/$f; done; rm -rf " + KEEP);
        String id = Merge.stage(m, KEEP, STORE_PATH);
        Daemon.conf.setProperty("themeId", id);
        Daemon.saveConf();
        restoreStaged(id);
        Daemon.run("am", "force-stop", "com.android.thememanager");
        String s = apply(id, ask, keepWallpaper);
        // The Themes app reports success even when it has left out the parts that carry most of the text.
        for (String p : PROBES) if (s.equals("ok") && m.containsKey(p) && !new File(LIVE, p).exists()) s = "partial";
        if (s.equals("ok") && TYPE.isFile() && FONT_LIVE.length() != TYPE.length()) Daemon.log("font again " + applyFont(Merge.read(TYPE)));
        if (s.equals("ok") && Daemon.conf.remove("ownNew") != null) Daemon.saveConf();
        if (s.equals("ok")) Daemon.run("content", "call", "--uri", "content://vn.toiuuxiaomi.bridge", "--method", "packed", "--arg", id);
        return s;
    }

    /** Makes the numbers again after a system app was updated. Leaves a theme the user has chosen since then alone. */
    static synchronized String renumber() {
        try {
            if (!NAMED.isFile() || !active()) return "other theme";
            return again();
        } catch (Throwable e) {
            return "error " + e;
        }
    }

    /** "asset:name", a file, or nothing for the font of the system. */
    static synchronized String font(String what) {
        try {
            byte[] b = null;
            if (what.startsWith("asset:")) {
                String apk = System.getenv("CLASSPATH");
                try (java.util.zip.ZipFile z = new java.util.zip.ZipFile(apk)) {
                    b = z.getInputStream(z.getEntry("assets/" + what.substring(6) + ".ttf")).readAllBytes();
                }
            } else if (!what.isEmpty()) b = Merge.read(new File(what));
            // A broken font would leave the whole system without letters, so Android has to be able to read it first.
            if (b != null) {
                java.nio.ByteBuffer d = java.nio.ByteBuffer.allocateDirect(b.length);
                d.put(b).flip();
                new android.graphics.fonts.Font.Builder(d).build();
                try (java.io.FileOutputStream o = new java.io.FileOutputStream(TYPE)) { o.write(b); }
                if (!what.startsWith("asset:")) remember(new File(what), b);
                return applyFont(b);
            }
            TYPE.delete();
            // Every HyperOS names its own font in this file.
            java.util.regex.Matcher id = java.util.regex.Pattern.compile("\"localId\":\\s*\"([^\"]+)\"")
                    .matcher(Merge.utf(Merge.read(new File("/system/media/theme/.data/meta/fonts/default.mrm"))));
            if (!id.find()) return "no font entry";
            String system = id.group(1);
            String r = showFont(system, () -> !FONT_LIVE.exists());
            if (r.equals("ok")) Daemon.sh("cd " + STORE + " && " + dropFont());
            return r;
        } catch (Throwable e) {
            return "error " + e;
        }
    }

    /** Font files of the user's, on this phone only. The app reads them to show each one as a row. */
    static final File OWN_FONTS = new File(Daemon.DIR, "fonts");

    private static void remember(File from, byte[] b) throws java.io.IOException {
        File to = new File(OWN_FONTS, from.getName());
        if (to.equals(from)) return;
        OWN_FONTS.mkdirs();
        try (java.io.FileOutputStream o = new java.io.FileOutputStream(to)) { o.write(b); }
        OWN_FONTS.setReadable(true, false);
        OWN_FONTS.setExecutable(true, false);
        to.setReadable(true, false);
    }

    /** HyperOS ignores the font inside a theme, but takes it as an entry of its own. */
    private static String applyFont(byte[] b) throws Exception {
        Map<String, byte[]> m = new LinkedHashMap<>();
        m.put("description.xml", "<MIUI-Theme><title>Tối ưu Xiaomi</title><designer>-</designer><author>-</author><uiVersion>17</uiVersion></MIUI-Theme>".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        m.put(FONT, b);
        File dir = new File(Daemon.DIR, "stagedfont");
        Daemon.sh("rm -rf " + dir);
        String parent = Merge.stage(m, dir, STORE_PATH);
        String id = new File(dir, "content/fonts").list()[0].replace(".mrc", "");
        // The Themes app closes the page at once when the theme around the font is missing, so both go in. The font before it goes away.
        Daemon.sh("cd " + STORE + " && " + dropFont() + "cp -rf " + dir + "/. " + STORE + "/; rm -rf " + dir);
        Daemon.conf.setProperty("fontId", id + " " + parent);
        Daemon.saveConf();
        return showFont(id, () -> FONT_LIVE.length() == b.length);
    }

    private static String dropFont() {
        StringBuilder sh = new StringBuilder();
        for (String old : Daemon.conf.getProperty("fontId", "").split(" ")) if (old.matches("[0-9a-f-]{36}")) sh.append("rm -f */fonts/").append(old).append(".mr? */theme/").append(old).append(".mr?; ");
        return sh.toString();
    }

    /** The page of a font applies it by itself, within a second or two. */
    private static String showFont(String id, java.util.function.BooleanSupplier there) {
        if (!id.matches("[0-9a-f-]{1,36}")) return "no font entry";
        if (there.getAsBoolean()) return "ok";
        Daemon.run("am", "force-stop", "com.android.thememanager");
        VirtualDisplay vd = null;
        ImageReader reader = null;
        try {
            // By itself the app works while the phone is locked, where a page on the phone's own screen would never start.
            if (!ask) {
                android.util.DisplayMetrics m = new android.util.DisplayMetrics();
                DisplayManager dm = shellContext().getSystemService(DisplayManager.class);
                dm.getDisplay(0).getRealMetrics(m);
                reader = ImageReader.newInstance(m.widthPixels, m.heightPixels, PixelFormat.RGBA_8888, 2);
                vd = screen(dm, m, reader);
                if (vd == null) return "no-display";
            }
            open(vd == null ? "0" : String.valueOf(vd.getDisplay().getDisplayId()), id, "fonts");
            for (int i = 0; i < 40 && !there.getAsBoolean(); i++) SystemClock.sleep(250);
            SystemClock.sleep(800);
        } catch (Exception e) {
            return "error " + e;
        } finally {
            if (vd != null) vd.release();
            if (reader != null) reader.close();
        }
        if (ask) Daemon.run("am", "start", "-n", "vn.toiuuxiaomi/.MainActivity");
        return there.getAsBoolean() ? "ok" : "font";
    }

    /**
     * PUBLIC | OWN_CONTENT_ONLY | DESTROY_CONTENT_ON_REMOVAL. By itself the app works while the phone is locked, and the lock
     * screen would cover this page too: TRUSTED | OWN_DISPLAY_GROUP | ALWAYS_UNLOCKED. The phone's own screen stays locked.
     */
    private static VirtualDisplay screen(DisplayManager dm, android.util.DisplayMetrics m, ImageReader reader) {
        return dm.createVirtualDisplay("toiuuxiaomi", m.widthPixels, m.heightPixels, m.densityDpi,
                reader.getSurface(), 1 | 8 | 256 | (ask ? 0 : 1024 | 2048 | 4096));
    }

    /** Applies the last language pack once more, with numbers that fit the apps as they are now. */
    static synchronized String again() {
        if (!NAMED.isFile()) return mergeAndApply("");
        try {
            return stageAndApply(Merge.unzip(Merge.read(NAMED)), true);
        } catch (Throwable e) {
            return "error " + e;
        }
    }

    /** Puts the language pack on top of the theme in use, which keeps its icons, colours and sounds. */
    static synchronized String onTop() {
        try {
            Map<String, byte[]> theme = new LinkedHashMap<>();
            File[] fs = LIVE.listFiles();
            if (fs != null) for (File f : fs) if (f.isFile() && f.length() > 0 && !f.getName().startsWith(".")) theme.put(f.getName(), Merge.read(f));
            // Nothing there: HyperOS took everything away, so the last one goes back. Our own pack: only its numbers may be old.
            if (theme.isEmpty() || active() || !PACK.isFile()) return again();
            if (paid()) return "paid";
            Map<String, byte[]> pack = Merge.unzip(Merge.read(PACK));
            // What is in use has already passed the version check of the Themes app.
            theme.put("description.xml", pack.get("description.xml"));
            Map<String, byte[]> m = Merge.merge(theme, pack);
            try (java.io.FileOutputStream o = new java.io.FileOutputStream(NAMED)) { o.write(Merge.zip(m)); }
            return stageAndApply(m, true);
        } catch (Throwable e) {
            return "error " + e;
        }
    }

    /** A bought theme must keep its licence, and a changed copy would run without one. */
    private static boolean paid() {
        return !Daemon.sh("cd " + STORE + "/meta && for r in $(ls " + LIVE + "/rights); do grep -rl \"\\\"hash\\\": *\\\"${r%.mra}\\\"\" .; done | xargs -r grep -lE '\"price\": *[1-9]'").trim().isEmpty();
    }

    /** Merges the language pack into the chosen theme file (or uses it alone when path is empty). */
    static synchronized String mergeAndApply(String path) {
        try {
            if (!PACK.isFile()) return NO_PACK;
            Map<String, byte[]> m = Merge.unzip(Merge.read(PACK));
            if (!path.isEmpty()) {
                Map<String, byte[]> theme = Merge.unzip(Merge.read(new File(path)));
                if (theme.get("description.xml") == null) return "not a theme file";
                m = Merge.merge(theme, m);
            }
            try (java.io.FileOutputStream o = new java.io.FileOutputStream(NAMED)) { o.write(Merge.zip(m)); }
            return stageAndApply(m, m.keySet().stream().noneMatch(n -> n.startsWith("wallpaper/")));
        } catch (Throwable e) {
            return "error " + e;
        }
    }

    /** Font and theme of the system again, and nothing of this app left in the Themes app. Needs the app, which keeps the wallpaper. */
    static String clean() {
        ask = false;
        String f = font(""), t = apply(defaultId());
        if (KEEP.isDirectory()) Daemon.sh("cd " + KEEP + " && find . -type f | while read f; do rm -f " + STORE + "/$f; done");
        return "font " + f + ", theme " + t;
    }

    static String defaultId() { return Daemon.conf.getProperty("defaultThemeId", "0"); }

    /** Puts the staged pack back if the Themes app cleaned it up. */
    static void restoreStaged(String id) {
        if (!id.matches("[0-9a-fA-F-]{8,64}")) return;
        if (new File(STORE + "/meta/theme/" + id + ".mrm").length() > 0 || !KEEP.isDirectory()) return;
        Daemon.sh("cp -rf " + KEEP + "/. " + STORE + "/");
    }

    /** Opens the Themes app's own apply screen on an off-screen display, so nothing flashes. */
    static String apply(String id) { return apply(id, false, true); }

    /** ask: when the Themes app has a question (such as an older theme version), show it to the user. */
    static synchronized String apply(String id, boolean ask, boolean keepWallpaper) {
        if (!id.matches("[0-9a-zA-Z-]{1,64}")) return "bad-id";
        VirtualDisplay vd = null;
        ImageReader reader = null;
        try {
            Context c = shellContext();
            DisplayManager dm = c.getSystemService(DisplayManager.class);
            android.util.DisplayMetrics m = new android.util.DisplayMetrics();
            dm.getDisplay(0).getRealMetrics(m);
            reader = ImageReader.newInstance(m.widthPixels, m.heightPixels, PixelFormat.RGBA_8888, 2);
            vd = screen(dm, m, reader);
            if (vd == null) return "no-display";
            android.app.WallpaperManager wm = c.getSystemService(android.app.WallpaperManager.class);
            int wid = wm.getWallpaperId(1);
            byte[] home = keepWallpaper ? wallpaper(wm, 1) : null, lock = keepWallpaper ? wallpaper(wm, 2) : null;
            long before = newest();
            String r = open(String.valueOf(vd.getDisplay().getDisplayId()), id, "theme");
            if (r.contains("Error:") || r.contains("Exception")) return "start-failed " + r.trim();
            boolean shot = false;
            long end = SystemClock.elapsedRealtime() + 45_000;
            while (SystemClock.elapsedRealtime() < end) {
                SystemClock.sleep(500);
                if (newest() == before) {
                    if (!shot && end - SystemClock.elapsedRealtime() < 39_000) {
                        shot = true;
                        snapshot(reader);
                        if (ask) {
                            open("0", id, "theme");
                            end = SystemClock.elapsedRealtime() + 60_000;
                        } else end = SystemClock.elapsedRealtime() + 20_000;
                    }
                    continue;
                }
                String a;
                do { a = signature(); SystemClock.sleep(2500); } while (!a.equals(signature()));
                Daemon.conf.setProperty("themeSig", a);
                Daemon.saveConf();
                if (wm.getWallpaperId(1) != wid) {
                    if (home != null) putBack(home, lock == null ? 3 : 1);
                    if (lock != null) putBack(lock, 2);
                }
                return "ok";
            }
            return "timeout";
        } catch (Throwable e) {
            return "error " + e;
        } finally {
            if (vd != null) vd.release();
            if (reader != null) reader.close();
        }
    }

    /** Applying any theme also clears the user's wallpaper. Null when it is the stock one or a live one. */
    private static byte[] wallpaper(android.app.WallpaperManager wm, int which) {
        if (wm.getWallpaperInfo() != null) return null;
        try (android.os.ParcelFileDescriptor f = wm.getWallpaperFile(which)) {
            return f == null ? null : new java.io.FileInputStream(f.getFileDescriptor()).readAllBytes();
        } catch (Exception e) {
            Daemon.log("wallpaper " + e);
            return null;
        }
    }

    /** The app sets it, because HyperOS redraws the home screen only for a caller that is a running app. */
    private static void putBack(byte[] picture, int which) throws java.io.IOException {
        File f = new File(Daemon.DIR, "wallpaper");
        try (java.io.FileOutputStream o = new java.io.FileOutputStream(f)) { o.write(picture); }
        f.setReadable(true, false);
        String r = Daemon.run("content", "call", "--uri", "content://vn.toiuuxiaomi.bridge", "--method", "wallpaper", "--arg", which + ":" + f);
        if (!r.contains("result=ok")) Daemon.log("wallpaper not put back " + r);
        f.delete();
    }

    private static String open(String display, String id, String kind) {
        return Daemon.run("am", "start", "-W", "--display", display,
                "-a", "android.intent.action.VIEW", "-c", "android.intent.category.DEFAULT",
                "-d", "ViewLocalResource://view.local.resource#" + id,
                "-n", "com.android.thememanager/.module.detail.view.ThemeDetailActivity",
                // NEW_TASK | MULTIPLE_TASK | CLEAR_TASK | EXCLUDE_FROM_RECENTS
                "-f", "0x18808000", "--es", "REQUEST_RESOURCE_CODE", kind,
                "--ei", "REQUEST_SOURCE_TYPE", "1", "--ez", "REQUEST_APPLY_EVENT", "true");
    }

    /** Keeps what the off-screen page showed when it stopped, so a refusal can be read. */
    private static void snapshot(ImageReader r) {
        try (android.media.Image i = r.acquireLatestImage()) {
            if (i == null) return;
            android.media.Image.Plane p = i.getPlanes()[0];
            android.graphics.Bitmap b = android.graphics.Bitmap.createBitmap(p.getRowStride() / p.getPixelStride(),
                    i.getHeight(), android.graphics.Bitmap.Config.ARGB_8888);
            b.copyPixelsFromBuffer(p.getBuffer());
            try (java.io.FileOutputStream o = new java.io.FileOutputStream(new File(Daemon.DIR, "last.png"))) {
                b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, o);
            }
        } catch (Throwable e) {
            Daemon.log("snapshot " + e);
        }
    }

    private static long newest() {
        long t = LIVE.lastModified();
        File[] fs = LIVE.listFiles();
        if (fs != null) for (File f : fs) t = Math.max(t, f.lastModified());
        return t;
    }

    private static Context shell;

    /** Android allows this set-up once per process, and later requests arrive on other threads. */
    static synchronized Context shellContext() throws Exception {
        if (shell != null) return shell;
        if (Looper.getMainLooper() == null) Looper.prepareMainLooper();
        Class<?> at = Class.forName("android.app.ActivityThread");
        Object t = at.getMethod("systemMain").invoke(null);
        Context sys = (Context) at.getMethod("getSystemContext").invoke(t);
        return shell = sys.createPackageContext("com.android.shell", 0);
    }
}

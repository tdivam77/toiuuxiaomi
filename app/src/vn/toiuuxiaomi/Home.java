package vn.toiuuxiaomi;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.UiAutomation;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Rect;
import android.os.HandlerThread;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Sorts the loose icons of the home screen into real HyperOS folders. The launcher lets no other app write its layout,
 * so the helper does it by touch, the way a finger would, and stops as soon as something else than the launcher is in front.
 */
final class Home {
    private static final int MISC = R.string.g_misc;
    /** Folder name, then parts of the package name or label. The first match counts. */
    private static final Object[][] GROUPS = {
            {MISC, "inputmethod", "keyboard", "appviettel", "myvinaphone", "mymobifone", "smartlife", "hummingbird"},
            {R.string.g_social, "facebook", "zing.zalo", "telegram", "instagram", "viber", "discord", "whatsapp", "twitter", "linkedin", "tencent.mm", "snapchat", "skype"},
            {R.string.g_invest, "binance", "okinc", "okex", "bybit", "tradingview", "securities", "chứng khoán"},
            {R.string.g_bank, "bank", "ngân hàng", "mservice", "zalopay", "vnpay", "viettelpay", "viettelmoney", "bidv", "paypal"},
            {R.string.g_law, "com.vnid", "etax", "vnetraffic", "trafficfines", "vssid", "dichvucong"},
            {R.string.g_ride, "grabtaxi", "gsm.customer", "xyz.be.", "viettelpost", "ahamove", "gojek", "uber", "ghn", "ghtk", "giao hàng", "vexere"},
            {R.string.g_shop, "shopee", "lazada", "tiki", "taobao", "tmall", "aliexpress", "alibaba", "amazon", "ebay", "xiaomi.shop", "temu", "shein", "sendo"},
            {R.string.g_safe, "authenticator", "bitwarden", "tailscale", "wireguard", "1password", "vpn"},
            {R.string.g_look, "apps.maps", "apps.translate", "apps.bard", "googlequicksearchbox", "openai", "anthropic", "wikipedia"},
            {R.string.g_work, "android.gm", "protonmail", "microsoft.rdc", "outlook", "teams", "zoom", "slack", "notion", "docs.editors", "apps.docs", "moffice", "microsoft.office"},
            {R.string.g_fun, "ugc.trill", "musically", "youtube", "huangguo", "spotify", "netflix", "zing.mp3", "nhaccuatui", "vieon", "fptplay"}};
    /** Folder name, then the kinds of Google Play that belong there (the beginning is enough). */
    private static final Object[][] PLAY = {
            {R.string.g_social, "SOCIAL", "COMMUNICATION", "DATING"}, {R.string.g_bank, "FINANCE"}, {R.string.g_shop, "SHOPPING"}, {R.string.g_game, "GAME"},
            {R.string.g_fun, "ENTERTAINMENT", "MUSIC", "VIDEO", "COMICS", "EVENTS", "SPORTS"}, {R.string.g_work, "PRODUCTIVITY", "BUSINESS"},
            {R.string.g_travel, "MAPS", "TRAVEL", "AUTO"}, {R.string.g_food, "FOOD"}, {R.string.g_learn, "EDUCATION", "BOOKS", "PARENTING"}, {R.string.g_news, "NEWS", "WEATHER"},
            {R.string.g_photo, "PHOTOGRAPHY", "ART"}, {R.string.g_health, "HEALTH", "MEDICAL", "BEAUTY"}, {R.string.g_house, "HOUSE", "LIFESTYLE"}, {MISC, "TOOLS", "PERSONALIZATION", "LIBRARIES"}};
    /** Used on their own, so they stay where they are. */
    private static final String LOOSE = "com\\.android\\.(vending|chrome|settings|camera|contacts|mms)|com\\.google\\.android\\.apps\\.photos|com\\.miui\\.weather2|vn\\.toiuuxiaomi";

    private Home() { }

    // ----------------------------------------------------------------- in the app

    /** Package to {label, folder}; the folder is null for an app that stays where it is. With only: just these, and what fits nowhere goes to the last folder. */
    static Map<String, String[]> sorted(Context c, Set<String> only) {
        PackageManager pm = c.getPackageManager();
        Map<String, String[]> m = new java.util.HashMap<>();
        for (ResolveInfo i : pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)) {
            String pkg = i.activityInfo.packageName, label = i.loadLabel(pm).toString().trim(), own = Link.prefs(c).getString("to:" + pkg, null);
            if (only != null && !only.contains(pkg) || pkg.equals(c.getPackageName()) || m.containsKey(pkg)) continue;
            String to = own != null ? own.isEmpty() ? null : own : folder(c, i.activityInfo.applicationInfo, label);
            m.put(pkg, new String[]{label, only != null && to == null && own == null && !pkg.matches(LOOSE) ? c.getString(MISC) : to});
        }
        return m;
    }

    /** What the helper gets: one "label, tab, folder" per line. */
    static String plan(Context c, Set<String> only) {
        StringBuilder s = new StringBuilder();
        for (String[] a : sorted(c, only).values()) if (a[1] != null) s.append(a[0]).append('\t').append(a[1]).append('\n');
        return s.toString();
    }

    /** The user's own choice for one app; "" leaves it alone. It always wins. */
    static void choose(Context c, String pkg, String folder) { Link.prefs(c).edit().putString("to:" + pkg, folder).commit(); }

    /** Every folder name in use, for the user to choose from. */
    static List<String> names(Context c) {
        Set<String> l = new java.util.TreeSet<>(java.text.Collator.getInstance());
        for (Object[] g : GROUPS) l.add(c.getString((int) g[0]));
        for (Object[] g : PLAY) l.add(c.getString((int) g[0]));
        for (String[] a : sorted(c, null).values()) if (a[1] != null) l.add(a[1]);
        return new ArrayList<>(l);
    }

    /** Blocking. Asks Google Play for the kind of each downloaded app that nothing else tells; every answer is kept. */
    static void learn(Context c, Set<String> only) {
        java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(6);
        for (Map.Entry<String, String[]> e : sorted(c, null).entrySet()) {
            String pkg = e.getKey();
            if (only != null && !only.contains(pkg) || e.getValue()[1] != null || pkg.matches(LOOSE) || Link.prefs(c).contains("play:" + pkg) || Link.prefs(c).contains("to:" + pkg)) continue;
            pool.execute(() -> {
                try {
                    java.net.HttpURLConnection u = (java.net.HttpURLConnection) new java.net.URL("https://play.google.com/store/apps/details?hl=en&id=" + pkg).openConnection();
                    u.setConnectTimeout(6000);
                    u.setReadTimeout(8000);
                    String kind = "";
                    if (u.getResponseCode() == 200) {
                        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\"applicationCategory\":\"([A-Z_]+)\"")
                                .matcher(new String(u.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8));
                        if (m.find()) kind = m.group(1);
                    } else if (u.getResponseCode() != 404) return;
                    Link.prefs(c).edit().putString("play:" + pkg, kind).commit();
                } catch (java.io.IOException ignored) { }
            });
        }
        pool.shutdown();
        try { pool.awaitTermination(20, java.util.concurrent.TimeUnit.SECONDS); } catch (InterruptedException ignored) { }
    }

    /** New apps that wait for an answer. */
    static Set<String> fresh(Context c) { return new java.util.TreeSet<>(Link.prefs(c).getStringSet("fresh", new java.util.HashSet<>())); }

    /** Blocking. Asks whether a newly installed app should go into its folder. */
    static synchronized void added(Context c, String pkg) {
        learn(c, java.util.Collections.singleton(pkg));
        Set<String> l = fresh(c);
        l.add(pkg);
        String plan = plan(c, l);
        if (plan(c, java.util.Collections.singleton(pkg)).isEmpty()) return;
        Link.prefs(c).edit().putStringSet("fresh", l).commit();
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("fresh", c.getString(R.string.fresh_channel), NotificationManager.IMPORTANCE_HIGH));
        PendingIntent yes = PendingIntent.getActivity(c, 3, new Intent(c, MainActivity.class).putExtra("sort", true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK), PendingIntent.FLAG_IMMUTABLE);
        // Tapping the text itself shows the proposal first, so that another folder can be chosen.
        PendingIntent look = PendingIntent.getActivity(c, 4, new Intent(c, MainActivity.class).putExtra("look", true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK), PendingIntent.FLAG_IMMUTABLE);
        PendingIntent no = PendingIntent.getForegroundService(c, 3, new Intent(c, Strip.class).setAction("skip"), PendingIntent.FLAG_IMMUTABLE);
        String text = plan.trim().replace("\t", " → ") + "\n" + c.getString(R.string.fresh_sub);
        nm.notify(3, new Notification.Builder(c, "fresh").setSmallIcon(R.drawable.ic_folder).setContentTitle(c.getString(R.string.fresh))
                .setContentText(text.replace("\n", ". ")).setStyle(new Notification.BigTextStyle().bigText(text)).setContentIntent(look).setDeleteIntent(no)
                .addAction(new Notification.Action.Builder(null, c.getString(R.string.fresh_yes), yes).build())
                .addAction(new Notification.Action.Builder(null, c.getString(R.string.fresh_no), no).build()).build());
    }

    static void answered(Context c) {
        Link.prefs(c).edit().remove("fresh").commit();
        c.getSystemService(NotificationManager.class).cancel(3);
    }

    private static String folder(Context c, ApplicationInfo a, String label) {
        if (a.packageName.matches(LOOSE)) return null;
        String s = (a.packageName + " " + label).toLowerCase(Locale.ROOT);
        for (Object[] g : GROUPS) for (int i = 1; i < g.length; i++) if (s.contains((String) g[i])) return c.getString((int) g[0]);
        // A downloaded app that fits nowhere may be in daily use, so it is left alone.
        if ((a.flags & ApplicationInfo.FLAG_SYSTEM) != 0 || a.packageName.matches("com\\.(miui|android|xiaomi|duokan|mi)\\..*")) return c.getString(MISC);
        String kind = Link.prefs(c).getString("play:" + a.packageName, "");
        for (Object[] g : PLAY) for (int i = 1; i < g.length; i++) if (kind.startsWith((String) g[i])) return c.getString((int) g[0]);
        switch (a.category) {
            case ApplicationInfo.CATEGORY_SOCIAL: return c.getString(R.string.g_social);
            case ApplicationInfo.CATEGORY_GAME: return c.getString(R.string.g_game);
            case ApplicationInfo.CATEGORY_VIDEO:
            case ApplicationInfo.CATEGORY_AUDIO: return c.getString(R.string.g_fun);
            case ApplicationInfo.CATEGORY_IMAGE: return c.getString(R.string.g_photo);
            case ApplicationInfo.CATEGORY_NEWS: return c.getString(R.string.g_news);
            case ApplicationInfo.CATEGORY_MAPS: return c.getString(R.string.g_look);
            case ApplicationInfo.CATEGORY_PRODUCTIVITY: return c.getString(R.string.g_work);
        }
        return null;
    }

    // -------------------------------------------------------------- in the helper

    private static final class Stop extends RuntimeException { Stop(String why) { super(why); } }

    private static UiAutomation ua;
    private static int w, h;
    private static long down;
    private static float x, y;

    /** Answers "moved N M": apps put into folders, and new folders among them; or the reason it stopped. */
    static synchronized String arrange(String plan) {
        int moved = 0, made = 0;
        String end = "";
        try {
            connect();
            ua.performGlobalAction(2);
            sleep(1200);
            Rect all = new Rect();
            root().getBoundsInScreen(all);
            w = all.width();
            h = all.height();
            Map<String, List<String>> loose = new LinkedHashMap<>();
            List<String> folders = new ArrayList<>();
            edit();
            int pages = pages();
            for (int p = 1; p <= pages; p++) {
                go(p);
                for (AccessibilityNodeInfo n : icons("folder")) folders.add(text(n));
                for (AccessibilityNodeInfo n : icons("icon_icon")) for (String l : plan.split("\n")) {
                    String[] k = l.split("\t");
                    if (k.length == 2 && is(n, k[0])) { loose.computeIfAbsent(k[1], z -> new ArrayList<>()).add(k[0]); break; }
                }
            }
            for (Map.Entry<String, List<String>> g : loose.entrySet()) {
                String have = null;
                // The user's own folder may be called "Xã hội" where this table says "Mạng xã hội".
                for (String f : folders) if (have == null && !f.isEmpty() && g.getKey().toLowerCase(Locale.ROOT).contains(f.toLowerCase(Locale.ROOT))) have = f;
                if (folders.contains(g.getKey())) have = g.getKey();
                if (have != null) for (String app : g.getValue()) { into(app, have); moved++; }
                else if (g.getValue().size() > 1) { fold(g.getValue(), g.getKey()); moved += g.getValue().size(); made++; }
            }
        } catch (Stop e) {
            end = " " + e.getMessage();
        } catch (Throwable e) {
            end = " " + e;
        } finally {
            try {
                if (down != 0) touch(MotionEvent.ACTION_CANCEL, x, y);
                AccessibilityNodeInfo r = ua.getRootInActiveWindow();
                if (r != null && "com.miui.home".contentEquals(r.getPackageName())) done();
            } catch (Throwable ignored) { }
            try { UiAutomation.class.getDeclaredMethod("disconnect").invoke(ua); } catch (Throwable ignored) { }
            ua = null;
        }
        return "moved " + moved + " " + made + end;
    }

    private static void connect() throws Exception {
        // Accessibility answers arrive on the main looper, and this also prepares it.
        Theme.shellContext();
        HandlerThread t = new HandlerThread("home");
        t.start();
        Class<?> i = Class.forName("android.app.IUiAutomationConnection");
        Object con = Class.forName("android.app.UiAutomationConnection").getDeclaredConstructor().newInstance();
        java.lang.reflect.Constructor<?> c = UiAutomation.class.getDeclaredConstructor(android.os.Looper.class, i);
        c.setAccessible(true);
        ua = (UiAutomation) c.newInstance(t.getLooper(), con);
        UiAutomation.class.getDeclaredMethod("connect", int.class).invoke(ua, UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES);
        sleep(300);
    }

    /** Several loose apps become one new folder. */
    private static void fold(List<String> apps, String name) {
        edit();
        for (String a : apps) { AccessibilityNodeInfo n = seek(a, "icon_icon"); if (!n.isChecked()) tap(n); sleep(400); }
        List<String> before = names();
        AccessibilityNodeInfo b = byId("edit_mode_group_container");
        if (b == null) throw new Stop("group");
        tap(b);
        sleep(1600);
        List<String> after = names();
        int at = 0;
        while (at < before.size() && at < after.size() && before.get(at).equals(after.get(at))) at++;
        if (after.size() != before.size() + 1) throw new Stop("group");
        done();
        AccessibilityNodeInfo f = icons("folder").get(at);
        Rect r = box(f);
        guard();
        touch(0, r.centerX(), r.centerY());
        sleep(900);
        touch(1, x, y);
        sleep(900);
        // The menu says open and edit, in this order.
        AccessibilityNodeInfo pen = null;
        for (AccessibilityNodeInfo n : all()) if (id(n).equals("item_icon")) pen = n;
        if (pen == null) throw new Stop("menu");
        tap(pen);
        sleep(1500);
        AccessibilityNodeInfo field = null;
        // The field does not always call itself editable; it is the only wide thing right below the title.
        for (AccessibilityNodeInfo n : all()) if (box(n).width() > w * 0.8f && box(n).width() < w && box(n).top > h * 0.12f && box(n).bottom < h * 0.22f) field = n;
        if (field == null) throw new Stop("name field");
        tap(field);
        sleep(900);
        try {
            // The helper's context calls itself "android", which the clipboard refuses from the shell user.
            Context c = new android.content.ContextWrapper(Theme.shellContext()) { @Override public String getOpPackageName() { return "com.android.shell"; } };
            ClipboardManager.class.getDeclaredConstructor(Context.class, android.os.Handler.class).newInstance(c, null).setPrimaryClip(ClipData.newPlainText("", name));
        } catch (Exception e) { throw new Stop("name " + e); }
        key(KeyEvent.KEYCODE_A, KeyEvent.META_CTRL_ON);
        // This page of the launcher is made with Flutter, which knows Ctrl+V but not the paste key.
        key(KeyEvent.KEYCODE_V, KeyEvent.META_CTRL_ON);
        sleep(500);
        AccessibilityNodeInfo ok = null;
        for (AccessibilityNodeInfo n : all()) if (box(n).left > w * 0.82f && box(n).top > h * 0.05f && box(n).bottom < h * 0.14f && !text(n).isEmpty()) ok = n;
        if (ok == null) throw new Stop("ok");
        tap(ok);
        sleep(1300);
        if (!names().contains(name)) throw new Stop("name " + names());
    }

    /** One loose app goes into a folder that is there already, on whatever page. */
    private static void into(String app, String folder) {
        edit();
        seek(folder, "folder");
        int to = page();
        seek(app, "icon_icon");
        done();
        Rect r = box(need(app, "icon_icon"));
        guard();
        touch(0, r.centerX(), r.centerY());
        sleep(750);
        move(w / 2f, h * 0.45f, 300);
        sleep(500);
        for (int i = 0; i < 12 && page() != to; i++) {
            int from = page();
            if (from == 0) throw new Stop("page");
            move(from > to ? 12 : w - 12, h * 0.45f, 250);
            for (int k = 0; k < 40 && page() == from; k++) { sleep(80); touch(2, x, y + (k % 2 == 0 ? 1 : -1)); }
            move(w / 2f, h * 0.45f, 120);
            sleep(900);
        }
        if (page() != to) throw new Stop("page");
        Rect f = box(need(folder, "folder"));
        move(f.centerX(), f.centerY() - f.height() / 10f, 350);
        sleep(600);
        touch(1, x, y);
        sleep(1200);
        for (AccessibilityNodeInfo n : icons("icon_icon")) if (is(n, app)) throw new Stop(app);
    }

    // ------------------------------------------------------------------ edit mode

    /** Holding an empty place opens the launcher's own edit mode, the only one that says which page is in front.
     *  The strip above the dock, beside the search button, is empty even when the page is full. */
    private static void edit() {
        if (editing()) return;
        guard();
        touch(0, w * 0.148f, h * 0.833f);
        sleep(1000);
        touch(1, x, y);
        sleep(1100);
        if (!editing()) throw new Stop("edit");
    }

    private static boolean editing() { return byId("finish_container") != null; }

    private static void done() {
        AccessibilityNodeInfo n = byId("finish_container");
        if (n == null) return;
        tap(n);
        sleep(1100);
    }

    /** "Trang 2. Tổng số trang: 4": the only text right above the dock with two numbers, in every language. */
    private static int[] pager() {
        for (AccessibilityNodeInfo n : all()) if (id(n).isEmpty() && box(n).top > h * 0.79f && box(n).bottom < h * 0.87f) {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d+)\\D+(\\d+)").matcher(text(n));
            // Some languages name the total first.
            if (m.find()) return new int[]{Math.min(number(m.group(1)), number(m.group(2))), Math.max(number(m.group(1)), number(m.group(2)))};
        }
        return new int[]{0, 0};
    }

    private static int number(String s) { return Integer.parseInt(s); }

    private static int page() { return pager()[0]; }

    private static int pages() { return pager()[1]; }

    private static void go(int p) {
        for (int i = 0; i < 20 && page() != p; i++) { swipe(page() > p); }
        if (page() != p) throw new Stop("page " + p);
    }

    /** Leaves the page with this icon in front. */
    private static AccessibilityNodeInfo seek(String name, String kind) {
        int all = pages(), from = page();
        for (int i = 0; i < all; i++) {
            go((from - 1 + i) % all + 1);
            for (AccessibilityNodeInfo n : icons(kind)) if (is(n, name)) return n;
        }
        throw new Stop(name);
    }

    // -------------------------------------------------------------------- screen

    private static void sleep(long ms) { SystemClock.sleep(ms); }

    private static AccessibilityNodeInfo root() {
        if (android.os.Build.VERSION.SDK_INT >= 34) ua.clearCache();
        for (int i = 0; i < 20; i++) {
            AccessibilityNodeInfo r = ua.getRootInActiveWindow();
            if (r != null) return r;
            sleep(100);
        }
        throw new Stop("screen");
    }

    private static void guard() {
        if (!"com.miui.home".contentEquals(root().getPackageName())) throw new Stop("other app");
    }

    private static List<AccessibilityNodeInfo> all() {
        List<AccessibilityNodeInfo> l = new ArrayList<>();
        walk(root(), l);
        return l;
    }

    private static void walk(AccessibilityNodeInfo n, List<AccessibilityNodeInfo> l) {
        if (n == null) return;
        if (n.isVisibleToUser()) l.add(n);
        for (int i = 0; i < n.getChildCount(); i++) walk(n.getChild(i), l);
    }

    /** Icons of the page in front, without the dock and without the small page previews of the edit mode. */
    private static List<AccessibilityNodeInfo> icons(String kind) {
        List<AccessibilityNodeInfo> l = new ArrayList<>();
        for (AccessibilityNodeInfo n : all()) {
            Rect r = box(n);
            if (id(n).equals(kind) && r.width() > w / 12 && r.left >= 0 && r.right <= w && r.top < h * 0.79f) l.add(n);
        }
        l.sort((a, b) -> box(a).top != box(b).top ? box(a).top - box(b).top : box(a).left - box(b).left);
        return l;
    }

    private static List<String> names() {
        List<String> l = new ArrayList<>();
        for (AccessibilityNodeInfo n : icons("folder")) l.add(text(n));
        return l;
    }

    private static AccessibilityNodeInfo byId(String id) {
        for (AccessibilityNodeInfo n : all()) if (id(n).equals(id)) return n;
        return null;
    }

    private static AccessibilityNodeInfo need(String name, String kind) {
        for (int i = 0; i < 8; i++) {
            for (AccessibilityNodeInfo n : all()) if (is(n, name) && id(n).contains(kind) && box(n).width() > w / 12) return n;
            sleep(400);
        }
        throw new Stop(name);
    }

    /** The launcher adds the number of unread notifications after a comma. */
    private static boolean is(AccessibilityNodeInfo n, String name) { return text(n).equals(name) || text(n).startsWith(name + ", "); }

    private static String text(AccessibilityNodeInfo n) {
        CharSequence s = n.getContentDescription() != null ? n.getContentDescription() : n.getText();
        return s == null ? "" : s.toString().trim();
    }

    private static String id(AccessibilityNodeInfo n) {
        String s = n.getViewIdResourceName();
        return s == null ? "" : s.substring(s.indexOf('/') + 1);
    }

    private static Rect box(AccessibilityNodeInfo n) {
        Rect r = new Rect();
        n.getBoundsInScreen(r);
        return r;
    }

    private static void touch(int action, float nx, float ny) {
        long now = SystemClock.uptimeMillis();
        if (action == 0) down = now;
        x = nx;
        y = ny;
        MotionEvent e = MotionEvent.obtain(down, now, action, x, y, 0);
        e.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        ua.injectInputEvent(e, true);
        e.recycle();
        if (action == 1 || action == 3) down = 0;
    }

    private static void move(float nx, float ny, long ms) {
        float ox = x, oy = y;
        int n = (int) (ms / 12);
        for (int i = 1; i <= n; i++) { touch(2, ox + (nx - ox) * i / n, oy + (ny - oy) * i / n); sleep(10); }
    }

    private static void tap(AccessibilityNodeInfo n) {
        guard();
        Rect r = box(n);
        touch(0, r.centerX(), r.centerY());
        sleep(60);
        touch(1, x, y);
    }

    private static void swipe(boolean back) {
        guard();
        // In the edit mode folders have a handle that a swipe would catch; the strip above the icons is always free.
        touch(0, w * (back ? 0.2f : 0.83f), h * (editing() ? 0.1325f : 0.6875f));
        move(w * (back ? 0.85f : 0.18f), y, 150);
        touch(1, x, y);
        sleep(800);
    }

    private static void key(int code, int meta) {
        guard();
        long t = SystemClock.uptimeMillis();
        for (int a = 0; a < 2; a++) ua.injectInputEvent(new KeyEvent(t, SystemClock.uptimeMillis(), a, code, 0, meta, -1, 0, 0, InputDevice.SOURCE_KEYBOARD), true);
        sleep(300);
    }
}

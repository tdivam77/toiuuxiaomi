package vn.toiuuxiaomi;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.SystemClock;
import android.provider.Settings;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

/** App side of the daemon connection, including starting it again after a reboot. */
final class Link {
    private Link() { }

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("link", 0); }

    static void save(Context c, String portTokenCode) {
        prefs(c).edit().putString("d", portTokenCode).putInt("lens", Integer.parseInt(portTokenCode.split(":")[2])).putBoolean("deaf", false).putString("waits", life(c)).commit();
        // The script of Daemon.standBy looks for files in here.
        c.getExternalFilesDir(null);
    }

    static boolean on(Context c, String key) { return prefs(c).getBoolean(key, false); }

    /** Settings the app may write itself, so they need no shell and hold with ADB switched off. */
    static void set(Context c, String key, boolean on) {
        prefs(c).edit().putBoolean(key, on).commit();
        android.content.ContentResolver r = c.getContentResolver();
        if (key.equals("nav")) {
            String now = Settings.Secure.getString(r, "NavLongPress");
            if (on && !"None".equals(now)) prefs(c).edit().putString("navBefore", now).commit();
            Settings.Secure.putString(r, "NavLongPress", on ? "None" : prefs(c).getString("navBefore", "None"));
        }
        Strip.sync(c);
        assist(c);
    }

    private static final String GOOGLE = "com.google.android.googlequicksearchbox";

    /** At every start HyperOS hands the assistant back to its own app, and then neither gesture can open Lens. */
    static void assist(Context c) {
        if (on(c, "nav") || on(c, "power")) try {
            c.getPackageManager().getPackageInfo(GOOGLE, 0);
            keep(c, "voice_interaction_service", GOOGLE + "/com.google.android.voiceinteraction.GsaVoiceInteractionService");
        } catch (android.content.pm.PackageManager.NameNotFoundException ignored) { }
        if (on(c, "power")) keep(c, "assistant", c.getPackageName() + "/" + AssistActivity.class.getName());
    }

    private static void keep(Context c, String key, String want) {
        if (!want.equals(Settings.Secure.getString(c.getContentResolver(), key))) Settings.Secure.putString(c.getContentResolver(), key, want);
    }

    /** Installed apps that receive Google push, by label. System apps are already exempt. */
    static java.util.TreeMap<String, String> pushApps(Context c) {
        android.content.pm.PackageManager pm = c.getPackageManager();
        java.util.TreeMap<String, String> found = new java.util.TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for (android.content.pm.ResolveInfo i : pm.queryBroadcastReceivers(new android.content.Intent("com.google.android.c2dm.intent.RECEIVE"), 0)) {
            android.content.pm.ApplicationInfo a = i.activityInfo.applicationInfo;
            if ((a.flags & android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0 || found.containsValue(a.packageName)) continue;
            String n = a.loadLabel(pm).toString();
            found.put(found.containsKey(n) ? n + " (" + a.packageName + ")" : n, a.packageName);
        }
        return found;
    }

    /** Downloaded apps that may use notifications: all of them, or only those still without the permission. This app counts too. */
    static java.util.List<String> notifying(Context c, boolean missing) {
        android.content.pm.PackageManager pm = c.getPackageManager();
        String want = "android.permission.POST_NOTIFICATIONS";
        java.util.List<String> l = new java.util.ArrayList<>();
        for (android.content.pm.PackageInfo i : pm.getInstalledPackages(android.content.pm.PackageManager.GET_PERMISSIONS)) {
            if ((i.applicationInfo.flags & android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0 || i.applicationInfo.sourceDir.startsWith("/product/")
                    || i.requestedPermissions == null || !java.util.Arrays.asList(i.requestedPermissions).contains(want)) continue;
            if (!missing || pm.checkPermission(want, i.packageName) != android.content.pm.PackageManager.PERMISSION_GRANTED) l.add(i.packageName);
        }
        return l;
    }

    /** Null when the helper did not answer. The refused ones are remembered, so that they do not count as something to repair. */
    static String allow(Context c) {
        String a = ask(c, "allow " + String.join(",", notifying(c, true)), 120_000);
        if (a == null || !a.startsWith("ok")) return a;
        prefs(c).edit().putString("refused", a.substring(2).trim()).commit();
        return "ok";
    }

    private static boolean silent(Context c) {
        java.util.List<String> l = notifying(c, true);
        l.removeAll(java.util.Arrays.asList(prefs(c).getString("refused", "").split(",")));
        return !l.isEmpty();
    }

    static java.util.Set<String> pushOff(Context c) { return prefs(c).getStringSet("pushOff", new java.util.HashSet<>()); }

    static java.util.List<String> pushWanted(Context c) {
        java.util.List<String> l = new java.util.ArrayList<>(pushApps(c).values());
        l.removeAll(pushOff(c));
        return l;
    }

    /** Everything the shell has to keep right. The helper dies whenever adbd restarts, so this starts it again. */
    static String repair(Context c) {
        String r = "";
        for (int i = 0; i < 3; i++) {
            if (i > 0) SystemClock.sleep(2000);
            r = ensure(c);
            if (r.equals("not set up") || r.equals("no wifi")) return r;
            if (r.equals("ok") && (r = repairOnce(c)).equals("ok")) return r;
        }
        return r;
    }

    private static String repairOnce(Context c) {
        String a = ask(c, "set power=" + (on(c, "power") ? 1 : 0) + " fcm=" + (on(c, "fcm") ? 1 : 0), 30_000);
        String b = on(c, "fcm") ? ask(c, "push " + String.join(",", pushWanted(c)), 120_000) : "ok";
        String d = on(c, "fcm") ? allow(c) : "ok";
        if (!"ok".equals(a) || !"ok".equals(b) || !"ok".equals(d)) return "helper did not answer";
        if (outdated(c)) {
            String t = ask(c, lit(c) ? "renumber" : "renumber quiet", 180_000);
            if ("other theme".equals(t)) prefs(c).edit().remove("packed").commit();
            else if (!"ok".equals(t)) return "language pack: " + t;
        }
        return drifted(c) ? "not repaired" : "ok";
    }

    /** Changes whenever one of the apps with numbered texts does. */
    static String versions(Context c) {
        StringBuilder s = new StringBuilder(android.os.Build.FINGERPRINT);
        for (String p : Theme.NUMBERED) try {
            s.append('|').append(c.getPackageManager().getPackageInfo(p, 0).getLongVersionCode());
        } catch (android.content.pm.PackageManager.NameNotFoundException e) { s.append("|-"); }
        return s.toString();
    }

    /** A system app was updated, so its texts are mixed up until the pack is applied again. */
    static boolean outdated(Context c) {
        String p = prefs(c).getString("packed", "");
        return !p.isEmpty() && !p.equals(versions(c)) && !gone(c);
    }

    static long packSize() { return new java.io.File("/data/system/theme/com.android.settings").length(); }

    /** The licence check of HyperOS or another theme has taken the language pack away. */
    static boolean gone(Context c) {
        if (prefs(c).getString("packed", "").isEmpty()) return false;
        long want = prefs(c).getLong("packSize", 0), now = packSize();
        return want == 0 ? now == 0 : now != want;
    }

    static boolean lit(Context c) { return c.getSystemService(android.os.PowerManager.class).isInteractive(); }

    /**
     * The user has put on another theme: merges the language into it, once per theme. An empty theme folder is the work of HyperOS,
     * which checks 30 minutes after a start and every 8 hours from then on: the pack goes back at once and off-screen, so that
     * nobody has to tap or wait. Shares its lock with KeepJob.repair, because either one ends the helper when it has finished.
     */
    static void putBack(Context c) {
        synchronized (KeepJob.class) {
            // While the app is open it does this work itself.
            if (gone(c) && !MainActivity.busy()) {
                if (!Theme.otherThemeActive()) {
                    // Strip comes back here after the removal, when the screen goes off or Wi-Fi returns, Push and KeepJob now and then.
                    // With neither Wi-Fi nor the waiting script the notification of tell() helps: one tap, see direct().
                    if ((wifi(c) || standsBy(c)) && (!calm(c) || !due(c) || !again(c))) return;
                } else if (prefs(c).getLong("tried", -1) != packSize()) {
                    prefs(c).edit().putLong("tried", packSize()).commit();
                    if (ensure(c).equals("ok")) ask(c, "apply", 120_000);
                    leave(c);
                }
            }
            tell(c);
        }
    }

    /** Every change of theme draws all apps again, so not during a call and not in a game or a film. */
    private static boolean calm(Context c) {
        return !lit(c) || c.getSystemService(android.media.AudioManager.class).getMode() == android.media.AudioManager.MODE_NORMAL
                && android.content.res.Resources.getSystem().getConfiguration().orientation != android.content.res.Configuration.ORIENTATION_LANDSCAPE;
    }

    /**
     * Without Wi-Fi there is no shell, but any app may open the page of the Themes app that applies what is already stored there.
     * It shows on the screen, so only after a tap of the user. "no wifi" when the wallpaper could not be put back afterwards.
     */
    static String direct(Context c) {
        SharedPreferences p = prefs(c);
        android.app.WallpaperManager wm = c.getSystemService(android.app.WallpaperManager.class);
        String id = p.getString("themeId", "");
        if (id.isEmpty() || wm.getWallpaperInfo() != null || wm.getWallpaperId(1) != p.getInt("wall1", 0) || wm.getWallpaperId(2) != p.getInt("wall2", 0)) return "no wifi";
        c.startActivity(new android.content.Intent("android.intent.action.VIEW", android.net.Uri.parse("ViewLocalResource://view.local.resource#" + id))
                .setClassName("com.android.thememanager", "com.android.thememanager.module.detail.view.ThemeDetailActivity")
                .addFlags(0x18808000).putExtra("REQUEST_RESOURCE_CODE", "theme").putExtra("REQUEST_SOURCE_TYPE", 1).putExtra("REQUEST_APPLY_EVENT", true));
        for (int i = 0; i < 80 && gone(c); i++) SystemClock.sleep(500);
        String r = gone(c) ? "timeout" : "ok";
        android.util.Log.i("ToiUuXiaomi", "pack put back without the shell: " + r);
        if (r.equals("ok")) {
            SystemClock.sleep(3000);
            for (int w = 1; w <= 2; w++) if (wm.getWallpaperId(w) != p.getInt("wall" + w, 0) && p.getInt("saved" + w, -1) == p.getInt("wall" + w, 0))
                try (InputStream in = new java.io.FileInputStream(wall(c, w))) { wm.setStream(in, null, true, w); p.edit().putInt("saved" + w, wm.getWallpaperId(w)).commit(); }
                catch (java.io.IOException e) { android.util.Log.i("ToiUuXiaomi", "wallpaper " + e); }
            walls(c);
        }
        c.startActivity(new android.content.Intent(c, MainActivity.class).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK | android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP));
        tell(c);
        return r;
    }

    /** A copy only this app can read, for direct(). */
    static java.io.File wall(Context c, int which) { return new java.io.File(c.getFilesDir(), "wallpaper" + which); }

    /** Tells later whether the user has chosen another wallpaper since the pack went on. */
    static void walls(Context c) {
        android.app.WallpaperManager wm = c.getSystemService(android.app.WallpaperManager.class);
        prefs(c).edit().putInt("wall1", wm.getWallpaperId(1)).putInt("wall2", wm.getWallpaperId(2)).commit();
    }

    /** False when it did not come to a try. */
    private static boolean again(Context c) {
        // Without this the processor falls asleep half way.
        android.os.PowerManager.WakeLock w = c.getSystemService(android.os.PowerManager.class)
                .newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK, "toiuuxiaomi:pack");
        w.acquire(120_000);
        try {
            // The screen often goes off only for a moment, and a theme the user is just putting on needs one too.
            SystemClock.sleep(5000);
            if (!calm(c) || !gone(c) || Theme.otherThemeActive()) return false;
            long now = System.currentTimeMillis();
            prefs(c).edit().putInt("againTries", tries(c, now) + 1).putLong("againAt", now).commit();
            String r = ensure(c);
            if (r.equals("ok")) r = ask(c, "apply quiet", 90_000);
            // Nothing was tried, so it may start at once when Wi-Fi returns.
            else if (r.equals("no wifi")) prefs(c).edit().remove("againAt").commit();
            android.util.Log.i("ToiUuXiaomi", "pack put back: " + r);
            leave(c);
            return true;
        } finally {
            if (w.isHeld()) w.release();
        }
    }

    private static int tries(Context c, long now) {
        long since = now - prefs(c).getLong("againAt", 0);
        return since < 0 || since > 5 * 3_600_000L ? 0 : prefs(c).getInt("againTries", 0);
    }

    /** At once the first time, then after 10, 20, 40... minutes, so that a pack that does not hold cannot empty the battery. */
    private static boolean due(Context c) {
        long now = System.currentTimeMillis();
        int n = tries(c, now);
        return n == 0 || now - prefs(c).getLong("againAt", 0) >= Math.min(5L << n, 240) * 60_000L;
    }

    /** The user may have opened the app in the meantime, and then it still needs the helper. */
    private static void leave(Context c) {
        if (MainActivity.busy()) return;
        ask(c, "stop", 3000);
        release(c);
    }

    /** Says once that the pack is gone. */
    static synchronized void tell(Context c) {
        android.app.NotificationManager nm = c.getSystemService(android.app.NotificationManager.class);
        boolean gone = gone(c);
        if (gone == prefs(c).getBoolean("told", false)) return;
        prefs(c).edit().putBoolean("told", gone).commit();
        if (!gone) { nm.cancel(2); return; }
        nm.createNotificationChannel(new android.app.NotificationChannel("pack", c.getString(R.string.vi_channel), android.app.NotificationManager.IMPORTANCE_DEFAULT));
        android.content.Intent i = new android.content.Intent(c, MainActivity.class).putExtra("again", true)
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK | android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK);
        nm.notify(2, new android.app.Notification.Builder(c, "pack").setSmallIcon(R.drawable.ic_bolt).setAutoCancel(true)
                .setContentTitle(c.getString(R.string.vi_gone)).setContentText(c.getString(R.string.vi_again))
                .setContentIntent(android.app.PendingIntent.getActivity(c, 2, i, android.app.PendingIntent.FLAG_IMMUTABLE)).build());
    }

    /** True when the system has changed something back that only the shell can repair, or a new push app was installed. */
    static boolean drifted(Context c) {
        android.content.ContentResolver r = c.getContentResolver();
        assist(c);
        String fcm = Settings.System.getString(r, "MILLET_NO_RESTRICT_APP");
        java.util.List<String> have = java.util.Arrays.asList((fcm == null ? "" : fcm).replace(" ", "").split(","));
        return outdated(c) || !have.contains(c.getPackageName()) || on(c, "fcm") && silent(c) || on(c, "fcm") && !(have.contains("com.google.android.gms") && have.containsAll(pushWanted(c)))
                || on(c, "power") && !"launch_google_search".equals(Settings.System.getString(r, "long_press_power_key"));
    }

    /** Sends one command. Returns null when the daemon is not running. */
    static String ask(Context c, String command, int timeoutMs) {
        String d = prefs(c).getString("d", null);
        if (d == null) return null;
        String[] p = d.split(":");
        try (Socket s = new Socket()) {
            s.connect(new InetSocketAddress("127.0.0.1", Integer.parseInt(p[0])), 500);
            s.setSoTimeout(timeoutMs);
            s.getOutputStream().write((p[1] + "\n" + command + "\n").getBytes(StandardCharsets.UTF_8));
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            InputStream in = s.getInputStream();
            byte[] b = new byte[8192];
            for (int n; (n = in.read(b)) > 0; ) o.write(b, 0, n);
            return o.size() == 0 ? null : o.toString("UTF-8");
        } catch (Exception e) {
            return null;
        }
    }

    /** The path is new after every app update, so a helper left over from the old version does not count. */
    static boolean alive(Context c) { return ("ok " + c.getApplicationInfo().sourceDir).equals(ask(c, "ping", 1500)); }

    /** Blocking. Starts the daemon if needed; returns "ok" or the reason it could not. */
    static String ensure(Context c) { return ensure(c, false); }

    /** Turns wireless debugging off again. With USB debugging off too, this also ends the helper. */
    static void release(Context c) {
        try { Settings.Global.putInt(c.getContentResolver(), "adb_wifi_enabled", 0); } catch (SecurityException ignored) { }
    }

    /** adbd restarts at awkward moments (USB plugged, mode changed), so one failure means little. */
    /** The switches inside Developer options first, the page itself last. The gestures and push need none of them. */
    static void devOff(Context c) {
        ask(c, "stop", 2000);
        for (String k : new String[]{"stay_on_while_plugged_in", "always_finish_activities", "wait_for_debugger", "debug_view_attributes", "force_resizable_activities",
                "adb_wifi_enabled", "adb_enabled", "development_settings_enabled"}) Settings.Global.putInt(c.getContentResolver(), k, 0);
    }

    static synchronized String ensure(Context c, boolean refreshKey) {
        String r = "";
        for (int i = 0; i < 3; i++) {
            if (i > 0) SystemClock.sleep(1000);
            r = ensureOnce(c, refreshKey);
            android.util.Log.i("ToiUuXiaomi", "connect " + r);
            if (r.equals("ok") || r.equals("not set up") || r.equals("no wifi")) break;
        }
        return r;
    }

    /** Android opens its loopback shell port only while the phone is on a Wi-Fi network. */
    private static boolean wifi(Context c) {
        android.net.ConnectivityManager m = c.getSystemService(android.net.ConnectivityManager.class);
        for (android.net.Network n : m.getAllNetworks()) {
            android.net.NetworkCapabilities k = m.getNetworkCapabilities(n);
            // The phone's own hotspot is a Wi-Fi network too, but one without internet capability.
            if (k != null && k.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI)
                    && k.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)) return true;
        }
        return false;
    }

    private static String ensureOnce(Context c, boolean refreshKey) {
        boolean running = alive(c);
        if (running && !refreshKey) return "ok";
        if (!wifi(c)) return knock(c) ? "ok" : "no wifi";
        try {
            Settings.Global.putInt(c.getContentResolver(), "adb_wifi_enabled", 1);
        } catch (SecurityException e) {
            return "not set up";
        }
        int port = findPort();
        if (port <= 0) { release(c); return "no wireless debugging"; }
        try (Adb a = Adb.connect(port, Adb.identity(c), 0)) {
            prefs(c).edit().putLong("used", System.currentTimeMillis()).apply();
            if (!running) a.shell(startCommand(c), 15_000);
        } catch (Exception e) {
            release(c);
            return e.toString();
        }
        for (int i = 0; i < 20; i++) {
            if (alive(c)) return "ok";
            SystemClock.sleep(250);
        }
        return "daemon did not answer";
    }

    /** USB debugging is on, so the script of Daemon.standBy can still be there. */
    static boolean standsBy(Context c) {
        return Settings.Global.getInt(c.getContentResolver(), "adb_enabled", 0) == 1 && prefs(c).contains("d") && !on(c, "deaf");
    }

    /** Puts down a file and waits until the script, which looks every ten seconds, has taken it away. */
    private static boolean taken(Context c, String name) {
        java.io.File dir = c.getExternalFilesDir(null), f = new java.io.File(dir, name);
        try {
            if (dir == null || !f.createNewFile() && !f.exists()) return false;
            for (int i = 0; i < 28 && f.exists(); i++) SystemClock.sleep(500);
            return !f.exists();
        } catch (java.io.IOException e) { return false; } finally { f.delete(); }
    }

    /** The script lives as long as this stays the same: one start of the phone, one version of the app. */
    private static String life(Context c) { return Settings.Global.getInt(c.getContentResolver(), "boot_count", 0) + " " + c.getApplicationInfo().sourceDir; }

    /** Starts the script again after a restart or an update, a matter of seconds, as soon as there is Wi-Fi and also with the screen on. */
    static void settle(Context c) {
        synchronized (KeepJob.class) {
            if (!prefs(c).contains("d") || life(c).equals(prefs(c).getString("waits", "")) || MainActivity.busy() || !wifi(c)
                    || Settings.Global.getInt(c.getContentResolver(), "adb_enabled", 0) != 1) return;
            android.util.Log.i("ToiUuXiaomi", "script started again: " + ensure(c));
            leave(c);
        }
    }

    /** Whether the script still waits. Android ends it with every restart of the phone and of adbd. */
    static boolean hears(Context c) { return standsBy(c) && taken(c, "ping"); }

    /** Starts the helper without Wi-Fi. */
    private static boolean knock(Context c) {
        if (!standsBy(c)) return false;
        boolean up = false;
        if (taken(c, "knock")) for (int i = 0; i < 40 && !(up = alive(c)); i++) SystemClock.sleep(250);
        android.util.Log.i("ToiUuXiaomi", "helper without Wi-Fi: " + up);
        if (!up) prefs(c).edit().putBoolean("deaf", true).commit();
        return up;
    }

    static String startCommand(Context c) {
        return "mkdir -p /data/local/tmp/toiuuxiaomi; CLASSPATH=" + c.getApplicationInfo().sourceDir
                + " setsid nohup app_process /system/bin --nice-name=toiuuxiaomid vn.toiuuxiaomi.Daemon"
                + " >/dev/null 2>&1 </dev/null & sleep 1";
    }

    /**
     * adbd takes a random port. Its network announcement depends on the Wi-Fi router and often gets lost,
     * so look on the phone itself: closed loopback ports refuse at once and a full pass takes about a second.
     */
    static int findPort() {
        for (int p : Pair.open) if (Adb.probe(p)) return p;
        long end = SystemClock.elapsedRealtime() + 8000;
        while (SystemClock.elapsedRealtime() < end) {
            SystemClock.sleep(300);
            int p = scan(Adb::probe);
            if (p > 0) return p;
        }
        return 0;
    }

    /** The first open loopback port that passes the test. */
    static int scan(java.util.function.IntPredicate test) {
        java.util.concurrent.atomic.AtomicInteger next = new java.util.concurrent.atomic.AtomicInteger(30000), hit = new java.util.concurrent.atomic.AtomicInteger();
        Thread[] ts = new Thread[8];
        for (int i = 0; i < ts.length; i++) {
            ts[i] = new Thread(() -> {
                for (int from; hit.get() == 0 && (from = next.getAndAdd(64)) < 65536; )
                    for (int p = from; p < from + 64 && p < 65536 && hit.get() == 0; p++) {
                        try (Socket s = new Socket()) { s.connect(new InetSocketAddress(Adb.HOST, p), 200); } catch (Exception e) { continue; }
                        if (test.test(p)) hit.set(p);
                    }
            });
            ts[i].start();
        }
        for (Thread t : ts) try { t.join(); } catch (InterruptedException e) { return 0; }
        return hit.get();
    }
}
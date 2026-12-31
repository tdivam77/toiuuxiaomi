package vn.toiuuxiaomi;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.projection.MediaProjectionConfig;
import android.media.projection.MediaProjectionManager;
import android.net.Uri;
import android.provider.Settings;

/**
 * Set-up on the phone alone, always one next step: running in the background, Developer options, pairing. The app reads the pairing code from the screen
 * by itself (Eye). An accessibility service could do that too, but Play Protect refuses to install downloaded apps that have one.
 */
final class Setup {
    private Setup() { }

    static final int EYE = 7;
    private static boolean byHand, asked;

    static boolean granted(Context c) { return c.checkSelfPermission("android.permission.WRITE_SECURE_SETTINGS") == PackageManager.PERMISSION_GRANTED; }

    private static boolean dev(Context c) { return Settings.Global.getInt(c.getContentResolver(), "development_settings_enabled", 0) == 1; }

    /** Asked twice at most, because set-up also works without it: pairing then gives the right. */
    private static boolean background(Context c) {
        return c.getSystemService(android.os.PowerManager.class).isIgnoringBatteryOptimizations(c.getPackageName()) || Link.prefs(c).getInt("bgAsked", 0) > 1;
    }

    private static boolean paired(Context c) { return Link.prefs(c).getBoolean("paired", false); }

    /** What to do next, in words. Wi-Fi has been checked before. */
    static int step(Context c) {
        return !background(c) ? R.string.setup_bg : !dev(c) ? R.string.setup_dev : paired(c) ? R.string.setup_secure
                : byHand && !notes(c) ? R.string.setup_draw : R.string.setup_pair;
    }

    private static boolean notes(Context c) { return c.getSystemService(android.app.NotificationManager.class).areNotificationsEnabled(); }

    /** The first question comes without a tap. */
    static void first(Activity a) { if (step(a) == R.string.setup_bg && Link.prefs(a).getInt("bgAsked", 0) == 0) next(a); }

    static void next(Activity a) {
        int s = step(a);
        if (s == R.string.setup_bg) {
            Link.prefs(a).edit().putInt("bgAsked", Link.prefs(a).getInt("bgAsked", 0) + 1).commit();
            open(a, new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + a.getPackageName())));
        } else if (s == R.string.setup_dev) open(a, new Intent(Settings.ACTION_DEVICE_INFO_SETTINGS));
        else if (s == R.string.setup_draw) {
            // Android asks twice at most; after that only the settings page helps.
            if (!asked || a.shouldShowRequestPermissionRationale("android.permission.POST_NOTIFICATIONS")) a.requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, EYE);
            else open(a, new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, a.getPackageName()));
            asked = true;
        }
        else if (s == R.string.setup_secure) developer(a, "adb_secure");
        else if (byHand) {
            Typed.ask(a, R.string.setup_type);
            developer(a, "toggle_adb_wireless");
        } else if (Eye.running) developer(a, "toggle_adb_wireless");
        else {
            MediaProjectionManager m = a.getSystemService(MediaProjectionManager.class);
            // Since Android 14 the phone would otherwise offer to share one app only.
            a.startActivityForResult(android.os.Build.VERSION.SDK_INT >= 34 ? m.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay())
                    : m.createScreenCaptureIntent(), EYE);
        }
    }

    /** The answer to the question about the screen. Whoever says no can type the digits. */
    static void answered(Activity a, int result, Intent data) {
        if (result == Activity.RESULT_OK && data != null) {
            Eye.start(a, result, data);
            developer(a, "toggle_adb_wireless");
        } else new android.app.AlertDialog.Builder(a).setTitle(R.string.setup_manual).setMessage(R.string.setup_draw).setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.setup_go, (d, w) -> { byHand = true; next(a); }).show();
    }

    private static void open(Activity a, Intent i) {
        try { a.startActivity(i); } catch (android.content.ActivityNotFoundException | SecurityException e) { android.util.Log.i("ToiUuXiaomi", "set up, page " + e); }
    }

    /** The extra scrolls to the row. */
    private static void developer(Activity a, String row) {
        open(a, new Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS).putExtra(":settings:fragment_args_key", row));
    }

    /** Pairs and goes on with grant(). Returns the text to show. */
    static int finish(Context c, String code) {
        try {
            int r = Pair.pair(code, Adb.identity(c));
            if (r != Pair.OK) return r == Pair.WRONG_CODE ? R.string.setup_wrong : R.string.setup_none;
        } catch (Exception e) {
            android.util.Log.i("ToiUuXiaomi", "set up " + e);
            return R.string.setup_none;
        }
        Link.prefs(c).edit().putBoolean("paired", true).commit();
        new android.os.Handler(c.getMainLooper()).post(() -> android.widget.Toast.makeText(c.getApplicationContext(), R.string.setup_pairing, android.widget.Toast.LENGTH_LONG).show());
        return grant(c);
    }

    /** Paired before, but the right was refused then: tries again when the user comes back. */
    static boolean again(Context c) { return paired(c) && !granted(c) && grant(c) == R.string.done; }

    /** Takes the rights that setup.ps1 would give, and turns the features on. */
    private static int grant(Context c) {
        String p = c.getPackageName();
        int port = Link.findPort();
        if (port <= 0) return R.string.setup_secure;
        StringBuilder s = new StringBuilder("pm grant " + p + " android.permission.WRITE_SECURE_SETTINGS; dumpsys deviceidle whitelist +" + p);
        for (String op : new String[]{"10008", "10017", "10021", "10022", "10053", "RUN_ANY_IN_BACKGROUND", "SYSTEM_ALERT_WINDOW"})
            s.append("; cmd appops set ").append(p).append(' ').append(op).append(" allow");
        try (Adb a = Adb.connect(port, Adb.identity(c), 0)) {
            android.util.Log.i("ToiUuXiaomi", "set up: " + a.shell(s.toString(), 20_000).trim());
        } catch (Exception e) {
            android.util.Log.i("ToiUuXiaomi", "set up " + e);
            // The key was removed from the phone's list.
            Link.prefs(c).edit().remove("paired").commit();
            return R.string.setup_none;
        }
        // HyperOS lets the shell give this right only with "USB debugging (Security settings)" on.
        if (!granted(c)) return R.string.setup_secure;
        for (String k : new String[]{"nav", "power", "fcm"}) Link.set(c, k, true);
        // The app does the slow rest in front of the user.
        Link.prefs(c).edit().putBoolean("fresh", true).commit();
        return R.string.done;
    }
}

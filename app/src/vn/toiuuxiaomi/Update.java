package vn.toiuuxiaomi;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Compares this app with the one on GitHub. It only offers the newer one; downloading and installing stay with the user. */
final class Update {
    private static final String REPO = "https://github.com/tdivam77/toiuuxiaomi", MANIFEST = "https://raw.githubusercontent.com/tdivam77/toiuuxiaomi/main/app/AndroidManifest.xml";
    static final Intent GET = new Intent(Intent.ACTION_VIEW, Uri.parse(REPO + "/raw/main/ToiUuXiaomi.apk"));

    private Update() { }

    static String mine(Context c) {
        try { return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName; } catch (Exception e) { return ""; }
    }

    /** Blocking. The newer version, "" when this one is the newest, null without an answer. */
    static String newer(Context c) {
        try {
            java.net.HttpURLConnection u = (java.net.HttpURLConnection) new java.net.URL(MANIFEST).openConnection();
            u.setConnectTimeout(8000);
            u.setReadTimeout(8000);
            if (u.getResponseCode() != 200) return null;
            String s = new String(u.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            Matcher code = Pattern.compile("versionCode=\"(\\d+)\"").matcher(s), name = Pattern.compile("versionName=\"([^\"]+)\"").matcher(s);
            if (!code.find() || !name.find()) return null;
            return Long.parseLong(code.group(1)) > c.getPackageManager().getPackageInfo(c.getPackageName(), 0).getLongVersionCode() ? name.group(1) : "";
        } catch (Exception e) {
            return null;
        }
    }

    /** Blocking, at most once a day. Tells about each version only once. */
    static void daily(Context c) {
        long now = System.currentTimeMillis();
        if (now - Link.prefs(c).getLong("updateAt", 0) < 86_400_000L) return;
        String v = newer(c);
        if (v == null) return;
        Link.prefs(c).edit().putLong("updateAt", now).commit();
        if (v.isEmpty() || v.equals(Link.prefs(c).getString("updateTold", ""))) return;
        Link.prefs(c).edit().putString("updateTold", v).commit();
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("update", c.getString(R.string.update), NotificationManager.IMPORTANCE_DEFAULT));
        nm.notify(4, new Notification.Builder(c, "update").setSmallIcon(R.drawable.ic_bolt).setAutoCancel(true)
                .setContentTitle(c.getString(R.string.update_new, v)).setContentText(c.getString(R.string.update_get))
                .setContentIntent(PendingIntent.getActivity(c, 5, GET, PendingIntent.FLAG_IMMUTABLE)).build());
    }
}

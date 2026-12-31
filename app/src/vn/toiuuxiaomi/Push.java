package vn.toiuuxiaomi;

import android.app.AlarmManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.database.ContentObserver;
import android.net.ConnectivityManager;
import android.net.Network;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;

/**
 * Keeps Google's push connection alive. HyperOS may drop Play services from its "do not freeze" list,
 * and a connection that died silently is noticed only at the next heartbeat, up to half an hour later.
 */
final class Push {
    private static final long DAY = 4 * 60_000L, NIGHT = 15 * 60_000L;
    private final Context c;
    private final Handler h = new Handler(Looper.getMainLooper());
    private long last;

    Push(Context c) { this.c = c; }

    private final AlarmManager.OnAlarmListener alarm = this::tick;
    private final ContentObserver list = new ContentObserver(h) {
        @Override public void onChange(boolean self) { repairIfDark(); }
    };
    private final BroadcastReceiver screen = new BroadcastReceiver() {
        @Override public void onReceive(Context x, Intent i) {
            if (Intent.ACTION_SCREEN_ON.equals(i.getAction())) { used(); ping(60_000); }
            else h.postDelayed(Push.this::repairIfDark, 5000);
        }
    };
    private final ConnectivityManager.NetworkCallback net = new ConnectivityManager.NetworkCallback() {
        @Override public void onAvailable(Network n) { h.postDelayed(() -> ping(10_000), 3000); }
    };

    void start() {
        c.getContentResolver().registerContentObserver(Settings.System.getUriFor("MILLET_NO_RESTRICT_APP"), false, list);
        IntentFilter f = new IntentFilter(Intent.ACTION_SCREEN_ON);
        f.addAction(Intent.ACTION_SCREEN_OFF);
        c.registerReceiver(screen, f);
        c.getSystemService(ConnectivityManager.class).registerDefaultNetworkCallback(net);
        tick();
    }

    void stop() {
        c.getContentResolver().unregisterContentObserver(list);
        c.unregisterReceiver(screen);
        c.getSystemService(ConnectivityManager.class).unregisterNetworkCallback(net);
        c.getSystemService(AlarmManager.class).cancel(alarm);
    }

    private void tick() {
        ping(60_000);
        // A screen that stays on for hours is only switched on once.
        if (c.getSystemService(android.os.PowerManager.class).isInteractive()) used();
        if (Link.gone(c)) new Thread(() -> Link.putBack(c)).start();
        long every = quiet() ? NIGHT : DAY;
        // A window lets Android line this up with other wake-ups instead of waking the phone just for us.
        c.getSystemService(AlarmManager.class).setWindow(AlarmManager.ELAPSED_REALTIME_WAKEUP,
                SystemClock.elapsedRealtime() + every, every / 3, "push", alarm, h);
    }

    /** For every hour of the day: on which of the last days the phone was picked up in it, one bit per day, today the lowest. */
    private void used() {
        java.time.LocalDateTime t = java.time.LocalDateTime.now();
        android.content.SharedPreferences p = Link.prefs(c);
        int day = (int) t.toLocalDate().toEpochDay(), was = p.getInt("hour" + t.getHour(), 0), last = p.getInt("day" + t.getHour(), day);
        if ((was & 1) == 1 && last == day) return;
        p.edit().putInt("hour" + t.getHour(), aged(was, day - last) | 1).putInt("day" + t.getHour(), day)
                .putInt("learning", p.getInt("learning", day)).apply();
    }

    private boolean quiet() {
        java.time.LocalDateTime t = java.time.LocalDateTime.now();
        android.content.SharedPreferences p = Link.prefs(c);
        int day = (int) t.toLocalDate().toEpochDay();
        return rare(aged(p.getInt("hour" + t.getHour(), 0), day - p.getInt("day" + t.getHour(), day)), day - p.getInt("learning", day));
    }

    static int aged(int days, int by) { return by < 0 || by > 6 ? 0 : days << by & 0x7f; }

    /** Never used in this hour, or only once in a week, so that a single bad night does not undo the habit. Needs three days first. */
    static boolean rare(int days, int known) { return known >= 3 && Integer.bitCount(days) <= (known >= 6 ? 1 : 0); }

    private void ping(long minGap) {
        long now = SystemClock.elapsedRealtime();
        if (last != 0 && now - last < minGap) return;
        last = now;
        for (String a : new String[]{"GTALK_HEARTBEAT", "MCS_HEARTBEAT"})
            c.sendBroadcast(new Intent("com.google.android.intent.action." + a).setPackage("com.google.android.gms"));
    }

    /** The repair needs wireless debugging for a few seconds, so wait until the screen is off. */
    private void repairIfDark() {
        if (c.getSystemService(android.os.PowerManager.class).isInteractive()) return;
        new Thread(() -> KeepJob.repair(c, false)).start();
    }
}
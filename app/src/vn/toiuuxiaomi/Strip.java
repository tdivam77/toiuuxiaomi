package vn.toiuuxiaomi;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.PixelFormat;
import android.os.IBinder;
import android.provider.Settings;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;

/**
 * An invisible strip over the gesture line. It sleeps until touched, needs no ADB, and the launcher
 * still sees every swipe first because its own gesture monitor sits above all app windows.
 */
public final class Strip extends Service {
    private View view;
    private Push push;
    private final android.content.BroadcastReceiver updated = new android.content.BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            if (Link.outdated(c)) new Thread(() -> KeepJob.repair(getApplicationContext(), false)).start();
        }
    };
    /** HyperOS never delivers ACTION_PACKAGE_ADDED to downloaded apps; this callback does come. */
    private final android.content.pm.LauncherApps.Callback added = new android.content.pm.LauncherApps.Callback() {
        @Override public void onPackageAdded(String pkg, android.os.UserHandle user) {
            if (user.equals(android.os.Process.myUserHandle())) new Thread(() -> Home.added(getApplicationContext(), pkg)).start();
        }
        @Override public void onPackageRemoved(String pkg, android.os.UserHandle user) { }
        @Override public void onPackageChanged(String pkg, android.os.UserHandle user) { }
        @Override public void onPackagesAvailable(String[] pkgs, android.os.UserHandle user, boolean replacing) { }
        @Override public void onPackagesUnavailable(String[] pkgs, android.os.UserHandle user, boolean replacing) { }
    };

    private final android.os.Handler main = new android.os.Handler(android.os.Looper.getMainLooper());
    private int repairs;
    private final Runnable assist = () -> { if (repairs++ < 50) Link.assist(this); };
    /** Waits a moment and has a limit, so that it can never race with the system for long. */
    private final android.database.ContentObserver changed = new android.database.ContentObserver(main) {
        @Override public void onChange(boolean self) { main.removeCallbacks(assist); main.postDelayed(assist, 1500); }
    };

    /** Every theme change ends in a configuration change; look when the files have settled. */
    private final Runnable pack = () -> new Thread(() -> Link.putBack(getApplicationContext())).start();

    /** HyperOS has emptied the theme folder. Another theme of the user's needs longer until its files are there, see pack. */
    private final Runnable emptied = () -> { if (Link.gone(this) && !Theme.otherThemeActive()) pack.run(); };

    private final Runnable settle = () -> new Thread(() -> Link.settle(getApplicationContext())).start();

    private final android.content.BroadcastReceiver dark = new android.content.BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { settle.run(); if (Link.gone(c)) pack.run(); }
    };

    /** The pack can only go back over Wi-Fi, and a weak one is often away just when HyperOS checks. */
    private final android.net.ConnectivityManager.NetworkCallback wifi = new android.net.ConnectivityManager.NetworkCallback() {
        @Override public void onAvailable(android.net.Network n) {
            // Comes at once when Wi-Fi was there before this service, so also after every start of the phone.
            main.removeCallbacks(settle);
            main.postDelayed(settle, 5000);
            if (Link.gone(Strip.this)) main.postDelayed(pack, 2000);
        }
    };

    static void sync(Context c) {
        Intent i = new Intent(c, Strip.class);
        if (Link.on(c, "nav") || Link.on(c, "power") || Link.on(c, "fcm")) c.startForegroundService(i);
        else c.stopService(i);
    }

    @Override public void onCreate() {
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("strip", getString(R.string.nav), NotificationManager.IMPORTANCE_MIN));
        startForeground(1, new Notification.Builder(this, "strip").setSmallIcon(R.drawable.ic_bolt)
                .setContentTitle(getString(R.string.nav)).setContentText(getString(R.string.lens)).build());
        android.content.IntentFilter f = new android.content.IntentFilter(Intent.ACTION_PACKAGE_REPLACED);
        f.addDataScheme("package");
        registerReceiver(updated, f);
        registerReceiver(dark, new android.content.IntentFilter(Intent.ACTION_SCREEN_OFF));
        getSystemService(android.net.ConnectivityManager.class).registerNetworkCallback(new android.net.NetworkRequest.Builder()
                .addTransportType(android.net.NetworkCapabilities.TRANSPORT_WIFI).build(), wifi);
        getSystemService(android.content.pm.LauncherApps.class).registerCallback(added);
        for (String k : new String[]{"assistant", "voice_interaction_service"})
            getContentResolver().registerContentObserver(Settings.Secure.getUriFor(k), false, changed);
    }

    private void add() {
        WindowManager wm = getSystemService(WindowManager.class);
        if (view != null) wm.removeView(view);
        view = null;
        if (!Link.on(this, "nav") || !Settings.canDrawOverlays(this)) return;
        Line line = new Line(this);
        view = line;
        float slop = ViewConfiguration.get(this).getScaledTouchSlop();
        float[] at = new float[2];
        long[] tap = new long[1];
        Runnable hold = () -> {
            line.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            new Thread(() -> Lens.open(this)).start();
        };
        view.setOnTouchListener((v, e) -> {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    at[0] = e.getRawX();
                    at[1] = e.getRawY();
                    v.postDelayed(hold, 450);
                    line.glow(true);
                    break;
                case MotionEvent.ACTION_MOVE:
                    if (Math.hypot(e.getRawX() - at[0], e.getRawY() - at[1]) > slop) { v.removeCallbacks(hold); line.glow(false); }
                    break;
                default:
                    v.removeCallbacks(hold);
                    line.glow(false);
                    // Inside apps HyperOS keeps a hold on the line for itself and passes on only single taps, 0.3 s late.
                    // Two quick ones never arrive, so the line lights up to show when the second one counts.
                    if (e.getActionMasked() != MotionEvent.ACTION_UP || e.getEventTime() - e.getDownTime() > 250) break;
                    boolean twice = e.getEventTime() - tap[0] < 1500;
                    tap[0] = twice ? 0 : e.getEventTime();
                    if (twice) { hold.run(); break; }
                    line.glow(true);
                    v.postDelayed(() -> line.glow(false), 1200);
            }
            return true;
        });
        android.graphics.Rect s = wm.getMaximumWindowMetrics().getBounds();
        float d = getResources().getDisplayMetrics().density;
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(Math.min(s.width(), s.height()) * 2 / 5, Math.round(16 * d),
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT);
        p.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        p.setFitInsetsTypes(0);
        p.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        p.setTitle("ToiUuXiaomi strip");
        wm.addView(view, p);
    }

    @Override public void onConfigurationChanged(Configuration c) {
        add();
        main.removeCallbacks(pack);
        main.postDelayed(pack, 40_000);
        main.removeCallbacks(emptied);
        main.postDelayed(emptied, 15_000);
    }
    @Override public int onStartCommand(Intent i, int f, int id) {
        if (i != null && "skip".equals(i.getAction())) { Home.answered(this); return START_STICKY; }
        add();
        Link.assist(this);
        boolean fcm = Link.on(this, "fcm");
        if (fcm && push == null) { push = new Push(this); push.start(); }
        if (!fcm && push != null) { push.stop(); push = null; }
        return START_STICKY;
    }
    @Override public IBinder onBind(Intent i) { return null; }

    @Override public void onDestroy() {
        if (view != null) getSystemService(WindowManager.class).removeView(view);
        view = null;
        if (push != null) push.stop();
        unregisterReceiver(updated);
        unregisterReceiver(dark);
        getSystemService(android.net.ConnectivityManager.class).unregisterNetworkCallback(wifi);
        getSystemService(android.content.pm.LauncherApps.class).unregisterCallback(added);
        getContentResolver().unregisterContentObserver(changed);
        main.removeCallbacks(assist);
        main.removeCallbacks(pack);
        main.removeCallbacks(emptied);
        main.removeCallbacks(settle);
    }

    /** Lights up over the system's line while a finger holds it. At rest it draws nothing and costs nothing. */
    private static final class Line extends View {
        private final android.graphics.Paint paint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final float d = getResources().getDisplayMetrics().density;
        private boolean lit;

        Line(Context c) { super(c); setAlpha(0); }

        void glow(boolean on) {
            if (on == lit) return;
            lit = on;
            animate().alpha(on ? 1 : 0).setDuration(on ? 400 : 200).start();
        }

        @Override protected void onDraw(android.graphics.Canvas g) {
            float y = getHeight() - 10 * d, w = getWidth() * 0.4f, m = getWidth() / 2f;
            paint.setColor(0x664C8DFF);
            g.drawRoundRect(m - w - 3 * d, y - 5 * d, m + w + 3 * d, y + 5 * d, 5 * d, 5 * d, paint);
            paint.setColor(0xFFFFFFFF);
            g.drawRoundRect(m - w, y - 2.5f * d, m + w, y + 2.5f * d, 3 * d, 3 * d, paint);
        }
    }
}

package vn.toiuuxiaomi;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.widget.Toast;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;

/**
 * Looks at the screen during set-up, only for the six digits of the pairing code. Pictures stay in memory for one look, nothing is kept or sent,
 * and it ends as soon as the phone is paired, after five minutes, or when the user stops the sharing.
 */
public final class Eye extends Service {
    private HandlerThread thread;
    private Handler h;
    private MediaProjection projection;
    private VirtualDisplay display;
    private ImageReader reader;
    private List<Digits.Shape> samples;
    private byte[] grey;
    static volatile boolean running;
    private String seen, wrong = "";
    private long next;

    static void start(Context c, int result, Intent data) {
        c.startForegroundService(new Intent(c, Eye.class).putExtra("result", result).putExtra("data", data));
    }

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public int onStartCommand(Intent i, int flags, int id) {
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("setup", getString(R.string.setup_title), NotificationManager.IMPORTANCE_LOW));
        startForeground(3, new Notification.Builder(this, "setup").setSmallIcon(R.drawable.ic_bolt).setContentTitle(getString(R.string.setup_watch)).build(),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
        Intent data = i == null ? null : i.getParcelableExtra("data", Intent.class);
        if (data == null || projection != null) { if (projection == null) stopSelf(); return START_NOT_STICKY; }
        running = true;
        thread = new HandlerThread("eye");
        thread.start();
        h = new Handler(thread.getLooper());
        projection = getSystemService(MediaProjectionManager.class).getMediaProjection(i.getIntExtra("result", 0), data);
        projection.registerCallback(new MediaProjection.Callback() {
            @Override public void onStop() { stopSelf(); }
        }, h);
        android.graphics.Rect s = getSystemService(android.view.WindowManager.class).getMaximumWindowMetrics().getBounds();
        reader = ImageReader.newInstance(s.width(), s.height(), PixelFormat.RGBA_8888, 2);
        display = projection.createVirtualDisplay("ToiUuXiaomi code", s.width(), s.height(), getResources().getConfiguration().densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, reader.getSurface(), null, h);
        h.post(() -> { samples = samples(this); look(); });
        h.postDelayed(this::stopSelf, 300_000);
        return START_NOT_STICKY;
    }

    @Override public void onDestroy() {
        running = false;
        if (display != null) display.release();
        if (projection != null) projection.stop();
        if (thread != null) thread.quitSafely();
        if (reader != null) reader.close();
        super.onDestroy();
    }

    /** A still page sends one picture only, so what was read last counts until a newer one comes. */
    private void look() {
        if (!running) return;
        h.postDelayed(this::look, 120);
        try (Image m = reader.acquireLatestImage()) {
            long t = android.os.SystemClock.elapsedRealtime();
            String was = seen;
            if (m != null) seen = read(m);
            if (seen != null && !seen.equals(was)) android.util.Log.i("ToiUuXiaomi", "six digits read in " + (android.os.SystemClock.elapsedRealtime() - t) + " ms");
        } catch (IllegalStateException e) {
            android.util.Log.i("ToiUuXiaomi", "eye " + e);
        }
        if (seen == null || seen.equals(wrong) || android.os.SystemClock.elapsedRealtime() < next) return;
        int r = Setup.finish(this, seen);
        next = android.os.SystemClock.elapsedRealtime() + 3000;
        // Six digits that were something else, or the phone is not ready yet.
        if (r == R.string.setup_none) return;
        say(r);
        if (r == R.string.setup_wrong) { wrong = seen; return; }
        startActivity(new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP));
        stopSelf();
    }
    private void say(int text) { new Handler(getMainLooper()).post(() -> Toast.makeText(getApplicationContext(), text, Toast.LENGTH_LONG).show()); }

    private String read(Image m) {
        Image.Plane p = m.getPlanes()[0];
        ByteBuffer b = p.getBuffer();
        int w = m.getWidth(), t = m.getHeight(), row = p.getRowStride(), px = p.getPixelStride();
        if (grey == null) grey = new byte[w * t];
        byte[] line = new byte[row];
        for (int y = 0; y < t; y++) {
            b.position(y * row);
            b.get(line, 0, Math.min(row, b.remaining()));
            for (int x = 0; x < w; x++) grey[y * w + x] = (byte) (((line[x * px] & 0xff) * 77 + (line[x * px + 1] & 0xff) * 150 + (line[x * px + 2] & 0xff) * 29) >> 8);
        }
        return Digits.find(grey, w, t, samples);
    }

    /** The digits in every font the page may be drawn with. */
    static List<Digits.Shape> samples(Context c) {
        List<Typeface> faces = new ArrayList<>(java.util.Arrays.asList(Typeface.DEFAULT, Typeface.DEFAULT_BOLD, Typeface.create("sans-serif-medium", Typeface.NORMAL),
                Typeface.create("sans-serif-light", Typeface.NORMAL), Typeface.MONOSPACE));
        for (String f : new String[]{"MiSansVF.ttf", "Roboto-Regular.ttf"}) for (int weight = 300; weight <= 700; weight += 100) try {
            faces.add(new Typeface.Builder("/system/fonts/" + f).setFontVariationSettings("'wght' " + weight).build());
        } catch (RuntimeException ignored) { }
        List<Digits.Shape> l = new ArrayList<>();
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setTextSize(120);
        Bitmap b = Bitmap.createBitmap(288, 288, Bitmap.Config.ARGB_8888);
        Canvas k = new Canvas(b);
        int[] rgb = new int[288 * 288];
        byte[] g = new byte[rgb.length];
        for (Typeface f : faces) {
            if (f == null) continue;
            p.setTypeface(f);
            for (char d = '0'; d <= '9'; d++) {
                k.drawColor(Color.WHITE);
                k.drawText(String.valueOf(d), 100, 180, p);
                b.getPixels(rgb, 0, 288, 0, 0, 288, 288);
                for (int i = 0; i < rgb.length; i++) g[i] = (byte) (rgb[i] & 0xff);
                Digits.Shape s = Digits.sample(g, 288, 288, d);
                if (s != null) l.add(s);
            }
        }
        return l;
    }
}

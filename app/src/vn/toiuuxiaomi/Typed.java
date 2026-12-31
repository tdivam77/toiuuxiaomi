package vn.toiuuxiaomi;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.RemoteInput;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * The pairing code typed into a notification, for whoever does not want to share the screen. The shade is the only place for it:
 * the page closes its code when it is left, and HyperOS hides the windows of other apps over Settings.
 */
public final class Typed extends BroadcastReceiver {
    private static final int ID = 4;

    static void ask(Context c, int say) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("code", c.getString(R.string.setup_manual), NotificationManager.IMPORTANCE_HIGH));
        PendingIntent p = PendingIntent.getBroadcast(c, ID, new Intent(c, Typed.class), PendingIntent.FLAG_MUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        nm.notify(ID, new Notification.Builder(c, "code").setSmallIcon(R.drawable.ic_bolt).setContentTitle(c.getString(R.string.setup_manual)).setContentText(c.getString(say))
                .setStyle(new Notification.BigTextStyle().bigText(c.getString(say))).setOnlyAlertOnce(true)
                .addAction(new Notification.Action.Builder(null, c.getString(R.string.setup_manual), p)
                        .addRemoteInput(new RemoteInput.Builder("code").setLabel("123456").build()).build()).build());
    }

    @Override public void onReceive(Context c, Intent i) {
        android.os.Bundle b = RemoteInput.getResultsFromIntent(i);
        CharSequence s = b == null ? null : b.getCharSequence("code");
        String code = s == null ? "" : s.toString().replaceAll("\\D", "");
        if (code.length() != 6) { ask(c, R.string.setup_type); return; }
        PendingResult r = goAsync();
        new Thread(() -> {
            try {
                int say = Setup.finish(c, code);
                if (say != R.string.done) { ask(c, say); return; }
                c.getSystemService(NotificationManager.class).cancel(ID);
                c.startActivity(new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP));
            } finally { r.finish(); }
        }).start();
    }
}

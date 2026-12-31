package vn.toiuuxiaomi;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public final class Boot extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        // Notifications do not outlive a restart or an update, so say it again if it is still true.
        Link.prefs(c).edit().remove("told").remove("againAt").commit();
        KeepJob.schedule(c);
        Strip.sync(c);
    }
}
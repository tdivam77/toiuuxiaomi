package vn.toiuuxiaomi;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;

/** One short check when Wi-Fi is up. Replaces an always-on foreground service. */
public final class KeepJob extends JobService {
    static void schedule(Context c) {
        JobScheduler js = c.getSystemService(JobScheduler.class);
        ComponentName me = new ComponentName(c, KeepJob.class);
        NetworkRequest wifi = new NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .removeCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED).build();
        js.schedule(new JobInfo.Builder(1, me).setRequiredNetwork(wifi).setPersisted(true)
                .setBackoffCriteria(30_000, JobInfo.BACKOFF_POLICY_LINEAR).build());
        js.schedule(new JobInfo.Builder(2, me).setRequiredNetwork(wifi).setPersisted(true)
                .setPeriodic(60 * 60_000L).build());
    }

    /** Call only while the screen is off, so that no app sees ADB switched on. Mixed-up texts after an update cannot wait for that. */
    static synchronized void repair(Context c, boolean refreshKey) {
        // adbd forgets keys that stay unused for a week.
        boolean stale = refreshKey && System.currentTimeMillis() - Link.prefs(c).getLong("used", 0) > 3 * 86_400_000L;
        // After a restart nobody waits in the shell for the time without Wi-Fi.
        boolean alone = refreshKey && android.provider.Settings.Global.getInt(c.getContentResolver(), "adb_enabled", 0) == 1 && !Link.hears(c), drifted = Link.drifted(c);
        if (!drifted && !stale && !alone) return;
        if (stale) Link.ensure(c, true);
        if (drifted || stale) Link.repair(c); else Link.ensure(c);
        Link.ask(c, "stop", 3000);
        Link.release(c);
    }

    @Override public boolean onStartJob(JobParameters p) {
        new Thread(() -> {
            Strip.sync(this);
            Link.putBack(this);
            Update.daily(this);
            if (!getSystemService(android.os.PowerManager.class).isInteractive() || Link.outdated(this)) repair(this, true);
            jobFinished(p, false);
        }).start();
        return true;
    }

    @Override public boolean onStopJob(JobParameters p) { return true; }
}
package vn.toiuuxiaomi;

import android.content.Context;
import android.os.Bundle;
import android.os.IBinder;
import android.os.Parcel;
import android.os.SystemClock;
import android.util.Log;

/** Opens Google's Circle to Search (Lens) over the current screen, from the app's own process. */
final class Lens {
    private static final String API = "com.android.internal.app.IVoiceInteractionManagerService";

    private Lens() { }

    /** The call number differs between ROM versions. The shell process looks it up; the app only stores it. */
    static int code() throws Exception {
        java.lang.reflect.Field f = Class.forName(API + "$Stub").getDeclaredField("TRANSACTION_showSessionFromSession");
        f.setAccessible(true);
        return f.getInt(null);
    }

    static boolean open(Context c) {
        int code = Link.prefs(c).getInt("lens", 0);
        if (code == 0) return false;
        Parcel d = Parcel.obtain(), r = Parcel.obtain();
        try {
            IBinder b = (IBinder) Class.forName("android.os.ServiceManager")
                    .getMethod("getService", String.class).invoke(null, "voiceinteraction");
            Bundle x = new Bundle();
            x.putLong("invocation_time_ms", SystemClock.elapsedRealtime());
            x.putInt("omni.entry_point", 1);
            d.writeInterfaceToken(API);
            d.writeStrongBinder(null);
            d.writeInt(1);
            x.writeToParcel(d, 0);
            d.writeInt(7);
            d.writeString(null);
            b.transact(code, d, r, 0);
            r.readException();
            return r.readInt() != 0;
        } catch (Throwable e) {
            Log.w("ToiUuXiaomi", "lens " + e);
            return false;
        } finally {
            d.recycle();
            r.recycle();
        }
    }
}
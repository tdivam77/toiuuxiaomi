package vn.toiuuxiaomi;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;
import android.os.Binder;
import android.os.Bundle;

/** Receives the daemon's loopback port and one-time token. Only the shell uid may call it. */
public final class Bridge extends ContentProvider {
    @Override public Bundle call(String method, String arg, Bundle extras) {
        if (Binder.getCallingUid() != 2000) throw new SecurityException("shell only");
        Bundle b = new Bundle();
        if ("hello".equals(method) && arg != null) Link.save(getContext(), arg);
        if ("packed".equals(method)) Link.prefs(getContext()).edit().putString("packed", Link.versions(getContext()))
                .putLong("packSize", Link.packSize()).commit();
        if ("wallpaper".equals(method) && arg != null) {
            try (java.io.InputStream i = new java.io.FileInputStream(arg.substring(2))) {
                getContext().getSystemService(android.app.WallpaperManager.class).setStream(i, null, true, arg.charAt(0) - '0');
                b.putString("result", "ok");
            } catch (Exception e) {
                b.putString("result", e.toString());
            }
        }
        // One-time set-up from a PC: makes the phone ask whether to always allow this app's key.
        if ("authorize".equals(method) && arg != null) {
            try (Adb a = Adb.connect(Integer.parseInt(arg), Adb.identity(getContext()), 90_000)) {
                b.putString("result", a.shell("echo ok", 5000).trim());
            } catch (Exception e) {
                b.putString("result", e.toString());
            }
        }
        if ("set".equals(method) && arg != null) for (String p : arg.split(" ")) Link.set(getContext(), p.split("=")[0], p.endsWith("=1"));
        if ("ensure".equals(method)) b.putString("result", Link.ensure(getContext()));
        if ("repair".equals(method)) b.putString("result", Link.repair(getContext()));
        return b;
    }

    @Override public boolean onCreate() { return true; }
    @Override public Cursor query(Uri u, String[] p, String s, String[] a, String o) { return null; }
    @Override public String getType(Uri u) { return null; }
    @Override public Uri insert(Uri u, ContentValues v) { return null; }
    @Override public int delete(Uri u, String s, String[] a) { return 0; }
    @Override public int update(Uri u, ContentValues v, String s, String[] a) { return 0; }
}
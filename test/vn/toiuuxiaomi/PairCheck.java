package vn.toiuuxiaomi;

import java.io.File;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Run by the shell on a phone with Wi-Fi: opens a pairing without touching the screen, pairs as the app would, connects, and removes the key again.
 * "list" only shows the keys the phone accepts, "forget PIECE..." removes those shown with these pieces.
 */
public final class PairCheck {
    private static Object call(Object o, String name, Object... a) throws Exception {
        for (Method m : o.getClass().getMethods()) if (m.getName().equals(name) && m.getParameterCount() == a.length) try { return m.invoke(o, a); }
        catch (InvocationTargetException e) { throw (Exception) e.getCause(); }
        throw new NoSuchMethodException(name);
    }

    /** Fingerprints with this name, or all of them; Android has changed the type of this list between versions. */
    private static List<String> keys(Object adb, String only, boolean print) throws Exception {
        List<String> l = new ArrayList<>();
        Object r = call(adb, "getPairedDevices");
        if (r instanceof java.util.Map) r = new ArrayList<Object>(((java.util.Map<?, ?>) r).entrySet());
        for (Object o : r instanceof Object[] ? Arrays.asList((Object[]) r) : (List<?>) r) {
            boolean e = o instanceof java.util.Map.Entry;
            String fp = e ? ((java.util.Map.Entry<?, ?>) o).getKey().toString() : o.getClass().getField("keyFingerprint").get(o).toString();
            Object d = e ? ((java.util.Map.Entry<?, ?>) o).getValue() : o.getClass().getField("device").get(o);
            String name = String.valueOf(d.getClass().getField("name").get(d));
            if (only != null && !name.startsWith(only)) continue;
            l.add(fp);
            if (print) System.out.println("  key " + fp.substring(12, 30) + "... " + name);
        }
        return l;
    }

    private static String md5(String key) throws Exception {
        StringBuilder b = new StringBuilder();
        try { for (byte v : java.security.MessageDigest.getInstance("MD5").digest(android.util.Base64.decode(key, 0))) b.append(b.length() == 0 ? "" : ":").append(String.format("%02X", v)); }
        catch (IllegalArgumentException e) { return key; }
        return b.toString();
    }

    public static void main(String[] x) throws Exception {
        Object binder = Class.forName("android.os.ServiceManager").getMethod("getService", String.class).invoke(null, "adb");
        Object adb = Class.forName("android.debug.IAdbManager$Stub").getMethod("asInterface", android.os.IBinder.class).invoke(null, binder);
        if (x.length > 0) {
            if (x[0].equals("forget")) for (String fp : keys(adb, null, false)) for (int i = 1; i < x.length; i++) if (fp.startsWith(x[i], 12)) { call(adb, "unpairDevice", fp); call(adb, "unpairDevice", md5(fp)); }
            Thread.sleep(500);
            keys(adb, null, true);
            System.exit(0);
        }
        File dir = new File("/data/local/tmp/paircheck");
        dir.mkdirs();
        Adb.Identity id = Adb.identity(dir);
        for (String typed : new String[]{"000000", "482913"}) {
            call(adb, "enablePairingByQrCode", "paircheck", "482913");
            Thread.sleep(1500);
            long t = System.currentTimeMillis();
            System.out.println("typed " + typed + " (right: 482913): " + new String[]{"OK", "WRONG_CODE", "NOT_HERE"}[Pair.pair(typed, id)] + " in " + (System.currentTimeMillis() - t) + " ms");
            call(adb, "disablePairing");
            Thread.sleep(1000);
        }
        try (Adb a = Adb.connect(Link.findPort(), id, 0)) { System.out.println("connected with the new key: " + a.shell("id -un", 5000).trim()); }
        catch (Exception e) { System.out.println("not connected: " + e); }
        // The list shows an MD5 on older versions and the key itself on newer ones.
        String key = Adb.publicKey(id.pub).split(" ")[0];
        call(adb, "unpairDevice", key);
        call(adb, "unpairDevice", md5(key));
        Thread.sleep(1500);
        List<String> all = keys(adb, null, false);
        System.out.println("test key still there: " + (all.contains(key) || all.contains(md5(key))));
        System.exit(0);
    }
}

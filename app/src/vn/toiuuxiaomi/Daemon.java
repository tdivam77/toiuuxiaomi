package vn.toiuuxiaomi;


import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Properties;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/**
 * Short-lived helper that runs as the shell user through app_process. Started only for work that
 * needs shell rights; everything that must always run lives in the app itself.
 */
public final class Daemon {
    static final File DIR = new File("/data/local/tmp/toiuuxiaomi");
    private static final File CONF = new File(DIR, "config");
    private static final String GMS = "com.google.android.gms";
    private static final String MILLET = "MILLET_NO_RESTRICT_APP";

    static final Properties conf = new Properties();
    private static final java.util.concurrent.atomic.AtomicInteger busy = new java.util.concurrent.atomic.AtomicInteger();
    private static volatile String lastGuard = "";

    public static void main(String[] args) {
        try {
            DIR.mkdirs();
            loadConf();
            Theme.unpack();
            if (args.length > 0) { System.out.println(command(args)); System.exit(0); }
            byte[] r = new byte[24];
            new SecureRandom().nextBytes(r);
            StringBuilder t = new StringBuilder();
            for (byte b : r) t.append(String.format("%02x", b));
            standBy();
            ServerSocket server = new ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"));
            // The provider accepts this only from the shell uid, so other apps never see the token.
            // Right after an update the provider can be missing for a moment.
            for (int i = 0; i < 10 && !run("content", "call", "--uri", "content://vn.toiuuxiaomi.bridge", "--method", "hello",
                    "--arg", server.getLocalPort() + ":" + t + ":" + Lens.code()).contains("Result"); i++) android.os.SystemClock.sleep(1000);
            log("started pid=" + android.os.Process.myPid());
            // Nothing needs it for long: leave after three quiet minutes.
            server.setSoTimeout(180_000);
            while (true) {
                try {
                    Socket s = server.accept();
                    busy.incrementAndGet();
                    thread("client", () -> { try { serve(s, t.toString()); } finally { busy.decrementAndGet(); } });
                } catch (java.net.SocketTimeoutException e) {
                    if (busy.get() == 0) System.exit(0);
                }
            }
        } catch (Throwable e) {
            log("fatal " + e);
            System.exit(1);
        }
    }

    /** Leaves a small script waiting that can start this helper again without Wi-Fi, for as long as USB debugging stays on. */
    private static void standBy() {
        String apk = System.getenv("CLASSPATH");
        File f = new File(DIR, "wait.sh");
        try (java.util.zip.ZipFile z = new java.util.zip.ZipFile(apk); FileOutputStream o = new FileOutputStream(f)) {
            o.write(new String(z.getInputStream(z.getEntry("assets/wait.sh")).readAllBytes(), StandardCharsets.UTF_8).replace("\r", "").getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) { log("wait " + e); return; }
        try {
            new ProcessBuilder("sh", "-c", "setsid nohup sh " + f + " " + apk + " /sdcard/Android/data/vn.toiuuxiaomi/files " + DIR + " >/dev/null 2>&1 </dev/null &").start().waitFor();
        } catch (Exception e) { log("wait " + e); }
    }

    /** One-off use from a PC: app_process ... vn.toiuuxiaomi.Daemon reset | pack FILE | merge [FILE] */
    private static String command(String[] a) {
        String arg = a.length > 1 ? a[1] : "";
        switch (a[0]) {
            case "reset": Theme.ask = false; conf.setProperty("vi", "0"); saveConf(); return Theme.apply(Theme.defaultId());
            case "pack": return Theme.setPack(arg);
            case "merge": return Theme.mergeAndApply(arg);
            case "renumber": return Theme.renumber();
            case "again": Theme.ask = false; return Theme.again();
            case "clean": return Theme.clean();
            default: return "unknown";
        }
    }

    // ------------------------------------------------------------------ server

    private static void serve(Socket s, String token) {
        try (Socket c = s) {
            c.setSoTimeout(5000);
            BufferedReader in = new BufferedReader(new InputStreamReader(c.getInputStream(), StandardCharsets.UTF_8));
            String given = in.readLine();
            if (given == null || !MessageDigest.isEqual(given.getBytes(), token.getBytes())) return;
            String line = in.readLine();
            if (line == null) return;
            c.setSoTimeout(0);
            String[] a = line.split(" ", 2);
            String arg = a.length > 1 ? a[1] : "";
            String res;
            switch (a[0]) {
                case "ping": res = "ok " + System.getenv("CLASSPATH"); break;
                case "set": set(arg); res = "ok"; guard(); break;
                case "get": res = conf.toString(); break;
                case "guard": guard(); res = lastGuard; break;
                case "push": push(arg); res = "ok"; break;
                case "allow": res = allow(arg); break;
                case "unpush": unpush(arg); res = "ok"; break;
                case "apply": Theme.ask = !arg.equals("quiet"); res = Theme.onTop(); log("apply " + res); break;
                case "pack": res = Theme.setPack(unb64(arg)); break;
                case "merge": res = Theme.mergeAndApply(unb64(arg)); break;
                case "font": Theme.ask = true; res = Theme.font(unb64(arg)); log("font " + res); break;
                case "renumber": Theme.ask = !arg.equals("quiet"); res = Theme.renumber(); log("renumber " + res); break;
                case "reset": conf.setProperty("vi", "0"); saveConf(); res = Theme.apply(Theme.defaultId()); break;
                case "home":
                    res = Home.arrange(unb64(arg));
                    log("home " + res);
                    // Back to the app, which says how it went.
                    if (!res.contains("other app")) run("am", "start", "-n", "vn.toiuuxiaomi/.MainActivity");
                    break;
                case "sh": res = sh(unb64(arg)); break;
                case "stop": res = "ok"; break;
                default: res = "unknown";
            }
            OutputStream o = c.getOutputStream();
            o.write(res.getBytes(StandardCharsets.UTF_8));
            o.flush();
            if (a[0].equals("stop")) {
                c.close();
                System.exit(0);
            }
        } catch (Throwable e) {
            log("client " + e);
        }
    }

    // ------------------------------------------------------------------- guard

    /** Reads first and writes only what has drifted. */
    static synchronized void guard() {
        StringBuilder s = new StringBuilder();
        // HyperOS withdraws autostart from this app at every update, and then freezes it.
        for (String op : new String[]{"10008", "10017", "10021", "10022", "10053", "SYSTEM_ALERT_WINDOW"})
            if (!run("cmd", "appops", "get", "vn.toiuuxiaomi", op).contains("allow")) {
                run("cmd", "appops", "set", "vn.toiuuxiaomi", op, "allow");
                s.append("own-").append(op).append(' ');
            }
        if (on("power")) {
            keep("system", "long_press_power_key", "launch_google_search", s);
            keep("secure", "assistant", "vn.toiuuxiaomi/vn.toiuuxiaomi.AssistActivity", s);
        }
        if (on("fcm")) guardFcm(s);
        // Outside this list HyperOS freezes the app 5 seconds after the screen goes off, in the middle of its own repairs.
        Set<String> free = list(run("settings", "get", "system", MILLET));
        if (free.add("vn.toiuuxiaomi")) {
            run("settings", "put", "system", MILLET, String.join(",", free));
            s.append("own-free ");
        }
        if (on("locale") && !run("getprop", "persist.sys.locale").trim().equals("vi-VN")) {
            run("settings", "put", "system", "system_locales", "vi-VN");
            run("cmd", "locale", "set-device-locale", "vi-VN");
            s.append("locale ");
        }
        lastGuard = new SimpleDateFormat("dd/MM HH:mm", Locale.US).format(new Date()) + " " + (s.length() == 0 ? "ok" : s.toString().trim());
        if (s.length() > 0) log(lastGuard);
    }

    private static void keep(String ns, String key, String want, StringBuilder s) {
        if (run("settings", "get", ns, key).trim().equals(want)) return;
        run("settings", "put", ns, key, want);
        s.append(key).append(' ');
    }

    /** Same repair rule as FCMGuard-HyperOS (MIT, Yijie Gao): restore the list, never shrink it. */
    private static void guardFcm(StringBuilder s) {
        Set<String> now = list(run("settings", "get", "system", MILLET));
        if (now.contains(GMS)) {
            String j = String.join(",", now);
            if (!j.equals(conf.getProperty("fcmList"))) { conf.setProperty("fcmList", j); saveConf(); }
            return;
        }
        now.addAll(list(conf.getProperty("fcmList", "")));
        now.add(GMS);
        run("settings", "put", "system", MILLET, String.join(",", now));
        for (String p : new String[]{GMS, "com.google.android.gsf"})
            for (String a : new String[]{"GTALK_HEARTBEAT", "MCS_HEARTBEAT"})
                run("am", "broadcast", "-a", "com.google.android.intent.action." + a, "-p", p);
        s.append("fcm ");
    }

    /** Gives each app what push needs to reach it at once. Reads first, writes only differences. */
    private static synchronized void push(String csv) {
        Set<String> want = list(csv), now = list(run("settings", "get", "system", MILLET));
        String start = run("cmd", "appops", "query-op", "10008", "allow"), idle = run("cmd", "deviceidle", "whitelist");
        Set<String> starts = new LinkedHashSet<>(Arrays.asList(start.split("\\s+")));
        StringBuilder s = new StringBuilder();
        for (String p : want) {
            if (!p.matches("[A-Za-z0-9_.]+")) continue;
            if (!starts.contains(p)) s.append("cmd appops set ").append(p).append(" 10008 allow; ");
            for (String op : new String[]{"RUN_IN_BACKGROUND", "RUN_ANY_IN_BACKGROUND"}) {
                String v = run("cmd", "appops", "get", p, op);
                if (v.contains("ignore") || v.contains("deny")) s.append("cmd appops set ").append(p).append(' ').append(op).append(" allow; ");
            }
            if (!idle.contains("," + p + ",")) s.append("cmd deviceidle whitelist +").append(p).append("; ");
        }
        if (s.length() > 0) { sh(s.toString()); log("push " + s); }
        want.add(GMS);
        if (now.containsAll(want)) return;
        now.addAll(want);
        run("settings", "put", "system", MILLET, String.join(",", now));
        conf.setProperty("fcmList", String.join(",", now));
        saveConf();
        log("push list " + now.size());
    }

    /** Lets each of these apps show notifications, except where the user has refused. Answers with the refused ones. */
    private static synchronized String allow(String csv) {
        StringBuilder given = new StringBuilder(), refused = new StringBuilder();
        for (String p : list(csv)) {
            if (!p.matches("[A-Za-z0-9_.]+")) continue;
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("android\\.permission\\.POST_NOTIFICATIONS: granted=false, flags=\\[([^\\]]*)")
                    .matcher(run("dumpsys", "package", p));
            if (!m.find()) continue;
            if (m.group(1).contains("USER_SET") || m.group(1).contains("USER_FIXED")) { refused.append(p).append(','); continue; }
            run("pm", "grant", p, "android.permission.POST_NOTIFICATIONS");
            given.append(p).append(' ');
        }
        if (given.length() > 0) log("allow " + given);
        return "ok " + refused;
    }

    private static synchronized void unpush(String csv) {
        Set<String> now = list(run("settings", "get", "system", MILLET));
        for (String p : list(csv)) {
            if (!p.matches("[A-Za-z0-9_.]+") || p.equals(GMS)) continue;
            now.remove(p);
            sh("cmd appops set " + p + " 10008 ignore; cmd deviceidle whitelist -" + p);
        }
        run("settings", "put", "system", MILLET, String.join(",", now));
        conf.setProperty("fcmList", String.join(",", now));
        saveConf();
    }

    private static Set<String> list(String v) {
        Set<String> o = new LinkedHashSet<>();
        for (String p : v.trim().split(",")) if (!p.trim().isEmpty() && !p.trim().equals("null")) o.add(p.trim());
        return o;
    }

    static boolean locked() {
        String w = run("dumpsys", "window", "policy");
        return w.contains("showing=true") || w.contains("isKeyguardShowing=true");
    }

    // -------------------------------------------------------------------- util

    static boolean on(String k) { return "1".equals(conf.getProperty(k, "0")); }

    private static void set(String kv) {
        for (String p : kv.split(" ")) {
            int i = p.indexOf('=');
            if (i > 0) conf.setProperty(p.substring(0, i), p.substring(i + 1));
        }
        saveConf();
    }

    private static void loadConf() {
        try (InputStream i = new FileInputStream(CONF)) { conf.load(i); } catch (Exception ignored) { }
    }

    static synchronized void saveConf() {
        try (OutputStream o = new FileOutputStream(CONF)) { conf.store(o, null); } catch (Exception e) { log("conf " + e); }
    }

    private static String unb64(String s) { return new String(android.util.Base64.decode(s, 0), StandardCharsets.UTF_8); }

    static String sh(String c) { return run("sh", "-c", c); }

    static String run(String... c) {
        Process p = null;
        try {
            p = new ProcessBuilder(c).redirectErrorStream(true).start();
            p.getOutputStream().close();
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] b = new byte[8192];
            InputStream i = p.getInputStream();
            for (int n; (n = i.read(b)) > 0; ) o.write(b, 0, n);
            p.waitFor(10, TimeUnit.SECONDS);
            return o.toString("UTF-8");
        } catch (Throwable e) {
            log(Arrays.toString(c) + " " + e);
            return "";
        } finally {
            if (p != null) p.destroy();
        }
    }

    static void log(String s) {
        File f = new File(DIR, "log");
        try (FileOutputStream o = new FileOutputStream(f, f.length() < 128 * 1024)) {
            o.write((new SimpleDateFormat("MM-dd HH:mm:ss ", Locale.US).format(new Date()) + s + "\n").getBytes(StandardCharsets.UTF_8));
        } catch (Exception ignored) { }
    }

    static void thread(String n, Runnable r) {
        Thread t = new Thread(r, n);
        t.setDaemon(true);
        t.start();
    }
}

package vn.toiuuxiaomi;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/** Adds a language pack's text to a theme and leaves the theme's images, colours and sizes alone. */
final class Merge {
    private static final Pattern TEXT = Pattern.compile(
            "<(string|string-array|plurals)\\s[^>]*?name=\"([^\"]+)\"[^>]*?(?:/>|>.*?</\\1>)", Pattern.DOTALL);
    private static final Pattern ROOT = Pattern.compile("<[A-Za-z_][^<>]*[^/<>]>|<[A-Za-z_]>");
    private static final Pattern EMPTY_ROOT = Pattern.compile("<([A-Za-z_]+)([^<>]*)/>\\s*$");

    private Merge() { }

    private static final Pattern NAME = Pattern.compile("name=\"([^\"]+)\""), PACKAGE = Pattern.compile("\\s+package=\"([^\"]+)\"");

    interface Ids { int find(String type, String name, String pkg); }

    /** Resource names are looked up one by one when an app starts, which takes seconds for thousands of texts. Numbers cost nothing. */
    static byte[] number(byte[] module, String pkg, Ids ids) throws IOException {
        Map<String, byte[]> m = unzip(module);
        for (Map.Entry<String, byte[]> e : m.entrySet()) {
            if (!e.getKey().endsWith("theme_values.xml")) continue;
            String xml = utf(e.getValue());
            StringBuilder o = new StringBuilder();
            int at = 0;
            for (Matcher t = TEXT.matcher(xml); t.find(); at = t.end()) {
                o.append(xml, at, t.start());
                if (t.group(2).matches("\\d+")) { o.append(t.group()); continue; }
                int open = t.group().indexOf('>');
                String head = t.group().substring(0, open), p = pkg(head);
                int id = ids.find(t.group(1).equals("string") ? "string" : t.group(1).equals("plurals") ? "plurals" : "array", t.group(2), p == null ? pkg : p);
                if (id == 0) continue;
                o.append(NAME.matcher(PACKAGE.matcher(head).replaceAll("")).replaceFirst("name=\"" + id + "\"")).append(t.group().substring(open));
            }
            e.setValue(o.append(xml.substring(at)).toString().getBytes(StandardCharsets.UTF_8));
        }
        return zip(m);
    }

    private static String pkg(String head) {
        Matcher m = PACKAGE.matcher(head);
        return m.find() ? m.group(1) : null;
    }

    private static String key(Matcher m) {
        return m.group(1) + "/" + pkg(m.group().substring(0, m.group().indexOf('>'))) + "/" + m.group(2);
    }

    static Map<String, byte[]> unzip(byte[] zip) throws IOException {
        Map<String, byte[]> m = new LinkedHashMap<>();
        try (ZipInputStream z = new ZipInputStream(new ByteArrayInputStream(zip))) {
            for (ZipEntry e; (e = z.getNextEntry()) != null; ) if (!e.isDirectory()) m.put(e.getName(), all(z));
        }
        return m;
    }

    private static byte[] all(InputStream i) throws IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] b = new byte[65536];
        for (int n; (n = i.read(b)) > 0; ) o.write(b, 0, n);
        return o.toByteArray();
    }

    static byte[] zip(Map<String, byte[]> m) throws IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        try (ZipOutputStream z = new ZipOutputStream(o)) {
            for (Map.Entry<String, byte[]> e : m.entrySet()) {
                z.putNextEntry(new ZipEntry(e.getKey()));
                z.write(e.getValue());
                z.closeEntry();
            }
        }
        return o.toByteArray();
    }

    private static boolean isZip(byte[] b) { return b.length > 3 && b[0] == 'P' && b[1] == 'K'; }

    /** The Themes app leaves these parts out when a theme was made for an older system version. */
    private static final java.util.Set<String> SYSTEM = java.util.Set.of("com.android.systemui", "com.android.settings",
            "com.android.contacts", "com.android.mms", "framework-res", "miui.systemui.plugin");

    static Map<String, byte[]> merge(Map<String, byte[]> theme, Map<String, byte[]> pack) throws IOException {
        Map<String, byte[]> out = new LinkedHashMap<>();
        String d = utf(theme.get("description.xml")), mine0 = tag(d, "miuiAdapterVersion"), pack0 = tag(utf(pack.get("description.xml")), "miuiAdapterVersion");
        // The old theme's own version of those parts would not be used anyway, so the pack's text goes in alone, with the pack's version.
        boolean old = version(mine0) < version(pack0);
        // It judges all parts by the version of the first one, so those parts go first.
        if (old) for (String n : SYSTEM) if (pack.containsKey(n)) out.put(n, pack.get(n));
        for (Map.Entry<String, byte[]> e : theme.entrySet()) if (!old || !SYSTEM.contains(e.getKey())) out.put(e.getKey(), e.getValue());
        if (old) out.put("description.xml", d.replaceFirst("</MIUI-Theme>", "<textAdapterVersion>" + pack0 + "</textAdapterVersion></MIUI-Theme>")
                .getBytes(StandardCharsets.UTF_8));
        for (Map.Entry<String, byte[]> e : pack.entrySet()) {
            String n = e.getKey();
            if (n.contains("/") || n.equals("description.xml") || !isZip(e.getValue())) continue;
            byte[] mine = out.get(n);
            if (old && SYSTEM.contains(n)) continue;
            out.put(n, mine == null || !isZip(mine) ? e.getValue() : module(mine, e.getValue()));
        }
        return out;
    }

    private static float version(String s) {
        try { return Float.parseFloat(s); } catch (NumberFormatException e) { return 0; }
    }

    private static byte[] module(byte[] theme, byte[] pack) throws IOException {
        Map<String, byte[]> t = unzip(theme);
        for (Map.Entry<String, byte[]> e : unzip(pack).entrySet()) {
            byte[] mine = t.get(e.getKey());
            if (mine == null) t.put(e.getKey(), e.getValue());
            else if (e.getKey().endsWith("theme_values.xml"))
                t.put(e.getKey(), values(utf(mine), utf(e.getValue())).getBytes(StandardCharsets.UTF_8));
        }
        return zip(t);
    }

    static String values(String theme, String pack) throws IOException {
        Map<String, String> add = new LinkedHashMap<>();
        for (Matcher m = TEXT.matcher(pack); m.find(); ) add.put(key(m), m.group());
        StringBuilder kept = new StringBuilder();
        int at = 0;
        for (Matcher m = TEXT.matcher(theme); m.find(); ) {
            if (!add.containsKey(key(m))) continue;
            kept.append(theme, at, m.start());
            at = m.end();
        }
        String base = kept.append(theme.substring(at)).toString();
        String body = "\n" + String.join("\n", add.values()) + "\n";
        Matcher empty = EMPTY_ROOT.matcher(base);
        if (empty.find() && base.indexOf('<' + empty.group(1)) == empty.start())
            return base.substring(0, empty.start()) + "<" + empty.group(1) + empty.group(2) + ">" + body + "</" + empty.group(1) + ">";
        // First, not last: some themes ship malformed XML, and Android stops reading at the first error.
        Matcher root = ROOT.matcher(base);
        if (!root.find()) throw new IOException("unreadable theme_values.xml");
        return base.substring(0, root.end()) + body + base.substring(root.end());
    }

    static String utf(byte[] b) {
        String s = new String(b, StandardCharsets.UTF_8);
        return s.startsWith("\ufeff") ? s.substring(1) : s;
    }

    // ----------------------------------------------------------------- staging

    private static String code(String module) {
        switch (module) {
            case "com.android.systemui": return "statusbar";
            case "com.android.contacts": return "contact";
            case "com.android.mms": return "mms";
            case "framework-res": return "framework";
            case "fonts/Roboto-Regular.ttf": return "fonts";
            case "lockscreen": return "lockstyle";
            case "boots/bootanimation.zip": return "bootanimation";
            case "wallpaper/default_wallpaper.jpg": return "wallpaper";
            case "wallpaper/default_lock_wallpaper.jpg": return "lockscreen";
            default: return module;
        }
    }

    private static String q(String s) {
        return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", " ").replace("\r", "") + "\"";
    }

    private static String tag(String xml, String name) {
        Matcher m = Pattern.compile("<" + name + ">(?:<!\\[CDATA\\[)?(.*?)(?:]]>)?</" + name + ">", Pattern.DOTALL).matcher(xml);
        return m.find() ? m.group(1).trim() : "";
    }

    private static String sha1(byte[] b) throws Exception {
        StringBuilder s = new StringBuilder();
        for (byte x : MessageDigest.getInstance("SHA-1").digest(b)) s.append(String.format("%02x", x));
        return s.toString();
    }

    private static void write(File f, byte[] b) throws IOException {
        f.getParentFile().mkdirs();
        try (FileOutputStream o = new FileOutputStream(f)) { o.write(b); }
    }

    /** Lays the theme out the way the Themes app stores imported themes. Returns its local id. */
    static String stage(Map<String, byte[]> theme, File dir, String storePath) throws Exception {
        String d = utf(theme.get("description.xml")), title = tag(d, "title"), author = tag(d, "author"), des = tag(d, "designer");
        String who = "\"authors\":{\"fallback\":" + q(author) + "},\"designers\":{\"fallback\":" + q(des) + "},\"titles\":{\"fallback\":" + q(title) + "}";
        String adapter = tag(d, "miuiAdapterVersion"), text = tag(d, "textAdapterVersion");
        int ui = Integer.parseInt(tag(d, "uiVersion").isEmpty() ? "17" : tag(d, "uiVersion"));
        long total = 0;
        StringBuilder key = new StringBuilder(title);
        for (byte[] b : theme.values()) { total += b.length; key.append(b.length).append(','); }
        String id = UUID.nameUUIDFromBytes(key.toString().getBytes(StandardCharsets.UTF_8)).toString();
        StringBuilder subs = new StringBuilder(), previews = new StringBuilder();
        for (Map.Entry<String, byte[]> e : theme.entrySet()) {
            String n = e.getKey();
            if (n.startsWith("preview/")) {
                write(new File(dir, "preview/theme/" + id + "/" + n.substring(8)), e.getValue());
                previews.append(previews.length() > 0 ? "," : "").append(q(n.substring(8)));
                continue;
            }
            if (n.equals("description.xml") || n.startsWith("rights/")) continue;
            String c = code(n), sid = UUID.nameUUIDFromBytes((id + n).getBytes(StandardCharsets.UTF_8)).toString();
            write(new File(dir, "content/" + c + "/" + sid + ".mrc"), e.getValue());
            write(new File(dir, "meta/" + c + "/" + sid + ".mrm"), meta(sid, sha1(e.getValue()), ui, e.getValue().length, who, "",
                    "{\"localId\":" + q(id) + ",\"resourceCode\":\"theme\",\"extraMeta\":{},\"metaPath\":null,\"contentPath\":null}", "", null, !text.isEmpty() && SYSTEM.contains(n) ? text : adapter));
            subs.append(subs.length() > 0 ? "," : "").append("{\"localId\":").append(q(sid)).append(",\"resourceCode\":")
                    .append(q(c)).append(",\"extraMeta\":{},\"metaPath\":null,\"contentPath\":null}");
        }
        write(new File(dir, "content/theme/" + id + ".mrc"), new byte[0]);
        write(new File(dir, "meta/theme/" + id + ".mrm"), meta(id, sha1(id.getBytes()), ui, total, who, previews.toString(), "",
                subs.toString(), "/system/.." + storePath + "/content/theme/" + id + ".mrc", adapter));
        return id;
    }

    private static byte[] meta(String id, String hash, int ui, long size, String who, String previews, String parents, String subs, String content, String adapter) {
        return ("{\"localId\":" + q(id) + ",\"onlineId\":null,\"assemblyId\":" + q(id) + ",\"productId\":null,\"hash\":" + q(hash)
                + ",\"platform\":" + ui + ",\"size\":" + size + ",\"updatedTime\":0,\"version\":\"1.0\"," + who
                + ",\"descriptions\":{\"fallback\":\"\"},\"builtInThumbnails\":{\"fallback\":[" + previews + "]},\"builtInPreviews\":{\"fallback\":["
                + previews + "]},\"thumbnails\":[],\"previews\":[],\"parentResources\":[" + parents + "],\"subResources\":[" + subs
                + "],\"extraMeta\":{},\"metaPath\":null,\"contentPath\":" + (content == null ? "null" : q(content))
                + ",\"rightsPath\":null,\"price\":-1,\"themeType\":0,\"miuiAdapterVersion\":" + (adapter.isEmpty() ? "null" : q(adapter)) + "}").getBytes(StandardCharsets.UTF_8);
    }

    static byte[] read(File f) throws IOException { return Files.readAllBytes(f.toPath()); }
}
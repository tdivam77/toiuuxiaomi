package vn.toiuuxiaomi;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

/** On a PC: a newer language pack put on top of what was merged before must win, and the rest must stay. */
public final class PackCheck {
    private static byte[] b(String s) { return s.getBytes(StandardCharsets.UTF_8); }

    private static Map<String, byte[]> pack(String... texts) throws Exception {
        StringBuilder x = new StringBuilder("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<Theme_Values>\n");
        for (int i = 0; i < texts.length; i += 2) x.append("<string name=\"").append(texts[i]).append("\">").append(texts[i + 1]).append("</string>\n");
        Map<String, byte[]> module = new LinkedHashMap<>(), m = new LinkedHashMap<>();
        module.put("theme_values.xml", b(x + "</Theme_Values>"));
        m.put("description.xml", b("<theme><title>T</title><uiVersion>17</uiVersion></theme>"));
        m.put("com.android.settings", Merge.zip(module));
        return m;
    }

    public static void main(String[] a) throws Exception {
        Map<String, byte[]> before = pack("one", "cũ", "two", "giữ");
        before.put("icons", b("icons of the user"));
        Map<String, byte[]> after = Merge.unzip(Merge.zip(Merge.merge(before, pack("one", "mới", "three", "thêm"))));
        String t = new String(Merge.unzip(after.get("com.android.settings")).get("theme_values.xml"), StandardCharsets.UTF_8);
        check("new text wins", t.contains(">mới<") && !t.contains(">cũ<"));
        check("other text stays", t.contains(">giữ<"));
        check("added text is there", t.contains(">thêm<"));
        check("icons stay", new String(after.get("icons"), StandardCharsets.UTF_8).equals("icons of the user"));
    }

    private static void check(String what, boolean ok) { System.out.println((ok ? "PASS " : "FAIL ") + what); }
}

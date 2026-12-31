package vn.toiuuxiaomi;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** On a computer: draws pages like the pairing one and reads them. Arguments: .ttf files; every page font is read with its own samples and with those of all other fonts. */
public final class DigitsCheck {
    /** Sizes below are for a picture half as wide as the phone; Z makes it the real one. */
    static final int Z = 2;

    static BufferedImage page(int w, int h, Color back) {
        BufferedImage b = new BufferedImage(w * Z, h * Z, BufferedImage.TYPE_BYTE_GRAY);
        Graphics2D g = b.createGraphics();
        g.setColor(back);
        g.fillRect(0, 0, w * Z, h * Z);
        return b;
    }

    static void text(BufferedImage b, Font f, float size, Color c, String s, float x, float y) {
        Graphics2D g = b.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        g.setFont(f.deriveFont(size * Z));
        g.setColor(c);
        g.drawString(s, x * Z, y * Z);
    }

    static byte[] grey(BufferedImage b) { return ((java.awt.image.DataBufferByte) b.getRaster().getDataBuffer()).getData(); }

    static List<Digits.Shape> samples(Font f) {
        List<Digits.Shape> l = new ArrayList<>();
        for (char c = '0'; c <= '9'; c++) {
            BufferedImage b = page(144, 144, Color.WHITE);
            text(b, f, 60, Color.BLACK, String.valueOf(c), 50, 90);
            l.add(Digits.sample(grey(b), 144 * Z, 144 * Z, c));
        }
        return l;
    }

    public static void main(String[] a) throws Exception {
        List<Font> fonts = new ArrayList<>();
        for (String s : a) fonts.add(Font.createFont(Font.TRUETYPE_FONT, new File(s)));
        Random r = new Random(7);
        int own = 0, ownAll = 0, other = 0, otherWrong = 0, otherAll = 0, ghost = 0, pages = 0;
        long time = 0;
        for (int fi = 0; fi < fonts.size(); fi++) {
            List<Digits.Shape> mine = samples(fonts.get(fi)), rest = new ArrayList<>();
            for (int k = 0; k < fonts.size(); k++) if (k != fi) rest.addAll(samples(fonts.get(k)));
            for (int n = 0; n < 40; n++) {
                boolean dark = n % 2 == 0;
                Color back = dark ? new Color(36, 36, 36) : Color.WHITE, ink = dark ? new Color(230, 230, 230) : new Color(20, 20, 20);
                float size = 18 + r.nextInt(34);
                String code = String.format("%06d", r.nextInt(1000000));
                for (int with = 1; with >= 0; with--) {
                    BufferedImage b = page(720, 1600, dark ? Color.BLACK : new Color(240, 240, 240));
                    Graphics2D g = b.createGraphics();
                    g.setColor(back);
                    g.fillRoundRect(20 * Z, 900 * Z, 680 * Z, 660 * Z, 60 * Z, 60 * Z);
                    Font f = fonts.get(fi);
                    text(b, f, 20, ink, "12:45", 40, 40);
                    text(b, f, 28, ink, "Wireless debugging", 40, 200);
                    text(b, f, 22, ink, "192.168.1." + r.nextInt(255) + ":" + (30000 + r.nextInt(30000)), 40, 300);
                    text(b, f, 28, ink, "Pair with device", 230, 980);
                    text(b, f, 22, ink, "Wi-Fi pairing code", 60, 1060);
                    if (with == 1) text(b, f, size, ink, code, n % 3 == 0 ? 60 : 250, 1140);
                    text(b, f, 22, ink, "IP address & Port", 60, 1230);
                    text(b, f, 22, ink, "10.0.0." + r.nextInt(255) + ":" + (30000 + r.nextInt(30000)), 60, 1280);
                    text(b, f, 26, ink, "Cancel", 310, 1480);
                    long t = System.nanoTime();
                    String x = Digits.find(grey(b), 720 * Z, 1600 * Z, mine), y = Digits.find(grey(b), 720 * Z, 1600 * Z, rest);
                    time += System.nanoTime() - t;
                    pages++;
                    if (with == 0) { if (x != null || y != null) { ghost++; System.out.println("ghost " + x + " " + y + " font " + fi); } continue; }
                    ownAll++; otherAll++;
                    if (code.equals(x)) own++; else System.out.println("own font " + fi + " size " + size + ": " + code + " read as " + x);
                    if (code.equals(y)) other++; else if (y != null) otherWrong++;
                }
            }
        }
        System.out.println("own samples: " + own + "/" + ownAll + "; only samples of other fonts: " + other + "/" + otherAll + " right, " + otherWrong + " wrong; found where there is none: " + ghost
                + "; " + time / 2_000_000 / pages + " ms a page");
    }
}

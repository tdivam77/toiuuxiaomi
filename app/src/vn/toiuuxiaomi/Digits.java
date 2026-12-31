package vn.toiuuxiaomi;

import java.util.ArrayList;
import java.util.List;

/** Finds a run of exactly six digits in a grey picture by comparing shapes with drawn samples. Plain Java, so that it can be tested on a computer. */
final class Digits {
    private Digits() { }

    private static final int W = 16, H = 24, BLOCK = 48;

    static final class Shape {
        final float[] ink;
        final float aspect;
        final char is;

        Shape(float[] i, float a, char c) { ink = i; aspect = a; is = c; }
    }

    private static final class Part {
        int x0 = Integer.MAX_VALUE, y0 = Integer.MAX_VALUE, x1, y1;
        char is;

        int h() { return y1 - y0 + 1; }
        int w() { return x1 - x0 + 1; }
    }

    /** The sample is one digit alone, dark or light, on a plain ground. */
    static Shape sample(byte[] grey, int w, int h, char c) {
        List<Part> l = parts(grey, w, h, ground(grey, w, h));
        Part big = null;
        for (Part p : l) if (big == null || p.h() * p.w() > big.h() * big.w()) big = p;
        return big == null ? null : shape(grey, w, h, ground(grey, w, h), big, c);
    }

    /** The six digits, or null. */
    static String find(byte[] grey, int w, int h, List<Shape> samples) {
        int[] ground = ground(grey, w, h);
        List<Part> l = new ArrayList<>();
        for (Part p : parts(grey, w, h, ground)) if (p.h() >= 3 && p.h() <= h / 12) {
            if (p.h() >= 14 && p.w() <= p.h() * 1.1f) p.is = read(shape(grey, w, h, ground, p, ' '), samples);
            l.add(p);
        }
        l.sort((a, b) -> a.x0 - b.x0);
        for (Part first : l) {
            if (first.is == 0) continue;
            // Everything on the same line, digit or not: the points of a network address must not get lost.
            List<Part> line = new ArrayList<>();
            float slack = first.h() * 0.12f + 1;
            for (Part p : l) {
                if (p.y0 < first.y0 - slack || p.y1 > first.y1 + first.h() * 0.4f) continue;
                if (p.is != 0 && (p.y0 > first.y0 + slack || Math.abs(p.y1 - first.y1) > slack)) p.is = 0;
                line.add(p);
            }
            StringBuilder s = new StringBuilder();
            Part last = null;
            boolean clean = true;
            for (Part p : line) {
                boolean near = last != null && p.x0 - last.x1 < first.h() * 1.3f;
                if (!near || p.is == 0) {
                    if (s.length() == 6 && clean && (!near || p.is != 0)) return s.toString();
                    s.setLength(0);
                    // A letter right before the digits means that they belong to a word.
                    clean = p.is != 0;
                    if (p.is != 0) s.append(p.is);
                } else {
                    s.append(p.is);
                }
                last = p;
            }
            if (s.length() == 6 && clean) return s.toString();
        }
        return null;
    }

    private static char read(Shape p, List<Shape> samples) {
        float best = 0.17f;
        char c = 0;
        for (Shape s : samples) {
            float d = Math.abs(s.aspect - p.aspect) * 0.6f;
            for (int i = 0; i < s.ink.length && d < best * 2; i++) d += Math.abs(s.ink[i] - p.ink[i]) / s.ink.length;
            if (d < best) { best = d; c = s.is; }
        }
        return c;
    }

    /** The commonest grey of each block; text covers less than half of it. */
    private static int[] ground(byte[] g, int w, int h) {
        int bw = (w + BLOCK - 1) / BLOCK, bh = (h + BLOCK - 1) / BLOCK;
        int[] o = new int[bw * bh];
        for (int by = 0; by < bh; by++) for (int bx = 0; bx < bw; bx++) {
            int[] n = new int[32];
            // Half a block further on every side, so that a large digit cannot fill it.
            for (int y = Math.max(0, by * BLOCK - BLOCK / 2); y < Math.min(h, by * BLOCK + BLOCK * 3 / 2); y += 2)
                for (int x = Math.max(0, bx * BLOCK - BLOCK / 2); x < Math.min(w, bx * BLOCK + BLOCK * 3 / 2); x += 2) n[(g[y * w + x] & 0xff) >> 3]++;
            int m = 0;
            for (int i = 1; i < 32; i++) if (n[i] > n[m]) m = i;
            o[by * bw + bx] = m * 8 + 4;
        }
        return o;
    }

    private static int far(byte[] g, int w, int[] ground, int x, int y) {
        return Math.abs((g[y * w + x] & 0xff) - ground[y / BLOCK * ((w + BLOCK - 1) / BLOCK) + x / BLOCK]);
    }

    private static List<Part> parts(byte[] g, int w, int h, int[] ground) {
        boolean[] on = new boolean[w * h];
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) on[y * w + x] = far(g, w, ground, x, y) > 70;
        List<Part> l = new ArrayList<>();
        int[] todo = new int[w * h];
        for (int i = 0; i < on.length; i++) if (on[i]) {
            Part p = new Part();
            int n = 0;
            todo[n++] = i;
            on[i] = false;
            while (n > 0) {
                int k = todo[--n], x = k % w, y = k / w;
                p.x0 = Math.min(p.x0, x); p.x1 = Math.max(p.x1, x); p.y0 = Math.min(p.y0, y); p.y1 = Math.max(p.y1, y);
                for (int dy = -1; dy <= 1; dy++) for (int dx = -1; dx <= 1; dx++) {
                    int a = x + dx, b = y + dy;
                    if (a >= 0 && b >= 0 && a < w && b < h && on[b * w + a]) { on[b * w + a] = false; todo[n++] = b * w + a; }
                }
            }
            l.add(p);
        }
        return l;
    }

    private static Shape shape(byte[] g, int w, int h, int[] ground, Part p, char c) {
        int most = 1;
        for (int y = p.y0; y <= p.y1; y++) for (int x = p.x0; x <= p.x1; x++) most = Math.max(most, far(g, w, ground, x, y));
        float[] o = new float[W * H];
        for (int j = 0; j < H; j++) for (int i = 0; i < W; i++) {
            float sum = 0;
            // Nine points inside each cell.
            for (int k = 0; k < 9; k++) {
                float x = p.x0 + (i + (k % 3 + 0.5f) / 3) * p.w() / W - 0.5f, y = p.y0 + (j + (k / 3 + 0.5f) / 3) * p.h() / H - 0.5f;
                sum += far(g, w, ground, Math.max(0, Math.min(w - 1, Math.round(x))), Math.max(0, Math.min(h - 1, Math.round(y))));
            }
            o[j * W + i] = Math.min(1, sum / 9 / most);
        }
        return new Shape(o, (float) p.w() / p.h(), c);
    }
}

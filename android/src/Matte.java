package dev.bloodnative.tour;

import java.io.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.zip.*;

/** Where someone is in every moment of a video, and what that is used for. Kept as small pictures a few times a second. In between, the shape glides. */
final class Matte {
    private static final int SIDE = Follow.SIDE, MARK = 0x43414c46;
    final double[] at; private final byte[][] of; private final float[][] mid;
    private static final Map<String, Matte> open = new ConcurrentHashMap<>();

    Matte(double[] at, byte[][] of) {
        this.at = at; this.of = of; mid = new float[at.length][];
        for (int i = 0; i < at.length; i++) { float x = 0, y = 0, n = 0, top = 1; for (int j = 0; j < of[i].length; j++) if (of[i][j] > 0) { x += j % SIDE; y += j / SIDE; n++; top = Math.min(top, j / SIDE / (float) SIDE); } mid[i] = n < 12 ? null : new float[]{(x / n + .5f) / SIDE, (y / n + .5f) / SIDE, top}; }
    }
    /** Follow gives soft numbers. One byte each is enough. */
    static byte[] small(float[] v) { byte[] b = new byte[v.length]; for (int i = 0; i < b.length; i++) b[i] = (byte) Math.max(-127, Math.min(127, Math.round(v[i] * 12))); return b; }

    void save(File to) throws IOException {
        File next = new File(to.getPath() + ".new");
        try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new DeflaterOutputStream(new FileOutputStream(next))))) { out.writeInt(MARK); out.writeInt(at.length); for (int i = 0; i < at.length; i++) { out.writeDouble(at[i]); out.write(of[i]); } }
        if (!next.renameTo(to)) throw new IOException("Could not write " + to);
    }
    static Matte read(File f) throws IOException {
        Matte m = open.get(f.getPath()); if (m != null) return m;
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new InflaterInputStream(new FileInputStream(f))))) {
            if (in.readInt() != MARK) throw new IOException("Not a shape: " + f); int n = in.readInt(); if (n < 1 || n > 2000) throw new IOException("Too long: " + f);
            double[] at = new double[n]; byte[][] of = new byte[n][SIDE * SIDE]; for (int i = 0; i < n; i++) { at[i] = in.readDouble(); in.readFully(of[i]); }
            if (open.size() > 3) open.clear(); open.put(f.getPath(), m = new Matte(at, of)); return m;
        }
    }

    /** How much of every dot belongs to it at a moment of the file, from 0 to 1. */
    float[] alpha(double t, int w, int h) {
        int i = 0; while (i + 1 < at.length && at[i + 1] <= t) i++; int j = Math.min(i + 1, at.length - 1); float p = j == i ? 0 : (float) Math.max(0, Math.min(1, (t - at[i]) / (at[j] - at[i])));
        byte[] a = of[i], b = of[j]; float[] m = mid[i], n = mid[j]; float dx = 0, dy = 0; if (m != null && n != null) { dx = (n[0] - m[0]) * SIDE; dy = (n[1] - m[1]) * SIDE; }
        float ax = dx * p, ay = dy * p, bx = -dx * (1 - p), by = -dy * (1 - p); float[] out = new float[w * h];
        Fx.rows(h, (from, to) -> {
            for (int y = from; y < to; y++) { float v = (y + .5f) * SIDE / h - .5f; for (int x = 0; x < w; x++) { float u = (x + .5f) * SIDE / w - .5f, s = pick(a, u - ax, v - ay); if (p > 0) s += (pick(b, u - bx, v - by) - s) * p; s = s / 34 + .5f; out[y * w + x] = s <= 0 ? 0 : s >= 1 ? 1 : s * s * (3 - 2 * s); } }
        });
        return out;
    }
    private static float pick(byte[] a, float x, float y) {
        x = Math.max(0, Math.min(SIDE - 1.001f, x)); y = Math.max(0, Math.min(SIDE - 1.001f, y)); int u = (int) x, v = (int) y, i = v * SIDE + u; x -= u; y -= v;
        float p = a[i] + (a[i + 1] - a[i]) * x, q = a[i + SIDE] + (a[i + SIDE + 1] - a[i + SIDE]) * x; return p + (q - p) * y;
    }

    /** Where the top of it is over time, for a name tag: time, x and y. */
    List<double[]> path() {
        List<double[]> out = new ArrayList<>(); float x = -1, y = 0; double last = -9;
        for (int i = 0; i < at.length; i++) { float[] m = mid[i]; if (m == null) continue; if (x < 0) { x = m[0]; y = m[2]; } else { x += (m[0] - x) * .7f; y += (m[2] - y) * .7f; } if (at[i] - last < .16 && i + 1 < at.length) continue; last = at[i]; out.add(new double[]{at[i], x, y}); }
        return out;
    }

    /** Changes a frame. True when parts of it can be seen through afterwards. */
    boolean wear(int[] px, int w, int h, String how, double t) {
        if (how.isEmpty()) return false; float[] a = alpha(t, w, h);
        switch (how) {
            case "cut": Fx.rows(h, (p, q) -> { for (int i = p * w; i < q * w; i++) px[i] = px[i] & 0xffffff | Math.round((px[i] >>> 24) * a[i]) << 24; }); return true;
            case "color": Fx.rows(h, (p, q) -> { for (int i = p * w; i < q * w; i++) { if (a[i] >= 1) continue; int c = px[i], g = ((c >> 16 & 255) * 77 + (c >> 8 & 255) * 150 + (c & 255) * 29) >> 8; px[i] = mix(g * 0x10101, c, a[i]) | c & 0xff000000; } }); return false;
            case "dark": Fx.rows(h, (p, q) -> { for (int i = p * w; i < q * w; i++) if (a[i] < 1) px[i] = mix((px[i] >> 2) & 0x3f3f3f, px[i], a[i]) | px[i] & 0xff000000; }); return false;
            case "hide": {
                // Squares big enough that nobody can be recognised, a little further than the shape.
                int s = Math.max(6, Math.max(w, h) / 26), nw = (w + s - 1) / s, nh = (h + s - 1) / s;
                Fx.rows(nh, (p, q) -> { for (int y = p; y < q; y++) for (int x = 0; x < nw; x++) { int x1 = Math.min(w, (x + 1) * s), y1 = Math.min(h, (y + 1) * s), r = 0, g = 0, b = 0, n = 0; boolean in = false; for (int v = y * s; v < y1; v++) for (int u = x * s; u < x1; u++) { int i = v * w + u, c = px[i]; if (a[i] > .2f) in = true; r += c >> 16 & 255; g += c >> 8 & 255; b += c & 255; n++; } if (!in) continue; int c = 0xff000000 | r / n << 16 | g / n << 8 | b / n; for (int v = y * s; v < y1; v++) Arrays.fill(px, v * w + x * s, v * w + x1, c); } });
                return false;
            }
            case "blur": { int[] near = new int[px.length]; for (int i = 0; i < near.length; i++) near[i] = Math.round(a[i] * 255) * 0x10101; Depth.soften(px, w, h, near, .75f, 1); return false; }
            case "glow": {
                float k = Math.min(1, 320f / Math.max(w, h)); int nw = Math.max(2, Math.round(w * k)), nh = Math.max(2, Math.round(h * k)); float[] s = Brain.scale(a, w, h, nw, nh), near = s.clone(), wide = s.clone(); Fx.box(near.clone(), near, nw, nh, 2); for (int i = 0; i < 2; i++) Fx.box(wide.clone(), wide, nw, nh, 6);
                float[] n = Brain.scale(near, nw, nh, w, h), m = Brain.scale(wide, nw, nh, w, h);
                Fx.rows(h, (p, q) -> { for (int i = p * w; i < q * w; i++) { if (a[i] >= 1) continue; float g = Math.min(1, n[i] * 2.6f) * (1 - a[i]), f = Math.min(1, m[i] * 1.5f) * (1 - a[i]); int c = mix(px[i] & 0xffffff, 0x4de1c1, f * .75f); px[i] = mix(c, 0xffffff, g) | px[i] & 0xff000000; } }); return false;
            }
            default: return false;
        }
    }
    private static int mix(int a, int b, float t) { int k = Math.round(t * 256), n = 256 - k; return ((a & 0xff00ff) * n + (b & 0xff00ff) * k >>> 8) & 0xff00ff | ((a & 0xff00) * n + (b & 0xff00) * k >>> 8) & 0xff00; }

    interface Look { int[] at(double t) throws IOException; int w(); int h(); }

    /** Follows whatever the points are on, from the first moment to the last. */
    static Matte make(Clip c, double from, double to, List<float[]> points, Follow f, Brain.Told told, Brain.BooleanSupplier stop) throws IOException, ai.onnxruntime.OrtException {
        // Six looks a second for short clips and fewer for long ones, so that nobody waits forever.
        double step = Math.max(1 / 6.0, (to - from) / 90); int n = Math.max(2, (int) Math.ceil((to - from) / step) + 1); double[] at = new double[n]; byte[][] of = new byte[n][];
        for (int i = 0; i < n; i++) {
            if (stop.getAsBoolean()) throw new IOException("stopped");
            at[i] = Math.min(from + i * step, Math.max(from, to - .02)); c.seek(at[i]); if (c.px == null) throw new IOException("No picture");
            of[i] = small(f.next(c.px, c.w, c.h, points)); told.at((i + 1) / (double) n);
        }
        return new Matte(at, of);
    }
}

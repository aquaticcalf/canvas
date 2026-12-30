package dev.bloodnative.tour;

import java.io.IOException;

/** Remembers the last moments of a video, for trails and for pictures in which every strip is from another time. */
final class Echo {
    private static final int MANY = 24; private final int w, h; private final short[][] of = new short[MANY][]; private final double[] at = new double[MANY]; private int next, have; private double last = -1; private final int step;
    Echo(int w, int h) { this.w = w; this.h = h; step = Math.max(1, Math.round(Math.max(w, h) / 720f)); }

    /** What happened before a moment that was jumped to is watched again, so that it looks the same as when it plays. */
    boolean wear(Clip c, Spell s, double t, double from, int[] out) throws IOException {
        double span = .35 + s.a * 1.65, each = span / (MANY - 1); int[] px = c.px;
        if (last < 0 || t < last - 1e-6 || t - last > .4) { have = 0; next = 0; last = -1; for (double q = Math.max(from, t - span); q < t - each * .5; q += each) { c.seek(q); if (c.px != null) push(c.px, q); } c.seek(t); px = c.px; if (px == null) return false; }
        if (have == 0 || t - last >= each * .95) push(px, t); if (s.kind.equals("slice")) slice(px, s, t, span, out); else trail(px, s, t, out); return true;
    }
    private void push(int[] px, double t) {
        int nw = w / step, nh = h / step; short[] o = of[next]; if (o == null) o = of[next] = new short[nw * nh]; short[] to = o; Fx.rows(nh, (p, q) -> { for (int y = p; y < q; y++) for (int x = 0, i = y * step * w, j = y * nw; x < nw; x++, i += step, j++) { int c = px[i]; to[j] = (short) (c >> 8 & 0xf800 | c >> 5 & 0x7e0 | c >> 3 & 0x1f); } }); at[next] = t; next = (next + 1) % MANY; have = Math.min(MANY, have + 1); last = t;
    }
    /** The k-th newest moment. */
    private int old(int k) { return ((next - 1 - k) % MANY + MANY) % MANY; }
    private static int wide(short v) { int r = v >> 11 & 31, g = v >> 5 & 63, b = v & 31; return (r << 3 | r >> 2) << 16 | (g << 2 | g >> 4) << 8 | b << 3 | b >> 2; }

    private void slice(int[] px, Spell s, double t, double span, int[] out) {
        int nw = w / step; boolean down = s.how.equals("down"), rings = s.how.equals("rings"); float mx = w / 2f, my = h / 2f, far = (float) Math.hypot(mx, my);
        Fx.rows(h, (p, q) -> { for (int y = p; y < q; y++) for (int x = 0; x < w; x++) {
            float back = rings ? (float) Math.hypot(x - mx, y - my) / far : down ? y / (float) h : x / (float) w, k = back * (have - 1); int i = y * w + x; if (k < .02f) { out[i] = px[i]; continue; } int a = Math.min(have - 1, (int) k), b = Math.min(have - 1, a + 1), j = Math.min(h / step - 1, y / step) * nw + Math.min(nw - 1, x / step), f = (int) ((k - a) * 256); int u = wide(of[old(a)][j]), v = wide(of[old(b)][j]); out[i] = px[i] & 0xff000000 | mix(u, v, f);
        } });
    }
    private void trail(int[] px, Spell s, double t, int[] out) {
        int nw = w / step, n = Math.min(have, 2 + Math.round(s.b * 6)); boolean colors = s.how.equals("colors"), light = s.how.equals("light"); int gap = Math.max(1, have / Math.max(1, n)); int[] tones = {0xff4d8d, 0xffb84d, 0x4de1c1, 0x4da3ff, 0xa66bff, 0xff5a3c, 0x7df2a0, 0xffe08a};
        Fx.rows(h, (p, q) -> { for (int y = p; y < q; y++) for (int x = 0; x < w; x++) {
            int i = y * w + x, j = Math.min(h / step - 1, y / step) * nw + Math.min(nw - 1, x / step), c = px[i], r = c >> 16 & 255, g = c >> 8 & 255, b = c & 255;
            // The still background is what most of the moments agree on.
            if (light) { for (int k = n; k >= 1; k--) { int o = wide(of[old(Math.min(have - 1, k * gap))][j]), f = 256 - k * 190 / (n + 1); r = Math.max(r, (o >> 16 & 255) * f >> 8); g = Math.max(g, (o >> 8 & 255) * f >> 8); b = Math.max(b, (o & 255) * f >> 8); } out[i] = c & 0xff000000 | r << 16 | g << 8 | b; continue; }
            int rest = wide(of[old(have - 1)][j]), mid = wide(of[old(have / 2)][j]), now = c & 0xffffff, still = off(rest, now) < off(rest, mid) ? off(rest, now) < off(mid, now) ? rest : mid : off(rest, mid) < off(mid, now) ? rest : mid, v = now; int here = off(now, still);
            for (int k = n; k >= 1; k--) { int o = wide(of[old(Math.min(have - 1, k * gap))][j]), d = off(o, still) - 40; if (d <= 0) continue; int f = Math.min(256, d * 5) * (n + 1 - k) / (n + 1); v = mix(v, colors ? mix(tones[(k - 1) % tones.length], o, 70) : o, f); }
            // Whoever moves is in front of their own trail.
            int front = Math.max(0, Math.min(256, (here - 40) * 5)); out[i] = c & 0xff000000 | mix(v, now, front);
        } });
    }
    private static int off(int a, int b) { return Math.abs((a >> 16 & 255) - (b >> 16 & 255)) + Math.abs((a >> 8 & 255) - (b >> 8 & 255)) + Math.abs((a & 255) - (b & 255)); }
    static int mix(int a, int b, int k) { int n = 256 - k; return ((a & 0xff00ff) * n + (b & 0xff00ff) * k >>> 8) & 0xff00ff | ((a & 0xff00) * n + (b & 0xff00) * k >>> 8) & 0xff00; }
}

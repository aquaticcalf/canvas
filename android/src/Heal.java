package dev.bloodnative.tour;

import java.util.*;

/** Fills a hole in a photo with texture from around it. PatchMatch from small to large, all on the phone. */
final class Heal {
    private static final int R = 3;

    /** Hole pixels are the ones where mask is true. The photo is changed in place. */
    static void fill(int[] px, int w, int h, boolean[] mask) {
        int x0 = w, y0 = h, x1 = -1, y1 = -1;
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) if (mask[y * w + x]) { x0 = Math.min(x0, x); x1 = Math.max(x1, x); y0 = Math.min(y0, y); y1 = Math.max(y1, y); }
        if (x1 < 0) return;
        int room = Math.max(48, Math.max(x1 - x0, y1 - y0) * 3 / 4);
        x0 = Math.max(0, x0 - room); y0 = Math.max(0, y0 - room); x1 = Math.min(w - 1, x1 + room); y1 = Math.min(h - 1, y1 + room);
        int rw = x1 - x0 + 1, rh = y1 - y0 + 1;
        float s = Math.max(1, Math.max(rw, rh) / 360f);
        int lw = Math.max(16, Math.round(rw / s)), lh = Math.max(16, Math.round(rh / s));
        int size = lw * lh;
        float[] base = new float[3 * size];
        boolean[] hole = new boolean[lw * lh];
        float sx = rw / (float) lw, sy = rh / (float) lh;
        for (int y = 0; y < lh; y++) for (int x = 0; x < lw; x++) {
            int fx = (int) (x * sx), tx = Math.max(fx + 1, (int) ((x + 1) * sx)), fy = (int) (y * sy), ty = Math.max(fy + 1, (int) ((y + 1) * sy));
            float r = 0, g = 0, b = 0; int n = 0;
            for (int v = fy; v < ty && v < rh; v++) for (int u = fx; u < tx && u < rw; u++) {
                int i = (y0 + v) * w + x0 + u;
                if (mask[i]) { hole[y * lw + x] = true; continue; }
                int c = px[i]; r += c >> 16 & 255; g += c >> 8 & 255; b += c & 255; n++;
            }
            if (n > 0) { int i = y * lw + x; base[i] = r / n; base[size + i] = g / n; base[2 * size + i] = b / n; }
        }
        List<Level> levels = new ArrayList<>();
        levels.add(new Level(base, hole, lw, lh));
        while (levels.size() < 6) {
            Level top = levels.get(levels.size() - 1);
            if (Math.min(top.w, top.h) < 28 || top.depth() < 3) break;
            levels.add(top.half());
        }
        Level up = null;
        for (int i = levels.size() - 1; i >= 0; i--) {
            Level l = levels.get(i);
            l.start(up);
            int rounds = i == 0 ? 3 : 5 + i;
            for (int k = 0; k < rounds; k++) { l.search(k); l.vote(); }
            up = l;
        }
        paste(px, w, h, mask, x0, y0, rw, rh, up, sx, sy);
    }

    /** Copies real pixels at full size, using where the small version found its matches. */
    private static void paste(int[] px, int w, int h, boolean[] mask, int x0, int y0, int rw, int rh, Level l, float sx, float sy) {
        int[] from = px.clone();
        Fx.rows(rh, (a, b) -> {
            for (int y = a; y < b; y++) for (int x = 0; x < rw; x++) {
                int at = (y0 + y) * w + x0 + x;
                if (!mask[at]) continue;
                int lx = Math.min(l.w - 1, (int) (x / sx)), ly = Math.min(l.h - 1, (int) (y / sy));
                float r = 0, g = 0, bl = 0, sum = 0;
                for (int v = -1; v <= 1; v++) for (int u = -1; u <= 1; u++) {
                    int cx = lx + u, cy = ly + v;
                    if (cx < 0 || cy < 0 || cx >= l.w || cy >= l.h) continue;
                    int m = l.match[cy * l.w + cx];
                    if (m < 0) continue;
                    int qx = x0 + Math.round(x + (m % l.w - cx) * sx), qy = y0 + Math.round(y + (m / l.w - cy) * sy);
                    if (qx < 0 || qy < 0 || qx >= w || qy >= h || mask[qy * w + qx]) continue;
                    float k = (u == 0 && v == 0 ? 4 : 1) / (1 + l.cost[cy * l.w + cx] * .002f);
                    int c = from[qy * w + qx];
                    r += (c >> 16 & 255) * k; g += (c >> 8 & 255) * k; bl += (c & 255) * k; sum += k;
                }
                int i = ly * l.w + lx, size = l.w * l.h;
                px[at] = sum > 0 ? from[at] & 0xff000000 | Fx.clamp(r / sum) << 16 | Fx.clamp(g / sum) << 8 | Fx.clamp(bl / sum)
                    : from[at] & 0xff000000 | Fx.clamp(l.c[i]) << 16 | Fx.clamp(l.c[size + i]) << 8 | Fx.clamp(l.c[2 * size + i]);
            }
        });
    }

    private static final class Level {
        final int w, h, n;
        /** Red, then green, then blue. */
        float[] c, next;
        /** Real pixels count more than guessed ones, so the edges decide. */
        final float[] heavy;
        final boolean[] hole;
        final boolean[] good;
        final int[] match, todo;
        final float[] cost;
        private int[] sources;

        Level(float[] c, boolean[] hole, int w, int h) {
            this.c = c; this.hole = hole; this.w = w; this.h = h; n = w * h;
            next = c.clone(); heavy = new float[n];
            for (int i = 0; i < n; i++) heavy[i] = hole[i] ? 1f : 2.2f;
            match = new int[w * h]; cost = new float[w * h]; good = new boolean[w * h];
            Arrays.fill(match, -1);
            int nears = 0, goods = 0;
            int[] near = new int[w * h];
            for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
                boolean touches = false, clean = x >= R && y >= R && x < w - R && y < h - R;
                for (int v = -R; v <= R; v++) for (int u = -R; u <= R; u++) {
                    int q = (y + v) * w + x + u;
                    if (x + u >= 0 && y + v >= 0 && x + u < w && y + v < h && hole[q]) touches = true;
                }
                if (touches) near[nears++] = y * w + x;
                else if (clean) { good[y * w + x] = true; goods++; }
            }
            todo = Arrays.copyOf(near, nears);
            sources = new int[goods];
            for (int i = 0, k = 0; i < good.length; i++) if (good[i]) sources[k++] = i;
        }

        int depth() {
            int most = 0;
            for (int y = 0; y < h; y++) { int run = 0; for (int x = 0; x < w; x++) { run = hole[y * w + x] ? run + 1 : 0; most = Math.max(most, run); } }
            return most / 2;
        }

        Level half() {
            int nw = w / 2, nh = h / 2;
            float[] small = new float[3 * nw * nh];
            boolean[] m = new boolean[nw * nh];
            for (int y = 0; y < nh; y++) for (int x = 0; x < nw; x++) {
                int k = 0; float[] sum = new float[3];
                for (int v = 0; v < 2; v++) for (int u = 0; u < 2; u++) {
                    int i = (2 * y + v) * w + 2 * x + u;
                    if (hole[i]) continue;
                    for (int q = 0; q < 3; q++) sum[q] += c[q * n + i];
                    k++;
                }
                m[y * nw + x] = k < 3;
                for (int q = 0; q < 3; q++) small[q * nw * nh + y * nw + x] = k == 0 ? 0 : sum[q] / k;
            }
            return new Level(small, m, nw, nh);
        }

        void start(Level small) {
            Random random = new Random(7);
            if (sources.length == 0) return;
            if (small == null) { diffuse(); for (int i : todo) match[i] = sources[random.nextInt(sources.length)]; }
            else {
                for (int i : todo) {
                    int x = i % w, y = i / w, sx = Math.min(small.w - 1, x / 2), sy = Math.min(small.h - 1, y / 2), s = sy * small.w + sx, m = small.match[s];
                    if (hole[i]) for (int q = 0; q < 3; q++) c[q * n + i] = small.c[q * small.n + s];
                    int t = m < 0 ? i : Math.min(h - 1, m / small.w * 2 + y % 2) * w + Math.min(w - 1, m % small.w * 2 + x % 2);
                    match[i] = good[t] ? t : sources[random.nextInt(sources.length)];
                }
            }
            search(-1);
        }

        private void diffuse() {
            float[] mean = new float[3]; int seen = 0;
            for (int i = 0; i < hole.length; i++) if (!hole[i]) { seen++; for (int q = 0; q < 3; q++) mean[q] += c[q * n + i]; }
            for (int i = 0; i < hole.length; i++) if (hole[i]) for (int q = 0; q < 3; q++) c[q * n + i] = mean[q] / Math.max(1, seen);
            for (int k = 0; k < 200; k++) for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
                int i = y * w + x;
                if (!hole[i]) continue;
                int a = x > 0 ? i - 1 : i, b = x < w - 1 ? i + 1 : i, d = y > 0 ? i - w : i, e = y < h - 1 ? i + w : i;
                for (int q = 0, o = 0; q < 3; q++, o += n) c[o + i] = (c[o + a] + c[o + b] + c[o + d] + c[o + e]) / 4;
            }
        }

        void search(int round) {
            if (sources.length == 0) return;
            Fx.rows(todo.length, (from, to) -> Pixels.must(Pixels.search(c, heavy, good, todo, match, cost, w, h, round, from, to)));
        }

        void vote() {
            if (sources.length == 0) return;
            float[] trust = new float[n];
            for (int i : todo) trust[i] = (float) Math.exp(-cost[i] / 12000f) + 1e-6f;
            System.arraycopy(c, 0, next, 0, c.length);
            Fx.rows(todo.length, (from, to) -> Pixels.must(Pixels.vote(c, next, hole, todo, match, trust, w, h, from, to)));
            float[] was = c; c = next; next = was;
        }
    }
}

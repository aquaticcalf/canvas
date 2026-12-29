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
        float[][] base = new float[3][lw * lh];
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
            if (n > 0) { base[0][y * lw + x] = r / n; base[1][y * lw + x] = g / n; base[2][y * lw + x] = b / n; }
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
                int i = ly * l.w + lx;
                px[at] = sum > 0 ? from[at] & 0xff000000 | Fx.clamp(r / sum) << 16 | Fx.clamp(g / sum) << 8 | Fx.clamp(bl / sum)
                    : from[at] & 0xff000000 | Fx.clamp(l.c[0][i]) << 16 | Fx.clamp(l.c[1][i]) << 8 | Fx.clamp(l.c[2][i]);
            }
        });
    }

    private static final class Level {
        final int w, h;
        final float[][] c;
        final boolean[] hole;
        final boolean[] good;
        final int[] match, todo;
        final float[] cost;
        private int[] sources;

        Level(float[][] c, boolean[] hole, int w, int h) {
            this.c = c; this.hole = hole; this.w = w; this.h = h;
            match = new int[w * h]; cost = new float[w * h]; good = new boolean[w * h];
            Arrays.fill(match, -1);
            int n = 0, goods = 0;
            int[] near = new int[w * h];
            for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
                boolean touches = false, clean = x >= R && y >= R && x < w - R && y < h - R;
                for (int v = -R; v <= R; v++) for (int u = -R; u <= R; u++) {
                    int q = (y + v) * w + x + u;
                    if (x + u >= 0 && y + v >= 0 && x + u < w && y + v < h && hole[q]) touches = true;
                }
                if (touches) near[n++] = y * w + x;
                else if (clean) { good[y * w + x] = true; goods++; }
            }
            todo = Arrays.copyOf(near, n);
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
            float[][] n = new float[3][nw * nh];
            boolean[] m = new boolean[nw * nh];
            for (int y = 0; y < nh; y++) for (int x = 0; x < nw; x++) {
                int k = 0; float[] sum = new float[3];
                for (int v = 0; v < 2; v++) for (int u = 0; u < 2; u++) {
                    int i = (2 * y + v) * w + 2 * x + u;
                    if (hole[i]) continue;
                    for (int q = 0; q < 3; q++) sum[q] += c[q][i];
                    k++;
                }
                m[y * nw + x] = k < 3;
                for (int q = 0; q < 3; q++) n[q][y * nw + x] = k == 0 ? 0 : sum[q] / k;
            }
            return new Level(n, m, nw, nh);
        }

        void start(Level small) {
            Random random = new Random(7);
            if (sources.length == 0) return;
            if (small == null) { diffuse(); for (int i : todo) match[i] = sources[random.nextInt(sources.length)]; }
            else {
                for (int i : todo) {
                    int x = i % w, y = i / w, sx = Math.min(small.w - 1, x / 2), sy = Math.min(small.h - 1, y / 2), s = sy * small.w + sx, m = small.match[s];
                    if (hole[i]) for (int q = 0; q < 3; q++) c[q][i] = small.c[q][s];
                    int t = m < 0 ? i : Math.min(h - 1, m / small.w * 2 + y % 2) * w + Math.min(w - 1, m % small.w * 2 + x % 2);
                    match[i] = good[t] ? t : sources[random.nextInt(sources.length)];
                }
            }
            for (int i : todo) cost[i] = cost(i, match[i], Float.MAX_VALUE);
        }

        private void diffuse() {
            float[] mean = new float[3]; int n = 0;
            for (int i = 0; i < hole.length; i++) if (!hole[i]) { n++; for (int q = 0; q < 3; q++) mean[q] += c[q][i]; }
            for (int i = 0; i < hole.length; i++) if (hole[i]) for (int q = 0; q < 3; q++) c[q][i] = mean[q] / Math.max(1, n);
            for (int k = 0; k < 200; k++) for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
                int i = y * w + x;
                if (!hole[i]) continue;
                int a = x > 0 ? i - 1 : i, b = x < w - 1 ? i + 1 : i, d = y > 0 ? i - w : i, e = y < h - 1 ? i + w : i;
                for (int q = 0; q < 3; q++) c[q][i] = (c[q][a] + c[q][b] + c[q][d] + c[q][e]) / 4;
            }
        }

        private float cost(int a, int b, float stop) {
            int ax = a % w, ay = a / w;
            float sum = 0;
            for (int v = -R; v <= R; v++) {
                int y = ay + v;
                if (y < 0 || y >= h) { sum += 2000; continue; }
                for (int u = -R; u <= R; u++) {
                    int x = ax + u;
                    if (x < 0 || x >= w) { sum += 300; continue; }
                    int i = y * w + x, j = b + v * w + u;
                    float dr = c[0][i] - c[0][j], dg = c[1][i] - c[1][j], db = c[2][i] - c[2][j];
                    // Real pixels count more than guessed ones, so the edges decide.
                    sum += (dr * dr + dg * dg + db * db) * (hole[i] ? 1f : 2.2f);
                }
                if (sum > stop) return sum;
            }
            return sum;
        }

        void search(int round) {
            if (sources.length == 0) return;
            boolean back = round % 2 == 1;
            Fx.rows(todo.length, (from, to) -> {
                Random random = new Random(31L * round + from);
                for (int k = 0; k < to - from; k++) {
                    int i = todo[back ? to - 1 - k : from + k], x = i % w, y = i / w, step = back ? 1 : -1;
                    float best = cost(i, match[i], Float.MAX_VALUE); int at = match[i];
                    if (x + step >= 0 && x + step < w && match[i + step] >= 0) {
                        int t = match[i + step] - step;
                        if (t >= 0 && t < good.length && good[t]) { float v = cost(i, t, best); if (v < best) { best = v; at = t; } }
                    }
                    if (y + step >= 0 && y + step < h && match[i + step * w] >= 0) {
                        int t = match[i + step * w] - step * w;
                        if (t >= 0 && t < good.length && good[t]) { float v = cost(i, t, best); if (v < best) { best = v; at = t; } }
                    }
                    for (int r = Math.max(w, h); r >= 1; r /= 2) {
                        int tx = at % w + random.nextInt(2 * r + 1) - r, ty = at / w + random.nextInt(2 * r + 1) - r;
                        if (tx < 0 || ty < 0 || tx >= w || ty >= h) continue;
                        int t = ty * w + tx;
                        if (!good[t]) continue;
                        float v = cost(i, t, best);
                        if (v < best) { best = v; at = t; }
                    }
                    match[i] = at; cost[i] = best;
                }
            });
        }

        void vote() {
            if (sources.length == 0) return;
            float[][] next = {c[0].clone(), c[1].clone(), c[2].clone()};
            Fx.rows(todo.length, (from, to) -> {
                for (int k = from; k < to; k++) {
                    int i = todo[k];
                    if (!hole[i]) continue;
                    int x = i % w, y = i / w;
                    float r = 0, g = 0, b = 0, sum = 0;
                    for (int v = -R; v <= R; v++) for (int u = -R; u <= R; u++) {
                        int px = x + u, py = y + v;
                        if (px < 0 || py < 0 || px >= w || py >= h) continue;
                        int p = py * w + px, m = match[p];
                        if (m < 0) continue;
                        int s = m - v * w - u;
                        float weight = (float) Math.exp(-cost[p] / 12000f) + 1e-6f;
                        r += c[0][s] * weight; g += c[1][s] * weight; b += c[2][s] * weight; sum += weight;
                    }
                    if (sum > 0) { next[0][i] = r / sum; next[1][i] = g / sum; next[2][i] = b / sum; }
                }
            });
            for (int q = 0; q < 3; q++) System.arraycopy(next[q], 0, c[q], 0, next[q].length);
        }
    }
}

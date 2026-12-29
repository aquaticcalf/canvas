package dev.bloodnative.tour;

import android.graphics.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** What is near and what is far in a photo: the background gets blurry, and the photo moves as if it had depth. */
final class Depth {
    /** Blurs everything the further it is from what should be sharp. `near` is a grey picture, white is close. */
    static void soften(int[] px, int w, int h, int[] near, float soft, float focus) {
        float[] far = new float[w * h];
        Fx.rows(h, (a, b) -> { for (int i = a * w; i < b * w; i++) { float d = Math.abs(focus - (near[i] >> 8 & 255) / 255f) - .16f; d = Math.max(0, Math.min(1, d / .42f)); far[i] = d * d * (3 - 2 * d); } });
        float[][] some = level(px, far, w, h, Math.min(1, 720f / Math.max(w, h)), soft * .014f), most = level(px, far, w, h, Math.min(1, 360f / Math.max(w, h)), soft * .04f);
        Fx.rows(h, (a, b) -> {
            float[] p = new float[3], q = new float[3];
            for (int y = a; y < b; y++) for (int x = 0; x < w; x++) {
                int i = y * w + x; float f = far[i]; if (f < .01f) continue;
                pick(some, x, y, w, h, p); pick(most, x, y, w, h, q); int c = px[i], out = c & 0xff000000;
                for (int k = 0; k < 3; k++) { float v = c >> (16 - 8 * k) & 255; v = f < .5f ? v + (p[k] - v) * f * 2 : p[k] + (q[k] - p[k]) * (f * 2 - 1); out |= Fx.clamp(v) << (16 - 8 * k); }
                px[i] = out;
            }
        });
    }

    /** A small and blurry copy. What is sharp doesn't count, so nobody gets a halo of their own shirt. */
    private static float[][] level(int[] px, float[] far, int w, int h, float k, float part) {
        int nw = Math.max(2, Math.round(w * k)), nh = Math.max(2, Math.round(h * k)), n = nw * nh, r = Math.max(1, Math.round(part * Math.max(nw, nh))); float[][] c = new float[4][n];
        Fx.rows(nh, (a, b) -> {
            for (int y = a; y < b; y++) for (int x = 0; x < nw; x++) {
                int x0 = (int) ((long) x * w / nw), x1 = Math.max(x0 + 1, (int) ((long) (x + 1) * w / nw)), y0 = (int) ((long) y * h / nh), y1 = Math.max(y0 + 1, (int) ((long) (y + 1) * h / nh)); float s0 = 0, s1 = 0, s2 = 0, all = 0; int m = 0;
                for (int v = y0; v < y1; v++) for (int u = x0; u < x1; u++) { int i = v * w + u, p = px[i]; float f = far[i] + .004f; s0 += (p >> 16 & 255) * f; s1 += (p >> 8 & 255) * f; s2 += (p & 255) * f; all += f; m++; }
                int i = y * nw + x; c[0][i] = s0 / m; c[1][i] = s1 / m; c[2][i] = s2 / m; c[3][i] = all / m;
            }
        });
        for (float[] one : c) for (int pass = 0; pass < 3; pass++) Fx.box(one.clone(), one, nw, nh, r);
        for (int i = 0; i < n; i++) for (int q = 0; q < 3; q++) c[q][i] /= c[3][i];
        c[3] = new float[]{nw, nh}; return c;
    }
    private static void pick(float[][] c, int x, int y, int w, int h, float[] out) {
        int nw = (int) c[3][0], nh = (int) c[3][1]; float fx = Math.max(0, Math.min(nw - 1.001f, (x + .5f) * nw / w - .5f)), fy = Math.max(0, Math.min(nh - 1.001f, (y + .5f) * nh / h - .5f)); int ax = (int) fx, ay = (int) fy, i = ay * nw + ax; fx -= ax; fy -= ay;
        for (int q = 0; q < 3; q++) out[q] = (c[q][i] * (1 - fx) + c[q][i + 1] * fx) * (1 - fy) + (c[q][i + nw] * (1 - fx) + c[q][i + nw + 1] * fx) * fy;
    }

    // ---- photos that move

    static final int MESH = 48;
    private static final Map<String, float[]> grids = new ConcurrentHashMap<>();
    /** How near the photo is at every crossing of a net. Null until it has been read. */
    static float[] grid(File f, boolean wait, Runnable done) {
        String k = f.getPath(); float[] g = grids.get(k); if (g != null) return g;
        if (wait) { g = read(f); grids.put(k, g); return g; }
        Photos.get(k + "|net", () -> { grids.put(k, read(f)); return Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888); }, done); return null;
    }
    private static float[] read(File f) {
        int n = MESH + 1; float[] g = new float[n * n], small = new float[g.length];
        try {
            int[] px = Photos.decodeMask(f, n * 3, n * 3); 
            // The nearest of nine, so that the edge of someone moves along with them and only the background stretches.
            for (int y = 0; y < n; y++) for (int x = 0; x < n; x++) { int most = 0; for (int v = 0; v < 3; v++) for (int u = 0; u < 3; u++) most = Math.max(most, px[(y * 3 + v) * n * 3 + x * 3 + u] >> 8 & 255); small[y * n + x] = most / 255f; }
            Fx.box(small, g, n, n, 1);
        } catch (IOException | RuntimeException e) { android.util.Log.w("Canvas", "No depth in " + f, e); }
        return g;
    }

    /** The net of a photo at a moment, in units of the photo. Near things sway more than far ones. */
    static float[] net(float[] grid, float t, float w, float h) {
        int n = MESH + 1; float[] v = new float[2 * n * n]; float a = (float) (t * Math.PI / 2), dx = (float) Math.sin(a) * .032f * w, dy = (float) Math.sin(a * 2) * .011f * h, big = 1.05f + .014f * (1 - (float) Math.cos(a));
        for (int y = 0; y < n; y++) for (int x = 0; x < n; x++) { int i = y * n + x; float near = grid[i] - .45f, k = big + near * .02f; v[2 * i] = ((x / (float) MESH - .5f) * k + .5f) * w + near * dx; v[2 * i + 1] = ((y / (float) MESH - .5f) * k + .5f) * h + near * dy; }
        return v;
    }

    // ---- colors

    /** The main colors of a photo, the most common first, without near twins. */
    static List<Integer> tones(int[] px) {
        float[][] mid = new float[14][]; Random random = new Random(3); for (int i = 0; i < mid.length; i++) mid[i] = lab(px[random.nextInt(px.length)]);
        int step = Math.max(1, px.length / 6000); float[][] all = new float[px.length / step][]; for (int i = 0; i < all.length; i++) all[i] = lab(px[i * step]); int[] many = new int[mid.length];
        for (int round = 0; round < 12; round++) {
            float[][] sum = new float[mid.length][3]; Arrays.fill(many, 0);
            for (float[] p : all) { int best = 0; float least = 1e9f; for (int k = 0; k < mid.length; k++) { float d = far(p, mid[k]); if (d < least) { least = d; best = k; } } many[best]++; for (int q = 0; q < 3; q++) sum[best][q] += p[q]; }
            for (int k = 0; k < mid.length; k++) if (many[k] > 0) for (int q = 0; q < 3; q++) mid[k][q] = sum[k][q] / many[k];
        }
        Integer[] order = new Integer[mid.length]; for (int i = 0; i < order.length; i++) order[i] = i;
        // Strong colors are worth more than their share.
        float[] worth = new float[mid.length]; for (int i = 0; i < worth.length; i++) worth[i] = many[i] / (float) all.length * (1 + (float) Math.hypot(mid[i][1], mid[i][2]) * 6);
        Arrays.sort(order, (a, b) -> Float.compare(worth[b], worth[a])); List<float[]> kept = new ArrayList<>(); List<Integer> out = new ArrayList<>();
        for (int i : order) { if (many[i] < all.length / 200 || out.size() >= 8) continue; boolean twin = false; for (float[] k : kept) if (far(k, mid[i]) < .006f) twin = true; if (!twin) { kept.add(mid[i]); out.add(rgb(mid[i])); } }
        return out;
    }
    private static float far(float[] a, float[] b) { float x = a[0] - b[0], y = a[1] - b[1], z = a[2] - b[2]; return x * x + 2 * (y * y + z * z); }
    private static float line(int v) { float x = v / 255f; return x <= .04045f ? x / 12.92f : (float) Math.pow((x + .055f) / 1.055f, 2.4); }
    /** Oklab, where equal steps look equal. */
    private static float[] lab(int c) {
        float r = line(c >> 16 & 255), g = line(c >> 8 & 255), b = line(c & 255);
        float l = (float) Math.cbrt(.4122214708f * r + .5363325363f * g + .0514459929f * b), m = (float) Math.cbrt(.2119034982f * r + .6806995451f * g + .1073969566f * b), s = (float) Math.cbrt(.0883024619f * r + .2817188376f * g + .6299787005f * b);
        return new float[]{.2104542553f * l + .793617785f * m - .0040720468f * s, 1.9779984951f * l - 2.428592205f * m + .4505937099f * s, .0259040371f * l + .7827717662f * m - .808675766f * s};
    }
    private static int rgb(float[] p) {
        float l = p[0] + .3963377774f * p[1] + .2158037573f * p[2], m = p[0] - .1055613458f * p[1] - .0638541728f * p[2], s = p[0] - .0894841775f * p[1] - 1.291485548f * p[2]; l = l * l * l; m = m * m * m; s = s * s * s;
        return 0xff000000 | bend(4.0767416621f * l - 3.3077115913f * m + .2309699292f * s) << 16 | bend(-1.2684380046f * l + 2.6097574011f * m - .3413193965f * s) << 8 | bend(-.0041960863f * l - .7034186147f * m + 1.707614701f * s);
    }
    private static int bend(float v) { v = Math.max(0, Math.min(1, v)); return Math.round(255 * (v <= .0031308f ? 12.92f * v : 1.055f * (float) Math.pow(v, 1 / 2.4) - .055f)); }
}

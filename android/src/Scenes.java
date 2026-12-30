package dev.bloodnative.tour;

import ai.onnxruntime.*;
import android.graphics.Bitmap;
import java.io.*;
import java.nio.*;
import java.util.*;
import org.json.*;

/** Watches videos to find things in them: a spot to pin words to, who to follow, a loop without a seam. And it makes the frames a camera missed. */
final class Scenes {
    /** Small grey pictures of a part of a video. */
    private static final class Greys { int w, h; double[] at; float[][] of; }
    private static Greys greys(File f, String kind, double from, double to, double step, int side, Brain.Told told) throws IOException {
        Greys g = new Greys(); int n = Math.max(2, (int) Math.ceil((to - from) / step)); g.at = new double[n]; g.of = new float[n][];
        try (Clip c = Clip.open(f, kind, Math.max(320, side))) {
            for (int i = 0; i < n; i++) {
                if (Film.stop) throw new IOException("stopped"); g.at[i] = Math.min(to - .01, from + i * step); c.seek(g.at[i]); if (c.px == null) throw new IOException("No picture"); if (g.w == 0) { float k = Math.min(1, side / (float) Math.max(c.w, c.h)); g.w = Math.max(8, Math.round(c.w * k)); g.h = Math.max(8, Math.round(c.h * k)); }
                float[] all = new float[c.w * c.h]; for (int j = 0; j < all.length; j++) { int p = c.px[j]; all[j] = ((p >> 16 & 255) * .299f + (p >> 8 & 255) * .587f + (p & 255) * .114f) / 255; } int r = c.w / g.w / 2; if (r > 0) Fx.box(all.clone(), all, c.w, c.h, r); g.of[i] = Brain.scale(all, c.w, c.h, g.w, g.h); if (told != null) told.at((i + 1.0) / n);
            }
        }
        return g;
    }

    /** Where a spot of the video is at every moment, starting from where it is at `now`. Everything goes from 0 to 1. */
    static JSONArray pin(File f, String kind, double from, double to, double now, float x, float y) throws IOException, JSONException {
        double step = Math.max(.1, (to - from) / 160); Greys g = greys(f, kind, from, to, step, 384, p -> Store.progress(p * .8)); int n = g.at.length, start = 0; for (int i = 0; i < n; i++) if (Math.abs(g.at[i] - now) < Math.abs(g.at[start] - now)) start = i; float[][] at = new float[n][]; at[start] = new float[]{x * g.w, y * g.h};
        for (int way = 1; way >= -1; way -= 2) {
            float[] first = patch(g, start, at[start][0], at[start][1]), like = first.clone(); float vx = 0, vy = 0;
            for (int i = start + way; i >= 0 && i < n; i += way) {
                float[] was = at[i - way]; float gx = was[0] + vx, gy = was[1] + vy, best = -2, bx = gx, by = gy; int reach = Math.max(10, g.w / 14);
                for (int dy = -reach; dy <= reach; dy += 2) for (int dx = -reach; dx <= reach; dx += 2) { float v = same(g, i, gx + dx, gy + dy, like, 2) - (float) Math.hypot(dx, dy) / reach * .06f; if (v > best) { best = v; bx = gx + dx; by = gy + dy; } }
                float cx = bx, cy = by; best = -2; for (int dy = -4; dy <= 4; dy++) for (int dx = -4; dx <= 4; dx++) { float v = same(g, i, cx + dx * .5f, cy + dy * .5f, like, 1); if (v > best) { best = v; bx = cx + dx * .5f; by = cy + dy * .5f; } }
                // When it is hidden for a moment the pin waits where it was.
                if (best < .45f) { at[i] = new float[]{was[0], was[1]}; vx *= .5f; vy *= .5f; continue; } vx = (bx - was[0]) * .6f; vy = (by - was[1]) * .6f; at[i] = new float[]{bx, by}; if (best > .7f) { float[] here = patch(g, i, bx, by); for (int k = 0; k < like.length; k++) like[k] = like[k] * .82f + here[k] * .1f + first[k] * .08f; }
            }
        }
        JSONArray out = new JSONArray(); for (int i = 0; i < n; i++) { float sx = 0, sy = 0, m = 0; for (int k = Math.max(0, i - 1); k <= Math.min(n - 1, i + 1); k++) { float q = k == i ? 2 : 1; sx += at[k][0] * q; sy += at[k][1] * q; m += q; } out.put(new JSONArray().put(g.at[i]).put(sx / m / g.w).put(sy / m / g.h)); } return out;
    }
    private static final int R = 13;
    private static float dot(Greys g, int i, float x, float y) { x = Math.max(0, Math.min(g.w - 1.001f, x)); y = Math.max(0, Math.min(g.h - 1.001f, y)); int u = (int) x, v = (int) y, j = v * g.w + u; x -= u; y -= v; float[] a = g.of[i]; int r = u + 1 < g.w ? 1 : 0, d = v + 1 < g.h ? g.w : 0; float p = a[j] + (a[j + r] - a[j]) * x, q = a[j + d] + (a[j + d + r] - a[j + d]) * x; return p + (q - p) * y; }
    private static float[] patch(Greys g, int i, float x, float y) { int n = 2 * R + 1; float[] p = new float[n * n]; for (int v = 0; v < n; v++) for (int u = 0; u < n; u++) p[v * n + u] = dot(g, i, x + u - R, y + v - R); return p; }
    /** How alike two spots are, whatever the light: 1 is the same, 0 has nothing to do with it. */
    private static float same(Greys g, int i, float x, float y, float[] like, int step) {
        int n = 2 * R + 1, c = 0; double a = 0, b = 0, aa = 0, bb = 0, ab = 0; for (int v = 0; v < n; v += step) for (int u = 0; u < n; u += step) { double p = dot(g, i, x + u - R, y + v - R), q = like[v * n + u]; a += p; b += q; aa += p * p; bb += q * q; ab += p * q; c++; } double va = aa - a * a / c, vb = bb - b * b / c; return va * vb < 1e-9 ? 0 : (float) ((ab - a * b / c) / Math.sqrt(va * vb));
    }

    /** The two moments that look and move most alike, so that the video can go round forever. */
    static JSONObject loop(File f, String kind, double from, double to) throws IOException, JSONException {
        double long_ = Math.min(to - from, 24), step = Math.max(1 / 15.0, long_ / 240); Greys g = greys(f, kind, from, from + long_, step, 64, Store::progress); int n = g.at.length, least = Math.max(3, (int) Math.ceil(Math.max(.8, Math.min(long_ * .35, 3)) / step)); double best = 9; int a = 0, b = n - 1;
        for (int i = 0; i + 1 < n; i++) for (int j = i + least; j < n; j++) { double d = off(g.of[i], g.of[j]) * 1.0 + (j + 1 < n ? off(g.of[i + 1], g.of[j + 1]) : .02) + (i > 0 ? off(g.of[i - 1], g.of[j - 1]) : .02) - .012 * (j - i) / n; if (d < best) { best = d; a = i; b = j; } }
        return new JSONObject().put("from", g.at[a]).put("to", g.at[b]).put("off", off(g.of[a], g.of[b]));
    }
    private static double off(float[] a, float[] b) { double s = 0; for (int i = 0; i < a.length; i++) { double d = a[i] - b[i]; s += d * d; } return Math.sqrt(s / a.length); }

    /** The middle and the size of a face, or else of whoever the picture is about: x, y and how tall. Null when there is nobody. */
    static float[] who(Bitmap b) throws OrtException, IOException {
        List<Eyes.Face> all = Eyes.faces(b); if (!all.isEmpty()) { Eyes.Face big = all.get(0); for (Eyes.Face f : all) if (f.w * f.h > big.w * big.h) big = f; return new float[]{big.x + big.w / 2, big.y + big.h / 2, big.h, 1}; }
        float[] a = Brain.subject(b); if (a == null) return null; int w = b.getWidth(), h = b.getHeight(); double x = 0, y = 0, n = 0; int top = h, end = 0; for (int i = 0; i < a.length; i++) if (a[i] > .5f) { x += i % w; y += i / w; n++; top = Math.min(top, i / w); end = Math.max(end, i / w); } return n < 20 ? null : new float[]{(float) (x / n / w), (float) (y / n / h), (end - top + 1f) / h, 0};
    }
    /** Who the video is about, a few times on its way: time, x and y. */
    static JSONArray middle(File f, String kind, double from, double to) throws Exception {
        double step = Math.max(.5, (to - from) / 24); List<double[]> all = new ArrayList<>(); try (Clip c = Clip.open(f, kind, 480)) { for (double t = from; t < to; t += step) { if (Film.stop) throw new IOException("stopped"); c.seek(t); if (c.px == null) break; float[] w = who(Gif.bitmap(c.px, c.w, c.h)); if (w != null) all.add(new double[]{t, w[0], w[1]}); Store.progress((t - from) / (to - from)); } } if (all.isEmpty()) throw new IOException("nothing");
        JSONArray out = new JSONArray(); for (int i = 0; i < all.size(); i++) { double x = 0, y = 0, n = 0; for (int k = Math.max(0, i - 2); k <= Math.min(all.size() - 1, i + 2); k++) { double q = 3 - Math.abs(k - i); x += all.get(k)[1] * q; y += all.get(k)[2] * q; n += q; } out.put(new JSONArray().put(all.get(i)[0]).put(x / n).put(y / n)); } return out;
    }

    /** Stills of whoever is in the video, cut out, at some moments of it. */
    static JSONArray clones(File home, Doc.Layer l, double[] at) throws Exception {
        JSONArray out = new JSONArray(); try (Clip c = Clip.open(new File(home, l.src), l.clip, 1280)) {
            for (int i = 0; i < at.length; i++) { if (Film.stop) throw new IOException("stopped"); c.seek(at[i]); if (c.px == null) continue; Bitmap b = Gif.bitmap(c.px, c.w, c.h); float[] a = Brain.subject(b); Store.progress((i + 1.0) / at.length); if (a == null) continue; String src = Magic.name("photo", ".jpg"), mask = Magic.name("mask", ".png"); try (OutputStream o = new FileOutputStream(new File(home, src))) { b.compress(Bitmap.CompressFormat.JPEG, 93, o); } Brain.save(a, b.getWidth(), b.getHeight(), new File(home, mask)); out.put(new JSONObject().put("src", src).put("mask", mask).put("at", at[i])); }
        } if (out.length() == 0) throw new IOException("nothing"); return out;
    }

    // ---- the frames a camera missed

    /** A new, slower video with frames between the frames. */
    static JSONObject smooth(File home, Doc.Layer l, float speed) throws IOException, JSONException {
        double long_ = (l.clipTo - l.clipFrom) / speed; int w, h; try (Clip c = Clip.open(new File(home, l.src), l.clip, Between.SIDE)) { w = c.w; h = c.h; } String to = Magic.name("video", ".mp4");
        JSONObject layer = new JSONObject().put("id", 1).put("kind", "image").put("x", w / 2f).put("y", h / 2f).put("w", w).put("h", h).put("src", l.src).put("clip", "between:" + l.clip).put("clip_from", l.clipFrom).put("clip_to", l.clipTo).put("clip_long", l.clipTo).put("speed", speed).put("volume", 0);
        JSONObject doc = new JSONObject().put("width", w).put("height", h).put("pages", new JSONArray().put(new JSONObject().put("id", 1).put("seconds", long_).put("layers", new JSONArray().put(layer)))); Film.mp4(new Reel(doc, home), new File(home, to), Math.min(w, h), 30, Store::progress); return new JSONObject().put("src", to).put("w", w).put("h", h).put("clip", "video").put("long", long_);
    }

    /** A video that has a frame for every moment. What lies between two real ones is made up. */
    static final class Between extends Clip {
        static final int SIDE = 640; private final Clip in; private int[] a, b, out; private double ta = -1, tb = -1, shown = -1; private boolean over, jumps;
        Between(File f, String kind) throws IOException { in = Clip.open(f, kind, SIDE); w = in.w; h = in.h; seconds = in.seconds; }
        @Override boolean seek(double t) throws IOException {
            if (t < ta || ta < 0) { in.seek(t); if (in.px == null) return false; a = in.px.clone(); ta = t; over = false; next(); }
            while (!over && t >= tb) { int[] c = a; a = b; ta = tb; b = c; next(); } if (Math.abs(t - shown) < 1e-6) return false; shown = t; double p = over || jumps ? over || t - ta < (tb - ta) / 2 ? 0 : 1 : (t - ta) / (tb - ta); if (p < .06) px = a; else if (p > .94) px = b; else try { px = out = between(a, b, w, h, (float) p, out); } catch (OrtException e) { throw new IOException("between", e); } return true;
        }
        private void next() throws IOException { for (double q = ta + 1 / 240.0; q < ta + .5; q += 1 / 240.0) if (in.seek(q)) { if (b == null || b == a) b = new int[a.length]; System.arraycopy(in.px, 0, b, 0, b.length); tb = q; long d = 0; for (int i = 0; i < a.length; i += 13) d += Math.abs((a[i] >> 8 & 255) - (b[i] >> 8 & 255)); jumps = d / (a.length / 13.0) > 52; return; } over = true; tb = Double.MAX_VALUE; b = a; }
        @Override public void close() { in.close(); }
    }
    static int[] between(int[] a, int[] b, int w, int h, float p, int[] out) throws OrtException, IOException {
        int nw = (w + 63) / 64 * 64, nh = (h + 63) / 64 * 64, n = nw * nh; FloatBuffer one = Brain.floats(3 * n), two = Brain.floats(3 * n); for (int q = 16; q >= 0; q -= 8) for (int y = 0; y < nh; y++) for (int x = 0; x < nw; x++) { int i = Math.min(h - 1, y) * w + Math.min(w - 1, x); one.put((a[i] >> q & 255) / 255f); two.put((b[i] >> q & 255) / 255f); } one.rewind(); two.rewind(); OrtEnvironment env = OrtEnvironment.getEnvironment(); OrtSession s = Brain.model("between"); int[] to = out == null || out.length != w * h || out == a || out == b ? new int[w * h] : out;
        try (OnnxTensor x = OnnxTensor.createTensor(env, one, new long[]{1, 3, nh, nw}); OnnxTensor y = OnnxTensor.createTensor(env, two, new long[]{1, 3, nh, nw}); OnnxTensor t = OnnxTensor.createTensor(env, new float[][][][]{{{{p}}}})) { Map<String, OnnxTensor> in = new HashMap<>(); in.put("img0", x); in.put("img1", y); in.put("timestep", t); try (OrtSession.Result r = s.run(in)) { FloatBuffer v = ((OnnxTensor) r.get(0)).getFloatBuffer(); for (int j = 0; j < h; j++) for (int i = 0; i < w; i++) { int k = j * nw + i; to[j * w + i] = 0xff000000 | Fx.clamp(v.get(k) * 255) << 16 | Fx.clamp(v.get(n + k) * 255) << 8 | Fx.clamp(v.get(2 * n + k) * 255); } } } return to;
    }
}

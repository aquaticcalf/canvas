package dev.bloodnative.tour;

import ai.onnxruntime.*;
import android.graphics.Bitmap;
import java.io.*;
import java.nio.*;
import java.util.*;
import java.util.concurrent.*;

/** The models. Everything runs on this phone, on one background thread, and is let go when it has been idle. */
final class Brain {
    static final ScheduledThreadPoolExecutor thread = new ScheduledThreadPoolExecutor(1, r -> { Thread t = new Thread(r, "brain"); t.setDaemon(true); return t; });
    private static final Map<String, OrtSession> open = new HashMap<>();
    private static ScheduledFuture<?> rest;
    private static Seen seen;

    static void run(Runnable work) {
        thread.execute(() -> {
            if (rest != null) rest.cancel(false);
            try { work.run(); }
            finally { rest = thread.schedule(Brain::letGo, 45, TimeUnit.SECONDS); }
        });
    }

    static void letGo() {
        for (OrtSession s : open.values()) try { s.close(); } catch (OrtException ignored) {}
        open.clear();
        seen = null;
    }

    static OrtSession model(String name) throws OrtException, IOException {
        OrtSession s = open.get(name);
        if (s != null) return s;
        try (OrtSession.SessionOptions o = new OrtSession.SessionOptions()) {
            o.setIntraOpNumThreads(Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors() / 2)));
            o.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT);
            o.setMemoryPatternOptimization(true);
            if (name.equals("eraser")) o.addConfigEntry("session.disable_quant_qdq", "1");
            s = OrtEnvironment.getEnvironment().createSession(Art.map("models/" + name + ".onnx"), o);
        }
        open.put(name, s);
        return s;
    }

    /** Waits for something that needs a model, from any other thread. */
    static <T> T wait(Callable<T> work) throws IOException {
        FutureTask<T> f = new FutureTask<>(work); run(f);
        try { return f.get(); } catch (InterruptedException e) { f.cancel(true); throw new IOException(e); } catch (ExecutionException e) { throw new IOException(e.getCause()); }
    }

    static FloatBuffer floats(int n) { return ByteBuffer.allocateDirect(n * 4).order(ByteOrder.nativeOrder()).asFloatBuffer(); }

    static int[] pixels(Bitmap b) {
        int[] px = new int[b.getWidth() * b.getHeight()];
        b.getPixels(px, 0, b.getWidth(), 0, 0, b.getWidth(), b.getHeight());
        return px;
    }

    interface Told { void at(double part); }

    /** Fills a hole with what was most likely behind it. It sees 512 dots at once, so it gets the hole and what is around it. */
    static void fill(int[] px, int w, int h, boolean[] hole, OrtSession s) throws OrtException {
        int x0 = w, y0 = h, x1 = -1, y1 = -1;
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) if (hole[y * w + x]) { x0 = Math.min(x0, x); x1 = Math.max(x1, x); y0 = Math.min(y0, y); y1 = Math.max(y1, y); }
        if (x1 < 0) return;
        final int n = 512; int side = Math.max(Math.min(n, Math.max(w, h)), Math.round(Math.max(x1 - x0, y1 - y0) * 2.2f));
        int cw = Math.min(w, side), ch = Math.min(h, side), cx = Math.max(0, Math.min(w - cw, (x0 + x1 - cw) / 2)), cy = Math.max(0, Math.min(h - ch, (y0 + y1 - ch) / 2));
        FloatBuffer in = floats(3 * n * n), mask = floats(n * n); float kx = cw / (float) n, ky = ch / (float) n; float[] m = new float[n * n];
        for (int q = 0; q < 3; q++) for (int y = 0; y < n; y++) for (int x = 0; x < n; x++) {
            int ax = (int) (x * kx), ay = (int) (y * ky), bx = Math.max(ax + 1, (int) Math.ceil((x + 1) * kx)), by = Math.max(ay + 1, (int) Math.ceil((y + 1) * ky)); float sum = 0; int c = 0;
            for (int v = ay; v < by && v < ch; v++) for (int u = ax; u < bx && u < cw; u++) { int i = (cy + v) * w + cx + u; if (hole[i]) m[y * n + x] = 1; sum += px[i] >> (16 - 8 * q) & 255; c++; }
            in.put(sum / Math.max(1, c) / 255);
        }
        mask.put(m); mask.rewind(); in.rewind(); OrtEnvironment env = OrtEnvironment.getEnvironment(); Map<String, OnnxTensor> feed = new HashMap<>();
        try (OnnxTensor a = OnnxTensor.createTensor(env, in, new long[]{1, 3, n, n}); OnnxTensor b = OnnxTensor.createTensor(env, mask, new long[]{1, 1, n, n})) {
            feed.put("image", a); feed.put("mask", b);
            try (OrtSession.Result r = s.run(feed)) {
                float[] out = new float[3 * n * n]; ((OnnxTensor) r.get(0)).getFloatBuffer().get(out);
                for (int y = 0; y < ch; y++) for (int x = 0; x < cw; x++) {
                    int i = (cy + y) * w + cx + x; if (!hole[i]) continue; int c = px[i] & 0xff000000;
                    float fx = Math.max(0, Math.min(n - 1.001f, (x + .5f) / kx - .5f)), fy = Math.max(0, Math.min(n - 1.001f, (y + .5f) / ky - .5f)); int ax = (int) fx, ay = (int) fy; fx -= ax; fy -= ay;
                    for (int q = 0; q < 3; q++) { int o = q * n * n + ay * n + ax; float v = (out[o] * (1 - fx) + out[o + 1] * fx) * (1 - fy) + (out[o + n] * (1 - fx) + out[o + n + 1] * fx) * fy; c |= Fx.clamp(v) << (16 - 8 * q); }
                    px[i] = c;
                }
            }
        }
    }

    /** Four times as many dots in each direction, with the edges drawn again. Done in squares, so that it needs little memory. Returns `times` as many. */
    static int[] sharpen(int[] px, int w, int h, int times, OrtSession s, Told told, BooleanSupplier stop) throws OrtException {
        final int side = 160, over = 10; int[] out = new int[w * times * h * times]; int across = (w + side - 1) / side, down = (h + side - 1) / side, done = 0; OrtEnvironment env = OrtEnvironment.getEnvironment(); String name = s.getInputNames().iterator().next();
        for (int ty = 0; ty < down; ty++) for (int tx = 0; tx < across; tx++) {
            if (stop.getAsBoolean()) return null;
            int x0 = Math.max(0, tx * side - over), y0 = Math.max(0, ty * side - over), x1 = Math.min(w, (tx + 1) * side + over), y1 = Math.min(h, (ty + 1) * side + over), tw = x1 - x0, th = y1 - y0; FloatBuffer in = floats(3 * tw * th);
            for (int q = 16; q >= 0; q -= 8) for (int y = y0; y < y1; y++) for (int x = x0; x < x1; x++) in.put((px[y * w + x] >> q & 255) / 255f);
            in.rewind();
            try (OnnxTensor t = OnnxTensor.createTensor(env, in, new long[]{1, 3, th, tw}); OrtSession.Result r = s.run(Collections.singletonMap(name, t))) {
                FloatBuffer got = ((OnnxTensor) r.get(0)).getFloatBuffer(); int gw = tw * 4, all = gw * th * 4, k = 4 / times;
                for (int y = ty * side * times; y < Math.min(h, (ty + 1) * side) * times; y++) for (int x = tx * side * times; x < Math.min(w, (tx + 1) * side) * times; x++) {
                    int c = px[y / times * w + x / times] & 0xff000000, at = (y - y0 * times) * k * gw + (x - x0 * times) * k;
                    for (int q = 0; q < 3; q++) { float v = 0; for (int a = 0; a < k; a++) for (int b = 0; b < k; b++) v += got.get(q * all + at + a * gw + b); c |= Fx.clamp(v / (k * k) * 255) << (16 - 8 * q); }
                    out[y * w * times + x] = c;
                }
            }
            told.at(++done / (double) (across * down));
        }
        return out;
    }

    /** How near everything in a photo is, from 0 far away to 1 right here. */
    static float[] depth(Bitmap photo) throws OrtException, IOException {
        int w = photo.getWidth(), h = photo.getHeight(); float k = 518f / Math.max(w, h); int nw = Math.max(1, Math.round(w * k / 14)) * 14, nh = Math.max(1, Math.round(h * k / 14)) * 14; int[] px = pixels(Bitmap.createScaledBitmap(photo, nw, nh, true)); FloatBuffer in = floats(3 * nw * nh);
        float[] mean = {.485f, .456f, .406f}, dev = {.229f, .224f, .225f}; for (int q = 0; q < 3; q++) for (int c : px) in.put(((c >> (16 - 8 * q) & 255) / 255f - mean[q]) / dev[q]); in.rewind();
        float[] v = new float[nw * nh]; try (OnnxTensor t = OnnxTensor.createTensor(OrtEnvironment.getEnvironment(), in, new long[]{1, 3, nh, nw}); OrtSession.Result r = model("depth").run(Collections.singletonMap("pixel_values", t))) { ((OnnxTensor) r.get(0)).getFloatBuffer().get(v); }
        // One stray dot shouldn't decide what far means.
        float[] order = v.clone(); Arrays.sort(order); float lo = order[order.length / 100], hi = order[order.length - 1 - order.length / 100]; for (int i = 0; i < v.length; i++) v[i] = Math.max(0, Math.min(1, (v[i] - lo) / Math.max(1e-5f, hi - lo)));
        return refine(photo, scale(v, nw, nh, w, h), false);
    }

    /** Someone who is followed through a video. The parts of the model are let go right after, because they are big. */
    static Follow follow() throws OrtException, IOException { return new Follow(model("follow-eyes"), model("follow-hand"), model("follow-recall"), model("follow-store"), Art.map("models/follow.bin")); }

    /** Finds what the photo is about. Returns how much of each pixel to keep, from 0 to 1. */
    static float[] subject(Bitmap photo) throws OrtException, IOException {
        final int n = 320;
        int[] px = pixels(Bitmap.createScaledBitmap(photo, n, n, true));
        FloatBuffer in = floats(3 * n * n);
        int most = 1;
        for (int c : px) most = Math.max(most, Math.max(c >> 16 & 255, Math.max(c >> 8 & 255, c & 255)));
        float[] mean = {.485f, .456f, .406f}, dev = {.229f, .224f, .225f};
        for (int q = 0; q < 3; q++) for (int c : px) in.put(((c >> (16 - 8 * q) & 255) / (float) most - mean[q]) / dev[q]);
        in.rewind();
        OrtSession s = model("cutout");
        String first = s.getInputNames().iterator().next(), out = s.getOutputNames().iterator().next();
        float[] small = new float[n * n];
        try (OnnxTensor t = OnnxTensor.createTensor(OrtEnvironment.getEnvironment(), in, new long[]{1, 3, n, n});
             OrtSession.Result r = s.run(Collections.singletonMap(first, t), Collections.singleton(out))) {
            ((OnnxTensor) r.get(0)).getFloatBuffer().get(small);
        }
        float lo = 1, hi = 0;
        for (float v : small) { lo = Math.min(lo, v); hi = Math.max(hi, v); }
        if (hi < .2f) return null;
        for (int i = 0; i < small.length; i++) small[i] = (small[i] - lo) / (hi - lo);
        return refine(photo, scale(small, n, n, photo.getWidth(), photo.getHeight()));
    }

    private static final class Seen { String key; OnnxTensor image; int w, h; }

    /** Reads a photo once, so that every tap after it is quick. */
    static void look(String key, Bitmap photo) throws OrtException, IOException {
        if (seen != null && seen.key.equals(key)) return;
        if (seen != null) { seen.image.close(); seen = null; }
        float k = Math.min(1, 1024f / Math.max(photo.getWidth(), photo.getHeight()));
        int w = Math.max(8, Math.round(photo.getWidth() * k)), h = Math.max(8, Math.round(photo.getHeight() * k));
        int[] px = pixels(k < 1 ? Bitmap.createScaledBitmap(photo, w, h, true) : photo);
        FloatBuffer in = floats(3 * w * h);
        for (int q = 16; q >= 0; q -= 8) for (int c : px) in.put((c >> q & 255) / 255f);
        in.rewind();
        OrtEnvironment env = OrtEnvironment.getEnvironment();
        try (OnnxTensor t = OnnxTensor.createTensor(env, in, new long[]{1, 3, h, w});
             OrtSession.Result r = model("sam-encoder").run(Collections.singletonMap("batched_images", t))) {
            OnnxTensor e = (OnnxTensor) r.get(0);
            FloatBuffer copy = floats((int) e.getInfo().getNumElements());
            copy.put(e.getFloatBuffer()); copy.rewind();
            Seen s = new Seen();
            s.key = key; s.w = photo.getWidth(); s.h = photo.getHeight();
            s.image = OnnxTensor.createTensor(env, copy, e.getInfo().getShape());
            seen = s;
        }
    }

    static final class Found {
        final float[] logits; final int w, h, area; final float score; final int[] box;
        Found(float[] l, int w, int h, float score) {
            logits = l; this.w = w; this.h = h; this.score = score;
            int n = 0, x0 = w, y0 = h, x1 = -1, y1 = -1;
            for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) if (l[y * w + x] > 0) { n++; x0 = Math.min(x0, x); x1 = Math.max(x1, x); y0 = Math.min(y0, y); y1 = Math.max(y1, y); }
            area = n; box = new int[]{x0, y0, x1, y1};
        }
    }

    /** Points are x, y, in or out. x and y go from 0 to 1. Gives up to three answers, small to large. */
    static List<Found> tap(List<float[]> points) throws OrtException, IOException {
        Seen s = seen;
        if (s == null) return Collections.emptyList();
        float k = 512f / Math.max(s.w, s.h);
        int w = Math.max(8, Math.round(s.w * k)), h = Math.max(8, Math.round(s.h * k)), n = points.size();
        FloatBuffer at = floats(2 * n), kind = floats(n);
        for (float[] p : points) { at.put(p[0] * w).put(p[1] * h); kind.put(p[2]); }
        at.rewind(); kind.rewind();
        OrtEnvironment env = OrtEnvironment.getEnvironment();
        Map<String, OnnxTensor> in = new HashMap<>();
        List<Found> all = new ArrayList<>();
        try (OnnxTensor a = OnnxTensor.createTensor(env, at, new long[]{1, 1, n, 2}); OnnxTensor b = OnnxTensor.createTensor(env, kind, new long[]{1, 1, n});
             OnnxTensor size = OnnxTensor.createTensor(env, LongBuffer.wrap(new long[]{h, w}), new long[]{2})) {
            in.put("image_embeddings", s.image); in.put("batched_point_coords", a); in.put("batched_point_labels", b); in.put("orig_im_size", size);
            try (OrtSession.Result r = model("sam-decoder").run(in, new LinkedHashSet<>(Arrays.asList("output_masks", "iou_predictions")))) {
                FloatBuffer masks = ((OnnxTensor) r.get(0)).getFloatBuffer(), score = ((OnnxTensor) r.get(1)).getFloatBuffer();
                for (int i = 0; i < score.capacity(); i++) {
                    float[] l = new float[w * h];
                    masks.position(i * w * h);
                    masks.get(l);
                    Found f = new Found(l, w, h, score.get(i));
                    if (f.area > w * h / 4000) all.add(f);
                }
            }
        }
        all.sort((x, y) -> Integer.compare(x.area, y.area));
        return all;
    }

    /** Looks for separate things by itself, by asking about a grid of points. */
    static List<Found> everything(BooleanSupplier stop, int grid) throws OrtException, IOException {
        List<Found> all = new ArrayList<>();
        for (int y = 0; y < grid; y++) for (int x = 0; x < grid; x++) {
            if (stop.getAsBoolean()) return Collections.emptyList();
            float px = (x + .5f) / grid, py = (y + .5f) / grid;
            boolean known = false;
            for (Found f : all) if (f.logits[(int) (py * f.h) * f.w + (int) (px * f.w)] > 0) known = true;
            if (known) continue;
            Found best = null;
            for (Found f : tap(Collections.singletonList(new float[]{px, py, 1}))) {
                float part = f.area / (float) (f.w * f.h);
                if (part > .004f && part < .6f && f.score > .8f && (best == null || f.score > best.score)) best = f;
            }
            if (best == null) continue;
            boolean same = false;
            for (Found f : all) if (overlap(f, best) > .6f) same = true;
            if (!same) all.add(best);
        }
        all.sort((a, b) -> Integer.compare(b.area, a.area));
        return all.size() > 12 ? new ArrayList<>(all.subList(0, 12)) : all;
    }

    private static float overlap(Found a, Found b) {
        int both = 0, any = 0;
        for (int i = 0; i < a.logits.length; i++) { boolean x = a.logits[i] > 0, y = b.logits[i] > 0; if (x && y) both++; if (x || y) any++; }
        return any == 0 ? 0 : both / (float) any;
    }

    interface BooleanSupplier { boolean getAsBoolean(); }

    static float[] alpha(Bitmap photo, Found f) {
        float[] soft = new float[f.logits.length];
        for (int i = 0; i < soft.length; i++) soft[i] = (float) (1 / (1 + Math.exp(-f.logits[i] * 1.6)));
        return refine(photo, scale(soft, f.w, f.h, photo.getWidth(), photo.getHeight()));
    }

    static float[] scale(float[] in, int w, int h, int nw, int nh) {
        float[] out = new float[nw * nh];
        Fx.rows(nh, (a, b) -> {
            for (int y = a; y < b; y++) {
                float fy = Math.max(0, Math.min(h - 1.001f, (y + .5f) * h / nh - .5f)); int y0 = (int) fy; float ty = fy - y0; int y1 = Math.min(h - 1, y0 + 1);
                for (int x = 0; x < nw; x++) {
                    float fx = Math.max(0, Math.min(w - 1.001f, (x + .5f) * w / nw - .5f)); int x0 = (int) fx; float tx = fx - x0; int x1 = Math.min(w - 1, x0 + 1);
                    float p = in[y0 * w + x0] * (1 - tx) + in[y0 * w + x1] * tx, q = in[y1 * w + x0] * (1 - tx) + in[y1 * w + x1] * tx;
                    out[y * nw + x] = p * (1 - ty) + q * ty;
                }
            }
        });
        return out;
    }

    /** A guided filter pulls the soft edge of a mask onto the real edges in the photo. */
    static float[] refine(Bitmap photo, float[] p) { return refine(photo, p, true); }
    private static float[] refine(Bitmap photo, float[] p, boolean crisp) {
        int w = photo.getWidth(), h = photo.getHeight(), n = w * h, r = Math.max(2, Math.max(w, h) / 160);
        int[] px = pixels(photo);
        float[] g = new float[n], gp = new float[n], gg = new float[n];
        for (int i = 0; i < n; i++) { int c = px[i]; g[i] = ((c >> 16 & 255) * .299f + (c >> 8 & 255) * .587f + (c & 255) * .114f) / 255; gp[i] = g[i] * p[i]; gg[i] = g[i] * g[i]; }
        float[] mg = new float[n], mp = new float[n], a = new float[n], b = new float[n];
        Fx.box(g, mg, w, h, r); Fx.box(p, mp, w, h, r); Fx.box(gp, gp, w, h, r); Fx.box(gg, gg, w, h, r);
        for (int i = 0; i < n; i++) { a[i] = (gp[i] - mg[i] * mp[i]) / (gg[i] - mg[i] * mg[i] + 2e-4f); b[i] = mp[i] - a[i] * mg[i]; }
        Fx.box(a, a, w, h, r); Fx.box(b, b, w, h, r);
        for (int i = 0; i < n; i++) { float v = a[i] * g[i] + b[i]; p[i] = Math.max(0, Math.min(1, crisp ? (v - .12f) / .76f : v)); }
        return p;
    }

    static void save(float[] alpha, int w, int h, File to) throws IOException {
        int[] px = new int[w * h];
        for (int i = 0; i < px.length; i++) px[i] = 0xff000000 | Math.round(alpha[i] * 255) * 0x10101;
        Store.picture(Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888), Bitmap.CompressFormat.PNG, 100, to);
    }
}

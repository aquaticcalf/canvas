package dev.bloodnative.tour;

import android.graphics.Bitmap;
import android.graphics.Color;
import java.util.*;
import java.util.concurrent.*;
import org.json.JSONObject;

/** Photo adjustments. One pass over the pixels, split over the phone's cores. */
final class Fx {
    static final String[] KEYS = {"brightness", "contrast", "saturation", "warmth", "tint", "highlights", "shadows", "fade", "vignette", "blur", "sharpen", "hue", "grain"};
    static final int BRIGHT = 0, CONTRAST = 1, SAT = 2, WARM = 3, TINT = 4, HIGH = 5, SHADOW = 6, FADE = 7, VIGNETTE = 8, BLUR = 9, SHARP = 10, HUE = 11, GRAIN = 12;
    private static final int CORES = Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors() - 1));
    private static final ExecutorService pool = Executors.newFixedThreadPool(CORES, r -> { Thread t = new Thread(r, "pixels"); t.setDaemon(true); t.setPriority(Thread.NORM_PRIORITY - 1); return t; });
    private static final Map<String, float[]> FILTERS = new LinkedHashMap<>();
    private static void filter(String name, double... pairs) {
        float[] v = new float[KEYS.length];
        for (int i = 0; i < pairs.length; i += 2) v[(int) pairs[i]] = (float) pairs[i + 1];
        FILTERS.put(name, v);
    }
    static {
        filter("tide", WARM, -.35, CONTRAST, .12, SAT, .08, TINT, -.12);
        filter("dune", WARM, .4, FADE, .15, SAT, -.1, BRIGHT, .05);
        filter("ember", WARM, .55, CONTRAST, .2, SHADOW, -.15, SAT, .15);
        filter("linen", FADE, .4, SAT, -.25, BRIGHT, .1, WARM, .1);
        filter("polar", WARM, -.5, BRIGHT, .12, SAT, -.2, HIGH, .15);
        filter("matcha", TINT, -.4, SAT, -.08, FADE, .18, WARM, .08);
        filter("rosewater", TINT, .35, BRIGHT, .08, FADE, .15, SAT, .05);
        filter("dusk", BRIGHT, -.12, TINT, .22, WARM, -.12, CONTRAST, .15, VIGNETTE, .3);
        filter("punch", CONTRAST, .3, SAT, .45, SHARP, .2);
        filter("citrus", SAT, .35, WARM, .25, BRIGHT, .1);
        filter("velvet", CONTRAST, .22, SHADOW, -.3, SAT, .12, VIGNETTE, .35);
        filter("postcard", FADE, .3, WARM, .3, CONTRAST, .15, GRAIN, .25);
        filter("noir", SAT, -1, CONTRAST, .4, VIGNETTE, .35);
        filter("silver", SAT, -1, BRIGHT, .1, FADE, .12);
        filter("darkroom", SAT, -1, CONTRAST, .15, GRAIN, .55, FADE, .2);
        filter("mist", BLUR, .06, BRIGHT, .1, FADE, .25, SAT, -.15);
    }

    static float[] read(JSONObject o) {
        float[] v = new float[KEYS.length];
        if (o != null) for (int i = 0; i < v.length; i++) v[i] = (float) o.optDouble(KEYS[i], 0);
        return v;
    }

    static float[] mix(float[] base, String filter, float amount) {
        float[] f = FILTERS.get(filter);
        if (f == null) return base;
        float[] v = base.clone();
        for (int i = 0; i < v.length; i++) v[i] += f[i] * amount;
        return v;
    }

    interface Rows { void run(int from, int to); }

    static void rows(int height, Rows work) {
        int parts = height < 64 ? 1 : CORES;
        List<Future<?>> waiting = new ArrayList<>();
        for (int i = 1; i < parts; i++) {
            int a = height * i / parts, b = height * (i + 1) / parts;
            waiting.add(pool.submit(() -> work.run(a, b)));
        }
        work.run(0, height / parts);
        try { for (Future<?> f : waiting) f.get(); }
        catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        catch (ExecutionException e) { throw new IllegalStateException(e.getCause()); }
    }

    static boolean plain(float[] v) { for (float a : v) if (a != 0) return false; return true; }

    /** Changes the pixels in place. The numbers run from -1 to 1 and zero leaves everything as it is. */
    static void apply(int[] px, int w, int h, float[] v, int duoA, int duoB) {
        if (v[BLUR] > 0) blur(px, w, h, Math.max(1, Math.round(v[BLUR] * v[BLUR] * Math.max(w, h) * .06f)));
        if (v[SHARP] > 0) sharpen(px, w, h, v[SHARP] * 1.2f);
        int[] red = new int[256], green = new int[256], blue = new int[256];
        float contrast = v[CONTRAST] < 0 ? 1 + v[CONTRAST] * .7f : 1 + v[CONTRAST] * 1.1f;
        for (int i = 0; i < 256; i++) {
            float t = i / 255f;
            float shade = (1 - t) * (1 - t), light = t * t;
            t += v[SHADOW] * .55f * shade * t * 2 + v[SHADOW] * .06f * shade;
            t += v[HIGH] * .5f * light * (1 - t) * 2 + v[HIGH] * .08f * light;
            t = (float) Math.pow(Math.max(0, t), Math.pow(2, -v[BRIGHT] * 1.1));
            t = (t - .5f) * contrast + .5f;
            t = t * (1 - v[FADE] * .3f) + v[FADE] * .17f;
            red[i] = clamp(t * (1 + v[WARM] * .16f + v[TINT] * .06f) * 255);
            green[i] = clamp(t * (1 - v[TINT] * .13f + v[WARM] * .02f) * 255);
            blue[i] = clamp(t * (1 - v[WARM] * .2f + v[TINT] * .06f) * 255);
        }
        double turn = v[HUE] * Math.PI;
        float cos = (float) Math.cos(turn), sin = (float) Math.sin(turn), sat = 1 + Math.max(-1, v[SAT]);
        float[] m = hue(cos, sin, sat);
        boolean mixed = v[HUE] != 0 || v[SAT] != 0, duo = duoA != 0 || duoB != 0;
        float edge = v[VIGNETTE], grain = v[GRAIN] * 46;
        rows(h, (from, to) -> {
            int seed = from * 7919 + 17;
            for (int y = from; y < to; y++) {
                float dy = (y - h * .5f) / (h * .5f);
                for (int x = 0, i = y * w; x < w; x++, i++) {
                    int c = px[i], a = c >>> 24;
                    if (a == 0) continue;
                    float r = red[c >> 16 & 255], g = green[c >> 8 & 255], b = blue[c & 255];
                    if (mixed) {
                        float nr = m[0] * r + m[1] * g + m[2] * b, ng = m[3] * r + m[4] * g + m[5] * b, nb = m[6] * r + m[7] * g + m[8] * b;
                        r = nr; g = ng; b = nb;
                    }
                    if (duo) {
                        float t = Math.max(0, Math.min(1, (r * .299f + g * .587f + b * .114f) / 255));
                        r = Color.red(duoA) + (Color.red(duoB) - Color.red(duoA)) * t;
                        g = Color.green(duoA) + (Color.green(duoB) - Color.green(duoA)) * t;
                        b = Color.blue(duoA) + (Color.blue(duoB) - Color.blue(duoA)) * t;
                    }
                    if (edge != 0) {
                        float dx = (x - w * .5f) / (w * .5f), d = dx * dx + dy * dy;
                        float k = d < .35f ? 1 : 1 - edge * .8f * smooth((d - .35f) / 1.5f);
                        r *= k; g *= k; b *= k;
                    }
                    if (grain > 0) {
                        seed ^= seed << 13; seed ^= seed >>> 17; seed ^= seed << 5;
                        float k = ((seed & 1023) / 1023f - .5f) * grain;
                        r += k; g += k; b += k;
                    }
                    px[i] = a << 24 | clamp(r) << 16 | clamp(g) << 8 | clamp(b);
                }
            }
        });
    }

    private static float smooth(float t) { t = Math.max(0, Math.min(1, t)); return t * t * (3 - 2 * t); }
    static int clamp(float v) { return v <= 0 ? 0 : v >= 255 ? 255 : (int) (v + .5f); }

    private static float[] hue(float c, float s, float sat) {
        float[] a = {.299f + .701f * c + .168f * s, .587f - .587f * c + .330f * s, .114f - .114f * c - .497f * s,
            .299f - .299f * c - .328f * s, .587f + .413f * c + .035f * s, .114f - .114f * c + .292f * s,
            .299f - .3f * c + 1.25f * s, .587f - .588f * c - 1.05f * s, .114f + .886f * c - .203f * s};
        float[] g = {.299f, .587f, .114f}, out = new float[9];
        for (int row = 0; row < 3; row++) for (int col = 0; col < 3; col++) out[row * 3 + col] = g[col] * (1 - sat) + a[row * 3 + col] * sat;
        return out;
    }

    /** Three box passes look like a Gaussian and cost the same for any radius. */
    static void blur(int[] px, int w, int h, int r) {
        int[] tmp = new int[px.length];
        for (int pass = 0; pass < 3; pass++) {
            rows(h, (a, b) -> { for (int y = a; y < b; y++) line(px, tmp, y * w, 1, w, r); });
            rows(w, (a, b) -> { for (int x = a; x < b; x++) line(tmp, px, x, w, h, r); });
        }
    }

    private static void line(int[] in, int[] out, int at, int step, int n, int r) {
        int size = 2 * r + 1, last = at + (n - 1) * step;
        int a = 0, red = 0, g = 0, b = 0;
        for (int i = -r; i <= r; i++) {
            int c = in[at + Math.max(0, Math.min(n - 1, i)) * step], ca = c >>> 24;
            a += ca; red += (c >> 16 & 255) * ca; g += (c >> 8 & 255) * ca; b += (c & 255) * ca;
        }
        for (int i = 0; i < n; i++) {
            int o = at + i * step;
            out[o] = a == 0 ? 0 : (a / size) << 24 | Math.min(255, red / a) << 16 | Math.min(255, g / a) << 8 | Math.min(255, b / a);
            int add = in[Math.min(last, o + (r + 1) * step)], del = in[Math.max(at, o - r * step)];
            int aa = add >>> 24, da = del >>> 24;
            a += aa - da;
            red += (add >> 16 & 255) * aa - (del >> 16 & 255) * da;
            g += (add >> 8 & 255) * aa - (del >> 8 & 255) * da;
            b += (add & 255) * aa - (del & 255) * da;
        }
    }

    private static void sharpen(int[] px, int w, int h, float k) {
        int[] soft = px.clone();
        blur(soft, w, h, Math.max(1, Math.max(w, h) / 900));
        rows(h, (from, to) -> {
            for (int i = from * w; i < to * w; i++) {
                int c = px[i], s = soft[i];
                int r = c >> 16 & 255, g = c >> 8 & 255, b = c & 255;
                px[i] = c & 0xff000000 | clamp(r + (r - (s >> 16 & 255)) * k) << 16 | clamp(g + (g - (s >> 8 & 255)) * k) << 8 | clamp(b + (b - (s & 255)) * k);
            }
        });
    }

    /** Same idea for a plane of floats, used to smooth the edge of a mask. */
    static void box(float[] in, float[] out, int w, int h, int r) {
        float[] tmp = new float[in.length];
        rows(h, (a, b) -> { for (int y = a; y < b; y++) run(in, tmp, y * w, 1, w, r); });
        rows(w, (a, b) -> { for (int x = a; x < b; x++) run(tmp, out, x, w, h, r); });
    }

    private static void run(float[] in, float[] out, int at, int step, int n, int r) {
        double sum = 0;
        for (int i = 0; i <= Math.min(r, n - 1); i++) sum += in[at + i * step];
        for (int i = 0; i < n; i++) {
            int lo = Math.max(0, i - r), hi = Math.min(n - 1, i + r);
            out[at + i * step] = (float) (sum / (hi - lo + 1));
            if (i + r + 1 < n) sum += in[at + (i + r + 1) * step];
            if (i - r >= 0) sum -= in[at + (i - r) * step];
        }
    }

    /** Looks at the light in a photo and suggests numbers for it. */
    static float[] auto(int[] px) {
        int[] hist = new int[256];
        double r = 0, g = 0, b = 0, sat = 0;
        int step = Math.max(1, px.length / 60000), n = 0;
        for (int i = 0; i < px.length; i += step) {
            int c = px[i], cr = c >> 16 & 255, cg = c >> 8 & 255, cb = c & 255;
            hist[(cr * 77 + cg * 150 + cb * 29) >> 8]++;
            r += cr; g += cg; b += cb; n++;
            int hi = Math.max(cr, Math.max(cg, cb)), lo = Math.min(cr, Math.min(cg, cb));
            sat += hi == 0 ? 0 : (hi - lo) / (double) hi;
        }
        int lo = 0, hi = 255, sum = 0;
        while (lo < 254 && (sum += hist[lo]) < n * .01) lo++;
        sum = 0;
        while (hi > 1 && (sum += hist[hi]) < n * .01) hi--;
        double mean = 0;
        for (int i = 0; i < 256; i++) mean += i * hist[i] / (255.0 * n);
        float[] v = new float[KEYS.length];
        v[CONTRAST] = (float) Math.max(0, Math.min(.35, (255.0 / Math.max(60, hi - lo) - 1) * .5));
        v[BRIGHT] = (float) Math.max(-.25, Math.min(.35, (.48 - mean) * .9));
        v[SHADOW] = mean < .42 ? .2f : 0;
        v[SAT] = (float) Math.max(0, Math.min(.25, .4 - sat / n));
        v[WARM] = (float) Math.max(-.2, Math.min(.2, (b - r) / Math.max(1, r + g + b)));
        v[SHARP] = .15f;
        return v;
    }
}

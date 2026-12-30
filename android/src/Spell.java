package dev.bloodnative.tour;

import android.graphics.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import org.json.*;

/** One magic thing on a layer. What the numbers mean depends on the kind. */
final class Spell {
    static final Spell[] NONE = {};
    final String kind, how, src, key; final float a, b, c; final int color; final float[] on;

    Spell(JSONObject o) {
        kind = o.optString("kind"); how = o.optString("how"); src = o.optString("src"); a = Doc.f(o, "a", .5f); b = Doc.f(o, "b", .5f); c = Doc.f(o, "c", 0); color = Doc.color(o, "color", 0);
        JSONArray list = o.optJSONArray("on"); on = new float[list == null ? 0 : list.length()]; for (int i = 0; i < on.length; i++) on[i] = (float) list.optDouble(i);
        key = kind + how + src + a + "," + b + "," + c + "," + color + Arrays.toString(on);
    }
    static Spell[] read(JSONArray list) {
        if (list == null || list.length() == 0) return NONE; List<Spell> out = new ArrayList<>();
        for (int i = 0; i < list.length(); i++) { JSONObject o = list.optJSONObject(i); if (o != null) out.add(new Spell(o)); }
        return out.toArray(NONE);
    }
    /** Changes the dots of the picture itself. The others are drawn with it. */
    boolean inside() { switch (kind) { case "look": case "sun": case "sky": case "tiny": case "hide": case "stretch": case "pop": case "trail": case "slice": case "smooth": return true; default: return false; } }
    /** Looks different at every moment, even on a photo. */
    boolean stirs() { switch (kind) { case "living": case "weather": case "foil": case "dance": return true; case "turn": return !how.isEmpty(); default: return false; } }

    // ---- what changes the picture

    /** Every spell that changes dots, in an order that makes sense: the world first, then its light, then its look. */
    static void cast(int[] px, int w, int h, Doc.Layer l, File home, String of) throws IOException {
        for (String kind : new String[]{"sky", "sun", "stretch", "look", "pop", "tiny", "hide"}) for (Spell s : l.spells) if (s.kind.equals(kind)) switch (kind) {
            case "sky": sky(px, w, h, s, home); break;
            case "sun": sun(px, w, h, s, home); break;
            case "stretch": stretch(px, w, h, s, home); break;
            case "look": look(px, w, h, s, home, of); break;
            case "pop": pop(px, w, h, s, home); break;
            case "tiny": tiny(px, w, h, s); break;
            case "hide": hide(px, w, h, s); break;
        }
    }

    private static float[] grey(File home, String src, int w, int h) throws IOException {
        int[] m = Photos.decodeMask(new File(home, src), w, h); float[] out = new float[m.length]; for (int i = 0; i < m.length; i++) out[i] = (m[i] >> 8 & 255) / 255f; return out;
    }
    static int mix(int a, int b, float t) { int k = Math.round(t * 256), n = 256 - k; return ((a & 0xff00ff) * n + (b & 0xff00ff) * k >>> 8) & 0xff00ff | ((a & 0xff00) * n + (b & 0xff00) * k >>> 8) & 0xff00 | a & 0xff000000; }

    /** Everything grey but who the photo is about. */
    private static void pop(int[] px, int w, int h, Spell s, File home) throws IOException {
        if (s.how.equals("one")) { one(px, w, h, s); return; }
        float[] m = grey(home, s.src, w, h); boolean turned = s.how.equals("around");
        Fx.rows(h, (p, q) -> { for (int i = p * w; i < q * w; i++) { float k = turned ? 1 - m[i] : m[i]; if (k >= 1) continue; int c = px[i], g = (c >> 16 & 255) * 77 + (c >> 8 & 255) * 150 + (c & 255) * 29 >> 8; px[i] = mix(c, g * 0x10101, (1 - k) * s.a) ; } });
    }

    /** Only one color stays, whatever has it. */
    private static void one(int[] px, int w, int h, Spell s) {
        float[] want = Depth.lab(s.color == 0 ? 0xffe0402c : s.color); float len = (float) Math.hypot(want[1], want[2]), near = .12f + s.b * .9f; byte[] how = new byte[1 << 15];
        for (int i = 0; i < how.length; i++) { float[] c = Depth.lab(0xff000000 | (i >> 10 & 31) * 255 / 31 << 16 | (i >> 5 & 31) * 255 / 31 << 8 | (i & 31) * 255 / 31); float l = (float) Math.hypot(c[1], c[2]), turn = l < 1e-4f || len < 1e-4f ? 2 : (float) Math.acos(Math.max(-1, Math.min(1, (c[1] * want[1] + c[2] * want[2]) / (l * len)))), k = (1 - step(near * .6f, near, turn)) * step(.018f, .05f, l); how[i] = (byte) Math.round(k * 127); }
        Fx.rows(h, (p, q) -> { for (int i = p * w; i < q * w; i++) { int c = px[i], k = how[c >> 9 & 0x7c00 | c >> 6 & 0x3e0 | c >> 3 & 31]; if (k >= 127) continue; int g = (c >> 16 & 255) * 77 + (c >> 8 & 255) * 150 + (c & 255) * 29 >> 8; px[i] = mix(c, g * 0x10101, (1 - k / 127f) * s.a); } });
    }

    /** A toy world: only a strip is sharp, and the colors are those of plastic. */
    private static void tiny(int[] px, int w, int h, Spell s) {
        float at = s.on.length > 0 ? s.on[0] : .6f, wide = .04f + s.a * .3f; int[] near = new int[px.length];
        for (int y = 0; y < h; y++) { float d = Math.max(0, Math.abs((y + .5f) / h - at) - wide) / .34f; int v = Math.round(255 * (1 - Math.min(1, d))); Arrays.fill(near, y * w, y * w + w, v * 0x10101); }
        Depth.soften(px, w, h, near, .3f + s.b * .9f, 1.05f);
        Fx.rows(h, (p, q) -> { for (int i = p * w; i < q * w; i++) { int c = px[i]; float r = c >> 16 & 255, g = c >> 8 & 255, b = c & 255, y = r * .299f + g * .587f + b * .114f; r = y + (r - y) * 1.42f; g = y + (g - y) * 1.42f; b = y + (b - y) * 1.42f; px[i] = c & 0xff000000 | Fx.clamp((r - 128) * 1.1f + 136) << 16 | Fx.clamp((g - 128) * 1.1f + 134) << 8 | Fx.clamp((b - 128) * 1.1f + 130); } });
    }

    /** Covers what nobody should read. Each part is x, y, width, height, and 1 when it is a face. */
    private static void hide(int[] px, int w, int h, Spell s) {
        for (int k = 0; k + 4 < s.on.length; k += 5) {
            int x0 = Math.max(0, Math.round(s.on[k] * w)), y0 = Math.max(0, Math.round(s.on[k + 1] * h)), x1 = Math.min(w, Math.round((s.on[k] + s.on[k + 2]) * w)), y1 = Math.min(h, Math.round((s.on[k + 1] + s.on[k + 3]) * h)); if (x1 - x0 < 2 || y1 - y0 < 2) continue;
            boolean round = s.on[k + 4] > .5f; int cw = x1 - x0, ch = y1 - y0; int[] part = new int[cw * ch];
            if (s.how.equals("bar")) Arrays.fill(part, 0xff0b1720);
            else {
                // So few squares that nobody can work out what was there. The blur starts from the same squares.
                int step = Math.max(6, Math.round(Math.max(Math.min(cw, ch) / (s.how.equals("squares") ? 5f : 3.2f), Math.max(cw, ch) / 14f)));
                for (int by = 0; by < ch; by += step) for (int bx = 0; bx < cw; bx += step) { int r = 0, g = 0, b = 0, n = 0; for (int y = by; y < Math.min(ch, by + step); y++) for (int x = bx; x < Math.min(cw, bx + step); x++) { int c = px[(y0 + y) * w + x0 + x]; r += c >> 16 & 255; g += c >> 8 & 255; b += c & 255; n++; } int c = 0xff000000 | r / n << 16 | g / n << 8 | b / n; for (int y = by; y < Math.min(ch, by + step); y++) Arrays.fill(part, y * cw + bx, y * cw + Math.min(cw, bx + step), c); }
                if (!s.how.equals("squares")) for (int i = 0; i < 2; i++) Fx.blur(part, cw, ch, Math.max(1, step * 2 / 3));
            }
            for (int y = 0; y < ch; y++) for (int x = 0; x < cw; x++) {
                float in; if (round) { float u = (x + .5f) / cw * 2 - 1, v = (y + .5f) / ch * 2 - 1; in = Math.max(0, Math.min(1, (1 - (float) Math.hypot(u, v)) * Math.min(cw, ch) / 2 + .5f)); } else in = 1;
                int i = (y0 + y) * w + x0 + x; if (in > 0) px[i] = mix(px[i], part[y * cw + x], in);
            }
        }
    }

    /** A line of colors is pulled out of the photo like toffee, behind whoever is in front. */
    private static void stretch(int[] px, int w, int h, Spell s, File home) throws IOException {
        if (s.on.length < 4) return; float x0 = s.on[0] * w, y0 = s.on[1] * h, dx = s.on[2] * w, dy = s.on[3] * h, far = (float) Math.hypot(dx, dy); if (far < 4) return; float ux = dx / far, uy = dy / far;
        float[] m = s.src.isEmpty() ? null : grey(home, s.src, w, h); int[] in = px.clone(); float big = Math.max(w, h), curl = s.a * .16f * big; boolean wave = s.how.equals("wave"), fan = s.how.equals("fan");
        Fx.rows(h, (p, q) -> {
            for (int y = p; y < q; y++) for (int x = 0; x < w; x++) {
                float rx = x - x0, ry = y - y0, along = rx * ux + ry * uy; if (along <= 0 || !fan && along > far) continue; float side = -rx * uy + ry * ux, t = along / far;
                if (wave) side -= (float) Math.sin(t * Math.PI * 2) * curl * Math.min(1, t * 2); else if (fan) { float grow = 1 + t * (.3f + s.a * 2.4f); if (t > 1.6f) continue; side /= grow; }
                float sx = x0 - uy * side, sy = y0 + ux * side; int ix = Math.round(sx), iy = Math.round(sy); if (ix < 0 || iy < 0 || ix >= w || iy >= h) continue; int j = iy * w + ix, i = y * w + x; float k = m == null ? 1 : Math.max(0, Math.min(1, (m[j] - .3f) * 2.5f)); if (m != null) k *= 1 - m[i]; if (fan) k *= Math.max(0, Math.min(1, (1.6f - t) * 2)); if (k > 0) px[i] = mix(in[i], in[j], k);
            }
        });
    }

    // ---- the look of another photo

    static final int N = 25;
    private static final Map<String, float[]> cubes = new ConcurrentHashMap<>();

    /** The colors of one photo move to where those of another are: first how light they are, then where they lean. */
    private static void look(int[] px, int w, int h, Spell s, File home, String of) throws IOException {
        if (s.src.isEmpty()) return; String k = home + "|" + of + "|" + s.src; float[] cube = cubes.get(k);
        if (cube == null) { File from = s.src.startsWith("/") ? new File(s.src) : new File(home, s.src); cube = cube(new Mood(px), new Mood(Brain.pixels(Photos.decode(from, 260)))); if (cubes.size() > 24) cubes.clear(); cubes.put(k, cube); }
        through(px, h, w, cube, s.a);
    }
    private static final class Mood {
        final float[] light = new float[17]; float ma, mb, saa, sbb, sab;
        Mood(int[] px) {
            int step = Math.max(1, px.length / 24000), n = 0; float[][] all = new float[px.length / step + 1][]; for (int i = 0; i < px.length; i += step) if (px[i] >>> 24 > 127) all[n++] = Depth.lab(px[i]); if (n == 0) all[n++] = Depth.lab(0xff808080);
            float[] l = new float[n]; for (int i = 0; i < n; i++) { l[i] = all[i][0]; ma += all[i][1]; mb += all[i][2]; } ma /= n; mb /= n; Arrays.sort(l); for (int i = 0; i < 17; i++) light[i] = l[Math.min(n - 1, Math.round((i / 16f * .98f + .01f) * (n - 1)))];
            for (int i = 0; i < n; i++) { float a = all[i][1] - ma, b = all[i][2] - mb; saa += a * a; sbb += b * b; sab += a * b; } saa = saa / n + 4e-5f; sbb = sbb / n + 4e-5f; sab /= n;
        }
    }
    private static float[] cube(Mood from, Mood to) {
        // The shortest way from one cloud of colors to the other.
        float[] r = root(from.saa, from.sab, from.sbb), v = inverse(r); float[] mid = times(times(r, new float[]{to.saa, to.sab, to.sab, to.sbb}), r), t = times(times(v, root(mid[0], (mid[1] + mid[2]) / 2, mid[3])), v); for (int i = 0; i < 4; i++) t[i] = Math.max(-2.2f, Math.min(2.2f, t[i]));
        float[] out = new float[N * N * N * 3];
        for (int b = 0, i = 0; b < N; b++) for (int g = 0; g < N; g++) for (int q = 0; q < N; q++, i += 3) {
            float[] p = Depth.lab(0xff000000 | Math.round(q * 255f / (N - 1)) << 16 | Math.round(g * 255f / (N - 1)) << 8 | Math.round(b * 255f / (N - 1))); float l = p[0], now;
            int k = 0; while (k < 16 && from.light[k] < l) k++; if (k == 0) now = to.light[0] * (from.light[0] <= .01f ? 1 : l / from.light[0]); else if (from.light[16] < l) now = to.light[16] + (1 - to.light[16]) * (l - from.light[16]) / Math.max(.01f, 1 - from.light[16]); else { float a = from.light[k - 1], z = Math.max(a + 1e-4f, from.light[k]); now = to.light[k - 1] + (to.light[k] - to.light[k - 1]) * (l - a) / (z - a); }
            // Never all the way with the light, or a bright photo falls apart in the dark.
            float nl = l + (now - l) * .72f, da = p[1] - from.ma, db = p[2] - from.mb, edge = Math.min(1, 4 * Math.min(nl, 1 - nl) + .15f); int c = Depth.rgb(new float[]{nl, (to.ma + t[0] * da + t[1] * db) * edge, (to.mb + t[2] * da + t[3] * db) * edge}); out[i] = c >> 16 & 255; out[i + 1] = c >> 8 & 255; out[i + 2] = c & 255;
        }
        return out;
    }
    private static float[] root(float a, float b, float d) { float s = (float) Math.sqrt(Math.max(1e-12f, a * d - b * b)), t = (float) Math.sqrt(a + d + 2 * s); return new float[]{(a + s) / t, b / t, b / t, (d + s) / t}; }
    private static float[] inverse(float[] m) { float k = 1 / (m[0] * m[3] - m[1] * m[2]); return new float[]{m[3] * k, -m[1] * k, -m[2] * k, m[0] * k}; }
    private static float[] times(float[] a, float[] b) { return new float[]{a[0] * b[0] + a[1] * b[2], a[0] * b[1] + a[1] * b[3], a[2] * b[0] + a[3] * b[2], a[2] * b[1] + a[3] * b[3]}; }
    private static void through(int[] px, int h, int w, float[] cube, float amount) {
        Fx.rows(h, (p, q) -> { float k = (N - 1) / 255f; for (int i = p * w; i < q * w; i++) {
            int c = px[i]; float r = (c >> 16 & 255) * k, g = (c >> 8 & 255) * k, b = (c & 255) * k; int r0 = Math.min(N - 2, (int) r), g0 = Math.min(N - 2, (int) g), b0 = Math.min(N - 2, (int) b); r -= r0; g -= g0; b -= b0; int at = ((b0 * N + g0) * N + r0) * 3, out = c & 0xff000000;
            for (int z = 0; z < 3; z++, at++) { float x = cube[at] + (cube[at + 3] - cube[at]) * r, y = cube[at + 3 * N] + (cube[at + 3 * N + 3] - cube[at + 3 * N]) * r, u = x + (y - x) * g; int o = at + 3 * N * N; x = cube[o] + (cube[o + 3] - cube[o]) * r; y = cube[o + 3 * N] + (cube[o + 3 * N + 3] - cube[o + 3 * N]) * r; float v = u + (x + (y - x) * g - u) * b; int was = c >> (16 - 8 * z) & 255; out |= Fx.clamp(was + (v - was) * amount) << (16 - 8 * z); } px[i] = out; } });
    }

    // ---- light

    /** Lamps stand in the photo. Each is x, y and how near it is. The photo gets darker, and the lamps light up what faces them. */
    private static void sun(int[] px, int w, int h, Spell s, File home) throws IOException {
        float k = Math.min(1, 420f / Math.max(w, h)); int nw = Math.max(8, Math.round(w * k)), nh = Math.max(8, Math.round(h * k)), n = s.on.length / 3; float[] z = grey(home, s.src, nw, nh), smooth = z.clone(); for (int i = 0; i < 2; i++) Fx.box(smooth.clone(), smooth, nw, nh, 2);
        float tall = nh / (float) nw, deep = .55f; float[][] lit = new float[2][nw * nh]; float power = .5f + s.b * 2.2f;
        Fx.rows(nh, (p, q) -> { for (int y = p; y < q; y++) for (int x = 0; x < nw; x++) {
            int i = y * nw + x, l = y * nw + Math.max(0, x - 1), r = y * nw + Math.min(nw - 1, x + 1), u = Math.max(0, y - 1) * nw + x, d = Math.min(nh - 1, y + 1) * nw + x; float gx = (smooth[r] - smooth[l]) * nw * deep * .5f, gy = (smooth[d] - smooth[u]) * nw * deep * .5f, len = (float) Math.sqrt(gx * gx + gy * gy + 1), light = 0, glow = 0;
            for (int j = 0; j < n; j++) {
                float lx = s.on[3 * j], ly = s.on[3 * j + 1] * tall, lz = (s.how.equals("back") ? .16f : s.on[3 * j + 2]) * deep, px0 = (x + .5f) / nw, py0 = (y + .5f) / nw, pz = z[i] * deep, vx = lx - px0, vy = ly - py0, vz = lz - pz + .1f, far = vx * vx + vy * vy + vz * vz, dist = (float) Math.sqrt(far); float face = Math.max(0, (-gx * vx - gy * vy + vz) / (len * Math.max(1e-3f, dist)) * .8f + .2f);
                // Whatever stands between this dot and the lamp throws a shadow.
                float dark = 0; if (face > 0) for (int e = 1; e < 14; e++) { float t = e / 14f; int ax = Math.min(nw - 1, Math.max(0, (int) ((px0 + vx * t) * nw))), ay = Math.min(nh - 1, Math.max(0, (int) ((py0 + vy * t) * nw))); dark = Math.max(dark, z[ay * nw + ax] * deep - (pz + (vz - .1f) * t) - .035f); }
                light += face * Math.max(.12f, 1 - Math.min(1, dark * 14)) / (1 + far * 7); float flat = vx * vx + vy * vy; glow += (float) Math.exp(-flat * 130) * 1.1f + (float) Math.exp(-flat * 14) * .28f * (pz > lz + .02f ? .25f : 1);
            }
            lit[0][i] = light; lit[1][i] = glow;
        } });
        for (float[] one : lit) Fx.box(one.clone(), one, nw, nh, 1);
        float[] light = Brain.scale(lit[0], nw, nh, w, h), glow = Brain.scale(lit[1], nw, nh, w, h); float base = 1 - s.a * .82f; int c = s.color == 0 ? 0xffffd9a0 : s.color; float cr = (c >> 16 & 255) / 255f, cg = (c >> 8 & 255) / 255f, cb = (c & 255) / 255f, night = s.a * .3f;
        Fx.rows(h, (p, q) -> { for (int i = p * w; i < q * w; i++) { int v = px[i]; float g = glow[i] * Math.min(1.2f, power * .6f), l = light[i] * power; v = v & 0xff000000 | bend((v >> 16 & 255) / 255f * (base * (1 - night) + l * cr), g * cr) << 16 | bend((v >> 8 & 255) / 255f * (base * (1 - night * .5f) + l * cg), g * cg) << 8 | bend((v & 255) / 255f * (base * (1 + night * .35f) + l * cb), g * cb); px[i] = v; } });
    }
    /** Bright light runs softly into white. */
    private static int bend(float v, float glow) { if (v > .7f) v = .7f + .3f * (1 - (float) Math.exp(-(v - .7f) / .3f)); v = 1 - (1 - v) * Math.max(0, 1 - glow); return Fx.clamp(v * 255); }

    // ---- skies

    private static final Map<String, int[]> skies = new ConcurrentHashMap<>();
    /** How light the ground gets under each sky, and which color that light has. */
    private static float[] air(String how) {
        switch (how) { case "sunset": return new float[]{.8f, 1.16f, .92f, .82f}; case "gold": return new float[]{1, 1.12f, 1, .8f}; case "storm": return new float[]{.62f, .9f, .98f, 1.1f}; case "night": return new float[]{.36f, .72f, .88f, 1.3f}; case "aurora": return new float[]{.42f, .7f, 1.12f, 1.12f}; case "pink": return new float[]{.95f, 1.1f, .92f, 1.06f}; default: return new float[]{1.04f, 1, 1, 1.03f}; }
    }
    private static void sky(int[] px, int w, int h, Spell s, File home) throws IOException {
        float[] m = grey(home, s.src, w, h); for (int i = 0; i < m.length; i++) m[i] = step(.08f, .62f, m[i]); String k = s.how + w + "x" + h + "," + Math.round(s.b * 20); int[] sky = skies.get(k); float edge = 0; for (int y = 0; y < h; y++) { int n = 0; for (int x = 0; x < w; x++) if (m[y * w + x] > .5f) n++; if (n > w / 12) edge = (y + 1f) / h; } float ends = Math.max(.12f, edge);
        if (sky == null) { sky = paint(s.how, w, h, Math.round(s.b * 20) / 20f, ends); if (skies.size() > 3) skies.clear(); skies.put(k, sky); } int[] from = sky; float[] air = air(s.how);
        double was = 0, n = 0; for (int i = 0; i < px.length; i += 7) if (m[i] > .6f) { was += (px[i] >> 16 & 255) * .3 + (px[i] >> 8 & 255) * .59 + (px[i] & 255) * .11; n++; } float before = n == 0 ? .7f : (float) (was / n / 255), lightness = air[0] * Math.min(1.12f, Math.max(.75f, .85f / Math.max(.3f, before))) ; float a = s.a, kr = 1 + (lightness * air[1] - 1) * a, kg = 1 + (lightness * air[2] - 1) * a, kb = 1 + (lightness * air[3] - 1) * a;
        Fx.rows(h, (p, q) -> { for (int i = p * w; i < q * w; i++) { int c = px[i]; if (m[i] < 1) c = c & 0xff000000 | Fx.clamp((c >> 16 & 255) * kr) << 16 | Fx.clamp((c >> 8 & 255) * kg) << 8 | Fx.clamp((c & 255) * kb); px[i] = m[i] > 0 ? mix(c, from[i], m[i]) : c; } });
    }
    private static float hash(int x, int y) { int n = x * 374761393 + y * 668265263; n = (n ^ n >>> 13) * 1274126177; return ((n ^ n >>> 16) & 0xffffff) / (float) 0xffffff; }
    static float noise(float x, float y) { int a = (int) Math.floor(x), b = (int) Math.floor(y); x -= a; y -= b; x = x * x * (3 - 2 * x); y = y * y * (3 - 2 * y); float p = hash(a, b) + (hash(a + 1, b) - hash(a, b)) * x, q = hash(a, b + 1) + (hash(a + 1, b + 1) - hash(a, b + 1)) * x; return p + (q - p) * y; }
    static float cloud(float x, float y, int deep) { float v = 0, k = .5f; for (int i = 0; i < deep; i++) { v += noise(x, y) * k; k *= .52f; float t = x * 1.62f + y * 1.2f; y = y * 1.62f - x * 1.2f + 7.3f; x = t + 3.1f; } return v; }
    private static float[] rgb(int c) { return new float[]{c >> 16 & 255, c >> 8 & 255, c & 255}; }
    private static float step(float a, float b, float v) { v = Math.max(0, Math.min(1, (v - a) / (b - a))); return v * v * (3 - 2 * v); }

    /** A whole sky from nothing but sums: a slope of colors, clouds seen from below that get flat near the ground, and what else belongs there. */
    static int[] paint(String how, int w, int h, float seed, float ends) {
        int[][] tone; float much; int sun; float sx = .2f + seed * .6f, sy = .82f;
        switch (how) { // the top, the middle, the ground line, clouds in the light, clouds in the shade
            case "sunset": tone = new int[][]{rgbs(0x2b3a78), rgbs(0xd6618a), rgbs(0xffb35c), rgbs(0xffc48a), rgbs(0x7a4a86)}; much = .5f; sun = 0xfff0c0; break;
            case "gold": tone = new int[][]{rgbs(0x6fa3d6), rgbs(0xf4cf9a), rgbs(0xffd98c), rgbs(0xfff2d4), rgbs(0xd6a479)}; much = .46f; sun = 0xfff6da; sy = .66f; break;
            case "storm": tone = new int[][]{rgbs(0x39434f), rgbs(0x5d6873), rgbs(0x94a0a8), rgbs(0x9aa6ae), rgbs(0x2c343d)}; much = .28f; sun = 0; break;
            case "night": tone = new int[][]{rgbs(0x050a1e), rgbs(0x10204a), rgbs(0x2a3f70), rgbs(0x32436c), rgbs(0x121c3a)}; much = .6f; sun = 0; break;
            case "aurora": tone = new int[][]{rgbs(0x040a1c), rgbs(0x0a1c34), rgbs(0x17364a), rgbs(0x1c3846), rgbs(0x0b1a2a)}; much = .75f; sun = 0; break;
            case "pink": tone = new int[][]{rgbs(0x8fa7e8), rgbs(0xf0b6d6), rgbs(0xffd9c9), rgbs(0xfff0ee), rgbs(0xd48fba)}; much = .44f; sun = 0; break;
            default: tone = new int[][]{rgbs(0x2f7fd0), rgbs(0x79b6ea), rgbs(0xcfe6f6), rgbs(0xffffff), rgbs(0xa9bccf)}; much = .5f; sun = 0; break;
        }
        int[] out = new int[w * h]; float tall = h / (float) w, off = seed * 40 + 3; boolean stars = how.equals("night") || how.equals("aurora"); float most = much; int glow = sun; float ax = sx, ay = sy * ends;
        Fx.rows(h, (p, q) -> { for (int y = p; y < q; y++) for (int x = 0; x < w; x++) {
            float u = x / (float) w, v = y / (float) h, t = Math.min(1, v / ends), up = Math.max(.05f, 1.06f - t); float[] c = new float[3]; for (int i = 0; i < 3; i++) c[i] = t < .55f ? tone[0][i] + (tone[1][i] - tone[0][i]) * t / .55f : tone[1][i] + (tone[2][i] - tone[1][i]) * (t - .55f) / .45f;
            if (stars) { int gx = (int) (u * 260), gy = (int) (v * 260 * tall); float r = hash(gx + 11, gy + 5); if (r > .985f) { float dx = u * 260 - gx - .5f, dy = v * 260 * tall - gy - .5f, lit = Math.max(0, 1 - (float) Math.hypot(dx, dy) * 2.6f) * (r - .985f) / .015f * (1 - t * .7f); for (int i = 0; i < 3; i++) c[i] += lit * 230; } }
            if (how.equals("aurora")) for (int b = 0; b < 3; b++) { float line = .3f + b * .13f + .1f * (float) Math.sin(u * 5 + b * 2 + off) + .07f * noise(u * 9 + b * 7, off), d = line - t, veil = d > 0 ? (float) Math.exp(-d * (5 + b)) : (float) Math.exp(d * 34); veil *= .45f + .55f * noise(u * 46 + b * 13, t * 1.4f + off); c[0] += veil * (b == 2 ? 120 : 24); c[1] += veil * (b == 2 ? 50 : 175); c[2] += veil * (b == 2 ? 150 : 108); }
            if (glow != 0) { float dx = u - ax, dy = (v - ay) * tall, d = dx * dx + dy * dy, g = (float) Math.exp(-d * 420) * 1.2f + (float) Math.exp(-d * 9) * .5f; for (int i = 0; i < 3; i++) c[i] += ((glow >> (16 - 8 * i) & 255) - c[i]) * Math.min(1, g); }
            // Clouds lie on a ceiling. The nearer it comes to the ground line, the flatter and smaller they look.
            float cx = (u - .5f) / up * 1.5f + off, cy = 1.25f / up + off, thick = cloud(cx * 1.6f, cy * 1.6f, 6), cover = step(most, most + .2f, thick) * step(.02f, .16f, up), toward = cloud(cx * 1.6f + (ax - u) * .22f, cy * 1.6f + .12f, 4), lit = Math.max(0, Math.min(1, .62f + (thick - toward) * 2.6f - (thick - most) * 1.1f));
            for (int i = 0; i < 3; i++) { float k = tone[4][i] + (tone[3][i] - tone[4][i]) * lit; c[i] += (k - c[i]) * cover * .94f; }
            float grain = (hash(x, y) - .5f) * 2.4f; out[y * w + x] = 0xff000000 | Fx.clamp(c[0] + grain) << 16 | Fx.clamp(c[1] + grain) << 8 | Fx.clamp(c[2] + grain);
        } });
        return out;
    }
    private static int[] rgbs(int c) { return new int[]{c >> 16 & 255, c >> 8 & 255, c & 255}; }

    /** Where the sky is: far away, reaching the top, and without much in it. Null when there is hardly any. */
    static float[] above(Bitmap b, float[] deep) {
        int w = b.getWidth(), h = b.getHeight(), nw = 160, nh = Math.max(16, Math.round(160f * h / w)); int[] px = Brain.pixels(Bitmap.createScaledBitmap(b, nw, nh, true)); float[] d = Brain.scale(deep, w, h, nw, nh); boolean[] in = new boolean[nw * nh]; int[] todo = new int[nw * nh]; int n = 0;
        float[] first = new float[3]; int m = 0; for (int x = 0; x < nw; x++) if (d[x] < .12f) { float[] c = Depth.lab(px[x]); for (int i = 0; i < 3; i++) first[i] += c[i]; m++; } if (m < nw / 8) return null; for (int i = 0; i < 3; i++) first[i] /= m;
        for (int x = 0; x < nw; x++) if (d[x] < .12f) { in[x] = true; todo[n++] = x; }
        for (int k = 0; k < n; k++) { int i = todo[k], x = i % nw, y = i / nw; for (int e = 0; e < 4; e++) { int u = x + (e == 0 ? 1 : e == 1 ? -1 : 0), v = y + (e == 2 ? 1 : e == 3 ? -1 : 0), j = v * nw + u; if (u < 0 || v < 0 || u >= nw || v >= nh || in[j]) continue; float[] c = Depth.lab(px[j]); float off = Math.abs(c[0] - first[0]) * .5f + Math.abs(c[1] - first[1]) + Math.abs(c[2] - first[2]); if (d[j] < .03f && c[0] > .3f * first[0] && off < .5f || d[j] < .1f && off < .16f) { in[j] = true; todo[n++] = j; } } }
        if (n < nw * nh * .03f) return null;
        // Birds and wires leave holes. Small ones that are as far away as the sky belong to it.
        boolean[] been = in.clone(); for (int i = 0; i < been.length; i++) { if (been[i]) continue; int c = 0; float far = 0; todo[c++] = i; been[i] = true; for (int k = 0; k < c; k++) { int q = todo[k], x = q % nw, y = q / nw; far = Math.max(far, d[q]); for (int e = 0; e < 4; e++) { int u = x + (e == 0 ? 1 : e == 1 ? -1 : 0), v = y + (e == 2 ? 1 : e == 3 ? -1 : 0), j = v * nw + u; if (u >= 0 && v >= 0 && u < nw && v < nh && !been[j]) { been[j] = true; todo[c++] = j; } } } if (c < nw * nh * .006f && far < .2f) for (int k = 0; k < c; k++) in[todo[k]] = true; }
        float[] out = new float[nw * nh]; for (int i = 0; i < out.length; i++) out[i] = in[i] ? 1 : 0; Fx.box(out.clone(), out, nw, nh, 1); return Brain.refine(b, Brain.scale(out, nw, nh, w, h));
    }
}

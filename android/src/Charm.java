package dev.bloodnative.tour;

import android.graphics.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Magic that is drawn with a layer instead of being painted into it: things that flow, fall, shine, turn and dance. */
final class Charm {
    // ---- photos that are pulled and photos that flow

    static final int NET = 48;
    private static final Map<String, float[]> flows = new ConcurrentHashMap<>();
    /** How long a flow takes until it looks the same again. */
    private static final float ROUND = 2;

    /** Draws the photo over a net. Pulled parts stay pulled, and what flows goes on forever by fading from one round into the next. */
    static void bend(Canvas c, Bitmap b, Doc.Layer l, float w, float h, float t, Paint p) {
        Spell pull = l.spell("reshape"), flow = l.spell("living"); int n = NET + 1; float[] still = new float[2 * n * n];
        for (int y = 0; y < n; y++) for (int x = 0; x < n; x++) { float u = x / (float) NET, v = y / (float) NET; float[] q = pull == null ? null : pulled(pull, u, v, h / w); int i = 2 * (y * n + x); still[i] = (q == null ? u : q[0]) * w; still[i + 1] = (q == null ? v : q[1]) * h; }
        if (flow == null || flow.on.length < 4) { c.drawBitmapMesh(b, NET, NET, still, 0, null, 0, p); return; }
        float[] way = flows.get(l.look + flow.key); if (way == null) { way = flow(flow, b); if (flows.size() > 12) flows.clear(); flows.put(l.look + flow.key, way); }
        float at = Math.max(0, t) * (.35f + flow.a * 1.3f) / ROUND, one = at - (float) Math.floor(at), two = (at + .5f) % 1, big = .35f + flow.b * 1.3f; int alpha = p.getAlpha();
        c.drawBitmapMesh(b, NET, NET, still, 0, null, 0, p); if (t < 0) return;
        c.drawBitmapMesh(b, NET, NET, moved(still, way, (two - .5f) * big, w, h, t), 0, null, 0, p);
        p.setAlpha(Math.round(alpha * (1 - Math.abs(2 * one - 1)))); c.drawBitmapMesh(b, NET, NET, moved(still, way, (one - .5f) * big, w, h, t), 0, null, 0, p); p.setAlpha(alpha);
    }
    private static float[] moved(float[] still, float[] way, float k, float w, float h, float t) {
        float[] v = still.clone(); int n = NET + 1; for (int y = 0; y < n; y++) for (int x = 0; x < n; x++) { int i = 2 * (y * n + x); if (way[i] == 0 && way[i + 1] == 0) continue; float ripple = (float) Math.sin(t * Math.PI + x * .55 + y * .9) * .045f; v[i] += (way[i] * k - way[i + 1] * ripple) * w; v[i + 1] += (way[i + 1] * k + way[i] * ripple) * w; } return v;
    }
    /** Near an arrow the photo flows along with it, but only where it looks like the place the arrow started from. */
    private static float[] flow(Spell s, Bitmap b) {
        int n = NET + 1, many = s.on.length / 4; float[] out = new float[2 * n * n], keep = new float[n * n]; Bitmap small = Bitmap.createScaledBitmap(b, n, n, true); int[] px = Brain.pixels(small); float[][] lab = new float[px.length][]; for (int i = 0; i < px.length; i++) lab[i] = Depth.lab(px[i]); float tall = b.getHeight() / (float) b.getWidth();
        for (int k = 0; k < many; k++) {
            float x0 = s.on[4 * k], y0 = s.on[4 * k + 1], dx = s.on[4 * k + 2], dy = s.on[4 * k + 3] * tall, len = Math.max(.03f, (float) Math.hypot(dx, dy)), reach = .1f + len * 1.1f; float[] mid = new float[3]; for (int e = 0; e < 5; e++) { float[] q = lab[at(y0 + s.on[4 * k + 3] * e / 4) * n + at(x0 + dx * e / 4)]; for (int j = 0; j < 3; j++) mid[j] += q[j] / 5; }
            float fast = Math.min(.16f, len * .5f) / len;
            for (int y = 0; y < n; y++) for (int x = 0; x < n; x++) {
                float px0 = x / (float) NET - x0, py0 = (y / (float) NET - y0) * tall, along = Math.max(0, Math.min(1, (px0 * dx + py0 * dy) / (len * len))), ox = px0 - dx * along, oy = py0 - dy * along, d = (float) Math.hypot(ox, oy) / reach; if (d > 2.4f) continue; float[] q = lab[y * n + x]; float off = (float) Math.sqrt((q[0] - mid[0]) * (q[0] - mid[0]) * .45f + 3 * ((q[1] - mid[1]) * (q[1] - mid[1]) + (q[2] - mid[2]) * (q[2] - mid[2])));
                float like = (float) Math.exp(-off * off / .011f), part = (float) Math.exp(-d * d) * like; int i = y * n + x; out[2 * i] += dx * fast * part; out[2 * i + 1] += dy * fast * part; keep[i] = Math.max(keep[i], part);
            }
        }
        float[] a = new float[n * n], c = new float[n * n]; for (int i = 0; i < a.length; i++) { a[i] = out[2 * i]; c[i] = out[2 * i + 1]; } Fx.box(a.clone(), a, n, n, 1); Fx.box(c.clone(), c, n, n, 1);
        for (int y = 0; y < n; y++) for (int x = 0; x < n; x++) { int i = y * n + x; float edge = Math.min(1, Math.min(Math.min(x, y), Math.min(NET - x, NET - y)) / 3f); boolean on = Math.abs(a[i]) + Math.abs(c[i]) > .002f; out[2 * i] = on ? a[i] * edge : 0; out[2 * i + 1] = on ? c[i] * edge : 0; } return out;
    }
    private static int at(float v) { return Math.max(0, Math.min(NET, Math.round(v * NET))); }
    /** Where a dot of the photo goes when it is pulled. Everything goes from 0 to 1. */
    static float[] pulled(Spell s, float u, float v, float tall) {
        float x = u, y = v, r = .05f + s.a * .3f; for (int k = 0; k + 3 < s.on.length; k += 4) { float dx = x - s.on[k], dy = (y - s.on[k + 1]) * tall, near = (float) Math.exp(-(dx * dx + dy * dy) / (r * r)), far = Math.min(1, Math.min(Math.min(x, 1 - x), Math.min(y, 1 - y)) * 18 + .0f); x += s.on[k + 2] * near * far; y += s.on[k + 3] * near * far; } return new float[]{x, y};
    }

    // ---- weather, behind whoever is in front

    private static final float[] STAGES = {.1f, .38f, 1.2f};
    private static final Paint out = new Paint(Paint.FILTER_BITMAP_FLAG);
    static { out.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_OUT)); }

    /** White wherever the photo is nearer than this. With `soft` it fades in from there to the front. */
    private static Bitmap nearer(File depth, float z, boolean fog, boolean wait, Runnable later) {
        String k = depth.getPath() + "|near" + z + fog; Bitmap b = Photos.peek(k); if (b != null) return b;
        java.util.concurrent.Callable<Bitmap> make = () -> { int n = 512; int[] px = Photos.decodeMask(depth, n, n); for (int i = 0; i < px.length; i++) { float d = (px[i] >> 8 & 255) / 255f, a = fog ? Math.min(1, d * 1.5f + .12f) : Math.max(0, Math.min(1, (d - z) / .07f)); px[i] = Math.round(a * 255) << 24; } return Bitmap.createBitmap(px, n, n, Bitmap.Config.ARGB_8888); };
        if (wait) try { return Photos.keep(k, make.call()); } catch (Exception e) { return null; }
        return Photos.get(k, make, later);
    }
    private static float chance(int i, int j) { int n = i * 374761393 + j * 668265263 + 1274126177; n = (n ^ n >>> 13) * 1274126177; return ((n ^ n >>> 16) & 0xffffff) / (float) 0x1000000; }

    /** What falls goes round in whole seconds, so films start over without a jump. `box` is the whole photo, also what the crop hides. */
    static void weather(Canvas c, Spell s, RectF box, RectF seen, File depth, float t, boolean wait, Runnable later, Paint p) {
        t = t < 0 ? .37f : t; float size = Math.max(seen.width(), seen.height()), wind = (s.b - .5f) * 2; boolean fog = s.how.equals("fog"), rain = s.how.equals("rain"); Shader was = p.getShader(); p.setShader(null); p.setStyle(Paint.Style.FILL);
        if (rain) { p.setColor((int) (s.a * 90) << 24 | 0x26323f); c.drawRect(seen, p); }
        for (int z = 0; z < 3; z++) {
            if (fog && z == 2) break; int keep = c.saveLayer(seen, null);
            if (fog) fog(c, s, seen, t, z, p); else for (int i = 0, many = (int) ((rain ? 90 : 46) * (.35f + s.a * 1.6f) * (z == 0 ? 1.7f : z == 1 ? 1 : .42f)); i < many; i++) flake(c, s.how, seen, size, wind, t, z, i, p);
            if (z < 2 && depth != null) { Bitmap hide = nearer(depth, STAGES[z], fog, wait, later); if (hide != null) c.drawBitmap(hide, null, box, out); }
            c.restoreToCount(keep);
        }
        p.setShader(was); p.setAlpha(255);
    }
    private static void flake(Canvas c, String how, RectF in, float size, float wind, float t, int z, int i, Paint p) {
        float near = z == 0 ? .5f : z == 1 ? .85f : 1.7f, x = chance(i, z), y = chance(i, z + 40), own = chance(i, z + 80); int rounds;
        switch (how) {
            case "rain": {
                rounds = 1 + (int) (own * 2) + z / 2; float at = (y + t * rounds) % 1, len = size * .055f * near, lean = wind * .5f + .06f; float px = in.left + ((x + at * lean * in.height() / in.width() + 1) % 1) * in.width(), py = in.top - len + at * (in.height() + 2 * len);
                p.setColor(0xffdfeaf5); p.setAlpha((int) (z == 2 ? 95 : 140 - 30 * z)); p.setStrokeWidth(size * .0016f * near); p.setStrokeCap(Paint.Cap.ROUND); c.drawLine(px, py, px + lean * len, py + len, p); return;
            }
            case "embers": {
                float at = (y + t * .5f * (1 + (int) (own * 2))) % 1, r = size * .0026f * near * (.6f + own), sway = (float) Math.sin(t * Math.PI + own * 40) * .03f, px = in.left + ((x + sway + wind * at * .4f + 1) % 1) * in.width(), py = in.bottom - at * in.height(), lit = .55f + .45f * (float) Math.sin(t * Math.PI * 6 + own * 90);
                p.setColor(0xffff7a1a); p.setAlpha((int) (60 * lit * (1 - at))); c.drawCircle(px, py, r * 3, p); p.setColor(0xffffd37a); p.setAlpha((int) (255 * lit * (1 - at * .7f))); c.drawCircle(px, py, r, p); return;
            }
            case "leaves": case "petals": {
                float at = (y + t * .5f * (z == 2 ? 2 : 1)) % 1, r = size * .011f * near * (.7f + own * .6f), sway = (float) Math.sin(t * Math.PI + own * 40) * .05f, px = in.left + ((x + sway + wind * at * .5f + 1) % 1) * in.width(), py = in.top - 2 * r + at * (in.height() + 4 * r), flat = .35f + .65f * (float) Math.abs(Math.sin(t * Math.PI + own * 30)); int[] tones = how.equals("petals") ? new int[]{0xffffc2d4, 0xffffa3bf, 0xffffe0ea} : new int[]{0xffd9772b, 0xffb9502a, 0xffe6a93c, 0xff8c6a2f};
                c.save(); c.translate(px, py); c.rotate(own * 360 + (float) Math.sin(t * Math.PI + own * 9) * 70); c.scale(1, flat); p.setColor(tones[i % tones.length]); p.setAlpha(z == 2 ? 215 : 240); c.drawPath(leaf(r), p); c.restore(); return;
            }
            default: {
                rounds = z == 2 ? 2 : 1; float at = (y + t * .5f * rounds) % 1, r = size * .0036f * near * (.6f + own * .8f), sway = (float) Math.sin(t * Math.PI + own * 40) * .018f, px = in.left + ((x + sway + wind * at * .4f + 1) % 1) * in.width(), py = in.top - r + at * (in.height() + 2 * r);
                p.setColor(0xffffffff); if (z == 2) { p.setAlpha(50); c.drawCircle(px, py, r * 1.7f, p); } p.setAlpha(z == 2 ? 150 : 235); c.drawCircle(px, py, r, p);
            }
        }
    }
    private static Path leaf(float r) { Path l = new Path(); l.moveTo(-r, 0); l.quadTo(0, -r * .95f, r, 0); l.quadTo(0, r * .95f, -r, 0); l.close(); return l; }
    private static Bitmap mist;
    private static synchronized Bitmap mist() {
        if (mist != null) return mist; int n = 256; int[] px = new int[n * n];
        // The noise meets itself at the edges, so that it can go on forever.
        for (int y = 0; y < n; y++) for (int x = 0; x < n; x++) { float u = x / (float) n, v = y / (float) n, a = Spell.cloud(u * 4, v * 4, 4), b = Spell.cloud((u - 1) * 4, v * 4, 4), d = Spell.cloud(u * 4, (v - 1) * 4, 4), e = Spell.cloud((u - 1) * 4, (v - 1) * 4, 4), k = (a * (1 - u) + b * u) * (1 - v) + (d * (1 - u) + e * u) * v; px[y * n + x] = Math.max(0, Math.min(255, Math.round((k - .28f) * 520))) << 24 | 0xf2f5f8; }
        return mist = Bitmap.createBitmap(px, n, n, Bitmap.Config.ARGB_8888);
    }
    private static void fog(Canvas c, Spell s, RectF in, float t, int z, Paint p) {
        float big = in.width() / 256 * (z == 0 ? 1.7f : 2.6f), way = 256 * big, dir = s.b < .5f ? -1 : 1; BitmapShader b = new BitmapShader(mist(), Shader.TileMode.REPEAT, Shader.TileMode.REPEAT); Matrix m = new Matrix(); m.setScale(big, big * .55f); m.postTranslate(in.left + dir * way * (t / (z == 0 ? 12 : 8) % 1), in.top + way * .3f * z); b.setLocalMatrix(m);
        p.setShader(null); p.setColor(0xffe9eef2); p.setAlpha((int) (s.a * (z == 0 ? 130 : 40))); c.drawRect(in, p); p.setColor(0xffffffff); p.setShader(b); p.setAlpha((int) (Math.min(1, .25f + s.a) * 235)); c.drawRect(in, p); p.setShader(null);
    }

    // ---- shine that moves with the phone

    /** How the phone is held, from -1 to 1. Films have no phone in the hand, so there the light goes to and fro. */
    static volatile float tiltX, tiltY;
    static void foil(Canvas c, Spell s, RectF in, float t, boolean held, boolean photo, Paint p) {
        float x = held ? tiltX : (float) Math.sin((t < 0 ? .3f : t) * Math.PI / 2), y = held ? tiltY : (float) Math.cos((t < 0 ? .3f : t) * Math.PI / 2) * .6f, w = in.width(), h = in.height(), far = (float) Math.hypot(w, h); Xfermode was = p.getXfermode(); Shader old = p.getShader(); int a = Math.round(255 * (.25f + s.a * .7f)); int[] tones; float[] stops = null;
        switch (s.how) {
            case "gold": tones = new int[]{0xff6b4a12, 0xffe9c25c, 0xfffff4c4, 0xffc48f2c, 0xfffbe08a, 0xff7d5716, 0xffe9c25c}; break;
            case "silver": tones = new int[]{0xff6f7b88, 0xffdfe7ee, 0xffffffff, 0xff9aa7b4, 0xffeef3f7, 0xff74808d, 0xffdfe7ee}; break;
            case "glass": tones = new int[]{0x00ffffff, 0x22ffffff, 0xeeffffff, 0x22ffffff, 0x00ffffff}; stops = new float[]{0, .4f, .5f, .6f, 1}; break;
            default: tones = new int[]{0xffff5fa8, 0xffffc857, 0xff7df2a0, 0xff55d6ff, 0xffa98bff, 0xffff5fa8}; break;
        }
        boolean glass = s.how.equals("glass"); float at = (x * .55f + y * .35f) * far, len = glass ? far * 1.1f : far * .62f; p.setStyle(Paint.Style.FILL); p.setColor(0xffffffff);
        p.setShader(new LinearGradient(in.centerX() - len * .5f + at, in.centerY() - len * .32f, in.centerX() + len * .5f + at, in.centerY() + len * .32f, tones, stops, glass ? Shader.TileMode.CLAMP : Shader.TileMode.MIRROR)); p.setAlpha(a);
        if (android.os.Build.VERSION.SDK_INT >= 29 && photo && !glass) p.setBlendMode(s.how.isEmpty() ? BlendMode.OVERLAY : BlendMode.HARD_LIGHT); else p.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)); c.drawRect(in, p);
        // One narrow, bright line of light runs across on top.
        if (android.os.Build.VERSION.SDK_INT >= 29) p.setBlendMode(null); p.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)); float line = in.centerX() + (x * .9f - y * .2f) * w, wide = far * .16f;
        p.setShader(new LinearGradient(line - wide, in.centerY() - wide * .5f, line + wide, in.centerY() + wide * .5f, new int[]{0x00ffffff, 0xaaffffff, 0x00ffffff}, null, Shader.TileMode.CLAMP)); p.setAlpha(Math.round(a * .7f)); c.drawRect(in, p); p.setXfermode(was); p.setShader(old); p.setAlpha(255);
    }

    // ---- turning in space

    interface Draw { void on(Canvas c); }
    /** Draws something flat as if it had a thickness and stood in a room. a and b are how far it is turned, c is how thick it is. */
    static void turn(Canvas c, Spell s, float w, float h, float size, float t, Draw front) {
        float now = Math.max(0, t), ry = (s.a - .5f) * 150, rx = (s.b - .5f) * 150; if (s.how.equals("spin")) ry += now * 180; else if (s.how.equals("swing")) ry += (float) Math.sin(now * Math.PI) * 38; else if (s.how.equals("flip")) rx += now * 180;
        float big = Math.max(w, h), far = big * 2.6f, thick = s.c * size * .5f, k = .42f, room = big * .2f + size; int many = s.c <= 0 ? 0 : Math.max(2, Math.round(s.c * 14));
        double cy = Math.cos(Math.toRadians(ry)), sy = Math.sin(Math.toRadians(ry)), cx = Math.cos(Math.toRadians(rx)), sx = Math.sin(Math.toRadians(rx)); Matrix m = new Matrix(); float[] v = new float[9]; Paint side = new Paint(Paint.FILTER_BITMAP_FLAG);
        side.setColorFilter(new ColorMatrixColorFilter(new float[]{k, 0, 0, 0, 0, 0, k, 0, 0, 0, 0, 0, k, 0, 0, 0, 0, 0, 1, 0})); boolean away = cy * cx < 0;
        for (int i = many; i >= 0; i--) {
            // The far side is drawn first, whichever that is right now.
            double z = many == 0 ? 0 : (i / (double) many - .5) * thick * (away ? -1 : 1);
            // First around the upright axis, then around the level one, then seen from a point in front of it.
            v[0] = (float) cy; v[1] = 0; v[2] = (float) (sy * z); v[3] = (float) (sx * sy); v[4] = (float) cx; v[5] = (float) (-sx * cy * z); v[6] = (float) (-cx * sy / far); v[7] = (float) (sx / far); v[8] = (float) (1 + cx * cy * z / far); m.setValues(v);
            c.save(); c.concat(m); boolean face = i == 0; if (!face) c.saveLayer(-w / 2 - room, -h / 2 - room, w / 2 + room, h / 2 + room, side); front.on(c); if (!face) c.restore(); c.restore();
        }
    }

    // ---- ink that sticks to what is below it

    /** Shows the layer as if it were printed onto the photo below: it bends around folds, and light and shadow fall on it. */
    static Bitmap stick(Doc.Layer l, Spell s, Doc.Layer below, File home, float tall, float room) throws IOException {
        float w = l.w + 2 * room, h = tall + 2 * room, k = Math.min(3, 1100 / Math.max(w, h)); int bw = Math.max(2, Math.round(w * k)), bh = Math.max(2, Math.round(h * k)); Bitmap flat = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888); Canvas c = new Canvas(flat); c.scale(k, k); c.translate(w / 2, h / 2); Painter own = new Painter(); own.wait = true; own.home = home; own.flat = true; own.side = 1100; own.content(c, l); int[] from = Brain.pixels(flat);
        Bitmap photo = Photos.make(home, below, 1200); int pw = photo.getWidth(), ph = photo.getHeight(); int[] px = Brain.pixels(photo); float[] light = new float[pw * ph]; for (int i = 0; i < light.length; i++) light[i] = ((px[i] >> 16 & 255) * .299f + (px[i] >> 8 & 255) * .587f + (px[i] & 255) * .114f) / 255; float[] fold = light.clone(), wide = light.clone(); int big = Math.max(pw, ph); for (int i = 0; i < 2; i++) { Fx.box(fold.clone(), fold, pw, ph, Math.max(2, big / 80)); Fx.box(wide.clone(), wide, pw, ph, Math.max(6, big / 11)); } Fx.box(light.clone(), light, pw, ph, 1);
        double r = Math.toRadians(l.rot), q = Math.toRadians(-below.rot); float cos = (float) Math.cos(r), sin = (float) Math.sin(r), co = (float) Math.cos(q), si = (float) Math.sin(q), push = s.a * .5f * Math.max(below.w, below.h), shade = s.b * 1.3f; int[] to = new int[from.length];
        Fx.rows(bh, (p, e) -> { for (int y = p; y < e; y++) for (int x = 0; x < bw; x++) {
            float u = x / k - w / 2, v = y / k - h / 2, X = l.x + u * cos - v * sin - below.x, Y = l.y + u * sin + v * cos - below.y, a = (X * co - Y * si) * (below.flipX ? -1 : 1) / below.w + .5f, b = (X * si + Y * co) * (below.flipY ? -1 : 1) / below.h + .5f; boolean on = a >= 0 && b >= 0 && a < 1 && b < 1; float gx = 0, gy = 0, lit = 1;
            if (on) { int ax = Math.max(3, Math.min(pw - 4, (int) ((below.cropX + a * below.cropW) * pw))), ay = Math.max(3, Math.min(ph - 4, (int) ((below.cropY + b * below.cropH) * ph))), i = ay * pw + ax; if (px[i] >>> 24 < 40) on = false; gx = 2 * (fold[i + 3] - fold[i - 3]); gy = 2 * (fold[i + 3 * pw] - fold[i - 3 * pw]); lit = (light[i] + .06f) / (wide[i] + .06f); }
            float most = Math.min(bh, bw) * .07f, mx = (gx * cos + gy * sin) * push * k * .3f, my = (-gx * sin + gy * cos) * push * k * .3f, long1 = (float) Math.hypot(mx, my), soft1 = long1 < 1e-3f ? 1 : most * (float) Math.tanh(long1 / most) / long1, sx = x + mx * soft1, sy = y + my * soft1; int x0 = (int) Math.floor(sx), y0 = (int) Math.floor(sy); if (x0 < 0 || y0 < 0 || x0 >= bw - 1 || y0 >= bh - 1) continue; float fx = sx - x0, fy = sy - y0; float[] c4 = new float[4]; int j = y0 * bw + x0; int[] near = {from[j], from[j + 1], from[j + bw], from[j + bw + 1]}; float[] part = {(1 - fx) * (1 - fy), fx * (1 - fy), (1 - fx) * fy, fx * fy};
            for (int n = 0; n < 4; n++) { float al = (near[n] >>> 24) * part[n]; c4[3] += al; for (int z = 0; z < 3; z++) c4[z] += (near[n] >> (16 - 8 * z) & 255) * al; } if (c4[3] < .5f) continue; lit = 1 + (Math.max(.3f, Math.min(1.7f, lit)) - 1) * shade; float soft = on ? 1 - .1f * s.b : 1; to[y * bw + x] = Fx.clamp(c4[3] * soft) << 24 | Fx.clamp(c4[0] / c4[3] * lit) << 16 | Fx.clamp(c4[1] / c4[3] * lit) << 8 | Fx.clamp(c4[2] / c4[3] * lit);
        } });
        return Bitmap.createBitmap(to, bw, bh, Bitmap.Config.ARGB_8888);
    }
}

package dev.bloodnative.tour;

import android.graphics.*;
import android.os.*;
import java.io.File;
import java.util.*;
import org.json.*;

/** Tap a thing in a photo to lift it out. Also the brushes that erase, bring back and heal. */
final class Magic {
    private final Stage stage;
    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile int turn;
    private Doc.Layer layer;
    String state = "";
    private final List<float[]> points = new ArrayList<>();
    private List<Brain.Found> found = Collections.emptyList();
    private final Set<Integer> on = new LinkedHashSet<>();
    private int size = 1;
    private boolean all, add = true;
    private Bitmap veil;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private boolean brushing;

    Magic(Stage stage) { this.stage = stage; }

    private void say(String now) {
        state = now;
        int count = all ? on.size() : found.isEmpty() ? 0 : 1;
        stage.send.send("topMagic", "state", now, "count", (double) count, "sizes", (double) (all ? 0 : found.size()), "size", (double) Math.min(size, Math.max(0, found.size() - 1)));
        stage.invalidate();
    }

    private Bitmap photo(Doc.Layer l) throws java.io.IOException {
        String key = Photos.folder.getPath() + "|raw|" + l.src;
        Bitmap b = Photos.peek(key);
        return l.moves() ? Clip.still(Photos.file(l.src), l.clip, l.clipFrom, Photos.SCREEN) : b != null ? b : Photos.decode(Photos.file(l.src), Photos.SCREEN);
    }

    void start(Doc.Layer l) {
        stop();
        if (l == null || !l.image() || l.src.isEmpty()) return;
        layer = l;
        int mine = turn;
        say("looking");
        Brain.run(() -> {
            try {
                if (mine != turn) return;
                Brain.look(Photos.folder.getPath() + l.src + l.clipFrom, photo(l));
                main.post(() -> { if (mine == turn) say("ready"); });
            } catch (Throwable e) { trouble(mine, e); }
        });
    }

    private void trouble(int mine, Throwable e) {
        android.util.Log.e("Canvas", "The model failed", e);
        main.post(() -> { if (mine == turn) say("failed"); });
    }

    void stop() { turn++; layer = null; points.clear(); found = Collections.emptyList(); on.clear(); all = false; veil = null; size = 1; add = true; state = ""; brushing = false; }

    void clear() { Doc.Layer l = layer; if (l == null) return; turn++; points.clear(); found = Collections.emptyList(); on.clear(); all = false; veil = null; add = true; say("ready"); }
    void adding(boolean yes) { add = yes; }
    void size(int s) { size = s; veil(); say("found"); }

    void tap(float px, float py) {
        if (layer == null || !(state.equals("ready") || state.equals("found"))) return;
        float[] at = stage.local(layer, px, py);
        float u = (at[0] * (layer.flipX ? -1 : 1) / layer.w + .5f), v = (at[1] * (layer.flipY ? -1 : 1) / layer.h + .5f);
        if (u < 0 || v < 0 || u > 1 || v > 1) return;
        u = layer.cropX + u * layer.cropW; v = layer.cropY + v * layer.cropH;
        stage.tick();
        if (all) {
            for (int i = found.size() - 1; i >= 0; i--) {
                Brain.Found f = found.get(i);
                if (f.logits[Math.min(f.h - 1, (int) (v * f.h)) * f.w + Math.min(f.w - 1, (int) (u * f.w))] <= 0) continue;
                if (!on.remove(i)) on.add(i);
                veil(); say("found");
                return;
            }
            return;
        }
        points.add(new float[]{u, v, add ? 1 : 0});
        List<float[]> ask = new ArrayList<>(points);
        int mine = turn;
        say("thinking");
        Brain.run(() -> {
            try {
                if (mine != turn) return;
                List<Brain.Found> got = Brain.tap(ask);
                main.post(() -> {
                    if (mine != turn) return;
                    found = got;
                    if (ask.size() == 1) size = best(got);
                    size = Math.max(0, Math.min(size, got.size() - 1));
                    veil();
                    say(got.isEmpty() ? "ready" : "found");
                });
            } catch (Throwable e) { trouble(mine, e); }
        });
    }

    private static int best(List<Brain.Found> list) {
        int best = 0;
        for (int i = 1; i < list.size(); i++) if (list.get(i).score > list.get(best).score) best = i;
        return best;
    }

    private static boolean ground(Brain.Found f) {
        int n = 0, top = 0, bottom = 0, left = 0, right = 0; for (float v : f.logits) if (v > 0) n++;
        for (int x = 0; x < f.w; x++) { if (f.logits[x] > 0) top++; if (f.logits[(f.h - 1) * f.w + x] > 0) bottom++; } for (int y = 0; y < f.h; y++) { if (f.logits[y * f.w] > 0) left++; if (f.logits[y * f.w + f.w - 1] > 0) right++; }
        int sides = (top > f.w / 10 ? 1 : 0) + (bottom > f.w / 10 ? 1 : 0) + (left > f.h / 10 ? 1 : 0) + (right > f.h / 10 ? 1 : 0); return n > f.w * f.h * .55f || sides > 2;
    }
    void everything() { everything(false); }
    /** Finds all the pieces. For a boom they fly out of the photo right away. */
    void everything(boolean boom) {
        if (layer == null) return;
        int mine = ++turn;
        points.clear(); on.clear(); all = true; veil = null; found = Collections.emptyList();
        say("thinking");
        Brain.run(() -> {
            try {
                List<Brain.Found> got = Brain.everything(() -> mine != turn, 6);
                main.post(() -> {
                    if (mine != turn) return;
                    found = got;
                    // What reaches three sides or most of the photo is the background, and that stays where it is.
                    for (int i = 0; i < got.size() && on.size() < (boom ? 6 : 4); i++) if (!boom || !ground(got.get(i))) on.add(i);
                    if (on.isEmpty() && !got.isEmpty()) on.add(0);
                    if (got.isEmpty()) all = false;
                    veil(); if (boom && !got.isEmpty()) { bang = true; lift(true); } else say(got.isEmpty() ? "ready" : "found");
                });
            } catch (Throwable e) { trouble(mine, e); }
        });
    }

    private static final int[] TINTS = {0xffff5a3c, 0xff1f9e9a, 0xffffc145, 0xff5b8def, 0xffff8fa3, 0xff4fa36b, 0xffb57bee, 0xfff2994a, 0xff56ccf2, 0xffeb5757, 0xff6fcf97, 0xffbdbdbd};

    /** Darkens what stays behind and draws a bright edge around what was found. */
    private void veil() {
        if (found.isEmpty()) { veil = null; return; }
        int w = found.get(0).w, h = found.get(0).h;
        int[] px = new int[w * h];
        Arrays.fill(px, 0xa6101820);
        for (int k = 0; k < found.size(); k++) {
            if (!all && k != size) continue;
            Brain.Found f = found.get(k);
            boolean lit = !all || on.contains(k);
            int tint = all ? TINTS[k % TINTS.length] : 0xffffffff;
            for (int i = 0; i < px.length; i++) {
                if (f.logits[i] <= 0) continue;
                int x = i % w, y = i / w;
                boolean edge = x < 2 || y < 2 || x >= w - 2 || y >= h - 2 || f.logits[i - 2] <= 0 || f.logits[i + 2] <= 0 || f.logits[i - 2 * w] <= 0 || f.logits[i + 2 * w] <= 0;
                px[i] = edge ? tint & 0xffffff | (lit ? 0xff000000 : 0x99000000) : lit ? all ? tint & 0xffffff | 0x40000000 : 0 : 0x80101820;
            }
        }
        veil = Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888);
    }

    void draw(Canvas c) {
        if (layer == null) return;
        c.save();
        stage.enter(c, layer);
        float w = layer.w * stage.zoom, h = layer.h * stage.zoom;
        c.scale(layer.flipX ? -1 : 1, layer.flipY ? -1 : 1);
        c.clipRect(-w / 2, -h / 2, w / 2, h / 2);
        if (veil != null) {
            float iw = w / layer.cropW, ih = h / layer.cropH, x = -w / 2 - layer.cropX * iw, y = -h / 2 - layer.cropY * ih;
            c.drawBitmap(veil, null, new RectF(x, y, x + iw, y + ih), paint);
        }
        c.restore();
        if (state.equals("looking") || state.equals("thinking") || state.equals("lifting")) shine(c, layer);
        for (float[] p : points) {
            c.save(); stage.enter(c, layer);
            float x = ((p[0] - layer.cropX) / layer.cropW - .5f) * w * (layer.flipX ? -1 : 1), y = ((p[1] - layer.cropY) / layer.cropH - .5f) * h * (layer.flipY ? -1 : 1);
            paint.setStyle(Paint.Style.FILL); paint.setColor(0xffffffff); c.drawCircle(x, y, 7 * stage.dp, paint);
            paint.setColor(p[2] > 0 ? 0xff1f9e9a : 0xffff5a3c); c.drawCircle(x, y, 5 * stage.dp, paint);
            paint.setColor(0xffffffff);
            c.restore();
        }
    }

    void shimmer(Canvas c, Doc.Layer l) { if (brushing && l != null) shine(c, l); }

    private void shine(Canvas c, Doc.Layer l) {
        float w = l.w * stage.zoom, h = l.h * stage.zoom, t = SystemClock.uptimeMillis() % 1500 / 1500f, at = (t * 2 - .5f) * w - w / 2;
        c.save();
        stage.enter(c, l);
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(new LinearGradient(at - w * .35f, -h * .1f, at + w * .35f, h * .1f, new int[]{0x00ffffff, 0x73ffffff, 0x00ffffff}, null, Shader.TileMode.CLAMP));
        c.drawRect(-w / 2, -h / 2, w / 2, h / 2, paint);
        paint.setShader(null);
        c.restore();
        stage.postInvalidateOnAnimation();
    }

    static String name(String kind, String end) { return "assets/" + kind + "-" + Long.toString(System.currentTimeMillis(), 36) + Integer.toString((int) (Math.random() * 1296), 36) + end; }

    /** A few dots well inside of what was found, and some of what was said not to be part of it. */
    List<float[]> inside() {
        List<float[]> out = new ArrayList<>(); if (found.isEmpty()) return out; Brain.Found f = found.get(Math.min(size, found.size() - 1)); float[] solid = new float[f.logits.length]; for (int i = 0; i < solid.length; i++) solid[i] = f.logits[i] > 0 ? 0 : 1; float[] deep = Photos.distance(solid, f.w, f.h);
        for (int k = 0; k < 3; k++) { int best = -1; for (int i = 0; i < deep.length; i++) if (f.logits[i] > 0 && deep[i] < 1e6f && (best < 0 || deep[i] > deep[best])) best = i; if (best < 0 || deep[best] < 2) break; int x = best % f.w, y = best / f.w; out.add(new float[]{(x + .5f) / f.w, (y + .5f) / f.h, 1}); float far = deep[best] * 2.2f; for (int i = 0; i < deep.length; i++) if (Math.hypot(i % f.w - x, i / f.w - y) < far) deep[i] = 0; }
        if (out.isEmpty()) for (float[] p : points) if (p[2] > 0) out.add(p);
        for (float[] p : points) if (p[2] <= 0) out.add(p); return out;
    }

    private boolean bang;
    /** Lifts everything chosen into layers of its own and fills in the photo behind it. */
    void lift(boolean fill) {
        boolean boom = bang; bang = false;
        Doc.Layer l = layer;
        List<Brain.Found> take = new ArrayList<>();
        if (all) for (int i : on) take.add(found.get(i)); else if (!found.isEmpty()) take.add(found.get(size));
        if (l == null || take.isEmpty()) return;
        int mine = turn;
        File home = Photos.folder;
        say("lifting");
        Brain.run(() -> {
            try {
                Bitmap photo = photo(l);
                int w = photo.getWidth(), h = photo.getHeight();
                float[] had = null;
                if (!l.mask.isEmpty()) { int[] m = Photos.decodeMask(new File(home, l.mask), w, h); had = new float[m.length]; for (int i = 0; i < m.length; i++) had[i] = (m[i] >> 8 & 255) / 255f; }
                boolean[] hole = new boolean[w * h];
                JSONArray pieces = new JSONArray();
                for (Brain.Found f : take) {
                    float[] alpha = Brain.alpha(photo, f);
                    int x0 = w, y0 = h, x1 = -1, y1 = -1;
                    int cl = (int) (l.cropX * w), ct = (int) (l.cropY * h), cr = (int) Math.ceil((l.cropX + l.cropW) * w), cb = (int) Math.ceil((l.cropY + l.cropH) * h);
                    for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
                        int i = y * w + x;
                        if (had != null) alpha[i] *= had[i];
                        if (alpha[i] > .1f) hole[i] = true;
                        if (alpha[i] > .03f && x >= cl && x < cr && y >= ct && y < cb) { x0 = Math.min(x0, x); x1 = Math.max(x1, x); y0 = Math.min(y0, y); y1 = Math.max(y1, y); }
                    }
                    if (x1 <= x0 || y1 <= y0) continue;
                    String mask = name("mask", ".png");
                    Brain.save(alpha, w, h, new File(home, mask));
                    float cx = x0 / (float) w, cy = y0 / (float) h, cw = (x1 - x0 + 1) / (float) w, ch = (y1 - y0 + 1) / (float) h;
                    float u = ((cx + cw / 2 - l.cropX) / l.cropW - .5f) * l.w * (l.flipX ? -1 : 1), v = ((cy + ch / 2 - l.cropY) / l.cropH - .5f) * l.h * (l.flipY ? -1 : 1);
                    double r = Math.toRadians(l.rot);
                    pieces.put(new JSONObject().put("mask", mask).put("x", l.x + u * Math.cos(r) - v * Math.sin(r)).put("y", l.y + u * Math.sin(r) + v * Math.cos(r))
                        .put("w", cw / l.cropW * l.w).put("h", ch / l.cropH * l.h).put("crop", new JSONObject().put("x", cx).put("y", cy).put("w", cw).put("h", ch)));
                }
                String behind = fill && pieces.length() > 0 ? heal(home, l, photo, grow(hole, w, h, Math.max(3, Math.max(w, h) / 130))) : l.src;
                main.post(() -> { if (mine == turn) stage.send.send("topLifted", "id", (double) l.id, "src", behind, "pieces", pieces, "boom", boom); });
            } catch (Throwable e) { trouble(mine, e); }
        });
    }

    /** Takes everything chosen out of the photo and fills in what was behind it. */
    void wipe(boolean shade) {
        Doc.Layer l = layer;
        List<Brain.Found> take = new ArrayList<>();
        if (all) for (int i : on) take.add(found.get(i)); else if (!found.isEmpty()) take.add(found.get(size));
        if (l == null || take.isEmpty()) return;
        int mine = turn;
        File home = Photos.folder;
        say("lifting");
        Brain.run(() -> {
            try {
                Bitmap photo = photo(l);
                int w = photo.getWidth(), h = photo.getHeight();
                boolean[] hole = new boolean[w * h];
                for (Brain.Found f : take) { float[] alpha = Brain.alpha(photo, f); for (int i = 0; i < alpha.length; i++) if (alpha[i] > .1f) hole[i] = true; }
                if (shade) shade(Brain.pixels(photo), w, h, hole);
                String src = heal(home, l, photo, grow(hole, w, h, Math.max(3, Math.max(w, h) / 110)));
                main.post(() -> { if (mine == turn) stage.send.send("topBrushed", "id", (double) l.id, "src", src, "mask", l.mask); });
            } catch (Throwable e) { trouble(mine, e); }
        });
    }

    /** Adds the shadow that something throws: darker than the ground around it, in the same color, and touching it. */
    static void shade(int[] px, int w, int h, boolean[] hole) {
        float k = Math.min(1, 300f / Math.max(w, h)); int nw = Math.max(8, Math.round(w * k)), nh = Math.max(8, Math.round(h * k)); boolean[] in = new boolean[nw * nh]; float[] solid = new float[nw * nh]; float[][] lab = new float[nw * nh][]; int area = 0;
        for (int y = 0; y < nh; y++) for (int x = 0; x < nw; x++) { int i = y * nw + x, j = Math.min(h - 1, (int) ((y + .5f) / k)) * w + Math.min(w - 1, (int) ((x + .5f) / k)); in[i] = hole[j]; solid[i] = hole[j] ? 1 : 0; lab[i] = Depth.lab(px[j]); if (hole[j]) area++; } if (area < 20) return;
        float[] far = Photos.distance(solid, nw, nh); float reach = (float) Math.sqrt(area) * 1.1f; List<Float> ring = new ArrayList<>(); for (int i = 0; i < far.length; i++) if (!in[i] && far[i] > reach * .35f && far[i] < reach) ring.add(lab[i][0]); if (ring.size() < 30) return; Collections.sort(ring); float ground = ring.get(ring.size() * 6 / 10); float ma = 0, mb = 0; int n = 0; for (int i = 0; i < far.length; i++) if (!in[i] && far[i] > reach * .35f && far[i] < reach && Math.abs(lab[i][0] - ground) < .08f) { ma += lab[i][1]; mb += lab[i][2]; n++; } if (n == 0) return; ma /= n; mb /= n;
        boolean[] dark = new boolean[nw * nh]; int[] todo = new int[nw * nh]; int to = 0; for (int i = 0; i < dark.length; i++) if (!in[i] && far[i] < 3.5f && shady(lab[i], ground, ma, mb)) { dark[i] = true; todo[to++] = i; }
        for (int q = 0; q < to; q++) { int p = todo[q], x = p % nw, y = p / nw; for (int e = 0; e < 4; e++) { int u = x + (e == 0 ? 1 : e == 1 ? -1 : 0), v = y + (e == 2 ? 1 : e == 3 ? -1 : 0), i = v * nw + u; if (u < 0 || v < 0 || u >= nw || v >= nh || dark[i] || in[i] || far[i] > reach * 1.4f || Math.abs(lab[i][0] - lab[p][0]) > .07f || !shady(lab[i], ground, ma, mb)) continue; dark[i] = true; todo[to++] = i; } }
        // Something as big as this is no shadow, it is simply dark there.
        if (to > area * 1.2f) return; boolean[] wide = grow(dark, nw, nh, 2); for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) if (wide[Math.min(nh - 1, (int) (y * k)) * nw + Math.min(nw - 1, (int) (x * k))]) hole[y * w + x] = true;
    }
    private static boolean shady(float[] c, float ground, float a, float b) { return c[0] < ground * .93f && c[0] > ground * .3f && Math.hypot(c[1] - a, c[2] - b) < .032f; }

    /** After a change the next tap has to look at the new photo. */
    void again(Doc.Layer now) { if (layer != null && now != null && now.id == layer.id && !now.src.equals(layer.src)) start(now); }

    static boolean[] grow(boolean[] in, int w, int h, int r) {
        float[] f = new float[in.length];
        for (int i = 0; i < f.length; i++) f[i] = in[i] ? 1 : 0;
        Fx.box(f, f, w, h, r);
        boolean[] out = new boolean[in.length];
        float least = .9f / ((2 * r + 1) * (2 * r + 1));
        for (int i = 0; i < f.length; i++) out[i] = f[i] > least;
        return out;
    }

    static String heal(File home, Doc.Layer l, Bitmap photo, boolean[] hole) throws java.io.IOException {
        int w = photo.getWidth(), h = photo.getHeight();
        int[] px = Brain.pixels(photo);
        // Small things get painted over by a model that knows how the world goes on. Big ones look better with real texture from around them.
        int x0 = w, y0 = h, x1 = 0, y1 = 0; for (int i = 0; i < hole.length; i++) if (hole[i]) { x0 = Math.min(x0, i % w); x1 = Math.max(x1, i % w); y0 = Math.min(y0, i / w); y1 = Math.max(y1, i / w); }
        boolean small = Math.max(x1 - x0, y1 - y0) < .42f * Math.max(w, h);
        if (small) try { Brain.fill(px, w, h, hole, Brain.model("eraser")); } catch (OutOfMemoryError | Exception e) { android.util.Log.w("Canvas", "The eraser had to do without its model", e); small = false; }
        if (!small) Heal.fill(px, w, h, hole);
        boolean clear = photo.hasAlpha();
        String name = name("photo", clear ? ".png" : ".jpg");
        Store.picture(Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888), clear ? Bitmap.CompressFormat.PNG : Bitmap.CompressFormat.JPEG, 94, new File(home, name));
        return name;
    }

    /** One stroke of a brush. Heal fills in, erase hides, restore brings back. */
    void brush(Doc.Layer l, Path line, float width, String kind) {
        if (l == null || !l.image() || l.src.isEmpty() || brushing) return;
        brushing = true;
        File home = Photos.folder;
        int mine = turn;
        Path local = new Path(line);
        Matrix m = new Matrix();
        m.postTranslate(-l.x, -l.y); m.postRotate(-l.rot); m.postScale(l.flipX ? -1 : 1, l.flipY ? -1 : 1);
        m.postTranslate(l.w / 2, l.h / 2); m.postScale(l.cropW / l.w, l.cropH / l.h); m.postTranslate(l.cropX, l.cropY);
        Brain.run(() -> {
            String src = l.src, mask = l.mask;
            try {
                Bitmap photo = photo(l);
                int w = photo.getWidth(), h = photo.getHeight();
                Matrix full = new Matrix(m); full.postScale(w, h);
                local.transform(full);
                Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
                Painter.pen(p, "pen", kind.equals("restore") ? 0xffffffff : 0xff000000, width * l.cropW / l.w * w);
                if (kind.equals("heal")) {
                    Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                    new Canvas(b).drawPath(local, p);
                    int[] a = Brain.pixels(b);
                    boolean[] hole = new boolean[a.length];
                    for (int i = 0; i < a.length; i++) hole[i] = a[i] >>> 24 > 40;
                    src = heal(home, l, photo, hole);
                } else {
                    Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                    if (mask.isEmpty()) b.eraseColor(0xffffffff); else b.setPixels(Photos.decodeMask(new File(home, mask), w, h), 0, w, 0, 0, w, h);
                    p.setMaskFilter(new BlurMaskFilter(Math.max(1, p.getStrokeWidth() * .08f), BlurMaskFilter.Blur.NORMAL));
                    new Canvas(b).drawPath(local, p);
                    mask = name("mask", ".png");
                    Store.picture(b, Bitmap.CompressFormat.PNG, 100, new File(home, mask));
                }
            } catch (Throwable e) { android.util.Log.e("Canvas", "The brush failed", e); }
            String s = src, k = mask;
            main.post(() -> { brushing = false; stage.invalidate(); if (mine == turn && !(s.equals(l.src) && k.equals(l.mask))) stage.send.send("topBrushed", "id", (double) l.id, "src", s, "mask", k); });
        });
    }
}

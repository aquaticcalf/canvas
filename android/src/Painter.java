package dev.bloodnative.tour;

import android.graphics.*;
import android.os.Build;
import android.text.*;
import java.util.*;

/** Draws layers. The canvas, the previews and the exports all come through here, so they always match. */
final class Painter {
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final Matrix matrix = new Matrix();
    private final RectF box = new RectF();
    /** How big pictures may get. Zero side waits for the picture, for exports. */
    int side = Photos.SCREEN;
    boolean wait;
    Runnable later;
    /** Seconds into the page, or below zero while the page stands still for editing. */
    float time = -1;
    /** Seconds since the last beat of the music. */
    float since = 99;
    /** How loud the low, middle and high tones are. */
    float[] loud = Loud.QUIET;
    /** The page that is drawn, for magic that needs to know what is below it. */
    Doc doc;
    /** Leaves out the magic around a layer. */
    boolean flat;
    /** Whether the light follows how the phone is held. */
    boolean held;
    /** Gives the frames of videos while time runs. */
    Reel.Clips film;
    private float ghost = 1;
    final Map<Long, Bitmap> last = new HashMap<>();

    void page(Canvas c, Doc d, boolean clear) {
        doc = d;
        if (!clear) background(c, d);
        for (Doc.Layer l : d.layers) if (!l.hidden && (time >= 0 || d.shows(l, null))) layer(c, l);
    }

    void background(Canvas c, Doc d) {
        if (!d.live.isEmpty() && d.photo == null) { c.save(); c.clipRect(0, 0, d.width, d.height); Drift.draw(c, d.width, d.height, d.live, time >= 0 ? time : 3, d.color, d.color2); c.restore(); return; }
        fill.setShader(gradient(d.color, d.color2, d.angle, 0, 0, d.width, d.height));
        fill.setColor(d.color);
        c.drawRect(0, 0, d.width, d.height, fill);
        fill.setShader(null);
        if (d.photo != null) layer(c, d.photo);
    }

    private static Shader gradient(int a, int b, float angle, float x, float y, float w, float h) {
        if (b == 0) return null;
        double r = Math.toRadians(angle);
        float dx = (float) Math.sin(r), dy = (float) -Math.cos(r), cx = x + w / 2, cy = y + h / 2;
        float half = (Math.abs(dx) * w + Math.abs(dy) * h) / 2;
        return new LinearGradient(cx - dx * half, cy - dy * half, cx + dx * half, cy + dy * half, a, b, Shader.TileMode.CLAMP);
    }

    static PorterDuff.Mode blend(String name) {
        switch (name) {
            case "multiply": return PorterDuff.Mode.MULTIPLY;
            case "screen": return PorterDuff.Mode.SCREEN;
            case "overlay": return PorterDuff.Mode.OVERLAY;
            case "darken": return PorterDuff.Mode.DARKEN;
            case "lighten": return PorterDuff.Mode.LIGHTEN;
            case "glow": return PorterDuff.Mode.ADD;
            default: return null;
        }
    }

    private final Paint group = new Paint();

    void layer(Canvas c, Doc.Layer l) {
        c.save();
        c.translate(l.x, l.y);
        if (time >= 0 && l.alive()) {
            if (!Motion.at(l, time, height(l), since, motion)) { c.restore(); return; }
            c.translate(motion[1], motion[2]); c.scale(motion[3], motion[3]); c.rotate(motion[4]); ghost = motion[0];
        }
        c.rotate(l.rot);
        content(c, l);
        ghost = 1;
        c.restore();
    }
    private final float[] motion = new float[5];

    /** How layers arrive and how they move while they stay. */
    static final class Motion {
        /** Fills in how solid, moved across, moved down, how big and how turned. False when the layer isn't there yet or is gone. */
        static boolean at(Doc.Layer l, float t, float h, float since, float[] m) {
            m[0] = 1; m[1] = 0; m[2] = 0; m[3] = 1; m[4] = 0;
            if (t < l.starts || l.ends > 0 && t >= l.ends) return false;
            float s = t - l.starts, far = Math.max(l.w, h) * .5f + 20;
            if (l.keys.length > 0) { float[] q = Doc.Layer.pose(l.keys, t); m[0] = q[5]; m[1] = q[1] - l.x; m[2] = q[2] - l.y; m[3] = q[3] / Math.max(1, l.w); m[4] = q[4] - l.rot; }
            if (!l.enter.isEmpty() && s < .7f) {
                float p = s / .7f, q = 1 - (float) Math.pow(1 - p, 3), back = 1 + 2.7f * (float) Math.pow(p - 1, 3) + 1.7f * (float) Math.pow(p - 1, 2);
                float seen = Math.min(1, p * 2);
                switch (l.enter) {
                    case "fade": m[0] *= q; break;
                    case "rise": m[0] *= seen; m[2] += (1 - q) * far; break;
                    case "drop": m[0] *= seen; m[2] += (back - 1) * far; break;
                    case "pan": m[0] *= seen; m[1] += (q - 1) * far; break;
                    case "slide": m[0] *= seen; m[1] += (1 - q) * far; break;
                    case "pop": m[0] *= seen; m[3] *= Math.max(.01f, back); break;
                    case "zoom": m[0] *= seen; m[3] *= 1.6f - .6f * q; break;
                    case "spin": m[0] *= seen; m[3] *= Math.max(.01f, q); m[4] += (q - 1) * 180; break;
                }
            }
            // Every movement fits into two seconds a whole number of times, so films and stickers go round without a jump.
            float w = (float) (s * Math.PI);
            switch (l.sway) {
                case "pulse": m[3] *= 1 + .06f * (float) Math.sin(2 * w); break;
                case "wiggle": m[4] += 6 * (float) Math.sin(4 * w); break;
                case "float": m[2] += far * .12f * (float) Math.sin(w); break;
                case "bounce": m[2] -= far * .28f * (float) Math.abs(Math.sin(2 * w)); break;
                case "turn": m[4] += s * 180; break;
                case "blink": if (Math.sin(2 * w) < -.3) m[0] *= .12f; break;
            }
            // And these wait for the music.
            if (since < 9) switch (l.sway) {
                case "beat": m[3] *= 1 + .16f * (float) Math.exp(-6 * since); break;
                case "beat-jump": if (since < .26f) m[2] -= far * .22f * (float) Math.sin(Math.PI * since / .26f); break;
                case "beat-shake": m[1] += far * .07f * (float) (Math.sin(since * 70) * Math.exp(-8 * since)); m[4] += 5 * (float) (Math.sin(since * 55) * Math.exp(-8 * since)); break;
                case "beat-flash": m[0] *= .25f + .75f * (float) Math.exp(-3.5 * since); break;
            }
            return true;
        }
    }

    /** Draws around the middle of the layer, so the canvas can move it without drawing it again. */
    void content(Canvas c, Doc.Layer l) {
        PorterDuff.Mode mode = blend(l.blend);
        // A path through the page has its own idea of how solid the layer is.
        float solid = (time >= 0 && l.keys.length > 0 ? 1 : l.opacity) * ghost;
        boolean own = solid < 1 || mode != null;
        if (own) {
            float room = Math.max(l.w, height(l)) * .5f + l.size;
            group.setAlpha(Math.round(Math.max(0, solid) * 255));
            if (mode == PorterDuff.Mode.MULTIPLY && Build.VERSION.SDK_INT >= 29) { group.setXfermode(null); group.setBlendMode(BlendMode.MULTIPLY); }
            else group.setXfermode(mode == null ? null : new PorterDuffXfermode(mode));
            c.saveLayer(-l.w / 2 - room, -height(l) / 2 - room, l.w / 2 + room, height(l) / 2 + room, group);
        }
        if (l.spells.length > 0 && !flat) charmed(c, l); else inner(c, l);
        if (own) c.restore();
    }

    /** Magic goes around the layer: it dances, it turns, and light runs over it. */
    private void charmed(Canvas c, Doc.Layer l) {
        Spell dance = l.spell("dance"), turn = l.spell("turn"), foil = l.spell("foil"), stick = l.spell("stick"); float tall = height(l); int all = c.save();
        if (dance != null && time >= 0) {
            float v = loud[dance.b < .34f ? 0 : dance.b < .67f ? 1 : 2] * dance.a;
            switch (dance.how) { case "jump": c.translate(0, -v * tall * .5f); break; case "shake": c.rotate(v * 14 * (float) Math.sin(time * 31)); break; case "light": c.saveLayerAlpha(null, Math.round(255 * Math.min(1, 1 - dance.a * .85f + v * .95f))); break; case "tall": c.translate(0, tall / 2); c.scale(1, Math.max(.06f, 1 - dance.a * .9f + v * 1.4f)); c.translate(0, -tall / 2); break; default: c.scale(1 + v * .6f, 1 + v * .6f); }
        }
        if (stick != null) { Bitmap b = stuck(l, stick, tall); if (b != null) { float room = l.size * .6f + 8; box.set(-l.w / 2 - room, -tall / 2 - room, l.w / 2 + room, tall / 2 + room); fill.setShader(null); fill.setColor(0xff000000); c.drawBitmap(b, null, box, fill); c.restoreToCount(all); return; } }
        if (turn != null) Charm.turn(c, turn, l.w, tall, l.words() ? l.size : Math.min(l.w, tall) * .5f, time < 0 ? 0 : time - l.starts, x -> shining(x, l, foil, tall)); else shining(c, l, foil, tall);
        c.restoreToCount(all);
    }
    /** Keeps only what lies where something was drawn before. */
    private static final Paint SAME = new Paint(); static { SAME.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN)); }
    private void shining(Canvas c, Doc.Layer l, Spell foil, float tall) {
        if (foil == null) { inner(c, l); return; } float room = l.size * .4f; box.set(-l.w / 2 - room, -tall / 2 - room, l.w / 2 + room, tall / 2 + room); RectF in = new RectF(box); int keep = c.saveLayer(in, null); inner(c, l); Charm.foil(c, foil, in, time, held && time < 0, l.image(), fill); c.saveLayer(in, SAME); inner(c, l); c.restoreToCount(keep);
    }
    /** The nearest video below a layer. */
    static Doc.Layer film(Doc d, Doc.Layer l) { Doc.Layer out = null; for (Doc.Layer x : d.layers) { if (x.id == l.id) break; if (!x.hidden && x.moves() && Math.abs(l.x - x.x) < x.w * .5f && Math.abs(l.y - x.y) < x.h * .5f) out = x; } return out; }
    /** What the layer lies on: the nearest photo below its middle. */
    static Doc.Layer below(Doc d, Doc.Layer l) {
        if (d == null) return null; Doc.Layer out = d.photo; for (Doc.Layer x : d.layers) { if (x.id == l.id) break; if (x.hidden || !x.image() || x.src.isEmpty()) continue; double r = Math.toRadians(-x.rot); float dx = l.x - x.x, dy = l.y - x.y; double u = dx * Math.cos(r) - dy * Math.sin(r), v = dx * Math.sin(r) + dy * Math.cos(r); if (Math.abs(u) < x.w / 2 && Math.abs(v) < x.h / 2) out = x; } return out;
    }
    private final Map<Long, Bitmap> stuck = new HashMap<>();
    private Bitmap stuck(Doc.Layer l, Spell s, float tall) {
        Doc.Layer below = below(doc, l); if (below == null) return null; java.io.File at = home == null ? Photos.folder : home; float room = l.size * .6f + 8; String key = at + "|stuck|" + l.json + l.x + "," + l.y + "," + l.w + "," + l.rot + "," + l.size + "|" + below.look + below.x + "," + below.y + "," + below.w + "," + below.h + "," + below.rot + "," + below.cropX + "," + below.cropY + "," + below.cropW;
        Bitmap b = Photos.peek(key); if (b == null) { if (wait) try { b = Photos.keep(key, Charm.stick(l, s, below, at, tall, room)); } catch (java.io.IOException | RuntimeException e) { return null; } else if (Photos.idle()) b = Photos.get(key, () -> Charm.stick(l, s, below, at, tall, room), later); }
        if (b != null) stuck.put(l.id, b); return b == null ? null : b;
    }

    private void inner(Canvas c, Doc.Layer l) {
        if (l.flipX || l.flipY) c.scale(l.flipX ? -1 : 1, l.flipY ? -1 : 1);
        switch (l.kind) {
            case "image": image(c, l); break;
            case "text": { int seen = time < 0 ? -1 : l.enter.equals("type") ? typed(l, time) : l.enter.equals("said") && l.said.length > 0 ? words(l).upTo(word(l, time)) : -1; if (seen < 0 || seen >= l.text.length()) words(l).draw(c); else { c.save(); if (words(l).only(c, seen)) words(l).draw(c); c.restore(); } if (time >= 0 && l.said.length > 0 && l.stroke >>> 24 != 0) words(l).light(c, word(l, time), l.stroke); break; }
            case "shape": shape(c, l); break;
            case "line": rule(c, l); break;
            case "draw": ink(c, l); break;
            case "sticker": sticker(c, l.shape, l.w, l.h); break;
            case "emoji": emoji(c, l.text, l.w, l.h); break;
            case "code": code(c, l); break;
        }
    }

    float height(Doc.Layer l) { return l.words() ? words(l).height : l.h; }

    private void outline(Doc.Layer l, float hw, float hh) {
        path.rewind();
        if (l.shape.isEmpty() || l.shape.equals("square") || l.shape.equals("soft")) {
            float r = l.shape.equals("soft") && l.radius == 0 ? Math.min(hw, hh) * .3f : l.radius * Math.min(hw, hh);
            box.set(-hw, -hh, hw, hh);
            path.addRoundRect(box, r, r, Path.Direction.CW);
            return;
        }
        if (l.shape.equals("pill")) {
            box.set(-hw, -hh, hw, hh);
            path.addRoundRect(box, Math.min(hw, hh), Math.min(hw, hh), Path.Direction.CW);
            return;
        }
        matrix.setScale(hw / 50, hh / 50);
        matrix.postTranslate(-hw, -hh);
        Art.shape(l.shape).transform(matrix, path);
        path.setFillType(l.shape.equals("ring") ? Path.FillType.EVEN_ODD : Path.FillType.WINDING);
    }

    Bitmap picture(Doc.Layer l) {
        if (time >= 0 && l.moves()) {
            Bitmap now = film == null ? shown.get(l.id) : film.at(l, time);
            if (now != null) return now;
        }
        if (wait) {
            Bitmap kept = last.get(l.id);
            if (kept != null && l.id > 0) return kept;
            try { Bitmap b = Photos.make(home == null ? Photos.folder : home, l, side); if (l.id > 0) last.put(l.id, b); return b; }
            catch (java.io.IOException e) { return null; }
        }
        Bitmap b = Photos.look(l, side, later);
        if (b == null) {
            // The last look stays until the new one is ready, so nothing flickers.
            Bitmap small = Photos.look(l, Photos.DRAFT, later);
            return small != null ? small : last.get(l.id);
        }
        last.put(l.id, b);
        return b;
    }

    /** The newest frame of each clip while the page plays on the screen. */
    final Map<Long, Bitmap> shown = new HashMap<>();
    java.io.File home;

    private void image(Canvas c, Doc.Layer l) {
        float hw = l.w / 2, hh = l.h / 2;
        if (l.src.isEmpty()) { if (!l.border.isEmpty()) Border.under(c, l, fill, box); empty(c, l, hw, hh); if (!l.border.isEmpty()) Border.over(c, l, fill, box); return; }
        Bitmap b = picture(l);
        if (b == null) {
            outline(l, hw, hh);
            fill.setColor(0x14000000);
            c.drawPath(path, fill);
            return;
        }
        float iw = b.getWidth(), ih = b.getHeight(), kx = l.w / (iw * l.cropW), ky = l.h / (ih * l.cropH);
        boolean cut = !l.mask.isEmpty() || l.keyColor != 0 && !l.moves() || b.hasAlpha() && b.getWidth() > 1 && l.src.endsWith(".png");
        if (!l.border.isEmpty()) Border.under(c, l, fill, box);
        if (l.shadow) shade(c, l, b, cut, hw, hh);
        if (cut && l.outlineW > 0) {
            Bitmap halo = Photos.halo(l, b, l.look, l.outlineW * EDGE, 0, later, wait);
            // The last one stays until the new one is ready, so it doesn't blink while a finger moves the slider.
            if (halo != null) edges.put(l.id, halo); else halo = edges.get(l.id);
            if (halo != null) halo(c, l, halo, l.outlineColor, 0, 0);
        }
        outline(l, hw, hh);
        if (!cut && l.outlineW > 0) {
            // A photo that isn't cut out gets its frame outlined.
            Paint.Join join = fill.getStrokeJoin();
            fill.setStyle(Paint.Style.STROKE); fill.setStrokeJoin(Paint.Join.ROUND); fill.setStrokeWidth(2 * l.outlineW * EDGE * Math.max(l.w, l.h)); fill.setColor(l.outlineColor);
            c.drawPath(path, fill);
            fill.setStyle(Paint.Style.FILL); fill.setStrokeJoin(join);
        }
        BitmapShader shader = new BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        matrix.setScale(kx, ky);
        matrix.postTranslate(-hw - l.cropX * iw * kx, -hh - l.cropY * ih * ky);
        shader.setLocalMatrix(matrix);
        fill.setShader(shader);
        fill.setColor(0xff000000);
        float[] grid = time >= 0 && l.sway.equals("deep") && !l.depth.isEmpty() ? Depth.grid(new java.io.File(home == null ? Photos.folder : home, l.depth), wait, later) : null;
        if (grid != null) {
            fill.setShader(null); c.save(); c.clipPath(path); c.translate(-hw - l.cropX * iw * kx, -hh - l.cropY * ih * ky);
            c.drawBitmapMesh(b, Depth.MESH, Depth.MESH, Depth.net(grid, time - l.starts, iw * kx, ih * ky), 0, null, 0, fill); c.restore();
        } else if (!flat && (l.spell("reshape") != null || l.spell("living") != null)) {
            fill.setShader(null); c.save(); c.clipPath(path); c.translate(-hw - l.cropX * iw * kx, -hh - l.cropY * ih * ky); Charm.bend(c, b, l, iw * kx, ih * ky, time < 0 ? -1 : time - l.starts, fill); c.restore();
        } else c.drawPath(path, fill);
        fill.setShader(null);
        Spell falls = flat ? null : l.spell("weather");
        if (falls != null) {
            RectF whole = new RectF(-hw - l.cropX * iw * kx, -hh - l.cropY * ih * ky, 0, 0), seen = new RectF(-hw, -hh, hw, hh); whole.right = whole.left + iw * kx; whole.bottom = whole.top + ih * ky; outline(l, hw, hh); c.save(); c.clipPath(path);
            Charm.weather(c, falls, whole, seen, falls.src.isEmpty() ? null : new java.io.File(home == null ? Photos.folder : home, falls.src), time < 0 ? -1 : time - l.starts, wait, later, fill); c.restore(); outline(l, hw, hh);
        }
        if (!cut && l.strokeW > 0) stroke(c, l);
        if (!l.border.isEmpty()) Border.over(c, l, fill, box);
    }

    /** The slider goes to 60, and that is an eighth of the longer side. */
    static final float EDGE = .125f / 60;
    private final Map<Long, Bitmap> edges = new HashMap<>();

    private void halo(Canvas c, Doc.Layer l, Bitmap halo, int color, float dx, float dy) {
        // The halo knows its own proportions, and its room is a quarter of the longer side.
        float r = Photos.ROOM, tall = halo.getHeight(), wide = halo.getWidth(), k = wide >= tall ? wide / (1 + 2 * r) : tall / (1 + 2 * r), rx = r * k * l.w / (wide - 2 * r * k), ry = r * k * l.h / (tall - 2 * r * k);
        box.set(-l.w / 2 - rx + dx, -l.h / 2 - ry + dy, l.w / 2 + rx + dx, l.h / 2 + ry + dy);
        fill.setColorFilter(new PorterDuffColorFilter(color | 0xff000000, PorterDuff.Mode.SRC_IN));
        fill.setAlpha(255);
        if (color >>> 24 != 255) fill.setAlpha(color >>> 24);
        c.drawBitmap(halo, null, box, fill);
        fill.setColorFilter(null);
        fill.setAlpha(255);
    }

    private void shade(Canvas c, Doc.Layer l, Bitmap b, boolean cut, float hw, float hh) {
        float far = l.shadowDist * Math.max(l.w, l.h) * .12f;
        double a = Math.toRadians(l.shadowAngle - l.rot);
        float dx = (float) Math.cos(a) * far, dy = (float) Math.sin(a) * far;
        int color = l.shadowColor & 0xffffff | Math.round(l.shadowAlpha * 255) << 24;
        if (cut) {
            Bitmap halo = Photos.halo(l, b, l.look, 0, l.shadowBlur * .06f, later, wait);
            if (halo != null) halo(c, l, halo, color, dx, dy);
            return;
        }
        outline(l, hw, hh);
        soft(c, l, dx, dy, color);
    }

    private void soft(Canvas c, Doc.Layer l, float dx, float dy, int color) {
        c.save();
        c.translate(dx, dy);
        fill.setColor(color);
        float r = l.shadowBlur * Math.max(l.w, l.h) * .08f;
        if (r > .5f) fill.setMaskFilter(new BlurMaskFilter(r, BlurMaskFilter.Blur.NORMAL));
        c.drawPath(path, fill);
        fill.setMaskFilter(null);
        c.restore();
    }

    private void empty(Canvas c, Doc.Layer l, float hw, float hh) {
        outline(l, hw, hh);
        fill.setShader(gradient(0xffcfe9ee, 0xfff3e3cf, 160, -hw, -hh, l.w, l.h));
        c.drawPath(path, fill);
        fill.setShader(null);
        float s = Math.min(l.w, l.h) * .22f;
        c.save();
        c.translate(-s / 2, -s / 2);
        c.scale(s / 24, s / 24);
        line.setStyle(Paint.Style.STROKE); line.setStrokeWidth(1.7f); line.setColor(0x880b1720); line.setStrokeCap(Paint.Cap.ROUND); line.setStrokeJoin(Paint.Join.ROUND); line.setPathEffect(null); line.setXfermode(null);
        c.drawPath(Art.icon("image-plus"), line);
        c.restore();
    }

    private void stroke(Canvas c, Doc.Layer l) {
        line.setStyle(Paint.Style.STROKE);
        line.setColor(l.stroke);
        line.setStrokeWidth(l.strokeW);
        line.setStrokeJoin(Paint.Join.ROUND);
        line.setStrokeCap(l.dash > 0 && l.dash < 1 ? Paint.Cap.ROUND : Paint.Cap.BUTT);
        line.setPathEffect(dash(l.dash, l.strokeW));
        c.drawPath(path, line);
        line.setPathEffect(null);
    }

    private static PathEffect dash(float dash, float w) {
        if (dash <= 0) return null;
        return new DashPathEffect(dash < 1 ? new float[]{.01f, w * 2} : new float[]{w * dash * 2, w * (dash + 1)}, 0);
    }

    private void shape(Canvas c, Doc.Layer l) {
        float hw = l.w / 2, hh = l.h / 2;
        outline(l, hw, hh);
        if (l.shadow) {
            float far = l.shadowDist * Math.max(l.w, l.h) * .12f;
            double a = Math.toRadians(l.shadowAngle - l.rot);
            soft(c, l, (float) Math.cos(a) * far, (float) Math.sin(a) * far, l.shadowColor & 0xffffff | Math.round(l.shadowAlpha * 255) << 24);
        }
        if (l.fill >>> 24 != 0) {
            fill.setShader(gradient(l.fill, l.fill2, l.angle, -hw, -hh, l.w, l.h));
            fill.setColor(l.fill);
            c.drawPath(path, fill);
            fill.setShader(null);
        }
        if (l.strokeW > 0) stroke(c, l);
    }

    private void rule(Canvas c, Doc.Layer l) {
        float hw = l.w / 2, t = Math.max(1, l.strokeW), head = t * 3.2f;
        line.setStyle(Paint.Style.STROKE); line.setColor(l.fill); line.setStrokeWidth(t); line.setStrokeJoin(Paint.Join.ROUND);
        line.setStrokeCap(l.dash >= 1 ? Paint.Cap.BUTT : Paint.Cap.ROUND);
        line.setPathEffect(dash(l.dash, t));
        boolean start = l.shape.contains("both"), end = l.shape.contains("arrow") || start;
        path.rewind();
        if (l.shape.startsWith("wavy")) {
            float step = t * 4, x = -hw + t / 2;
            path.moveTo(x, 0);
            for (int i = 0; x < hw - step / 2; i++, x += step) path.quadTo(x + step / 2, (i % 2 == 0 ? -1 : 1) * t * 2.6f, x + step, 0);
        } else { path.moveTo(-hw + t / 2, 0); path.lineTo(hw - t / 2, 0); }
        c.drawPath(path, line);
        line.setPathEffect(null);
        line.setStrokeCap(Paint.Cap.ROUND);
        path.rewind();
        if (end) { path.moveTo(hw - t / 2 - head, -head * .8f); path.lineTo(hw - t / 2, 0); path.lineTo(hw - t / 2 - head, head * .8f); }
        if (start) { path.moveTo(-hw + t / 2 + head, -head * .8f); path.lineTo(-hw + t / 2, 0); path.lineTo(-hw + t / 2 + head, head * .8f); }
        if (end || start) c.drawPath(path, line);
    }

    private void ink(Canvas c, Doc.Layer l) {
        float kx = l.w / Math.max(1, l.boxW), ky = l.h / Math.max(1, l.boxH);
        pen(line, l.pen, l.stroke, l.strokeW * Math.min(kx, ky));
        matrix.setScale(kx, ky);
        matrix.postTranslate(-l.w / 2, -l.h / 2);
        Art.parse(l.path).transform(matrix, path);
        path.setFillType(Path.FillType.WINDING);
        if (time >= 0) hand(l);
        boolean glow = l.pen.equals("glow");
        if (glow) {
            line.setMaskFilter(new BlurMaskFilter(Math.max(1, line.getStrokeWidth() * .9f), BlurMaskFilter.Blur.NORMAL));
            c.drawPath(path, line);
            line.setMaskFilter(null);
            line.setColor(mix(l.stroke, 0xffffffff, .7f));
            line.setStrokeWidth(line.getStrokeWidth() * .5f);
        }
        c.drawPath(path, line);
        line.setAlpha(255);
    }

    /** A drawing that draws itself, or whose line is never quite still, like in a flip book. */
    static final float DRAWS = 1.1f;
    private final Path part = new Path(); private final PathMeasure measure = new PathMeasure();
    private void hand(Doc.Layer l) {
        float s = time - l.starts; boolean draws = l.enter.equals("draw") && s < DRAWS, boils = l.sway.equals("boil");
        if (!draws && !boils) return;
        float all = 0; measure.setPath(path, false); do all += measure.getLength(); while (measure.nextContour());
        float p = draws ? Math.max(0, s / DRAWS) : 1, left = all * p * (2 - p), each = Math.max(2, Math.max(l.w, l.h) * .035f), wild = Math.max(l.w, l.h) * .007f; int frame = (int) (s * 7); float[] at = new float[2];
        part.rewind(); measure.setPath(path, false);
        do {
            float n = Math.min(left, measure.getLength()); if (n <= 0) break; left -= n;
            if (!boils) { measure.getSegment(0, n, part, true); continue; }
            // Soft bumps that jump to another place seven times a second.
            for (float d = 0; ; d += each) { boolean end = d >= n; measure.getPosTan(end ? n : d, at, null); double a = d / each * .8 + frame * 2.4; float x = at[0] + wild * (float) Math.sin(a), y = at[1] + wild * (float) Math.cos(a * 1.31 + frame); if (d == 0) part.moveTo(x, y); else part.lineTo(x, y); if (end) break; }
        } while (measure.nextContour());
        path.set(part);
    }
    /** What has to be recorded again as time goes on. */
    private String below(Doc.Layer l) { if (l.spell("stick") == null) return ""; Doc.Layer b = below(doc, l); return "|" + l.x + "," + l.y + "," + l.rot + (b == null ? "" : b.look + b.x + "," + b.y + "," + b.w + "," + b.rot + "," + b.cropX + "," + b.cropY) + (Photos.idle() ? "" : "busy"); }
    String hand(Doc.Layer l, float t) {
        String lit = l.spells.length == 0 ? "" : below(l) + (l.stirs() ? "|" + t + (held && l.spell("foil") != null ? "," + Charm.tiltX + "," + Charm.tiltY : "") : "");
        if (t < 0) return lit;
        String out = lit + (l.keys.length > 0 ? "|solid" : "");
        if (l.kind.equals("draw")) { if (l.enter.equals("draw") && t - l.starts < DRAWS) out += "|" + t; else if (l.sway.equals("boil")) out += "|b" + (int) ((t - l.starts) * 7); }
        if (l.words() && l.enter.equals("type")) out += "|t" + typed(l, t);
        if (l.words() && l.said.length > 0) out += "|w" + word(l, t);
        if (l.sway.equals("deep") && !l.depth.isEmpty()) out += "|" + t;
        return out;
    }
    /** Which word of a caption is being said. */
    private static int word(Doc.Layer l, float t) { int i = 0; while (i + 1 < l.said.length && l.said[i + 1] <= t - l.starts) i++; return i; }
    private static int typed(Doc.Layer l, float t) { return (int) Math.min(l.text.length() * 2 + 1, Math.max(0, (t - l.starts) * 18)); }

    /** One page comes in over another. `p` runs from 0 to 1. */
    void turning(Canvas c, String how, float p, Bitmap before, float w, float h, Runnable now) {
        float q = p * p * (3 - 2 * p); int all = c.save(); c.clipRect(0, 0, w, h);
        switch (how) {
            case "push": old(c, before, -q * w, w, h, 255); c.translate((1 - q) * w, 0); c.clipRect(0, 0, w, h); now.run(); break;
            case "rise": old(c, before, 0, w, h, 255); c.translate(0, (1 - q) * h); c.clipRect(0, 0, w, h); now.run(); break;
            case "slide": old(c, before, 0, w, h, 255); c.translate((1 - q) * w, 0); c.clipRect(0, 0, w, h); now.run(); break;
            case "wipe": old(c, before, 0, w, h, 255); c.clipRect(0, 0, q * w, h); now.run(); break;
            case "circle": old(c, before, 0, w, h, 255); path.rewind(); path.addCircle(w / 2, h / 2, Math.max(.5f, q * (float) Math.hypot(w, h) / 2), Path.Direction.CW); c.clipPath(path); now.run(); break;
            case "zoom": now.run(); c.scale(1 + .7f * q, 1 + .7f * q, w / 2, h / 2); old(c, before, 0, w, h, Math.round(255 * (1 - q))); break;
            case "flash": if (p < .5f) old(c, before, 0, w, h, 255); else now.run(); fill.setColor(0xffffff | Math.round(255 * (1 - Math.abs(2 * p - 1))) << 24); c.drawRect(0, 0, w, h, fill); break;
            case "flip": c.drawColor(0xff0b1720); c.scale(Math.max(.002f, Math.abs(1 - 2 * q)), 1, w / 2, 0); if (q < .5f) old(c, before, 0, w, h, 255); else now.run(); break;
            default: old(c, before, 0, w, h, 255); c.saveLayerAlpha(0, 0, w, h, Math.round(255 * q)); now.run();
        }
        c.restoreToCount(all);
    }
    private void old(Canvas c, Bitmap b, float x, float w, float h, int alpha) { box.set(x, 0, x + w, h); fill.setColor(0xff000000); fill.setAlpha(alpha); c.drawBitmap(b, null, box, fill); fill.setAlpha(255); }

    static void pen(Paint p, String pen, int color, float width) {
        p.setStyle(Paint.Style.STROKE);
        p.setPathEffect(null);
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setStrokeCap(pen.equals("highlighter") ? Paint.Cap.SQUARE : Paint.Cap.ROUND);
        p.setColor(color);
        p.setStrokeWidth(width);
        if (pen.equals("highlighter")) p.setAlpha(Math.round((color >>> 24) * .42f));
    }

    static int mix(int a, int b, float t) {
        int out = 0;
        for (int s = 0; s < 32; s += 8) out |= Math.round((a >>> s & 255) + ((b >>> s & 255) - (a >>> s & 255)) * t) << s;
        return out;
    }

    void sticker(Canvas c, String name, float w, float h) {
        c.save();
        c.translate(-w / 2, -h / 2);
        c.scale(w / 100, h / 100);
        for (Art.Piece p : Art.sticker(name)) { fill.setColor(p.color); c.drawPath(p.path, fill); }
        c.restore();
    }

    private final TextPaint face = new TextPaint(Paint.ANTI_ALIAS_FLAG);

    void emoji(Canvas c, String text, float w, float h) {
        face.setTypeface(Typeface.DEFAULT);
        // Drawn at one size and scaled, because the phone's emoji are pictures with a size limit.
        face.setTextSize(200);
        Rect r = new Rect();
        face.getTextBounds(text, 0, text.length(), r);
        if (r.isEmpty()) return;
        float k = Math.min(w / r.width(), h / r.height());
        c.save();
        c.scale(k, k);
        c.drawText(text, -r.exactCenterX(), -r.exactCenterY(), face);
        c.restore();
    }

    private static final Map<String, boolean[][]> codes = new HashMap<>();

    private void code(Canvas c, Doc.Layer l) {
        boolean[][] bits;
        synchronized (codes) { bits = codes.computeIfAbsent(l.text, Codes::encode); }
        if (bits.length == 0) return;
        if (l.fill2 != 0) { box.set(-l.w / 2, -l.h / 2, l.w / 2, l.h / 2); fill.setColor(l.fill2); c.drawRoundRect(box, l.w * .06f, l.w * .06f, fill); }
        float pad = l.fill2 != 0 ? .08f : 0, cell = Math.min(l.w, l.h) * (1 - 2 * pad) / bits.length, from = -cell * bits.length / 2;
        path.rewind();
        for (int y = 0; y < bits.length; y++) for (int x = 0; x < bits.length; x++) {
            if (!bits[y][x]) continue;
            int end = x;
            while (end + 1 < bits.length && bits[y][end + 1]) end++;
            path.addRect(from + x * cell, from + y * cell, from + (end + 1) * cell + .3f, from + (y + 1) * cell + .3f, Path.Direction.CW);
            x = end;
        }
        fill.setColor(l.fill);
        c.drawPath(path, fill);
    }

    Words words(Doc.Layer l) {
        if (l.words == null || l.words.width != l.w || l.words.size != l.size) l.words = new Words(l);
        return l.words;
    }

    /** Text that is laid out once and can be drawn many times. */
    static final class Words {
        final float width, size, height;
        private final Doc.Layer l;
        private final TextPaint paint = new TextPaint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
        private final StaticLayout layout;
        private final String text;
        private final Path arc;
        private float curveShift;

        Words(Doc.Layer l) {
            this.l = l;
            width = l.w; size = l.size;
            String t = l.upper ? l.text.toUpperCase(Locale.getDefault()) : l.text;
            if (!l.list.isEmpty()) {
                StringBuilder b = new StringBuilder();
                int i = 1;
                for (String row : t.split("\n", -1)) b.append(b.length() == 0 ? "" : "\n").append(l.list.equals("numbers") ? i++ + ". " : "• ").append(row);
                t = b.toString();
            }
            text = t;
            paint.setTypeface(Art.face(l.font, l.bold ? 700 : 400, l.italic));
            paint.setTextSize(Math.max(1, size));
            paint.setLetterSpacing(l.spacing);
            paint.setUnderlineText(l.underline);
            Layout.Alignment align = l.align.equals("left") ? Layout.Alignment.ALIGN_NORMAL : l.align.equals("right") ? Layout.Alignment.ALIGN_OPPOSITE : Layout.Alignment.ALIGN_CENTER;
            Paint.FontMetrics m = paint.getFontMetrics();
            float natural = m.descent - m.ascent;
            layout = StaticLayout.Builder.obtain(text, 0, text.length(), paint, Math.max(1, (int) Math.ceil(width)))
                .setAlignment(align).setIncludePad(false).setLineSpacing(0, l.leading * size / Math.max(1, natural)).build();
            if (Math.abs(l.curve) > .01f) {
                float len = Math.max(1, paint.measureText(text.replace('\n', ' '))), sweep = l.curve * 330;
                float r = (float) (len / Math.toRadians(Math.abs(sweep)));
                arc = new Path();
                float half = Math.abs(sweep) / 2;
                float drop = half >= 180 ? 2 * r : r - r * (float) Math.cos(Math.toRadians(half));
                height = drop + natural * 1.1f;
                if (l.curve > 0) {
                    float cy = -height / 2 + natural * .85f + r;
                    arc.addArc(-r, cy - r, r, cy + r, -90 - half, 2 * half);
                } else {
                    float cy = height / 2 - natural * .3f - r;
                    arc.addArc(-r, cy - r, r, cy + r, 90 + half, -2 * half);
                }
            } else {
                arc = null;
                height = Math.max(size * .6f, layout.getHeight());
            }
        }

        /** Leaves only the first letters to be seen, for text that types itself. */
        boolean only(Canvas c, int letters) {
            if (letters <= 0) return false;
            float room = size * .4f;
            if (arc != null) { c.clipRect(-width - size, -height - size, -width + 2 * width * letters / Math.max(1, text.length()), height + size); return true; }
            int at = Math.min(letters, text.length()), row = layout.getLineForOffset(at); Path p = new Path();
            if (row > 0) p.addRect(-width / 2 - room, -height / 2 - room, width / 2 + room, -height / 2 + layout.getLineBottom(row - 1), Path.Direction.CW);
            p.addRect(-width / 2 - room, -height / 2 + layout.getLineTop(row) - (row == 0 ? room : 0), -width / 2 + layout.getPrimaryHorizontal(at), -height / 2 + layout.getLineBottom(row) + room * .5f, Path.Direction.CW);
            c.clipPath(p); return true;
        }

        /** Where the words begin and end in the text. */
        private int[] range(int word) { int i = 0, n = text.length(); for (int k = 0; ; k++) { while (i < n && Character.isWhitespace(text.charAt(i))) i++; int a = i; while (i < n && !Character.isWhitespace(text.charAt(i))) i++; if (k == word || i >= n) return new int[]{a, i}; } }
        int upTo(int word) { return range(word)[1]; }
        /** The word that is being said, in another color. */
        void light(Canvas c, int word, int color) {
            int[] r = range(word); if (arc != null || r[1] <= r[0]) return; int row = layout.getLineForOffset(r[0]); float a = layout.getPrimaryHorizontal(r[0]), b = layout.getLineForOffset(r[1]) == row ? layout.getPrimaryHorizontal(r[1]) : layout.getLineRight(row);
            Shader keep = paint.getShader(); paint.setShader(null); c.save(); c.clipRect(-width / 2 + a - size * .02f, -height / 2 + layout.getLineTop(row) - size * .3f, -width / 2 + b + size * .02f, -height / 2 + layout.getLineBottom(row) + size * .3f); run(c, 0, 0, color); c.restore(); paint.setShader(keep);
        }

        private void run(Canvas c, float dx, float dy, int color) {
            paint.setColor(color);
            c.save();
            if (arc != null) {
                c.translate(dx, dy);
                paint.setTextAlign(Paint.Align.LEFT);
                c.drawTextOnPath(text.replace('\n', ' '), arc, 0, 0, paint);
            } else {
                c.translate(-width / 2 + dx, -height / 2 + dy);
                layout.draw(c);
            }
            c.restore();
        }

        private void outline(Canvas c, int color, float w) {
            paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(w); paint.setStrokeJoin(Paint.Join.ROUND);
            run(c, 0, 0, color);
            paint.setStyle(Paint.Style.FILL);
        }

        void draw(Canvas c) {
            float k = l.amount, s = size;
            int hue = l.effectColor;
            paint.setShader(gradient(l.fill, l.fill2, l.angle, 0, 0, width, height));
            switch (l.effect) {
                case "shadow": {
                    Shader keep = paint.getShader(); paint.setShader(null);
                    run(c, s * .02f + s * .1f * k, s * .02f + s * .1f * k, hue); paint.setShader(keep); break;
                }
                case "lift":
                    paint.setShadowLayer(s * (.05f + .3f * k), 0, s * .05f, Color.argb(Math.round(90 + 120 * k), 0, 0, 0)); run(c, 0, 0, l.fill); paint.clearShadowLayer(); return;
                case "hollow": outline(c, l.fill, s * (.015f + .06f * k)); return;
                case "outline": {
                    Shader keep = paint.getShader(); paint.setShader(null);
                    outline(c, hue, s * (.06f + .3f * k)); paint.setShader(keep); break;
                }
                case "echo": {
                    Shader keep = paint.getShader(); paint.setShader(null);
                    float d = s * (.03f + .14f * k);
                    run(c, d * 2, d * 2, hue & 0xffffff | 0x4d000000); run(c, d, d, hue & 0xffffff | 0x99000000); paint.setShader(keep); break;
                }
                case "glitch": {
                    Shader keep = paint.getShader(); paint.setShader(null);
                    float d = s * (.015f + .06f * k);
                    run(c, -d, -d * .4f, 0xff27e0d8); run(c, d, d * .4f, 0xffff3f6e); paint.setShader(keep); break;
                }
                case "neon":
                    paint.setShader(null);
                    paint.setShadowLayer(s * (.25f + .5f * k), 0, 0, hue); run(c, 0, 0, hue);
                    paint.setShadowLayer(s * (.08f + .16f * k), 0, 0, hue); run(c, 0, 0, mix(hue, 0xffffffff, .82f));
                    paint.clearShadowLayer(); return;
                case "plate": plate(c, hue); break;
                case "marker": marker(c, hue); break;
            }
            run(c, 0, 0, l.fill);
        }

        private void plate(Canvas c, int color) {
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setColor(color);
            float pad = size * (.12f + .3f * l.amount), r = size * .22f;
            Path all = new Path();
            for (int i = 0; i < layout.getLineCount() && arc == null; i++) {
                if (layout.getLineWidth(i) < 1) continue;
                Path one = new Path();
                one.addRoundRect(-width / 2 + layout.getLineLeft(i) - pad, -height / 2 + layout.getLineTop(i) - pad * .3f, -width / 2 + layout.getLineRight(i) + pad, -height / 2 + layout.getLineBottom(i) + pad * .3f, r, r, Path.Direction.CW);
                all.op(one, Path.Op.UNION);
            }
            c.drawPath(all, p);
        }

        private void marker(Canvas c, int color) {
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setColor(color);
            for (int i = 0; i < layout.getLineCount() && arc == null; i++) {
                if (layout.getLineWidth(i) < 1) continue;
                float base = -height / 2 + layout.getLineBaseline(i), t = size * (.2f + .45f * l.amount);
                c.drawRect(-width / 2 + layout.getLineLeft(i) - size * .08f, base + size * .1f - t, -width / 2 + layout.getLineRight(i) + size * .08f, base + size * .1f, p);
            }
        }
    }
}

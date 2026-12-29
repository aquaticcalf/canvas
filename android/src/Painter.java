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
    final Map<Long, Bitmap> last = new HashMap<>();

    void page(Canvas c, Doc d, boolean clear) {
        if (!clear) background(c, d);
        for (Doc.Layer l : d.layers) if (!l.hidden) layer(c, l);
    }

    void background(Canvas c, Doc d) {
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
        c.rotate(l.rot);
        content(c, l);
        c.restore();
    }

    /** Draws around the middle of the layer, so the canvas can move it without drawing it again. */
    void content(Canvas c, Doc.Layer l) {
        PorterDuff.Mode mode = blend(l.blend);
        boolean own = l.opacity < 1 || mode != null;
        if (own) {
            float room = Math.max(l.w, height(l)) * .5f + l.size;
            group.setAlpha(Math.round(l.opacity * 255));
            if (mode == PorterDuff.Mode.MULTIPLY && Build.VERSION.SDK_INT >= 29) { group.setXfermode(null); group.setBlendMode(BlendMode.MULTIPLY); }
            else group.setXfermode(mode == null ? null : new PorterDuffXfermode(mode));
            c.saveLayer(-l.w / 2 - room, -height(l) / 2 - room, l.w / 2 + room, height(l) / 2 + room, group);
        }
        if (l.flipX || l.flipY) c.scale(l.flipX ? -1 : 1, l.flipY ? -1 : 1);
        switch (l.kind) {
            case "image": image(c, l); break;
            case "text": words(l).draw(c); break;
            case "shape": shape(c, l); break;
            case "line": rule(c, l); break;
            case "draw": ink(c, l); break;
            case "sticker": sticker(c, l.shape, l.w, l.h); break;
            case "emoji": emoji(c, l.text, l.w, l.h); break;
            case "code": code(c, l); break;
        }
        if (own) c.restore();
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
        if (wait) {
            try { return Photos.make(Photos.folder, l, side); }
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

    private void image(Canvas c, Doc.Layer l) {
        float hw = l.w / 2, hh = l.h / 2;
        if (l.src.isEmpty()) { empty(c, l, hw, hh); return; }
        Bitmap b = picture(l);
        if (b == null) {
            outline(l, hw, hh);
            fill.setColor(0x14000000);
            c.drawPath(path, fill);
            return;
        }
        float iw = b.getWidth(), ih = b.getHeight(), kx = l.w / (iw * l.cropW), ky = l.h / (ih * l.cropH);
        boolean cut = !l.mask.isEmpty() || b.hasAlpha() && b.getWidth() > 1 && l.src.endsWith(".png");
        if (l.shadow) shade(c, l, b, cut, hw, hh);
        if (cut && l.outlineW > 0) {
            Bitmap halo = Photos.halo(l, b, l.look, l.outlineW * .06f, 0, later, wait);
            if (halo != null) halo(c, l, halo, b, l.outlineColor, 0, 0);
        }
        outline(l, hw, hh);
        BitmapShader shader = new BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        matrix.setScale(kx, ky);
        matrix.postTranslate(-hw - l.cropX * iw * kx, -hh - l.cropY * ih * ky);
        shader.setLocalMatrix(matrix);
        fill.setShader(shader);
        fill.setColor(0xff000000);
        c.drawPath(path, fill);
        fill.setShader(null);
        if (!cut && l.strokeW > 0) stroke(c, l);
    }

    private void halo(Canvas c, Doc.Layer l, Bitmap halo, Bitmap of, int color, float dx, float dy) {
        float iw = l.w / l.cropW, ih = l.h / l.cropH, room = Math.max(iw, ih) * Photos.ROOM;
        float rx = Math.max(of.getWidth(), of.getHeight()) * Photos.ROOM * iw / of.getWidth(), ry = Math.max(of.getWidth(), of.getHeight()) * Photos.ROOM * ih / of.getHeight();
        float left = -l.w / 2 - l.cropX * iw, top = -l.h / 2 - l.cropY * ih;
        box.set(left - rx + dx, top - ry + dy, left + iw + rx + dx, top + ih + ry + dy);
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
            if (halo != null) halo(c, l, halo, b, color, dx, dy);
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

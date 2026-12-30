package dev.bloodnative.tour;

import android.graphics.*;

/** Frames around a photo or a video, drawn and not pasted, so they fit any shape and stay sharp. */
final class Border {
    /** What lies behind the picture. */
    static void under(Canvas c, Doc.Layer l, Paint p, RectF box) {
        float hw = l.w / 2, hh = l.h / 2, e = Math.min(l.w, l.h) * .07f; p.setShader(null); p.setStyle(Paint.Style.FILL);
        switch (l.border) {
            case "polaroid": card(c, p, box, -hw - e, -hh - e, hw + e, hh + e * 3.4f, e * .25f, 0xfffdfcf8); break;
            case "print": card(c, p, box, -hw - e, -hh - e, hw + e, hh + e, 0, 0xffffffff); break;
            case "tape": card(c, p, box, -hw - e * .6f, -hh - e * .6f, hw + e * .6f, hh + e * .6f, 0, 0xfffdfcf8); break;
            case "stamp": {
                Path edge = new Path(); float r = e * .42f, a = hw + e * 1.3f, b = hh + e * 1.3f; edge.addRect(-a, -b, a, b, Path.Direction.CW);
                int nx = Math.max(3, Math.round(2 * a / (r * 3))), ny = Math.max(3, Math.round(2 * b / (r * 3))); Path holes = new Path();
                for (int i = 0; i < nx; i++) for (int s = -1; s < 2; s += 2) holes.addCircle(-a + (i + .5f) * 2 * a / nx, s * b, r, Path.Direction.CW);
                for (int i = 0; i < ny; i++) for (int s = -1; s < 2; s += 2) holes.addCircle(s * a, -b + (i + .5f) * 2 * b / ny, r, Path.Direction.CW);
                edge.op(holes, Path.Op.DIFFERENCE); p.setColor(0xfffdfcf8); p.setShadowLayer(e * .5f, 0, e * .18f, 0x500b1720); c.drawPath(edge, p); p.clearShadowLayer(); break;
            }
            case "film": {
                float a = hw + e * .3f, b = hh + e * 1.7f; Path strip = new Path(); box.set(-a, -b, a, b); strip.addRoundRect(box, e * .2f, e * .2f, Path.Direction.CW);
                int n = Math.max(4, Math.round(2 * a / (e * 1.5f))); Path holes = new Path(); float w = a / n * .55f;
                for (int i = 0; i < n; i++) for (int s = -1; s < 2; s += 2) { float x = -a + (i + .5f) * 2 * a / n, y = s * (hh + e * .85f); box.set(x - w, y - e * .38f, x + w, y + e * .38f); holes.addRoundRect(box, e * .14f, e * .14f, Path.Direction.CW); }
                strip.op(holes, Path.Op.DIFFERENCE); p.setColor(0xff16130f); c.drawPath(strip, p); break;
            }
            case "phone": card(c, p, box, -hw - e * .55f, -hh - e * .55f, hw + e * .55f, hh + e * .55f, e * 1.5f, 0xff11161c); break;
            case "window": {
                float top = hh + e * 1.5f; card(c, p, box, -hw - e * .25f, -top, hw + e * .25f, hh + e * .25f, e * .5f, 0xffeef2f6);
                int[] dots = {0xffff6a5a, 0xffffc145, 0xff3ccf91}; for (int i = 0; i < 3; i++) { p.setColor(dots[i]); c.drawCircle(-hw + e * (.7f + i * .8f), -hh - e * .75f, e * .26f, p); } break;
            }
        }
        p.setColor(0xff000000);
    }

    /** What lies on top of it. */
    static void over(Canvas c, Doc.Layer l, Paint p, RectF box) {
        float hw = l.w / 2, hh = l.h / 2, e = Math.min(l.w, l.h) * .07f; p.setShader(null); p.setStyle(Paint.Style.FILL);
        switch (l.border) {
            case "tape": for (int s = -1; s < 2; s += 2) { c.save(); c.translate(s * (hw + e * .1f), -hh - e * .1f); c.rotate(s * 42); box.set(-e * 2.1f, -e * .62f, e * 2.1f, e * .62f); p.setColor(0xccffd98a); c.drawRect(box, p); p.setColor(0x2effffff); for (int i = -3; i < 4; i++) c.drawRect(i * e * .58f, box.top, i * e * .58f + e * .2f, box.bottom, p); c.restore(); } break;
            case "phone": box.set(-e * 1.3f, -hh + e * .3f, e * 1.3f, -hh + e * .95f); p.setColor(0xff11161c); if (l.w > e * 5) c.drawRoundRect(box, e, e, p); break;
            case "gold": {
                p.setStyle(Paint.Style.STROKE); p.setShader(new LinearGradient(-hw, -hh, hw, hh, new int[]{0xfff7dd94, 0xffb9832b, 0xfffbe9b0, 0xffa86f1d, 0xfff3d27c}, null, Shader.TileMode.CLAMP));
                p.setStrokeWidth(e * .8f); box.set(-hw - e * .1f, -hh - e * .1f, hw + e * .1f, hh + e * .1f); c.drawRect(box, p); p.setStrokeWidth(e * .14f); box.inset(e * .85f, e * .85f); c.drawRect(box, p); p.setShader(null); p.setStyle(Paint.Style.FILL); break;
            }
            case "corners": {
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(e * .32f); p.setStrokeCap(Paint.Cap.ROUND); p.setColor(0xffffffff); float a = hw - e * .9f, b = hh - e * .9f, n = e * 2.2f;
                for (int x = -1; x < 2; x += 2) for (int y = -1; y < 2; y += 2) { c.drawLine(x * a, y * b, x * (a - n), y * b, p); c.drawLine(x * a, y * b, x * a, y * (b - n), p); }
                p.setStrokeCap(Paint.Cap.BUTT); p.setStyle(Paint.Style.FILL); break;
            }
        }
        p.setColor(0xff000000);
    }

    private static void card(Canvas c, Paint p, RectF box, float l, float t, float r, float b, float round, int color) {
        box.set(l, t, r, b); p.setColor(color); float s = Math.min(r - l, b - t) * .035f; p.setShadowLayer(s, 0, s * .4f, 0x500b1720); c.drawRoundRect(box, round, round, p); p.clearShadowLayer();
    }
}

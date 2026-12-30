package dev.bloodnative.tour;

import android.graphics.*;

/** Puts a page on real things: a mug, a shirt, a billboard, a phone, a poster on a wall, and cards on a table. Everything around it is drawn here. */
final class Mock {
    private static final int S = 1500;
    private Mock() { }
    private static Paint p() { return new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG); }
    private static Paint of(int c) { Paint p = p(); p.setColor(c); return p; }
    private static Paint fade(float x0, float y0, float x1, float y1, int... c) { Paint p = p(); p.setShader(new LinearGradient(x0, y0, x1, y1, c, null, Shader.TileMode.CLAMP)); return p; }
    private static Paint soft(int c, float r) { Paint p = of(c); p.setMaskFilter(new BlurMaskFilter(r, BlurMaskFilter.Blur.NORMAL)); return p; }
    private static int shade(int c, float k) { return 0xff000000 | (int) Math.max(0, Math.min(255, (c >> 16 & 255) * k)) << 16 | (int) Math.max(0, Math.min(255, (c >> 8 & 255) * k)) << 8 | (int) Math.max(0, Math.min(255, (c & 255) * k)); }
    /** As big as it can be in a box, in the middle, without cutting anything off. */
    private static RectF fit(Bitmap b, float x0, float y0, float x1, float y1) { float k = Math.min((x1 - x0) / b.getWidth(), (y1 - y0) / b.getHeight()), w = b.getWidth() * k / 2, h = b.getHeight() * k / 2, x = (x0 + x1) / 2, y = (y0 + y1) / 2; return new RectF(x - w, y - h, x + w, y + h); }

    static Bitmap draw(Bitmap b, String how, int tone) {
        Bitmap out = Bitmap.createBitmap(S, S, Bitmap.Config.ARGB_8888); Canvas c = new Canvas(out); int wall = how.equals("shirt") || how.equals("mug") ? 0xffe9e4dc : 0xffdfe3e6;
        if (Drift.light(tone) > .15f && Drift.light(tone) < .93f) { float[] h = new float[3]; Color.colorToHSV(tone, h); h[1] = Math.min(.24f, h[1] * .4f); h[2] = .9f; wall = Color.HSVToColor(h); }
        switch (how) { case "mug": mug(c, b, wall); break; case "shirt": shirt(c, b, wall); break; case "billboard": billboard(c, b); break; case "phone": phone(c, b, wall); break; case "cards": cards(c, b, wall); break; default: poster(c, b, wall); } return out;
    }
    private static void table(Canvas c, int wall, float at) { c.drawRect(0, 0, S, at, fade(0, 0, S * .7f, at, shade(wall, 1.05f), shade(wall, .93f))); c.drawRect(0, at, S, S, fade(0, at, 0, S, shade(wall, .86f), shade(wall, 1.02f))); c.drawRect(0, at - 14, S, at + 14, soft(0x18000000, 16)); }

    private static void mug(Canvas c, Bitmap b, int wall) {
        table(c, wall, 1010); float x0 = 390, x1 = 1010, y0 = 420, y1 = 1150, r = (x1 - x0) / 2, mx = (x0 + x1) / 2, bow = 62;
        c.save(); c.scale(1, .16f, mx, y1 + 8); c.drawCircle(mx + 60, y1 + 8, r + 130, soft(0x70201810, 70)); c.restore(); c.drawOval(x0 + 14, y1 - 30, x1 - 14, y1 + bow + 14, soft(0x90201810, 14));
        // The handle first, so that the cup covers where it joins.
        Path h = new Path(); h.moveTo(x1 - 30, 560); h.cubicTo(x1 + 270, 510, x1 + 270, 1000, x1 - 40, 985); Paint k = of(0xffe4e1dc); k.setStyle(Paint.Style.STROKE); k.setStrokeWidth(74); k.setStrokeCap(Paint.Cap.ROUND); c.drawPath(h, k); k.setStrokeWidth(46); k.setColor(0xfff6f4f1); c.save(); c.translate(-7, -7); c.drawPath(h, k); k.setStrokeWidth(12); k.setColor(0xffffffff); c.translate(4, -12); c.drawPath(h, k); c.restore();
        Path body = new Path(); body.moveTo(x0, y0); body.lineTo(x0 + 8, y1 - 40); body.cubicTo(x0 + 14, y1 + bow * .75f, mx - r * .55f, y1 + bow, mx, y1 + bow); body.cubicTo(mx + r * .55f, y1 + bow, x1 - 14, y1 + bow * .75f, x1 - 8, y1 - 40); body.lineTo(x1, y0); body.close(); c.drawPath(body, of(0xfffaf9f7));
        // The page bends around the cup. What is near the edge turns away and gets narrow.
        RectF f = fit(b, x0 + 62, y0 + 110, x1 - 62, y1 - 50); int n = 28, m = 6; float[] v = new float[(n + 1) * (m + 1) * 2]; double wide = Math.asin(f.width() / 2 / r); for (int y = 0, i = 0; y <= m; y++) for (int x = 0; x <= n; x++) { double g = wide * (2.0 * x / n - 1); v[i++] = mx + (float) Math.sin(g) * r; v[i++] = f.top + f.height() * y / m + (float) Math.cos(g) * bow * .8f - bow * .4f; } c.save(); c.clipPath(body); c.drawBitmapMesh(b, n, m, v, 0, null, 0, p());
        Paint round = fade(x0, 0, x1, 0, 0x66201c18, 0x10201c18, 0x00ffffff, 0x00000000, 0x22201c18, 0x80201c18); c.drawRect(x0, y0, x1, y1 + bow, round); c.drawRect(x0 + 84, y0 + 40, x0 + 118, y1 - 20, soft(0x8affffff, 15)); c.drawRect(0, y1 - 60, S, y1 + bow, fade(0, y1 - 60, 0, y1 + bow, 0, 0x30201c18)); c.restore();
        c.drawOval(x0, y0 - bow, x1, y0 + bow, of(0xffffffff)); c.drawOval(x0 + 20, y0 - bow + 13, x1 - 20, y0 + bow - 9, fade(x0, 0, x1, 0, 0xffc9c4bd, 0xfff1eeea)); Path in = new Path(); in.addOval(x0 + 20, y0 - bow + 13, x1 - 20, y0 + bow - 9, Path.Direction.CW); c.save(); c.clipPath(in); c.drawOval(x0 + 34, y0 - 14, x1 - 34, y0 + bow + 40, fade(0, y0 - 14, 0, y0 + 60, 0xff4a2b18, 0xff7a4a2a)); c.restore();
    }

    private static void shirt(Canvas c, Bitmap b, int wall) {
        c.drawRect(0, 0, S, S, fade(0, 0, S, S, shade(wall, 1.04f), shade(wall, .92f))); Path t = new Path(); t.moveTo(585, 235); t.cubicTo(650, 330, 850, 330, 915, 235); t.cubicTo(985, 250, 1085, 290, 1140, 330); t.cubicTo(1230, 420, 1320, 610, 1350, 700); t.lineTo(1150, 790); t.cubicTo(1125, 740, 1110, 700, 1088, 660); t.cubicTo(1096, 900, 1090, 1150, 1105, 1335); t.cubicTo(900, 1368, 600, 1368, 395, 1335); t.cubicTo(410, 1150, 404, 900, 412, 660); t.cubicTo(390, 700, 375, 740, 350, 790); t.lineTo(150, 700); t.cubicTo(180, 610, 270, 420, 360, 330); t.cubicTo(415, 290, 515, 250, 585, 235); t.close();
        c.save(); c.translate(14, 30); c.drawPath(t, soft(0x55201810, 34)); c.restore(); c.drawPath(t, fade(150, 0, 1350, 0, 0xffe9e8e6, 0xfffbfbfa, 0xfffefefe, 0xfff7f6f5, 0xffe3e2e0)); RectF f = fit(b, 525, 430, 975, 1010); Paint print = p(); print.setAlpha(244); c.drawBitmap(b, null, f, print); c.save(); c.clipPath(t);
        // Folds go over the print, which is what makes it look like cloth.
        float[][] folds = {{470, 700, 560, 1000, 500, 1340}, {1040, 690, 960, 980, 1010, 1340}, {700, 1060, 760, 1200, 720, 1350}, {412, 640, 500, 690, 560, 800}, {1088, 640, 1010, 700, 950, 800}, {300, 480, 330, 560, 300, 700}, {1200, 480, 1170, 560, 1200, 700}}; for (float[] q : folds) { Path l = new Path(); l.moveTo(q[0], q[1]); l.quadTo(q[2], q[3], q[4], q[5]); Paint d = soft(0x24201c18, 16); d.setStyle(Paint.Style.STROKE); d.setStrokeWidth(26); c.drawPath(l, d); d.setColor(0x4affffff); c.save(); c.translate(26, 0); c.drawPath(l, d); c.restore(); } c.restore();
        Paint seam = of(0x22000000); seam.setStyle(Paint.Style.STROKE); seam.setStrokeWidth(3); Path n = new Path(); n.moveTo(585, 235); n.cubicTo(650, 330, 850, 330, 915, 235); Paint rib = of(0xffeeedeb); rib.setStyle(Paint.Style.STROKE); rib.setStrokeWidth(34); c.drawPath(n, rib); c.drawPath(n, seam); c.save(); c.translate(0, 18); c.drawPath(n, seam); c.restore(); Path back = new Path(); back.moveTo(585, 235); back.cubicTo(660, 262, 840, 262, 915, 235); back.cubicTo(850, 322, 650, 322, 585, 235); c.drawPath(back, of(0xffd9d7d4)); for (int s = -1; s < 2; s += 2) { Path a = new Path(); a.moveTo(750 + s * 338, 660); a.cubicTo(750 + s * 336, 560, 750 + s * 350, 440, 750 + s * 390, 330); c.drawPath(a, seam); }
    }

    private static void billboard(Canvas c, Bitmap b) {
        c.drawRect(0, 0, S, S, fade(0, 0, 0, 1150, 0xff5f93c9, 0xffa9c9e6, 0xffffe3cc)); Paint cloud = soft(0xb0ffffff, 34); float[][] at = {{230, 250, 150, 38}, {330, 215, 110, 44}, {1210, 170, 170, 34}, {1100, 205, 130, 30}, {760, 110, 90, 20}}; for (float[] q : at) c.drawOval(q[0] - q[2], q[1] - q[3], q[0] + q[2], q[1] + q[3], cloud);
        java.util.Random r = new java.util.Random(4); for (int row = 0; row < 2; row++) for (float x = -30; x < S; ) { float w = 70 + r.nextInt(90), h = 120 + r.nextInt(row == 0 ? 330 : 190); int col = row == 0 ? 0xff9fb4c8 : 0xff6d8299; c.drawRect(x, 1210 - h, x + w, 1230, of(col)); for (float yy = 1230 - h; yy < 1200; yy += 26) for (float xx = x + 10; xx < x + w - 14; xx += 22) if (r.nextInt(3) > 0) c.drawRect(xx, yy, xx + 9, yy + 13, of(row == 0 ? 0x40ffffff : 0x55ffe9b8)); x += w + r.nextInt(12); }
        c.drawRect(0, 1215, S, S, fade(0, 1215, 0, S, 0xff4a5560, 0xff2d343b)); RectF f = fit(b, 130, 170, 1370, 940), o = new RectF(f); o.inset(-24, -24); for (float x : new float[]{o.centerX() - o.width() * .28f, o.centerX() + o.width() * .28f}) c.drawRect(x - 17, o.bottom - 10, x + 17, 1300, fade(x - 17, 0, x + 17, 0, 0xff39424b, 0xff78848f, 0xff2b3239)); c.drawRect(o.left + 10, o.bottom + 6, o.right - 10, o.bottom + 24, of(0xff39424b));
        RectF s = new RectF(o); s.offset(10, 18); c.drawRect(s, soft(0x66101820, 22)); c.drawRect(o, fade(0, o.top, 0, o.bottom, 0xff56616c, 0xff2b3239)); c.drawBitmap(b, null, f, p()); c.drawRect(f, fade(f.left, f.top, f.right, f.bottom, 0x2effffff, 0x00ffffff, 0x1c001020)); for (int i = 0; i < 4; i++) { float x = f.left + f.width() * (i + .5f) / 4; c.drawRect(x - 5, o.top - 46, x + 5, o.top, of(0xff39424b)); c.drawRoundRect(x - 32, o.top - 58, x + 32, o.top - 40, 7, 7, of(0xff2b3239)); }
    }

    private static void phone(Canvas c, Bitmap b, int wall) {
        c.drawRect(0, 0, S, S, fade(0, 0, S, S, shade(wall, 1.06f), shade(wall, .88f))); c.save(); c.rotate(-7, 750, 750); RectF o = new RectF(440, 105, 1060, 1395), s = new RectF(o); s.offset(34, 46); c.drawRoundRect(s, 96, 96, soft(0x70101820, 46)); c.drawRoundRect(new RectF(o.left - 7, o.top - 4, o.right + 7, o.bottom + 4), 100, 100, fade(o.left, 0, o.right, 0, 0xffb9bec4, 0xff6b7178, 0xffd6dade, 0xff767c83)); c.drawRoundRect(o, 94, 94, of(0xff0b0d10)); o.inset(20, 20); Path q = new Path(); q.addRoundRect(o, 76, 76, Path.Direction.CW); c.save(); c.clipPath(q);
        // What the page doesn't cover is filled with a soft version of itself.
        Bitmap tiny = Bitmap.createScaledBitmap(b, 12, 12, true); float k = Math.max(o.width() / b.getWidth(), o.height() / b.getHeight()), bw = b.getWidth() * k / 2, bh = b.getHeight() * k / 2; c.drawBitmap(tiny, null, new RectF(o.centerX() - bw, o.centerY() - bh, o.centerX() + bw, o.centerY() + bh), p()); c.drawColor(0x26000000); c.drawBitmap(b, null, fit(b, o.left, o.top, o.right, o.bottom), p()); Path g = new Path(); g.moveTo(o.right - 300, o.top); g.lineTo(o.right, o.top); g.lineTo(o.right, o.top + 620); g.close(); c.drawPath(g, of(0x12ffffff)); c.restore(); c.drawRoundRect(675, 146, 825, 184, 19, 19, of(0xff0b0d10)); c.restore();
    }

    private static void poster(Canvas c, Bitmap b, int wall) {
        c.drawRect(0, 0, S, S, fade(0, 0, S, 1200, shade(wall, 1.05f), shade(wall, .9f))); Path sun = new Path(); sun.moveTo(250, 0); sun.lineTo(760, 0); sun.lineTo(1500, 1050); sun.lineTo(1500, 1230); sun.lineTo(1080, 1230); sun.close(); c.drawPath(sun, soft(0x30fff6e0, 26)); c.drawRect(0, 1230, S, 1262, of(shade(wall, 1.06f))); c.drawRect(0, 1262, S, S, fade(0, 1262, 0, S, 0xffb48a62, 0xff8f6a48)); for (int i = 0; i < 4; i++) c.drawRect(0, 1262 + i * i * 22 + i * 22, S, 1265 + i * i * 22 + i * 22, of(0x26301a08));
        RectF f = fit(b, 340, 130, 1160, 1060), m = new RectF(f), o; m.inset(-46, -46); o = new RectF(m); o.inset(-20, -20); RectF s = new RectF(o); s.offset(20, 34); c.drawRect(s, soft(0x66201810, 30)); c.drawRect(o, fade(o.left, o.top, o.right, o.bottom, 0xff2f2a26, 0xff14110f)); c.drawRect(m, of(0xfffbfaf7)); c.drawBitmap(b, null, f, p()); Paint line = of(0x22000000); line.setStyle(Paint.Style.STROKE); line.setStrokeWidth(3); c.drawRect(f, line); Path g = new Path(); g.moveTo(m.left, m.top); g.lineTo(m.left + m.width() * .5f, m.top); g.lineTo(m.left, m.top + m.height() * .62f); g.close(); c.drawPath(g, of(0x16ffffff));
        // A plant next to it, because every wall is nicer with one.
        c.save(); c.translate(1300, 1300); c.drawOval(-120, 60, 130, 110, soft(0x66201008, 18)); Path pot = new Path(); pot.moveTo(-86, -70); pot.lineTo(86, -70); pot.lineTo(62, 86); pot.lineTo(-62, 86); pot.close(); for (int i = 0; i < 11; i++) { c.save(); c.translate(0, -60); c.rotate(-68 + i * 13.6f); float l = 250 + 70 * (float) Math.sin(i * 2.3); Path leaf = new Path(); leaf.moveTo(0, 0); leaf.cubicTo(-46, -l * .4f, -30, -l * .85f, 0, -l); leaf.cubicTo(30, -l * .85f, 46, -l * .4f, 0, 0); c.drawPath(leaf, fade(-30, 0, 30, 0, i % 2 == 0 ? 0xff2f6b4b : 0xff3f8059, i % 2 == 0 ? 0xff235239 : 0xff2f6b4b)); c.restore(); } c.drawPath(pot, fade(-86, 0, 86, 0, 0xfff0ebe4, 0xffc9c1b6)); c.restore();
    }

    private static void cards(Canvas c, Bitmap b, int wall) {
        c.drawRect(0, 0, S, S, fade(0, 0, S, S, shade(wall, 1.05f), shade(wall, .86f))); RectF f = fit(b, 330, 330, 1170, 1170); float r = Math.min(f.width(), f.height()) * .035f; float[][] at = {{-13, 140, 120}, {-3, 45, 60}, {8, -80, -60}}; for (float[] q : at) { c.save(); c.rotate(q[0], 750, 750); c.translate(q[1], q[2]); RectF s = new RectF(f); s.offset(12, 24); c.drawRoundRect(s, r, r, soft(0x60201810, 24)); Path k = new Path(); k.addRoundRect(f, r, r, Path.Direction.CW); c.drawPath(k, of(0xffffffff)); c.save(); c.clipPath(k); c.drawBitmap(b, null, f, p()); c.drawRect(f, fade(f.left, f.top, f.right, f.bottom, 0x20ffffff, 0, 0x14000000)); c.restore(); c.restore(); }
    }
}

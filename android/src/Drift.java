package dev.bloodnative.tour;

import android.graphics.*;
import java.util.Random;

/** Backgrounds that move by themselves, made from the one or two colors of the page. */
final class Drift {
    private static final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private Drift() { }

    private static int mix(int a, int b, float t) { float s = 1 - t; return 0xff000000 | (int) ((a >> 16 & 255) * s + (b >> 16 & 255) * t) << 16 | (int) ((a >> 8 & 255) * s + (b >> 8 & 255) * t) << 8 | (int) ((a & 255) * s + (b & 255) * t); }
    static float light(int c) { return ((c >> 16 & 255) * .299f + (c >> 8 & 255) * .587f + (c & 255) * .114f) / 255; }
    /** The same color, turned a bit and lighter or darker, for pages that have only one. */
    static int next(int c, float turn, float more) { float[] h = new float[3]; Color.colorToHSV(c, h); if (h[1] < .06f) { h[0] = 215 + turn; h[1] = light(c) > .5f ? .16f : .3f; } h[0] = (h[0] + turn + 360) % 360; h[2] = Math.max(.08f, Math.min(1, h[2] + (light(c) > .55f ? -more : more))); return Color.HSVToColor(h); }

    static synchronized void draw(Canvas c, float w, float h, String how, float t, int a, int b) {
        if (b == 0) b = next(a, 38, .14f); int third = next(mix(a, b, .5f), -44, .1f); float side = Math.min(w, h); paint.setShader(null); paint.setAlpha(255); paint.setStyle(Paint.Style.FILL);
        switch (how) {
            case "waves": {
                c.drawColor(a); Path p = new Path(); for (int i = 0; i < 5; i++) { p.rewind(); float base = h * (.34f + i * .15f), tall = side * (.05f + .012f * i), k = (float) (2 * Math.PI / w) * (1 + i * .3f), v = t * (.5f + i * .13f) * (i % 2 == 0 ? 1 : -1); p.moveTo(0, h); for (int x = 0; x <= 72; x++) { float q = w * x / 72; p.lineTo(q, base + (float) (Math.sin(q * k + v + i * 1.7) * tall + Math.sin(q * k * 2.1 - v * .7 + i) * tall * .35)); } p.lineTo(w, h); p.close(); paint.setColor(mix(a, i % 2 == 0 ? b : third, .3f + i * .15f)); c.drawPath(p, paint); } return;
            }
            case "bubbles": case "stars": case "snow": {
                boolean stars = how.equals("stars"), snow = how.equals("snow"); paint.setShader(new LinearGradient(0, 0, 0, h, a, b, Shader.TileMode.CLAMP)); c.drawRect(0, 0, w, h, paint); paint.setShader(null); Random r = new Random(11); int n = stars ? 110 : snow ? 90 : 26; boolean dark = light(mix(a, b, .5f)) < .6f; int ink = dark ? 0xffffff : mix(b, 0xff101820, .25f) & 0xffffff;
                for (int i = 0; i < n; i++) {
                    float x = r.nextFloat(), y = r.nextFloat(), s = r.nextFloat(), q = r.nextFloat();
                    if (stars) { float glow = (float) (.5 + .5 * Math.sin(t * (1 + 2 * q) + q * 40)); paint.setColor(ink | (int) (40 + 200 * glow * (.3f + .7f * s)) << 24); float size = side * (.0012f + .0032f * s * s); c.drawCircle(x * w, ((y + t * .006f * (.3f + s)) % 1) * h, size, paint); if (s > .9f) { paint.setStrokeWidth(size * .5f); float l = size * (3 + 3 * glow), cy = ((y + t * .006f * (.3f + s)) % 1) * h; c.drawLine(x * w - l, cy, x * w + l, cy, paint); c.drawLine(x * w, cy - l, x * w, cy + l, paint); } }
                    else if (snow) { float cy = (y + t * (.05f + .07f * s)) % 1.06f - .03f; paint.setColor(ink | (int) (90 + 150 * s) << 24); c.drawCircle((float) (x + Math.sin(t * .8 + q * 20) * .015) * w, cy * h, side * (.002f + .0055f * s), paint); }
                    else { float size = side * (.03f + .11f * s * s), cy = 1.2f - (y + t * (.02f + .035f * (1 - s))) % 1.4f, cx = (float) (x + Math.sin(t * .5 + q * 20) * .03); paint.setColor(ink | (int) (18 + 30 * q) << 24); c.drawCircle(cx * w, cy * h, size, paint); paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(side * .002f); paint.setColor(ink | 80 << 24); c.drawCircle(cx * w, cy * h, size, paint); paint.setStyle(Paint.Style.FILL); paint.setColor(ink | 120 << 24); c.drawCircle(cx * w - size * .38f, cy * h - size * .42f, size * .11f, paint); }
                } return;
            }
            case "rays": {
                c.drawColor(a); float cx = w / 2, cy = h * .52f, far = (float) Math.hypot(w, h); int n = 14; Path p = new Path(); for (int i = 0; i < n; i++) { double g = 2 * Math.PI * i / n + t * .12, e = g + Math.PI / n; p.moveTo(cx, cy); p.lineTo(cx + far * (float) Math.cos(g), cy + far * (float) Math.sin(g)); p.lineTo(cx + far * (float) Math.cos(e), cy + far * (float) Math.sin(e)); p.close(); } paint.setColor(mix(a, b, .55f)); c.drawPath(p, paint); paint.setShader(new RadialGradient(cx, cy, far * .5f, a, a & 0xffffff, Shader.TileMode.CLAMP)); c.drawRect(0, 0, w, h, paint); paint.setShader(null); return;
            }
            default: {
                // Soft clouds of color. They are so smooth that a tiny picture is enough, and the screen blurs it up.
                int n = 36, m = Math.max(8, Math.min(80, Math.round(n * h / w))); int[] px = new int[n * m]; float ratio = h / w; boolean lava = how.equals("lava"); float[] cx = new float[5], cy = new float[5], cr = new float[5];
                for (int i = 0; i < 5; i++) { cx[i] = (float) (.5 + .46 * Math.sin(t * (.19 + .05 * i) + i * 2.1)); cy[i] = (float) (.5 + .46 * Math.cos(t * (.16 + .04 * i) + i * 1.3)) * ratio; cr[i] = (.34f + .07f * (i % 3)) * Math.max(1, (float) Math.sqrt(ratio)); }
                for (int y = 0, k = 0; y < m; y++) for (int x = 0; x < n; x++, k++) { float u = (x + .5f) / n, v = (y + .5f) / m * ratio, wb = 0, wc = 0; for (int i = 0; i < 5; i++) { float dx = u - cx[i], dy = v - cy[i], e = (float) Math.exp(-(dx * dx + dy * dy) / (cr[i] * cr[i])); if (i % 2 == 0) wb += e; else wc += e; } if (lava) { float s = Math.max(0, Math.min(1, (wb + wc - .95f) * 3.2f)); px[k] = mix(a, mix(b, third, Math.min(1, wc)), s * s * (3 - 2 * s)); } else px[k] = mix(mix(a, b, Math.min(1, wb)), third, Math.min(.8f, wc * .7f)); }
                Bitmap small = Bitmap.createBitmap(px, n, m, Bitmap.Config.ARGB_8888); c.drawBitmap(small, new Rect(1, 1, n - 1, m - 1), new RectF(0, 0, w, h), paint);
            }
        }
    }
}

package dev.bloodnative.tour;

import android.content.Context;
import android.graphics.*;
import android.os.Build;
import android.view.*;
import android.widget.ScrollView;
import java.lang.reflect.Method;
import java.util.*;

/**
 * Frosted glass. It lies at the bottom of a bar, and shows what is behind that bar, blurred.
 * The graphics chip draws the views behind once more from the drawings it already has, so nothing is copied and nothing is drawn twice by the app.
 */
final class Glass extends View {
    /** Room around the glass for its shadow. The same as GLOW in system.blood. */
    static final float GLOW = 24;
    private static Method drawChild;
    private final float dp;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF box = new RectF(); private final Path shape = new Path();
    private int tint, solid; private float round; private boolean dark;
    private Object back, front; private int seen;

    Glass(Context c) { super(c); dp = getResources().getDisplayMetrics().density; setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO); }

    void configure(Map<String, Object> p) {
        tint = Stage.number(p, "tint", 0xc0ffffff); solid = Stage.number(p, "solid", 0xffffffff); round = Stage.real(p, "round", 24) * dp; dark = Stage.number(p, "dark", 0) == 1;
        invalidate();
    }

    private final ViewTreeObserver.OnPreDrawListener look = () -> { int now = around(); if (now != seen) { seen = now; invalidate(); } return true; };
    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); getViewTreeObserver().addOnPreDrawListener(look); }
    @Override protected void onDetachedFromWindow() { getViewTreeObserver().removeOnPreDrawListener(look); super.onDetachedFromWindow(); }

    /** Changes when something behind came, went or moved. What changes inside of those views, the chip sees by itself. */
    private int around() {
        int n = 7; View child = this;
        while (child.getParent() instanceof ViewGroup) {
            ViewGroup in = (ViewGroup) child.getParent();
            n = 31 * n + child.getLeft(); n = 31 * n + child.getTop(); n = 31 * n + Float.floatToIntBits(child.getTranslationY());
            for (int i = 0; i < in.getChildCount() && in.getChildAt(i) != child; i++) { View v = in.getChildAt(i); n = 31 * n + System.identityHashCode(v); n = 31 * n + v.getTop() * 7 + v.getHeight(); n = 31 * n + v.getVisibility(); n = 31 * n + Float.floatToIntBits(v.getTranslationY()); }
            child = in; if (in.getId() == android.R.id.content) break;
        }
        return n;
    }

    @Override protected void onDraw(Canvas c) {
        float g = GLOW * dp, w = getWidth(), h = getHeight(); if (w <= 2 * g || h <= 2 * g) return;
        box.set(g, g, w - g, h - g); float r = Math.min(round, Math.min(box.width(), box.height()) / 2); shape.rewind(); shape.addRoundRect(box, r, r, Path.Direction.CW);
        // The shadow stays outside, or the glass would look dirty.
        c.save(); c.clipOutPath(shape); paint.setStyle(Paint.Style.FILL); paint.setShader(null); paint.setColor(solid); paint.setShadowLayer(18 * dp, 0, 4 * dp, dark ? 0x80000000 : 0x24000000); c.drawPath(shape, paint); paint.clearShadowLayer(); c.restore();
        boolean clear = false;
        if (!c.isHardwareAccelerated()) clear = still(c); else if (Build.VERSION.SDK_INT >= 31) clear = live(c);
        paint.setColor(clear ? tint : solid); c.drawRoundRect(box, r, r, paint);
        // Light catches the upper edge.
        paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(dp); box.inset(dp / 2, dp / 2);
        paint.setShader(new LinearGradient(0, box.top, 0, box.bottom, new int[]{dark ? 0x40ffffff : 0xe6ffffff, dark ? 0x14ffffff : 0x40ffffff, dark ? 0x26ffffff : 0x99ffffff}, null, Shader.TileMode.CLAMP));
        c.drawRoundRect(box, r, r, paint); paint.setShader(null); paint.setStyle(Paint.Style.FILL);
    }

    @android.annotation.TargetApi(31) private boolean live(Canvas c) {
        try {
            int g = Math.round(GLOW * dp), w = getWidth(), h = getHeight();
            if (back == null) { RenderNode b = new RenderNode("behind"); b.setRenderEffect(RenderEffect.createBlurEffect(14 * dp, 14 * dp, Shader.TileMode.CLAMP)); back = b; front = new RenderNode("glass"); }
            RenderNode b = (RenderNode) back, f = (RenderNode) front;
            b.setPosition(0, 0, w, h); Canvas in = b.beginRecording(w, h); try { in.drawColor(solid); behind(in); } finally { b.endRecording(); }
            f.setPosition(0, 0, w, h); Outline o = new Outline(); o.setRoundRect(g, g, w - g, h - g, Math.min(round, (Math.min(w, h) - 2 * g) / 2f)); o.setAlpha(1); f.setOutline(o); f.setClipToOutline(true);
            Canvas to = f.beginRecording(w, h); try { to.drawRenderNode(b); } finally { f.endRecording(); }
            c.drawRenderNode(f); return true;
        } catch (RuntimeException | ReflectiveOperationException e) { android.util.Log.w("Canvas", "No glass", e); return false; }
    }

    /** For pictures of the screen, which no chip draws. */
    private boolean still(Canvas c) {
        int k = Math.max(2, Math.round(4 * dp)), w = getWidth() / k + 1, h = getHeight() / k + 1;
        Bitmap small = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); Canvas in = new Canvas(small); in.drawColor(solid); in.scale(1f / k, 1f / k);
        try { behind(in); } catch (ReflectiveOperationException e) { return false; }
        int[] px = new int[w * h], to = new int[w * h]; small.getPixels(px, 0, w, 0, 0, w, h);
        for (int pass = 0; pass < 3; pass++) {
            for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) { int a = 0, rr = 0, gg = 0, bb = 0; for (int j = -2; j <= 2; j++) { int q = pass % 2 == 0 ? px[y * w + Math.max(0, Math.min(w - 1, x + j))] : px[Math.max(0, Math.min(h - 1, y + j)) * w + x]; rr += q >> 16 & 255; gg += q >> 8 & 255; bb += q & 255; a++; } to[y * w + x] = 0xff000000 | rr / a << 16 | gg / a << 8 | bb / a; }
            int[] t = px; px = to; to = t;
        }
        small.setPixels(px, 0, w, 0, 0, w, h); c.save(); c.clipPath(shape); c.scale(k, k); paint.setColor(0xffffffff); c.drawBitmap(small, 0, 0, paint); c.restore(); small.recycle(); return true;
    }

    /** Everything that is drawn before this view, where it stands. */
    private void behind(Canvas c) throws ReflectiveOperationException {
        List<View> way = new ArrayList<>(); View v = this; way.add(v);
        while (v.getParent() instanceof ViewGroup) { v = (View) v.getParent(); way.add(v); if (v.getId() == android.R.id.content) break; }
        float x = 0, y = 0; for (int i = 0; i + 1 < way.size(); i++) { View a = way.get(i), in = way.get(i + 1); x += a.getX() - in.getScrollX(); y += a.getY() - in.getScrollY(); }
        c.translate(-x, -y);
        for (int i = way.size() - 1; i > 0; i--) {
            ViewGroup in = (ViewGroup) way.get(i); View next = way.get(i - 1);
            for (int k = 0; k < in.getChildCount() && in.getChildAt(k) != next; k++) {
                View one = in.getChildAt(k); if (one.getVisibility() != VISIBLE || one.getWidth() == 0) continue;
                int save = c.save();
                if (c.isHardwareAccelerated()) { if (drawChild == null) { drawChild = ViewGroup.class.getDeclaredMethod("drawChild", Canvas.class, View.class, long.class); drawChild.setAccessible(true); } drawChild.invoke(in, c, one, getDrawingTime()); }
                else { c.translate(one.getX(), one.getY()); one.draw(c); }
                c.restoreToCount(save);
            }
            c.translate(next.getX() - in.getScrollX(), next.getY() - in.getScrollY());
        }
    }

    /** The top of a screen: a big title that goes small when the page moves, over an edge that fades what slides under it. */
    static final class Edge extends View {
        private final float dp; private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private String title = ""; private int ground, ink; private float top, bar, side, big, grown = 1, at; private boolean below;
        Edge(Context c) { super(c); dp = getResources().getDisplayMetrics().density; }
        void configure(Map<String, Object> p) {
            title = Stage.text(p, "title", ""); ground = Stage.number(p, "ground", 0xffffffff); ink = Stage.number(p, "ink", 0xff000000); top = Stage.real(p, "top", 0) * dp; bar = Stage.real(p, "bar", 56) * dp; big = Stage.real(p, "big", 0) * dp; side = Stage.real(p, "side", 0) * dp; grown = Stage.real(p, "grown", 1);
            setContentDescription(null); invalidate();
        }
        private final ViewTreeObserver.OnPreDrawListener look = () -> { float now = scrolled(); if (now != at) { at = now; invalidate(); } return true; };
        @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); getViewTreeObserver().addOnPreDrawListener(look); }
        @Override protected void onDetachedFromWindow() { getViewTreeObserver().removeOnPreDrawListener(look); super.onDetachedFromWindow(); }
        private float scrolled() {
            if (!(getParent() instanceof ViewGroup)) return 0; ViewGroup in = (ViewGroup) getParent();
            for (int i = 0; i < in.getChildCount() && in.getChildAt(i) != this; i++) { ScrollView s = find(in.getChildAt(i)); if (s != null) return s.getScrollY(); }
            return 0;
        }
        private static ScrollView find(View v) {
            if (v instanceof ScrollView) return (ScrollView) v;
            if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) { ScrollView s = find(((ViewGroup) v).getChildAt(i)); if (s != null) return s; }
            return null;
        }
        @Override protected void onDraw(Canvas c) {
            at = scrolled(); float w = getWidth(), under = Math.max(0, Math.min(1, at / (16 * dp))), gone = big > 0 ? Math.max(0, Math.min(1, (at - big * .45f) / (big * .35f))) : 1;
            if (under > 0) {
                int full = ground & 0xffffff | Math.round(under * 0xf5) << 24, none = ground & 0xffffff; float end = top + bar + 20 * dp;
                paint.setShader(new LinearGradient(0, 0, 0, end, new int[]{full, full, none}, new float[]{0, (top + bar * .45f) / end, 1}, Shader.TileMode.CLAMP)); paint.setAlpha(255); c.drawRect(0, 0, w, end, paint); paint.setShader(null);
            }
            if (big > 0 && gone < 1) {
                paint.setTypeface(Art.face("inter", 700, false)); paint.setTextAlign(Paint.Align.LEFT); paint.setLetterSpacing(-.022f); paint.setColor(ink); paint.setAlpha(Math.round(255 * (1 - gone)));
                float size = 34 * dp * grown; paint.setTextSize(size); float wide = paint.measureText(title), room = w - 2 * side; if (wide > room) paint.setTextSize(size * room / wide);
                c.drawText(title, side, top + bar + 34 * dp * grown - at, paint);
            }
            if (gone > 0) {
                paint.setTypeface(Art.face("inter", 600, false)); paint.setTextAlign(Paint.Align.CENTER); paint.setLetterSpacing(-.017f); paint.setColor(ink); paint.setAlpha(Math.round(255 * gone));
                float size = 17 * dp * grown; paint.setTextSize(size); float wide = paint.measureText(title), room = w - 240 * dp; if (wide > room) paint.setTextSize(Math.max(size * room / wide, 11 * dp));
                c.drawText(title, w / 2, top + bar / 2 + 6 * dp * grown, paint);
            }
        }
    }
}

package dev.bloodnative.tour;

import android.app.Activity;
import android.content.Context;
import android.graphics.*;
import android.os.*;
import android.view.*;
import java.util.function.IntConsumer;

/**
 * Takes a color from anywhere in the app: a still of the screen with a magnifier over the finger.
 * From Android 17 on the phone has its own, which works over every app. Store asks for that one first.
 */
final class Dropper extends View {
    static final int NONE = 0;
    /** How many dots of the screen the magnifier shows from side to side. Odd, so that one is in the middle. */
    private static final int DOTS = 11;
    static Dropper live;
    private final Bitmap still; private IntConsumer then; private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG); private final Path round = new Path(); private final Rect from = new Rect(); private final RectF to = new RectF();
    private final float dp = getResources().getDisplayMetrics().density; private float x, y; private boolean down, away; private int inset;

    private Dropper(Context c, Bitmap still, IntConsumer then) {
        super(c); this.still = still; this.then = then; setFocusable(true); setFocusableInTouchMode(true);
        setContentDescription("Touch a color, then let go");
    }

    /** Asks for a color. Zero means that none was taken. */
    static void open(Activity a, IntConsumer then) {
        if (live != null) live.end(NONE);
        View all = a.getWindow().getDecorView(); int w = all.getWidth(), h = all.getHeight(); if (w < 1 || h < 1) { then.accept(NONE); return; }
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        try { PixelCopy.request(a.getWindow(), b, r -> { if (r != PixelCopy.SUCCESS) all.draw(new Canvas(b)); show(a, b, then); }, new Handler(Looper.getMainLooper())); }
        catch (IllegalArgumentException e) { all.draw(new Canvas(b)); show(a, b, then); }
    }
    private static void show(Activity a, Bitmap b, IntConsumer then) {
        if (a.isFinishing() || a.isDestroyed()) { then.accept(NONE); return; }
        live = new Dropper(a, b, then); ((ViewGroup) a.getWindow().getDecorView()).addView(live, new ViewGroup.LayoutParams(-1, -1)); live.requestFocus();
    }
    private void end(int color) {
        IntConsumer t = then; then = null; if (live == this) live = null; if (t == null) return;
        if (getParent() != null) ((ViewGroup) getParent()).removeView(this);
        t.accept(color);
    }
    @Override protected void onDetachedFromWindow() { super.onDetachedFromWindow(); end(NONE); }
    /** A turned phone shows something else than the still. */
    @Override protected void onSizeChanged(int w, int h, int ow, int oh) { if (w != still.getWidth() || h != still.getHeight()) post(() -> end(NONE)); }
    @Override public WindowInsets onApplyWindowInsets(WindowInsets i) { inset = i.getSystemWindowInsetTop(); invalidate(); return i; }
    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); WindowInsets i = getRootWindowInsets(); if (i != null) inset = i.getSystemWindowInsetTop(); }
    @Override public boolean dispatchKeyEvent(KeyEvent e) { if (e.getKeyCode() != KeyEvent.KEYCODE_BACK) return super.dispatchKeyEvent(e); if (e.getAction() == KeyEvent.ACTION_UP) end(NONE); return true; }

    int at(float px, float py) { return still.getPixel(Math.max(0, Math.min(still.getWidth() - 1, (int) px)), Math.max(0, Math.min(still.getHeight() - 1, (int) py))) | 0xff000000; }
    private boolean onClose(float px, float py) { return Math.hypot(px - closeX(), py - closeY()) < 28 * dp; }
    private float closeX() { return getWidth() - 36 * dp; }
    private float closeY() { return inset + 36 * dp; }

    @Override public boolean onTouchEvent(MotionEvent e) {
        x = e.getX(); y = e.getY();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: away = onClose(x, y); down = !away; break;
            case MotionEvent.ACTION_UP: if (away) { if (onClose(x, y)) end(NONE); } else if (down) { performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); end(at(x, y)); } return true;
            case MotionEvent.ACTION_CANCEL: down = away = false; break;
        }
        invalidate(); return true;
    }

    @Override protected void onDraw(Canvas c) {
        c.drawBitmap(still, 0, 0, null);
        paint.setTypeface(Art.face("inter", 500, false)); paint.setTextSize(15 * dp * Math.min(1.3f, getResources().getConfiguration().fontScale)); paint.setTextAlign(Paint.Align.CENTER);
        if (!down) {
            String say = "Touch a color, then let go"; float w = paint.measureText(say) + 32 * dp, mid = getWidth() / 2f;
            // On a narrow screen with large text the words move below the button.
            float top = mid + w / 2 > closeX() - 32 * dp ? closeY() + 32 * dp : closeY() - 20 * dp;
            paint.setColor(0xe6101014); c.drawRoundRect(mid - w / 2, top, mid + w / 2, top + 40 * dp, 20 * dp, 20 * dp, paint);
            paint.setColor(0xffffffff); c.drawText(say, mid, top + 20 * dp - (paint.ascent() + paint.descent()) / 2, paint);
        }
        if (down) { loupe(c); paint.setStyle(Paint.Style.FILL); return; }
        paint.setColor(0xe6101014); c.drawCircle(closeX(), closeY(), 20 * dp, paint);
        paint.setColor(0xffffffff); paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(2 * dp); paint.setStrokeCap(Paint.Cap.ROUND); float k = 6 * dp;
        c.drawLine(closeX() - k, closeY() - k, closeX() + k, closeY() + k, paint); c.drawLine(closeX() + k, closeY() - k, closeX() - k, closeY() + k, paint);
        paint.setStyle(Paint.Style.FILL);
    }
    /** Sits above the finger, or below it at the top of the screen, and never leaves the screen. */
    private void loupe(Canvas c) {
        float r = 60 * dp, cx = Stage.clamp(x, r + 8 * dp, getWidth() - r - 8 * dp), cy = y - r - 44 * dp; if (cy < inset + r + 8 * dp) cy = y + r + 44 * dp;
        int color = at(x, y), px = (int) x, py = (int) y, half = DOTS / 2; float dot = 2 * r / DOTS;
        paint.setStyle(Paint.Style.FILL); paint.setColor(0xff000000); paint.setShadowLayer(12 * dp, 0, 3 * dp, 0x66000000); c.drawCircle(cx, cy, r, paint); paint.clearShadowLayer();
        round.rewind(); round.addCircle(cx, cy, r, Path.Direction.CW); c.save(); c.clipPath(round);
        paint.setFilterBitmap(false); from.set(px - half, py - half, px + half + 1, py + half + 1); to.set(cx - r, cy - r, cx + r, cy + r); c.drawBitmap(still, from, to, paint); c.restore();
        paint.setStyle(Paint.Style.STROKE); paint.setColor(color); paint.setStrokeWidth(10 * dp); c.drawCircle(cx, cy, r, paint);
        paint.setColor(0xffffffff); paint.setStrokeWidth(2 * dp); c.drawCircle(cx, cy, r + 6 * dp, paint); c.drawCircle(cx, cy, r - 6 * dp, paint);
        paint.setColor(0xff000000); paint.setStrokeWidth(3 * dp); c.drawRect(cx - dot / 2, cy - dot / 2, cx + dot / 2, cy + dot / 2, paint); paint.setColor(0xffffffff); paint.setStrokeWidth(1.5f * dp); c.drawRect(cx - dot / 2, cy - dot / 2, cx + dot / 2, cy + dot / 2, paint);
        String hex = String.format(java.util.Locale.ROOT, "#%06X", color & 0xffffff); float w = paint.measureText(hex) + 20 * dp, top = cy + r * .42f;
        paint.setStyle(Paint.Style.FILL); paint.setColor(0xe6101014); c.drawRoundRect(cx - w / 2, top, cx + w / 2, top + 26 * dp, 13 * dp, 13 * dp, paint);
        paint.setColor(0xffffffff); c.drawText(hex, cx, top + 13 * dp - (paint.ascent() + paint.descent()) / 2, paint);
    }
}

package dev.bloodnative.tour;

import android.content.Context;
import android.graphics.*;
import android.view.*;
import android.widget.OverScroller;
import java.io.File;
import java.util.*;
import org.json.*;

/** The timeline: pages in a row, sounds below them. The line in the middle is now, and the film slides under it. */
final class Tape extends View {
    private final Stage.Send send; private final float dp;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG); private final RectF box = new RectF(); private final Path path = new Path();
    private int ink, soft, act, well, tint, onAct, night, foam, nose, tag; private String chosen = ""; private long chosenId;
    private float scale; private final int slop; private final OverScroller fling; private VelocityTracker speed;
    private final Runnable watch = this::postInvalidateOnAnimation;
    private final ScaleGestureDetector pinch;

    Tape(Context c, Stage.Send send) {
        super(c); this.send = send; dp = getResources().getDisplayMetrics().density; scale = 44 * dp; slop = ViewConfiguration.get(c).getScaledTouchSlop(); fling = new OverScroller(c);
        pinch = new ScaleGestureDetector(c, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScale(ScaleGestureDetector d) { scale = Math.max(8 * dp, Math.min(220 * dp, scale * d.getScaleFactor())); invalidate(); return true; }
        });
    }
    void configure(Map<String, Object> p) {
        ink = Stage.number(p, "ink", 0); soft = Stage.number(p, "soft", 0); act = Stage.number(p, "act", 0); well = Stage.number(p, "well", 0); tint = Stage.number(p, "tint", 0); onAct = Stage.number(p, "on_act", 0);
        night = Stage.number(p, "night", 0); foam = Stage.number(p, "foam", 0); nose = Stage.number(p, "nose", 0); tag = Stage.number(p, "tag", 0);
        chosen = Stage.text(p, "chosen", ""); chosenId = Stage.number(p, "id", 0); if (grab == null) moved = null; invalidate();
    }
    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); Player.watchers.add(watch); Player.timeline(true); }
    @Override protected void onDetachedFromWindow() { super.onDetachedFromWindow(); Player.watchers.remove(watch); Player.timeline(false); }

    static final float RULER = 24, PAGE = 52, LANE = 36, GAP = 4;

    /** A sound as it is drawn, with what a finger is changing right now. */
    private static final class Bar { JSONObject o; long id; double at, from, to, full; int lane; String kind, name; }
    private Bar moved; private double pageLong = -1;
    private List<Bar> bars() {
        List<Bar> out = new ArrayList<>(); JSONArray list = Store.doc == null ? null : Store.doc.optJSONArray("sounds"); List<Double> ends = new ArrayList<>();
        for (int i = 0; list != null && i < list.length(); i++) {
            JSONObject o = list.optJSONObject(i); Bar b = new Bar(); b.o = o; b.id = o.optLong("id"); b.at = o.optDouble("at"); b.from = o.optDouble("from"); b.to = o.optDouble("to"); b.full = o.optDouble("long"); b.kind = o.optString("kind"); b.name = o.optString("name");
            if (moved != null && moved.id == b.id) { b.at = moved.at; b.from = moved.from; b.to = moved.to; }
            out.add(b);
        }
        // Sounds that overlap go below each other. The order stays, so nothing jumps while a finger moves one.
        for (int i = 0; i < out.size(); i++) { Bar b = out.get(i); boolean[] taken = new boolean[out.size() + 1]; for (int k = 0; k < i; k++) { Bar a = out.get(k); if (a.at < b.at + b.to - b.from && b.at < a.at + a.to - a.from) taken[a.lane] = true; } while (taken[b.lane]) b.lane++; }
        return out;
    }
    private float x(double t) { return getWidth() / 2f + (float) ((t - Player.time()) * scale); }
    private float laneY(int lane) { return (RULER + PAGE + 8 + lane * (LANE + GAP)) * dp - down; }
    private float down;

    @Override protected void onDraw(Canvas c) {
        Reel r = Player.reel(); if (r == null || r.pages.isEmpty()) return;
        if (fling.computeScrollOffset()) { Player.seek(fling.getCurrX() / 1000.0); postInvalidateOnAnimation(); }
        float w = getWidth(), h = getHeight(), top = RULER * dp;
        double now = Player.time(), left = now - w / 2 / scale, right = now + w / 2 / scale;
        // The ruler takes the first step that leaves room for its words.
        double step = 1; for (double s : new double[]{.5, 1, 2, 5, 10, 15, 30, 60, 120, 300}) { step = s; if (s * scale > 52 * dp) break; }
        paint.setTypeface(Art.face("figtree", 500, false)); paint.setTextSize(11 * dp); paint.setTextAlign(Paint.Align.CENTER); paint.setStyle(Paint.Style.FILL);
        for (double t = Math.max(0, Math.floor(left / step) * step); t <= right; t += step) { paint.setColor(soft); c.drawText(time(t, step < 1), x(t), 14 * dp, paint); }
        for (int i = 0; i < r.pages.size(); i++) {
            double end = r.starts[i + 1]; if (pageLong >= 0 && chosen.equals("page") && chosenId == i) end = r.starts[i] + pageLong;
            float a = x(r.starts[i]) + dp, b = x(end) - dp; if (b < -20 * dp || a > w + 20 * dp) continue;
            box.set(a, top, b, top + PAGE * dp); page(c, i, a, b, top);
            if (chosen.equals("page") && chosenId == i) frame(c, a, b, top, PAGE * dp, false);
        }
        c.save(); c.clipRect(0, (RULER + PAGE + 4) * dp, w, h);
        List<Bar> bars = bars();
        for (Bar b : bars) {
            float a = x(b.at) + dp, e = x(b.at + b.to - b.from) - dp, y = laneY(b.lane); if (e < -20 * dp || a > w + 20 * dp) continue;
            sound(c, b, a, e, y);
            if (chosen.equals("sound") && chosenId == b.id) frame(c, a, e, y, LANE * dp, true);
        }
        if (Sounds.recording()) { float a = x(began), e = w / 2, y = laneY(lanes(bars)); box.set(a, y, Math.max(a + 2 * dp, e), y + LANE * dp); paint.setColor(nose); c.drawRoundRect(box, 8 * dp, 8 * dp, paint); }
        c.restore();
        paint.setColor(ink); box.set(w / 2 - dp, 18 * dp, w / 2 + dp, h - 4 * dp); c.drawRoundRect(box, dp, dp, paint); c.drawCircle(w / 2, 20 * dp, 4 * dp, paint);
        if (Player.playing()) postInvalidateOnAnimation();
        // Between two pages sits how one becomes the other.
        for (int i = 1; i < r.pages.size(); i++) { float a = x(r.starts[i]), y = top + PAGE * dp / 2; if (a < -20 * dp || a > w + 20 * dp || pageLong >= 0) continue; boolean on = !r.turns[i].isEmpty(), here = chosen.equals("turn") && chosenId == i; paint.setStyle(Paint.Style.FILL); paint.setColor(here || on ? act : 0xffffffff); paint.setShadowLayer(3 * dp, 0, dp, 0x400b1720); c.drawCircle(a, y, (here ? 13 : 11) * dp, paint); paint.clearShadowLayer(); c.save(); c.translate(a - 7 * dp, y - 7 * dp); c.scale(14 * dp / 24, 14 * dp / 24); paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(2.4f); paint.setStrokeCap(Paint.Cap.ROUND); paint.setColor(here || on ? onAct : 0xff0b1720); c.drawPath(Art.icon(on ? "blend" : "plus"), paint); c.restore(); paint.setStyle(Paint.Style.FILL); }
    }
    static double began;
    private static int lanes(List<Bar> bars) { int n = 0; for (Bar b : bars) n = Math.max(n, b.lane + 1); return n; }
    static String time(double t, boolean half) { int s = (int) Math.floor(t + 1e-6); return s / 60 + ":" + (s % 60 < 10 ? "0" : "") + s % 60 + (half && t - s > .4 ? ".5" : ""); }

    private void page(Canvas c, int i, float a, float b, float top) {
        float tall = PAGE * dp; Reel r = Player.reel(); JSONObject d = Store.doc; float each = Math.max(18 * dp, tall * r.width / r.height);
        path.rewind(); path.addRoundRect(box, 10 * dp, 10 * dp, Path.Direction.CW);
        paint.setColor(well); c.drawPath(path, paint);
        Bitmap m = Photos.get(Store.slug + "|tape|" + i + "|" + System.identityHashCode(d.optJSONArray("pages").opt(i)), () -> Store.preview(d, i, 180), this::invalidate);
        if (m == null) return;
        paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(2 * dp); paint.setColor(soft & 0xffffff | 0x55000000); c.drawPath(path, paint); paint.setStyle(Paint.Style.FILL);
        c.save(); c.clipPath(path);
        for (float x = a + Math.max(0, (float) Math.floor(-a / each)) * each; x < Math.min(b, getWidth()); x += each) { box.set(x, top, x + each, top + tall); c.drawBitmap(m, null, box, paint); }
        c.restore();
    }

    private void sound(Canvas c, Bar b, float a, float e, float y) {
        float tall = LANE * dp; int color = b.kind.equals("voice") ? nose : b.kind.equals("effect") ? tag : foam;
        box.set(a, y, e, y + tall); path.rewind(); path.addRoundRect(box, 8 * dp, 8 * dp, Path.Direction.CW); paint.setColor(color); c.drawPath(path, paint);
        c.save(); c.clipPath(path);
        File f = new File(Photos.folder, b.o.optString("src")); Sounds.Pcm p = Sounds.peek(f);
        if (p == null) Sounds.prepare(f, this::invalidate);
        else {
            paint.setColor(night & 0xffffff | 0x59000000); float mid = y + tall * .62f, volume = (float) Math.min(1, b.o.optDouble("volume", 1));
            for (float x = Math.max(a + 2 * dp, -2 * dp); x < Math.min(e, getWidth()); x += 3 * dp) {
                int k = (int) ((b.from + (x - a) / scale) * 100), most = 0; for (int j = k; j < k + Math.max(1, (int) (3 * dp / scale * 100)) && j < p.peaks.length; j++) if (j >= 0) most = Math.max(most, p.peaks[j]);
                float v = Math.max(dp, most / 127f * tall * .34f * volume); box.set(x, mid - v, x + 1.6f * dp, mid + v); c.drawRoundRect(box, dp, dp, paint);
            }
        }
        JSONArray beats = b.o.optJSONArray("beats"); if (beats != null) { paint.setColor(night); for (int i = 0; i < beats.length(); i++) { double t = beats.optDouble(i); if (t < b.from || t >= b.to) continue; float x = a - dp + (float) ((t - b.from) * scale); if (x > -4 * dp && x < getWidth()) c.drawCircle(x, y + tall - 4 * dp, 1.8f * dp, paint); } }
        paint.setColor(night); paint.setTypeface(Art.face("figtree", 600, false)); paint.setTextSize(11 * dp); paint.setTextAlign(Paint.Align.LEFT);
        c.drawText(b.name, Math.max(a + 8 * dp, Math.min(8 * dp, e - 40 * dp)), y + 12.5f * dp, paint);
        c.restore();
    }

    private void frame(Canvas c, float a, float b, float y, float tall, boolean both) {
        paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(2.5f * dp); paint.setColor(act); box.set(a, y, b, y + tall); c.drawRoundRect(box, 9 * dp, 9 * dp, paint); paint.setStyle(Paint.Style.FILL);
        if (both) grip(c, a, y, tall); grip(c, b, y, tall);
    }
    private void grip(Canvas c, float x, float y, float tall) {
        paint.setColor(act); box.set(x - 7 * dp, y, x + 7 * dp, y + tall); c.drawRoundRect(box, 5 * dp, 5 * dp, paint);
        paint.setColor(onAct); box.set(x - dp, y + tall * .3f, x + dp, y + tall * .7f); c.drawRoundRect(box, dp, dp, paint);
    }

    // ---- fingers

    private static final class Grab { String what; Bar bar; double head, at, from, to; float x; int page; double long_; }
    private Grab grab; private float downX, downY, lastY; private boolean slid; private double headFrom; private boolean many;

    private Grab find(float x, float y) {
        Reel r = Player.reel(); Grab g = new Grab();
        if (chosen.equals("page") && chosenId < r.pages.size() && y >= RULER * dp && y <= (RULER + PAGE + 6) * dp && Math.abs(x - x(r.starts[(int) chosenId + 1])) < 24 * dp) { g.what = "end"; g.page = (int) chosenId; g.long_ = r.starts[g.page + 1] - r.starts[g.page]; return g; }
        if (chosen.equals("sound")) for (Bar b : bars()) if (b.id == chosenId && y >= laneY(b.lane) - 6 * dp && y <= laneY(b.lane) + (LANE + 6) * dp) {
            float a = x(b.at), e = x(b.at + b.to - b.from), near = Math.min(24 * dp, Math.max(12 * dp, (e - a) / 3 + 10 * dp));
            g.bar = b; g.at = b.at; g.from = b.from; g.to = b.to;
            if (Math.abs(x - e) < near) { g.what = "right"; return g; } if (Math.abs(x - a) < near) { g.what = "left"; return g; } if (x > a && x < e) { g.what = "move"; return g; }
        }
        return null;
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        Reel r = Player.reel(); if (r == null) return true;
        pinch.onTouchEvent(e);
        if (speed == null) speed = VelocityTracker.obtain(); speed.addMovement(e);
        float x = e.getX(), y = e.getY();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                getParent().requestDisallowInterceptTouchEvent(true); fling.forceFinished(true); if (Player.playing() && !Sounds.recording()) Player.stop();
                downX = x; downY = lastY = y; slid = many = false; headFrom = Player.time(); grab = Sounds.recording() ? null : find(x, y); break;
            case MotionEvent.ACTION_POINTER_DOWN: many = true; break;
            case MotionEvent.ACTION_MOVE:
                if (many || Sounds.recording()) { downX = x; headFrom = Player.time(); break; }
                if (!slid && Math.hypot(x - downX, y - downY) < slop) break;
                slid = true;
                if (grab != null) drag((x - downX) / scale); else {
                    float room = Math.max(0, lanes(bars()) * (LANE + GAP) * dp - (getHeight() - (RULER + PAGE + 12) * dp)); down = Math.max(0, Math.min(room, down - (y - lastY)));
                    Player.seek(headFrom - (x - downX) / scale);
                }
                lastY = y; break;
            case MotionEvent.ACTION_UP:
                if (!slid && !many && !Sounds.recording()) tap(x, y);
                else if (grab != null && slid) drop();
                else if (!many && !Sounds.recording()) { speed.computeCurrentVelocity(1000); int v = (int) (-speed.getXVelocity() / scale * 1000); if (Math.abs(v) > 300) { fling.fling((int) (Player.time() * 1000), 0, v, 0, 0, (int) (r.seconds() * 1000), 0, 0); postInvalidateOnAnimation(); } }
                // no break
            case MotionEvent.ACTION_CANCEL: grab = null; if (speed != null) { speed.recycle(); speed = null; } break;
        }
        invalidate(); return true;
    }

    private void tap(float x, float y) {
        Reel r = Player.reel(); performClick();
        if (y < (RULER + PAGE + 6) * dp && y > RULER * dp) for (int i = 1; i < r.pages.size(); i++) if (Math.abs(x - x(r.starts[i])) < 15 * dp) { boolean same = chosen.equals("turn") && chosenId == i; send.send("topChose", "what", same ? "" : "turn", "id", (double) i); return; }
        if (y < (RULER + PAGE + 6) * dp) { for (int i = 0; i < r.pages.size(); i++) if (x >= x(r.starts[i]) && x < x(r.starts[i + 1])) { boolean same = chosen.equals("page") && chosenId == i; if (Player.reel().page(Player.time()) != i) Player.seek(r.starts[i]); send.send("topChose", "what", same ? "" : "page", "id", (double) i); return; } }
        else for (Bar b : bars()) if (y >= laneY(b.lane) && y <= laneY(b.lane) + LANE * dp && x >= x(b.at) - 6 * dp && x <= x(b.at + b.to - b.from) + 6 * dp) { boolean same = chosen.equals("sound") && chosenId == b.id; send.send("topChose", "what", same ? "" : "sound", "id", (double) b.id); return; }
        send.send("topChose", "what", "", "id", 0.0);
    }
    @Override public boolean performClick() { return super.performClick(); }

    private double snapped = Double.NaN;
    /** Holds on to where pages begin and to the line in the middle. */
    private double snap(double t) {
        Reel r = Player.reel(); double best = t, least = 8 * dp / scale; double[] all = Arrays.copyOf(r.starts, r.starts.length + 1 + r.beats.length); all[r.starts.length] = Player.time(); System.arraycopy(r.beats, 0, all, r.starts.length + 1, r.beats.length);
        for (double s : all) if (Math.abs(s - t) < least) { least = Math.abs(s - t); best = s; }
        if (best != t && best != snapped) Stage.live.tick(); snapped = best == t ? Double.NaN : best;
        return best;
    }
    private void drag(double by) {
        if (grab.what.equals("end")) { double end = Player.reel().starts[grab.page] + grab.long_ + by, near = end; for (double s : Player.reel().beats) if (Math.abs(s - end) < Math.min(8 * dp / scale, Math.abs(near - end) + (near == end ? 1e9 : 0))) near = s; if (near != end && near != snapped) Stage.live.tick(); snapped = near == end ? Double.NaN : near; double v = near - Player.reel().starts[grab.page]; pageLong = Math.max(.5, Math.min(600, near == end ? Math.round(v * 10) / 10.0 : Math.round(v * 1000) / 1000.0)); return; }
        Bar b = grab.bar; if (moved == null) { moved = new Bar(); moved.id = b.id; } moved.at = grab.at; moved.from = grab.from; moved.to = grab.to;
        double end = grab.at + grab.to - grab.from;
        switch (grab.what) {
            case "move": { double at = snap(grab.at + by); if (at == grab.at + by) at = snap(end + by) - (end - grab.at); moved.at = Math.max(0, at); break; }
            case "left": { double at = Math.max(Math.max(0, grab.at - grab.from), Math.min(end - .2, snap(grab.at + by))); moved.at = at; moved.from = grab.from + at - grab.at; break; }
            case "right": { double to = Math.max(grab.at + .2, Math.min(grab.at + b.full - grab.from, snap(end + by))); moved.to = grab.from + to - grab.at; break; }
        }
    }
    private void drop() {
        if (grab.what.equals("end")) { send.send("topPageLong", "id", (double) grab.page, "at", pageLong); pageLong = -1; }
        else if (moved != null) send.send("topSoundMoved", "id", (double) moved.id, "at", moved.at, "from", moved.from, "to", moved.to);
    }

    /** Which part of a video plays: a strip of its pictures between two handles. */
    static final class Cutter extends View {
        private final Stage.Send send; private final float dp; private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG); private final RectF box = new RectF(); private final Path path = new Path();
        private String src = "", clip = ""; private double from, to, full; private int act, onAct, well, ink, which = -1; private double given;
        Cutter(Context c, Stage.Send send) { super(c); this.send = send; dp = getResources().getDisplayMetrics().density; }
        void configure(Map<String, Object> p) { src = Stage.text(p, "src", ""); clip = Stage.text(p, "clip", "video"); full = Math.max(.1, Stage.real(p, "long", 1)); if (which < 0) { from = Stage.real(p, "from", 0); to = Math.min(full, Stage.real(p, "to", 1)); } act = Stage.number(p, "act", 0); onAct = Stage.number(p, "on_act", 0); well = Stage.number(p, "well", 0); ink = Stage.number(p, "ink", 0); invalidate(); }
        private float x(double t) { return 16 * dp + (float) (t / full) * (getWidth() - 32 * dp); }
        private static final float TOP = 22;
        @Override protected void onDraw(Canvas c) {
            float w = getWidth() - 32 * dp, h = getHeight() - TOP * dp, a = x(from), b = x(to), top = TOP * dp; if (w <= 0) return;
            box.set(16 * dp, top, 16 * dp + w, top + h); path.rewind(); path.addRoundRect(box, 10 * dp, 10 * dp, Path.Direction.CW); paint.setColor(well); paint.setStyle(Paint.Style.FILL); c.drawPath(path, paint);
            File f = Photos.file(src); int n = Math.max(4, Math.round(w / h)); String kind = clip;
            Bitmap m = Photos.get("strip|" + f.getPath() + "|" + n, () -> strip(f, kind, n), this::invalidate);
            if (m != null) { c.save(); c.clipPath(path); c.drawBitmap(m, null, box, paint); paint.setColor(0x99000000); c.drawRect(0, top, a, top + h, paint); c.drawRect(b, top, getWidth(), top + h, paint); c.restore(); }
            paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(3 * dp); paint.setColor(act); box.set(a, top + 1.5f * dp, b, top + h - 1.5f * dp); c.drawRoundRect(box, 8 * dp, 8 * dp, paint); paint.setStyle(Paint.Style.FILL);
            for (float x : new float[]{a, b}) { paint.setColor(act); box.set(x - 7 * dp, top, x + 7 * dp, top + h); c.drawRoundRect(box, 6 * dp, 6 * dp, paint); paint.setColor(onAct); box.set(x - dp, top + h * .3f, x + dp, top + h * .7f); c.drawRoundRect(box, dp, dp, paint); }
            paint.setTypeface(Art.face("figtree", 600, false)); paint.setTextSize(12 * dp); paint.setColor(ink); paint.setTextAlign(Paint.Align.LEFT);
            String words = seconds(to - from) + " of " + seconds(full); c.drawText(words, 16 * dp, 12 * dp, paint);
        }
        static String seconds(double t) { return t >= 60 ? time(t, false) : String.format(Locale.getDefault(), "%.1f s", t); }
        private static Bitmap strip(File f, String kind, int n) throws java.io.IOException {
            Bitmap out = Bitmap.createBitmap(n * 96, 96, Bitmap.Config.ARGB_8888); Canvas c = new Canvas(out); Paint p = new Paint(Paint.FILTER_BITMAP_FLAG);
            try (Clip k = Clip.open(f, kind, 200)) {
                for (int i = 0; i < n; i++) { k.seek(k.seconds * (i + .5) / n); if (k.px == null) continue; Bitmap b = Gif.bitmap(k.px, k.w, k.h); float s = 96f / Math.min(k.w, k.h); int cw = Math.round(96 / s), x = (k.w - cw) / 2, y = (k.h - cw) / 2; c.drawBitmap(b, new Rect(x, y, x + cw, y + cw), new RectF(i * 96, 0, i * 96 + 96, 96), p); b.recycle(); }
            }
            return out;
        }
        @Override public boolean onTouchEvent(MotionEvent e) {
            float x = e.getX(); double t = (x - 16 * dp) / (getWidth() - 32 * dp) * full;
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: getParent().requestDisallowInterceptTouchEvent(true); which = Math.abs(x - x(from)) < 28 * dp && (Math.abs(x - x(from)) <= Math.abs(x - x(to))) ? 0 : Math.abs(x - x(to)) < 28 * dp ? 1 : t > from && t < to ? 2 : -1; given = which == 1 ? to - t : from - t; break;
                case MotionEvent.ACTION_MOVE: { double v = t + given, long_ = to - from; if (which == 0) from = Math.max(0, Math.min(to - .2, v)); else if (which == 1) to = Math.min(full, Math.max(from + .2, v)); else if (which == 2) { from = Math.max(0, Math.min(full - long_, v)); to = from + long_; } break; }
                case MotionEvent.ACTION_UP: case MotionEvent.ACTION_CANCEL: if (which >= 0) send.send("topTrimmed", "from", from, "to", to); which = -1; break;
            }
            invalidate(); return true;
        }
    }
}

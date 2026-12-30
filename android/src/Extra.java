package dev.bloodnative.tour;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.*;
import android.view.*;
import java.io.File;
import java.util.*;
import org.json.*;

/** The app's own native views. Blood places them and gives them props; they draw themselves. */
final class Extra {
    static View create(String kind, Context context, Stage.Send send) {
        switch (kind) {
            case "Stage": return new Stage(context, send);
            case "Picture": return new Picture(context);
            case "Slide": return new Slide(context, send);
            case "Hue": return new Hue(context, send);
            case "Quill": return new Quill(context, send);
            case "Tape": return new Tape(context, send);
            case "Cutter": return new Tape.Cutter(context, send);
            case "Lens": return new Lens(context, send);
            case "Glass": return new Glass(context);
            case "Edge": return new Glass.Edge(context);
            default: return null;
        }
    }

    static boolean update(View v, Map<String, Object> props) {
        if (v instanceof Stage) ((Stage) v).configure(props);
        else if (v instanceof Picture) ((Picture) v).configure(props);
        else if (v instanceof Slide) ((Slide) v).configure(props);
        else if (v instanceof Hue) ((Hue) v).configure(props);
        else if (v instanceof Tape) ((Tape) v).configure(props);
        else if (v instanceof Tape.Cutter) ((Tape.Cutter) v).configure(props);
        else if (v instanceof Quill) ((Quill) v).configure(props);
        else if (v instanceof Lens) ((Lens) v).configure(props);
        else if (v instanceof Glass) ((Glass) v).configure(props);
        else if (v instanceof Glass.Edge) ((Glass.Edge) v).configure(props);
        else return false;
        return true;
    }

    /** Icons, shapes, photos, page previews, fonts and filters, all in one small view. */
    static final class Picture extends View {
        private static final Painter painter = new Painter();
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final RectF rect = new RectF();
        private String kind = "", value = "", extra = "", state = "";
        private int color; private float round;
        private Bitmap shown; private long since; private BitmapShader fill; private float fillW, fillH;

        Picture(Context c) { super(c); setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO); }

        void configure(Map<String, Object> p) {
            String now = Stage.text(p, "show", "") + "|" + Stage.text(p, "of", "") + "|" + Stage.text(p, "extra", "") + "|" + Stage.number(p, "tone", 0) + "|" + Stage.real(p, "round", 0);
            if (now.equals(state)) return;
            boolean same = kind.equals(Stage.text(p, "show", "")) && (kind.equals("page") || kind.equals("design"));
            state = now;
            kind = Stage.text(p, "show", ""); value = Stage.text(p, "of", ""); extra = Stage.text(p, "extra", ""); color = Stage.number(p, "tone", 0xff0b1720); round = Stage.real(p, "round", 0) * getResources().getDisplayMetrics().density;
            if (!same) shown = null;
            invalidate();
        }

        private void picture(Canvas c, String key, java.util.concurrent.Callable<Bitmap> make, boolean cover) {
            Bitmap b = Photos.peek(key);
            boolean had = b != null;
            if (b == null) { String mine = state; b = Photos.get(key, make, () -> { if (mine.equals(state)) invalidate(); }); }
            if (b != null && b != shown) { since = shown == null && !had ? android.os.SystemClock.uptimeMillis() : 0; shown = b; fill = null; }
            if (shown == null) {
                paint.setStyle(Paint.Style.FILL); paint.setColor(0x1f7f95a3);
                rect.set(0, 0, getWidth(), getHeight());
                c.drawRoundRect(rect, round, round, paint);
                return;
            }
            float w = getWidth(), h = getHeight(), k = cover ? Math.max(w / shown.getWidth(), h / shown.getHeight()) : Math.min(w / shown.getWidth(), h / shown.getHeight());
            if (fill == null || w != fillW || h != fillH) {
                fill = new BitmapShader(shown, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP); fillW = w; fillH = h;
                Matrix m = new Matrix(); m.setScale(k, k); m.postTranslate((w - shown.getWidth() * k) / 2, (h - shown.getHeight() * k) / 2);
                fill.setLocalMatrix(m);
            }
            float t = Math.min(1, (android.os.SystemClock.uptimeMillis() - since) / 180f);
            paint.setStyle(Paint.Style.FILL); paint.setShader(fill); paint.setColor(0xff000000); paint.setAlpha(Math.round(255 * t));
            if (cover) rect.set(0, 0, w, h); else { float hw = shown.getWidth() * k / 2, hh = shown.getHeight() * k / 2; rect.set(w / 2 - hw, h / 2 - hh, w / 2 + hw, h / 2 + hh); }
            c.drawRoundRect(rect, round, round, paint);
            paint.setShader(null); paint.setAlpha(255);
            if (t < 1) postInvalidateOnAnimation();
        }

        @Override protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            if (w == 0 || h == 0) return;
            float side = Math.min(w, h);
            switch (kind) {
                case "icon": {
                    c.translate((w - side) / 2, (h - side) / 2); c.scale(side / 24, side / 24);
                    paint.setStyle(extra.equals("fill") ? Paint.Style.FILL_AND_STROKE : Paint.Style.STROKE); paint.setStrokeWidth(1.7f); paint.setStrokeCap(Paint.Cap.ROUND); paint.setStrokeJoin(Paint.Join.ROUND); paint.setColor(color);
                    c.drawPath(Art.icon(value), paint);
                    return;
                }
                case "shape": {
                    c.translate((w - side) / 2, (h - side) / 2); c.scale(side / 100, side / 100);
                    paint.setStyle(Paint.Style.FILL); paint.setColor(color);
                    Path p = Art.shape(value); p.setFillType(value.equals("ring") ? Path.FillType.EVEN_ODD : Path.FillType.WINDING);
                    c.drawPath(p, paint);
                    return;
                }
                case "sticker": c.translate(w / 2f, h / 2f); painter.sticker(c, value, side, side); return;
                case "emoji": c.translate(w / 2f, h / 2f); painter.emoji(c, value, side, side); return;
                case "layer": {
                    Stage s = Stage.live;
                    Doc.Layer l = s == null || s.doc == null ? null : s.doc.find(number(value));
                    if (l == null) return;
                    float lh = Math.max(1, s.painter.height(l)), k = Math.min(w / Math.max(1, l.w), h / lh) * .9f;
                    c.translate(w / 2f, h / 2f); c.scale(k, k);
                    boolean pale = l.words() && Color.luminance(l.fill) > .8f;
                    if (pale) c.drawColor(0xff0b1720);
                    Painter own = new Painter(); own.side = Photos.DRAFT; own.later = this::invalidate;
                    own.content(c, l);
                    return;
                }
                case "photo": picture(c, Photos.folder.getPath() + "|small|" + value, () -> small(Photos.file(value)), true); return;
                case "file": picture(c, "file|" + value, () -> small(new File(value)), true); return;
                case "whole": picture(c, "whole|" + value, () -> small(new File(value)), false); return;
                case "design": picture(c, "design|" + value + "|" + extra, () -> Photos.decode(new File(Store.root(getContext()), value + "/thumb.webp"), 720), true); return;
                case "template": picture(c, "template|" + value, () -> Store.preview(Art.json("templates/" + value + ".json"), 0, 440), true); return;
                case "page": { JSONObject d = Store.doc; int i = (int) number(value); picture(c, Store.slug + "|page|" + i + "|" + extra, () -> Store.preview(d, i, 360), true); return; }
                case "filter": {
                    Stage s = Stage.live; Doc.Layer l = s == null ? null : s.one();
                    if (l == null) return;
                    Doc.Layer as = l.with("filter", value).with("filter_amount", 1).with("mask", "");
                    picture(c, Photos.folder.getPath() + "|filter|" + as.look, () -> Photos.make(Photos.folder, as, 160), true);
                    return;
                }
                case "duo": {
                    Stage s = Stage.live; Doc.Layer l = s == null ? null : s.one();
                    if (l == null) return;
                    String[] ab = value.split(",");
                    Doc.Layer as = l.with("duo_a", number(ab[0])).with("duo_b", number(ab[1])).with("mask", "");
                    picture(c, Photos.folder.getPath() + "|duo|" + as.look, () -> Photos.make(Photos.folder, as, 160), true);
                    return;
                }
                case "font": {
                    paint.setStyle(Paint.Style.FILL); paint.setColor(color); paint.setTypeface(Art.face(value, 400, false)); paint.setTextAlign(Paint.Align.LEFT);
                    float size = h * .5f; paint.setTextSize(size);
                    float wide = paint.measureText(extra); if (wide > w) paint.setTextSize(size * w / wide);
                    Paint.FontMetrics m = paint.getFontMetrics();
                    c.drawText(extra, 0, h / 2f - (m.ascent + m.descent) / 2, paint);
                    return;
                }
                case "doodle": case "border": {
                    try {
                        boolean ink = kind.equals("doodle"); float k = ink ? 1 : .6f; JSONObject o = new JSONObject().put("w", side * k).put("h", side * k);
                        if (ink) o.put("kind", "draw").put("path", value).put("box_w", 200).put("box_h", 200).put("stroke_w", 7).put("stroke", (long) color & 0xffffffffL);
                        else o.put("kind", "shape").put("shape", "square").put("fill", 0xffffb4a2L).put("fill2", 0xffffc145L).put("border", value);
                        Doc.Layer l = new Doc.Layer(o); c.translate(w / 2f, h / 2f);
                        if (!ink) Border.under(c, l, paint, rect); painter.content(c, l); if (!ink) Border.over(c, l, paint, rect);
                    } catch (JSONException e) { throw new IllegalStateException(e); }
                    return;
                }
                case "words": {
                    if (words == null || !wordsOf.equals(state + w)) {
                        try { JSONObject o = new JSONObject(extra); words = new Doc.Layer(o.put("size", o.optDouble("size", 24) * getResources().getDisplayMetrics().density).put("kind", "text").put("text", value).put("w", w).put("fill", (long) color & 0xffffffffL)); } catch (JSONException e) { return; }
                        wordsOf = state + w;
                    }
                    c.translate(w / 2f, h / 2f); painter.content(c, words);
                    return;
                }
                case "line": {
                    try {
                        float dp = getResources().getDisplayMetrics().density;
                        Doc.Layer l = new Doc.Layer(new JSONObject().put("kind", "line").put("shape", value).put("dash", Double.parseDouble(extra)).put("w", w).put("h", h).put("stroke_w", 3 * dp).put("fill", (long) color & 0xffffffffL));
                        c.translate(w / 2f, h / 2f); painter.content(c, l);
                    } catch (JSONException e) { throw new IllegalStateException(e); }
                    return;
                }
                case "fade": {
                    paint.setStyle(Paint.Style.FILL); paint.setShader(new LinearGradient(0, 0, w, h, color, (int) number(value), Shader.TileMode.CLAMP));
                    rect.set(0, 0, w, h); c.drawRoundRect(rect, round, round, paint); paint.setShader(null);
                    return;
                }
                case "brand": brand(c, w, h); return;
            }
        }
        /** The first picture of a photo, a GIF or a video. */
        private static Bitmap small(File f) throws java.io.IOException { String k = Library.kind(f.getName()); return k.equals("video") || k.equals("gif") ? Clip.still(f, k, 0, 420) : Photos.decode(f, 420); }
        private Doc.Layer words; private String wordsOf = "";
        private static long number(String s) { try { return Long.parseLong(s); } catch (NumberFormatException e) { return 0; } }

        /** The calf. Its scenes are drawn by tools/brand.py. */
        private void brand(Canvas c, float w, float h) {
            JSONObject o = Art.json("brand.json").optJSONObject(value);
            if (o == null) return;
            if (pieces == null || !piecesOf.equals(value)) {
                JSONArray of = o.optJSONArray("of"); pieces = new Art.Piece[of.length()]; piecesOf = value;
                for (int i = 0; i < pieces.length; i++) pieces[i] = new Art.Piece(Art.parse(of.optJSONArray(i).optString(0)), Color.parseColor(of.optJSONArray(i).optString(1)));
            }
            float bw = (float) o.optDouble("w"), bh = (float) o.optDouble("h"), k = o.optString("at").equals("right") ? h / bh : Math.min(w / bw, h / bh);
            c.save(); c.clipRect(0, 0, w, h);
            if (round > 0) { Path edge = new Path(); edge.addRoundRect(0, 0, w, h, round, round, Path.Direction.CW); c.clipPath(edge); }
            c.translate(o.optString("at").equals("right") ? w - bw * k : (w - bw * k) / 2, (h - bh * k) / 2); c.scale(k, k);
            paint.setStyle(Paint.Style.FILL);
            for (Art.Piece p : pieces) { paint.setColor(p.color); c.drawPath(p.path, paint); }
            c.restore();
        }
        private Art.Piece[] pieces; private String piecesOf = "";
    }

    /** A slider that shows its change on the page while it moves, and tells Blood once at the end. */
    static final class Slide extends View {
        private final Stage.Send send; private final float dp;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float value, from, to = 1, rest; private String key = ""; private int tint, track, ink, soft; private boolean down, whole; private float startX; private final int slop; private float grow, times, grown = 1; private String name = "", tail = "";
        Slide(Context c, Stage.Send send) { super(c); this.send = send; dp = getResources().getDisplayMetrics().density; slop = ViewConfiguration.get(c).getScaledTouchSlop() / 2; }
        void configure(Map<String, Object> p) {
            key = Stage.text(p, "key", ""); from = Stage.real(p, "from", 0); to = Stage.real(p, "to", 1); rest = Stage.real(p, "rest", from);
            tint = Stage.number(p, "tone", 0xff0b4ddb); track = Stage.number(p, "track", 0x220b1720); ink = Stage.number(p, "ink", 0xff000000); soft = Stage.number(p, "soft", ink); whole = Boolean.TRUE.equals(p.get("whole"));
            if (!down) value = Stage.real(p, "at", 0);
            name = Stage.text(p, "name", ""); tail = Stage.text(p, "tail", ""); times = Stage.real(p, "times", 100); grown = Stage.real(p, "grown", 1);
            setContentDescription(name + " " + Math.round(value * times));
            invalidate();
        }
        private float room() { return 17 * dp; }
        private float x(float v) { return room() + (getWidth() - 2 * room()) * (v - from) / (to - from); }
        @Override protected void onDraw(Canvas c) {
            boolean titled = !name.isEmpty();
            float y = titled ? getHeight() - 17 * dp : getHeight() / 2f, x = x(value);
            if (titled) {
                float at = 3 * dp + 13 * dp * grown; String n = (tail.equals(" s") ? String.format(Locale.getDefault(), "%.1f", value * times) : String.valueOf(Math.round(value * times))) + tail;
                paint.setTextSize(15 * dp * grown); paint.setLetterSpacing(-.01f); paint.setTypeface(Art.face("inter", 500, false));
                paint.setColor(soft); paint.setTextAlign(Paint.Align.RIGHT); c.drawText(n, getWidth(), at, paint); float room = getWidth() - paint.measureText(n) - 6 * dp;
                paint.setColor(ink); paint.setTextAlign(Paint.Align.LEFT); float wide = paint.measureText(name); if (wide > room) paint.setTextSize(15 * dp * grown * room / wide); c.drawText(name, 0, at, paint);
            }
            paint.setStrokeCap(Paint.Cap.ROUND); paint.setStrokeWidth(6 * dp);
            float a = 3 * dp, b = getWidth() - 3 * dp; boolean middle = rest > from && rest < to; float zero = middle ? x(rest) : a;
            paint.setColor(track); c.drawLine(a, y, b, y, paint);
            paint.setColor(tint); c.drawLine(zero, y, x, y, paint);
            if (middle) { paint.setColor(track); c.drawCircle(x(rest), y + 9 * dp, 2 * dp, paint); }
            grow += ((down ? 1 : 0) - grow) * .35f;
            // The thumb is a capsule, and gets a little bigger under the finger.
            float tw = (17 + 3 * grow) * dp, th = (11 + 2 * grow) * dp;
            paint.setColor(0xffffffff); paint.setShadowLayer(6 * dp, 0, 1.5f * dp, 0x33000000); c.drawRoundRect(x - tw, y - th, x + tw, y + th, th, th, paint); paint.clearShadowLayer();
            if (Math.abs(grow - (down ? 1 : 0)) > .02f) postInvalidateOnAnimation();
        }
        @Override public boolean onTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: startX = e.getX(); return true;
                case MotionEvent.ACTION_MOVE:
                    // Only a sideways finger slides. Up and down belongs to the panel around it.
                    if (!down && Math.abs(e.getX() - startX) > slop) { down = true; getParent().requestDisallowInterceptTouchEvent(true); }
                    if (down) set(e.getX());
                    return true;
                case MotionEvent.ACTION_UP: if (!down) set(e.getX()); down = false; invalidate(); send.send("topSlid", "value", (double) value); return true;
                case MotionEvent.ACTION_CANCEL: if (down) { down = false; invalidate(); send.send("topSlid", "value", (double) value); } return true;
            }
            return true;
        }
        private void set(float x) {
            float v = Stage.clamp(from + (x - room()) / (getWidth() - 2 * room()) * (to - from), from, to);
            if (Math.abs(x(v) - x(rest)) < 6 * dp) v = rest;
            if (whole) v = Math.round(v);
            if (v == value) return;
            if (v == rest && value != rest) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            value = v; invalidate();
            Stage s = Stage.live;
            if (s != null && !key.isEmpty()) s.preview(key, (double) v);
        }
    }

    /** Pick any color: a square for how strong and how light, a bar for which. */
    static final class Hue extends View {
        private final Stage.Send send; private final float dp; private final float[] hsv = {0, 1, 1}; private int which = -1, given; private String key = "";
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG); private final RectF box = new RectF(), bar = new RectF();
        Hue(Context c, Stage.Send send) { super(c); this.send = send; dp = getResources().getDisplayMetrics().density; }
        void configure(Map<String, Object> p) {
            key = Stage.text(p, "key", ""); int c = Stage.number(p, "tone", 0xffff0000);
            if (which < 0 && c != given) { given = c; float[] n = new float[3]; Color.colorToHSV(c, n); if (n[1] == 0 || n[2] == 0) n[0] = hsv[0]; System.arraycopy(n, 0, hsv, 0, 3); }
            invalidate();
        }
        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), r = 14 * dp;
            box.set(0, 0, w, h - 40 * dp); bar.set(0, h - 24 * dp, w, h - 4 * dp);
            paint.setStyle(Paint.Style.FILL); paint.setColor(0xff000000);
            paint.setShader(new ComposeShader(new LinearGradient(0, 0, 0, box.bottom, 0xffffffff, 0xff000000, Shader.TileMode.CLAMP), new LinearGradient(0, 0, w, 0, 0xffffffff, Color.HSVToColor(new float[]{hsv[0], 1, 1}), Shader.TileMode.CLAMP), PorterDuff.Mode.MULTIPLY));
            c.drawRoundRect(box, r, r, paint);
            paint.setShader(new LinearGradient(0, 0, w, 0, new int[]{0xffff0000, 0xffffff00, 0xff00ff00, 0xff00ffff, 0xff0000ff, 0xffff00ff, 0xffff0000}, null, Shader.TileMode.CLAMP));
            c.drawRoundRect(bar, 10 * dp, 10 * dp, paint); paint.setShader(null);
            dot(c, Stage.clamp(hsv[1] * w, 12 * dp, w - 12 * dp), Stage.clamp((1 - hsv[2]) * box.bottom, 12 * dp, box.bottom - 12 * dp), Color.HSVToColor(hsv));
            dot(c, Stage.clamp(hsv[0] / 360 * w, 12 * dp, w - 12 * dp), bar.centerY(), Color.HSVToColor(new float[]{hsv[0], 1, 1}));
        }
        private void dot(Canvas c, float x, float y, int color) { paint.setColor(0xffffffff); paint.setShadowLayer(4 * dp, 0, dp, 0x55000000); c.drawCircle(x, y, 12 * dp, paint); paint.clearShadowLayer(); paint.setColor(color); c.drawCircle(x, y, 9 * dp, paint); }
        @Override public boolean onTouchEvent(MotionEvent e) {
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) { getParent().requestDisallowInterceptTouchEvent(true); which = e.getY() < getHeight() - 32 * dp ? 0 : 1; }
            if (which == 0) { hsv[1] = Stage.clamp(e.getX() / getWidth(), 0, 1); hsv[2] = 1 - Stage.clamp(e.getY() / box.height(), 0, 1); }
            else hsv[0] = Stage.clamp(e.getX() / getWidth(), 0, 1) * 359.9f;
            int c = Color.HSVToColor(hsv);
            Stage s = Stage.live;
            if (s != null && !key.isEmpty()) s.preview(key, c & 0xffffffffL);
            if (e.getActionMasked() == MotionEvent.ACTION_UP || e.getActionMasked() == MotionEvent.ACTION_CANCEL) { which = -1; given = c; send.send("topChosen", "hex", String.format(Locale.ROOT, "%06X", c & 0xffffff)); }
            invalidate();
            return true;
        }
    }
}

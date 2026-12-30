package dev.bloodnative.tour;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.*;
import android.os.*;
import android.view.*;
import android.view.animation.DecelerateInterpolator;
import java.util.*;
import org.json.*;

/**
 * The page under your fingers. While a finger is down everything happens here, without asking Blood.
 * When it lifts, one message goes to Blood, which makes one step to undo.
 */
final class Stage extends View {
    static Stage live;
    interface Send { void send(String event, Object... data); }

    final Send send;
    final Painter painter = new Painter();
    final float dp;
    Doc doc;
    final Magic magic = new Magic(this);
    final Wand wand = new Wand(this);
    private final Set<Long> picked = new LinkedHashSet<>();
    private String mode = "edit", pen = "pen";
    private int penColor = 0xff0b1720, backdrop = 0xffdfe7ec, accent = 0xff0b4ddb;
    private float penWidth = 12, insetTop, insetBottom;
    float zoom = 1, panX, panY;
    private boolean fitted;
    Object back;
    private int slop;

    Stage(Context context, Send send) {
        super(context);
        this.send = send;
        dp = getResources().getDisplayMetrics().density;
        slop = ViewConfiguration.get(context).getScaledTouchSlop();
        painter.later = () -> { stale(); invalidate(); };
        live = this;
        post(() -> { if (Store.now != null) Store.now.attach(this); });
    }

    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); live = this; }
    // Shiny layers follow how the phone is held, so the sensor only runs while there is one to be seen.
    private android.hardware.SensorManager sensors; private boolean tilting; private float restX, restY; private boolean rested;
    private final android.hardware.SensorEventListener tilt = new android.hardware.SensorEventListener() {
        public void onSensorChanged(android.hardware.SensorEvent e) {
            float x = e.values[0] / 9.81f, y = e.values[1] / 9.81f; if (!rested) { restX = x; restY = y; rested = true; }
            // However the phone is held for a while becomes the middle.
            restX += (x - restX) * .01f; restY += (y - restY) * .01f; float a = Math.max(-1, Math.min(1, (x - restX) * -1.8f)), b = Math.max(-1, Math.min(1, (y - restY) * 1.8f));
            a = Charm.tiltX + (a - Charm.tiltX) * .25f; b = Charm.tiltY + (b - Charm.tiltY) * .25f; if (Math.abs(a - Charm.tiltX) + Math.abs(b - Charm.tiltY) < .004f) return; Charm.tiltX = a; Charm.tiltY = b; invalidate();
        }
        public void onAccuracyChanged(android.hardware.Sensor s, int a) { }
    };
    // Shaking the phone mixes the design up, but only while it was asked for.
    private boolean shaky, shaking; private long hit; private int hits; private float way;
    private final android.hardware.SensorEventListener shake = new android.hardware.SensorEventListener() {
        public void onSensorChanged(android.hardware.SensorEvent e) {
            float x = e.values[0], y = e.values[1], z = e.values[2]; float a = Math.abs(x) > Math.abs(y) ? x : y; if (Math.sqrt(x * x + y * y + z * z) < 19 || a * way > 0) return; long now = android.os.SystemClock.uptimeMillis(); if (now - hit < 60) return; if (now - hit > 500) hits = 0; hit = now; way = a; if (++hits < 3) return; hits = -4; tick(); send.send("topCast", "shake", 1);
        }
        public void onAccuracyChanged(android.hardware.Sensor s, int a) { }
    };
    private void shakes() {
        boolean want = shaky && isAttachedToWindow() && getWindowVisibility() == VISIBLE; if (want == shaking) return; if (sensors == null) sensors = getContext().getSystemService(android.hardware.SensorManager.class); if (sensors == null) return; shaking = want;
        if (!want) { sensors.unregisterListener(shake); return; } android.hardware.Sensor s = sensors.getDefaultSensor(android.hardware.Sensor.TYPE_ACCELEROMETER); if (s != null) sensors.registerListener(shake, s, android.hardware.SensorManager.SENSOR_DELAY_GAME);
    }
    void tilts() {
        shakes();
        boolean want = isAttachedToWindow() && getWindowVisibility() == VISIBLE; if (want) { want = false; if (doc != null) for (Doc.Layer l : doc.layers) if (!l.hidden && l.spell("foil") != null) want = true; } if (want == tilting) return; tilting = want;
        if (sensors == null) sensors = getContext().getSystemService(android.hardware.SensorManager.class); if (sensors == null) return; if (!want) { sensors.unregisterListener(tilt); return; }
        android.hardware.Sensor s = sensors.getDefaultSensor(android.hardware.Sensor.TYPE_GRAVITY); if (s == null) s = sensors.getDefaultSensor(android.hardware.Sensor.TYPE_ACCELEROMETER); rested = false; if (s != null) sensors.registerListener(tilt, s, android.hardware.SensorManager.SENSOR_DELAY_UI);
    }
    @Override protected void onWindowVisibilityChanged(int v) { super.onWindowVisibilityChanged(v); tilts(); }
    @Override protected void onDetachedFromWindow() { super.onDetachedFromWindow(); tilts(); magic.stop(); if (live == this) live = null; }

    void configure(Map<String, Object> p) {
        String next = text(p, "mode", "edit");
        backdrop = number(p, "backdrop", backdrop); accent = number(p, "accent", accent);
        pen = text(p, "pen", "pen"); penColor = number(p, "ink", penColor); penWidth = real(p, "thick", 12);
        float t = real(p, "above", 0) * dp, b = real(p, "below", 0) * dp;
        boolean moved = t != insetTop || b != insetBottom;
        insetTop = t; insetBottom = b;
        shaky = Boolean.TRUE.equals(p.get("shaky")); shakes();
        Object ids = p.get("picked");
        if (ids instanceof JSONArray && drag == null) {
            Set<Long> now = new LinkedHashSet<>();
            for (int i = 0; i < ((JSONArray) ids).length(); i++) now.add(((JSONArray) ids).optLong(i));
            if (!now.equals(picked)) { picked.clear(); picked.addAll(now); }
        }
        if (!next.equals(mode)) {
            String old = mode;
            mode = next;
            if (old.equals("crop")) crop = null;
            if (mode.equals("crop")) startCrop();
            if (old.equals("magic")) magic.stop();
            if (mode.equals("magic")) magic.start(one());
            if (old.equals("wand")) wand.stop();
            strokes.clear();
        }
        if (mode.equals("wand")) wand.set(pen, one());
        if (!fitted) fit(false); else if (moved) fit(true);
        invalidate();
    }

    static String text(Map<String, Object> p, String k, String d) { Object v = p.get(k); return v instanceof String ? (String) v : d; }
    static int number(Map<String, Object> p, String k, int d) { Object v = p.get(k); return v instanceof Number ? (int) ((Number) v).longValue() : d; }
    static float real(Map<String, Object> p, String k, float d) { Object v = p.get(k); return v instanceof Number ? ((Number) v).floatValue() : d; }

    void show(JSONObject page, float w, float h, boolean fresh) {
        boolean resized = doc == null || doc.width != w || doc.height != h;
        doc = new Doc(page, w, h, fresh ? null : doc);
        back = null;
        if (fresh) painter.last.clear();
        if (resized || fresh) fit(!fresh && fitted);
        tilts();
        if (mode.equals("magic")) magic.again(one());
        if (mode.equals("wand")) wand.set(pen, one());
        invalidate();
    }

    // ---- while time runs

    void playing(int page) { invalidate(); }
    /** Everything stands where it was put again. */
    void still() { painter.time = -1; painter.shown.clear(); stale(); invalidate(); }
    /** New frames for the clips of a page. */
    void frames(int page, Map<Long, Bitmap> now) { if (Store.now != null && page == Store.now.page()) { painter.shown.putAll(now); invalidate(); } }
    void turned() { painter.last.clear(); painter.shown.clear(); }

    /** Shows a value while a slider moves. Nothing is saved until the finger lifts. */
    void preview(String key, Object value) {
        if (doc == null) return;
        if (picked.isEmpty()) {
            if (key.equals("color")) doc.color = ((Number) value).intValue();
            else if (key.equals("color2")) doc.color2 = ((Number) value).intValue();
            else if (key.equals("angle")) doc.angle = ((Number) value).floatValue();
        }
        for (int i = 0; i < doc.layers.size(); i++) if (picked.contains(doc.layers.get(i).id)) doc.layers.set(i, doc.layers.get(i).with(key, value));
        invalidate();
    }

    void setPen(float width, int color) { penWidth = width; penColor = color; }

    void swap(Doc.Layer old, Doc.Layer now) { int i = doc.layers.indexOf(old); if (i >= 0) { doc.layers.set(i, now); invalidate(); } }
    Doc.Layer one() { return doc != null && picked.size() == 1 ? doc.find(picked.iterator().next()) : null; }
    private List<Doc.Layer> chosen() {
        List<Doc.Layer> list = new ArrayList<>();
        if (doc != null) for (Doc.Layer l : doc.layers) if (picked.contains(l.id)) list.add(l);
        return list;
    }

    // ---- looking around

    private ValueAnimator glide;

    void fit(boolean smooth) {
        if (doc == null || getWidth() == 0) return;
        float side = 18 * dp, w = getWidth() - 2 * side, h = getHeight() - insetTop - insetBottom - 2 * side;
        if (h < 40 * dp) return;
        float z = Math.min(w / doc.width, h / doc.height);
        look(z, (getWidth() - doc.width * z) / 2, insetTop + side + (h - doc.height * z) / 2, smooth && fitted);
        fitted = true;
    }

    private void look(float z, float x, float y, boolean smooth) {
        if (glide != null) glide.cancel();
        if (!smooth || !ValueAnimator.areAnimatorsEnabled()) { zoom = z; panX = x; panY = y; invalidate(); return; }
        float z0 = zoom, x0 = panX, y0 = panY;
        glide = ValueAnimator.ofFloat(0, 1);
        glide.setDuration(260);
        glide.setInterpolator(new DecelerateInterpolator(1.8f));
        glide.addUpdateListener(a -> { float t = (float) a.getAnimatedValue(); zoom = z0 + (z - z0) * t; panX = x0 + (x - x0) * t; panY = y0 + (y - y0) * t; invalidate(); });
        glide.start();
    }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) { super.onSizeChanged(w, h, ow, oh); fit(false); }

    float toPageX(float x) { return (x - panX) / zoom; }
    float toPageY(float y) { return (y - panY) / zoom; }

    // ---- drawing

    private void stale() { back = null; if (doc != null) for (Doc.Layer l : doc.layers) l.node = null; }

    /** Android empties every recording while the app is out of sight, so one is only used while it still holds something. */
    private RenderNode record(Doc.Layer l) {
        String key = l.look + "|" + l.w + "|" + l.h + "|" + l.size + "|" + l.cropX + "|" + l.cropY + "|" + l.cropW + "|" + l.cropH + (l.shadow ? l.rot : 0) + (painter.time >= 0 && l.moves() ? "|" + System.identityHashCode(painter.shown.get(l.id)) : "") + painter.hand(l, painter.time);
        if (l.node != null && key.equals(l.nodeKey) && ((RenderNode) l.node).hasDisplayList()) return (RenderNode) l.node;
        RenderNode n = l.node == null ? new RenderNode("layer") : (RenderNode) l.node;
        // Text leaves out the rows it thinks can't be seen, so the recording has to be big enough for all of them.
        int room = (int) Math.ceil(Math.max(l.w, painter.height(l)) + 2 * l.size) + 64;
        n.setPosition(-room, -room, room, room);
        n.setClipToBounds(false);
        n.setPivotX(room); n.setPivotY(room);
        Canvas c = n.beginRecording();
        c.translate(room, room);
        painter.content(c, l);
        n.endRecording();
        l.node = n; l.nodeKey = key;
        return n;
    }

    private void drawLayer(Canvas c, Doc.Layer l) {
        if (Build.VERSION.SDK_INT < 29 || !c.isHardwareAccelerated()) { painter.layer(c, l); return; }
        boolean moving = painter.time >= 0 && l.alive();
        if (moving && !Painter.Motion.at(l, painter.time, painter.height(l), painter.since, motion)) return;
        RenderNode n = record(l);
        n.setTranslationX(l.x + (moving ? motion[1] : 0)); n.setTranslationY(l.y + (moving ? motion[2] : 0)); n.setRotationZ(l.rot + (moving ? motion[4] : 0));
        n.setAlpha(moving ? Math.max(0, Math.min(1, motion[0])) : 1); n.setScaleX(moving ? motion[3] : 1); n.setScaleY(moving ? motion[3] : 1);
        c.drawRenderNode(n);
    }

    private final float[] motion = new float[5];
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF rect = new RectF();

    @Override protected void onDraw(Canvas c) {
        c.drawColor(backdrop);
        if (doc == null) return;
        boolean live = Player.live() && (mode.equals("edit") || mode.equals("wand"));
        double film = live ? Player.beat() : 0;
        painter.time = live ? Player.inside(film) : -1; painter.since = live ? Player.since(film) : 99; painter.loud = live ? Player.loud(film) : Loud.QUIET; painter.doc = doc; painter.held = true;
        float turned = live ? Player.turned(film) : 1; if (turned >= 1) before = null;
        c.save();
        c.translate(panX, panY);
        c.scale(zoom, zoom);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xffffffff);
        paint.setShadowLayer(14 * dp / zoom, 0, 4 * dp / zoom, 0x240b1720);
        c.drawRect(0, 0, doc.width, doc.height, paint);
        paint.clearShadowLayer();
        c.clipRect(0, 0, doc.width, doc.height);
        if (before != null && doc != null) painter.turning(c, how, Math.max(0, turned), before, doc.width, doc.height, () -> page(c)); else page(c);
        if (line != null) { Painter.pen(paint, pen, penColor, penWidth); c.drawPath(line, paint); paint.setAlpha(255); }
        c.restore();
        if (mode.equals("crop") && crop != null) drawCrop(c);
        else if (mode.equals("magic")) magic.draw(c);
        else if (mode.equals("wand") && !Player.live()) wand.draw(c);
        else if (mode.equals("brush")) drawBrush(c);
        else if (mode.equals("edit") && !Player.playing()) drawPicked(c);
        if (Player.playing()) postInvalidateOnAnimation();
    }

    private Bitmap before; private String how = "";
    /** Another page is about to come in over this one, so how it looks now is kept. */
    void leave(String how, float end) {
        this.how = how; if (doc == null) return;
        float k = Math.min(1.5f, Math.min(zoom, 1600 / Math.max(doc.width, doc.height)));
        try { Bitmap b = Bitmap.createBitmap(Math.max(1, Math.round(doc.width * k)), Math.max(1, Math.round(doc.height * k)), Bitmap.Config.ARGB_8888); Canvas c = new Canvas(b); c.scale(b.getWidth() / doc.width, b.getHeight() / doc.height); painter.time = end; painter.page(c, doc, false); before = b; } catch (OutOfMemoryError e) { before = null; }
    }
    private void page(Canvas c) {
        if (Build.VERSION.SDK_INT >= 29 && c.isHardwareAccelerated() && (doc.live.isEmpty() || painter.time < 0)) {
            if (back == null || !((RenderNode) back).hasDisplayList()) {
                RenderNode n = new RenderNode("back");
                n.setPosition(0, 0, (int) Math.ceil(doc.width), (int) Math.ceil(doc.height));
                painter.background(n.beginRecording(), doc);
                n.endRecording();
                back = n;
            }
            c.drawRenderNode((RenderNode) back);
        } else painter.background(c, doc);
        for (int i = 0; i < doc.layers.size(); i++) {
            Doc.Layer l = doc.layers.get(i);
            if (!l.hidden && (painter.time >= 0 || doc.shows(l, picked))) drawLayer(c, l);
        }
    }

    void enter(Canvas c, Doc.Layer l) {
        c.translate(panX + l.x * zoom, panY + l.y * zoom);
        c.rotate(l.rot);
    }

    private void drawPicked(Canvas c) {
        for (float[] g : guides) {
            paint.setColor(accent); paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(1.2f * dp); paint.setPathEffect(null);
            if (g[0] == 0) c.drawLine(panX + g[1] * zoom, panY + g[2] * zoom, panX + g[1] * zoom, panY + g[3] * zoom, paint);
            else c.drawLine(panX + g[2] * zoom, panY + g[1] * zoom, panX + g[3] * zoom, panY + g[1] * zoom, paint);
        }
        List<Doc.Layer> list = chosen();
        if (list.isEmpty()) return;
        boolean moving = drag != null && drag.kind != Drag.PAN;
        if (list.size() == 1) {
            Doc.Layer l = list.get(0);
            float hw = l.w * zoom / 2, hh = painter.height(l) * zoom / 2;
            c.save();
            enter(c, l);
            frame(c, hw, hh, l.locked, moving, sides(l), true);
            c.restore();
            if (moving) badge(c, drag.kind == Drag.TURN || drag.kind == Drag.PINCH ? Math.round(norm(l.rot)) + "°" : Math.round(l.w) + " × " + Math.round(painter.height(l)), panX + l.x * zoom, panY + l.y * zoom + extent(l) * zoom + 26 * dp);
        } else {
            RectF b = bounds(list);
            for (Doc.Layer l : list) {
                c.save(); enter(c, l);
                float hw = l.w * zoom / 2, hh = painter.height(l) * zoom / 2;
                paint.setStyle(Paint.Style.STROKE); paint.setColor(accent & 0xffffff | 0x88000000); paint.setStrokeWidth(1.2f * dp);
                c.drawRect(-hw, -hh, hw, hh, paint);
                c.restore();
            }
            c.save();
            c.translate(panX + b.centerX() * zoom, panY + b.centerY() * zoom);
            frame(c, b.width() * zoom / 2, b.height() * zoom / 2, false, moving, 0, true);
            c.restore();
        }
    }

    /** Which side handles a layer has: 1 for left and right, 2 for top and bottom. */
    private int sides(Doc.Layer l) {
        switch (l.kind) {
            case "text": case "line": return 1;
            case "image": case "shape": return 3;
            default: return 0;
        }
    }

    private float extent(Doc.Layer l) {
        double r = Math.toRadians(l.rot);
        return (float) (Math.abs(Math.sin(r)) * l.w + Math.abs(Math.cos(r)) * painter.height(l)) / 2;
    }

    private void frame(Canvas c, float hw, float hh, boolean locked, boolean moving, int sides, boolean knobs) {
        paint.setPathEffect(null);
        paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(2 * dp); paint.setColor(locked ? 0xff8a94a0 : accent);
        rect.set(-hw, -hh, hw, hh);
        c.drawRoundRect(rect, 2 * dp, 2 * dp, paint);
        if (locked || moving) return;
        float r = 6.5f * dp;
        if ((sides & 1) != 0 && hh > 16 * dp) { pill(c, -hw, 0, 5 * dp, 18 * dp); pill(c, hw, 0, 5 * dp, 18 * dp); }
        if ((sides & 2) != 0 && hw > 16 * dp) { pill(c, 0, -hh, 18 * dp, 5 * dp); pill(c, 0, hh, 18 * dp, 5 * dp); }
        for (int i = 0; i < 4; i++) knob(c, i % 2 == 0 ? -hw : hw, i < 2 ? -hh : hh, r);
        if (knobs) {
            float y = hh + KNOB * dp;
            knob(c, -20 * dp, y, 14 * dp); icon(c, "refresh-cw", -20 * dp, y, 15 * dp, 0xff0b1720);
            knob(c, 20 * dp, y, 14 * dp); icon(c, "move", 20 * dp, y, 15 * dp, 0xff0b1720);
        }
    }
    private static final float KNOB = 30;

    private void knob(Canvas c, float x, float y, float r) {
        paint.setStyle(Paint.Style.FILL); paint.setColor(0xffffffff);
        paint.setShadowLayer(4 * dp, 0, dp, 0x400b1720);
        c.drawCircle(x, y, r, paint);
        paint.clearShadowLayer();
    }

    private void pill(Canvas c, float x, float y, float w, float h) {
        paint.setStyle(Paint.Style.FILL); paint.setColor(0xffffffff);
        paint.setShadowLayer(4 * dp, 0, dp, 0x400b1720);
        rect.set(x - w / 2, y - h / 2, x + w / 2, y + h / 2);
        c.drawRoundRect(rect, 4 * dp, 4 * dp, paint);
        paint.clearShadowLayer();
    }

    void icon(Canvas c, String name, float x, float y, float size, int color) {
        c.save();
        c.translate(x - size / 2, y - size / 2);
        c.scale(size / 24, size / 24);
        paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(2); paint.setStrokeCap(Paint.Cap.ROUND); paint.setStrokeJoin(Paint.Join.ROUND); paint.setColor(color);
        c.drawPath(Art.icon(name), paint);
        c.restore();
    }

    void badge(Canvas c, String text, float x, float y) {
        paint.setTypeface(Art.face("inter", 600, false)); paint.setTextSize(12 * dp); paint.setTextAlign(Paint.Align.CENTER); paint.setStyle(Paint.Style.FILL);
        float w = paint.measureText(text) / 2 + 9 * dp;
        y = Math.min(y, getHeight() - insetBottom - 16 * dp);
        rect.set(x - w, y - 12 * dp, x + w, y + 12 * dp);
        paint.setColor(0xee0b1720);
        c.drawRoundRect(rect, 12 * dp, 12 * dp, paint);
        paint.setColor(0xffffffff);
        c.drawText(text, x, y + 4.2f * dp, paint);
    }

    // ---- geometry

    RectF bounds(List<Doc.Layer> list) {
        RectF all = new RectF(Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE);
        for (Doc.Layer l : list) { RectF b = bounds(l); all.set(Math.min(all.left, b.left), Math.min(all.top, b.top), Math.max(all.right, b.right), Math.max(all.bottom, b.bottom)); }
        return all;
    }

    RectF bounds(Doc.Layer l) {
        double r = Math.toRadians(l.rot);
        float h = painter.height(l), hw = (float) (Math.abs(Math.cos(r)) * l.w + Math.abs(Math.sin(r)) * h) / 2, hh = (float) (Math.abs(Math.sin(r)) * l.w + Math.abs(Math.cos(r)) * h) / 2;
        return new RectF(l.x - hw, l.y - hh, l.x + hw, l.y + hh);
    }

    /** A point on the page, seen from the middle of a layer and turned with it. */
    float[] local(Doc.Layer l, float px, float py) {
        double r = Math.toRadians(-l.rot);
        float dx = px - l.x, dy = py - l.y;
        return new float[]{(float) (dx * Math.cos(r) - dy * Math.sin(r)), (float) (dx * Math.sin(r) + dy * Math.cos(r))};
    }

    private boolean hits(Doc.Layer l, float px, float py, float extra) {
        float[] at = local(l, px, py);
        float least = 14 * dp / zoom;
        return Math.abs(at[0]) <= Math.max(l.w / 2, least) + extra && Math.abs(at[1]) <= Math.max(painter.height(l) / 2, least) + extra;
    }

    private Doc.Layer at(float px, float py) {
        for (int i = doc.layers.size() - 1; i >= 0; i--) {
            Doc.Layer l = doc.layers.get(i);
            if (l.hidden || !doc.shows(l, picked) || !hits(l, px, py, 0)) continue;
            // A tap through the empty part of a cutout or shape reaches what is behind it.
            if (l.image() && !l.mask.isEmpty()) {
                Bitmap b = painter.last.get(l.id);
                if (b != null) {
                    float[] q = local(l, px, py);
                    float u = l.cropX + (q[0] * (l.flipX ? -1 : 1) / l.w + .5f) * l.cropW, v = l.cropY + (q[1] * (l.flipY ? -1 : 1) / l.h + .5f) * l.cropH;
                    int bx = (int) (u * b.getWidth()), by = (int) (v * b.getHeight());
                    if (bx >= 0 && by >= 0 && bx < b.getWidth() && by < b.getHeight() && b.getPixel(bx, by) >>> 24 < 20) continue;
                }
            }
            return l;
        }
        return null;
    }

    private static float norm(float a) { a %= 360; return a < 0 ? a + 360 : a; }

    // ---- touching

    private static final class Drag {
        static final int PAN = 0, MOVE = 1, SCALE = 2, SIDE = 3, TURN = 4, PINCH = 5, VIEW = 6;
        final int kind;
        float x, y, spread, turn, cx, cy;
        int which;
        final List<Doc.Layer> layers = new ArrayList<>();
        final List<float[]> from = new ArrayList<>();
        RectF box;
        boolean changed;
        Drag(int kind) { this.kind = kind; }
    }

    private Drag drag;
    private final List<float[]> guides = new ArrayList<>();
    private float downX, downY, lastX, lastY;
    private long downAt, tapAt;
    private long tapped;
    private boolean slid, held, many;
    private int grip = -1;
    private float snapX = Float.NaN, snapY = Float.NaN, snapTurn = Float.NaN;
    private VelocityTracker speed;
    private final Runnable hold = this::holding;
    private void holding() {
        if (slid || drag != null || !mode.equals("edit")) return;
        Doc.Layer l = doc == null ? null : at(toPageX(downX), toPageY(downY));
        if (l == null) return;
        held = true;
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        send.send("topHold", "id", (double) l.id);
    }

    void tick() { performHapticFeedback(Build.VERSION.SDK_INT >= 27 ? HapticFeedbackConstants.TEXT_HANDLE_MOVE : HapticFeedbackConstants.CLOCK_TICK); }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (doc == null) return true;
        if (Player.playing()) { if (e.getActionMasked() == MotionEvent.ACTION_UP && !Sounds.recording()) { Player.stop(); performClick(); } return true; }
        if (glide != null && e.getActionMasked() == MotionEvent.ACTION_DOWN) glide.cancel();
        if (speed == null) speed = VelocityTracker.obtain();
        speed.addMovement(e);
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                getParent().requestDisallowInterceptTouchEvent(true);
                downX = lastX = e.getX(); downY = lastY = e.getY(); downAt = e.getEventTime(); slid = held = many = false;
                grip = mode.equals("edit") ? gripAt(downX, downY) : mode.equals("crop") ? cropGrip(downX, downY) : -1;
                if (mode.equals("draw") || mode.equals("brush")) startLine(e.getX(), e.getY());
                waving = mode.equals("wand") && wand.down(e.getX(), e.getY());
                if (mode.equals("edit") && grip < 0) postDelayed(hold, ViewConfiguration.getLongPressTimeout());
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
                removeCallbacks(hold);
                many = true; line = null; points.clear(); if (waving) { wand.up(false); waving = false; }
                if (e.getPointerCount() == 2) pinch(e);
                break;
            case MotionEvent.ACTION_MOVE: move(e); break;
            case MotionEvent.ACTION_POINTER_UP:
                if (e.getPointerCount() == 2) { finish(); slid = true; many = true; }
                break;
            case MotionEvent.ACTION_UP:
                removeCallbacks(hold);
                if (line != null) endLine();
                else if (waving) { waving = false; wand.up(true); }
                else if (drag != null || slid || held || many) finish();
                else if (e.getEventTime() - downAt < 500) tap(e.getX(), e.getY(), e.getEventTime());
                speed.recycle(); speed = null;
                performClick();
                break;
            case MotionEvent.ACTION_CANCEL:
                removeCallbacks(hold);
                line = null; points.clear(); if (waving) { wand.up(false); waving = false; }
                finish();
                if (speed != null) { speed.recycle(); speed = null; }
                break;
        }
        invalidate();
        return true;
    }

    @Override public boolean performClick() { return super.performClick(); }

    private int gripAt(float x, float y) {
        List<Doc.Layer> list = chosen();
        if (list.isEmpty()) return -1;
        for (Doc.Layer l : list) if (l.locked) return -1;
        float hw, hh, u, v;
        int sides = 0;
        if (list.size() == 1) {
            Doc.Layer l = list.get(0);
            float[] at = local(l, toPageX(x), toPageY(y));
            u = at[0] * zoom; v = at[1] * zoom; hw = l.w * zoom / 2; hh = painter.height(l) * zoom / 2; sides = sides(l);
        } else {
            RectF b = bounds(list);
            u = (toPageX(x) - b.centerX()) * zoom; v = (toPageY(y) - b.centerY()) * zoom; hw = b.width() * zoom / 2; hh = b.height() * zoom / 2;
        }
        float near = 20 * dp;
        if (Math.hypot(u + 20 * dp, v - hh - KNOB * dp) < near) return 8;
        if (Math.hypot(u - 20 * dp, v - hh - KNOB * dp) < near) return 9;
        // Small things keep their middle free for moving.
        near = Math.min(near, Math.max(9 * dp, Math.min(hw, hh) * .8f));
        for (int i = 0; i < 4; i++) if (Math.hypot(u - (i % 2 == 0 ? -hw : hw), v - (i < 2 ? -hh : hh)) < near + (outside(u, v, hw, hh) ? 10 * dp : 0)) return i;
        if ((sides & 1) != 0 && hh > 16 * dp && Math.abs(v) < 18 * dp) { if (Math.abs(u + hw) < near) return 4; if (Math.abs(u - hw) < near) return 5; }
        if ((sides & 2) != 0 && hw > 16 * dp && Math.abs(u) < 18 * dp) { if (Math.abs(v + hh) < near) return 6; if (Math.abs(v - hh) < near) return 7; }
        return -1;
    }
    private static boolean outside(float u, float v, float hw, float hh) { return Math.abs(u) > hw || Math.abs(v) > hh; }

    private Drag grab(int kind) {
        Drag d = new Drag(kind);
        for (Doc.Layer l : chosen()) { d.layers.add(l); d.from.add(new float[]{l.x, l.y, l.w, l.h, l.rot, l.size, l.cropX, l.cropY, l.cropW, l.cropH, painter.height(l)}); }
        if (!d.layers.isEmpty()) d.box = bounds(d.layers);
        snapX = snapY = snapTurn = Float.NaN;
        return d;
    }

    private boolean loose() { for (Doc.Layer l : chosen()) if (l.locked) return false; return !picked.isEmpty(); }

    private void begin(float x, float y) {
        float px = toPageX(downX), py = toPageY(downY);
        if (mode.equals("edit")) {
            if (grip >= 0) {
                drag = grab(grip < 4 ? Drag.SCALE : grip < 8 ? Drag.SIDE : grip == 8 ? Drag.TURN : Drag.MOVE);
                drag.which = grip;
            } else {
                boolean inside = false;
                for (Doc.Layer l : chosen()) if (hits(l, px, py, 0)) inside = true;
                if (!inside) {
                    Doc.Layer l = at(px, py);
                    if (l != null && !l.locked) { pick(l, false); inside = true; tick(); }
                }
                drag = inside && loose() ? grab(Drag.MOVE) : grab(Drag.PAN);
            }
        } else drag = grab(Drag.PAN);
        drag.x = px; drag.y = py;
        if (drag.kind == Drag.PAN) { drag.cx = panX; drag.cy = panY; }
        if (drag.kind == Drag.TURN) drag.turn = (float) Math.toDegrees(Math.atan2(py - drag.box.centerY(), px - drag.box.centerX()));
    }

    private void pinch(MotionEvent e) {
        if (drag != null && drag.kind != Drag.PAN && drag.kind != Drag.MOVE) return;
        float ax = e.getX(0), ay = e.getY(0), bx = e.getX(1), by = e.getY(1);
        boolean on = false;
        if (mode.equals("edit") && loose()) {
            RectF b = bounds(chosen());
            float room = 36 * dp / zoom;
            b.inset(-room, -room);
            on = drag != null && drag.kind == Drag.MOVE || b.contains(toPageX(ax), toPageY(ay)) || b.contains(toPageX(bx), toPageY(by)) || b.contains(toPageX((ax + bx) / 2), toPageY((ay + by) / 2));
        }
        guides.clear();
        drag = grab(on ? Drag.PINCH : Drag.VIEW);
        drag.spread = Math.max(1, (float) Math.hypot(ax - bx, ay - by));
        drag.turn = (float) Math.toDegrees(Math.atan2(by - ay, bx - ax));
        drag.cx = panX; drag.cy = panY; drag.which = 0;
        drag.x = (ax + bx) / 2; drag.y = (ay + by) / 2;
        zoomFrom = zoom;
        slid = true;
    }
    private float zoomFrom;

    private void move(MotionEvent e) {
        float x = e.getX(), y = e.getY();
        if (e.getPointerCount() >= 2 && drag != null && (drag.kind == Drag.PINCH || drag.kind == Drag.VIEW)) { spread(e); return; }
        if (many) return;
        if (line != null) { extend(e); return; }
        if (!slid) {
            if (Math.hypot(x - downX, y - downY) < slop) return;
            slid = true;
            removeCallbacks(hold);
            if (waving) { wand.move(x, y); return; }
            if (mode.equals("crop") && crop != null) { cropFrom(); return; }
            begin(x, y);
        }
        if (waving) { wand.move(x, y); return; }
        if (mode.equals("crop") && crop != null) { cropMove(x, y); return; }
        if (drag == null) return;
        float px = toPageX(x), py = toPageY(y);
        switch (drag.kind) {
            case Drag.PAN: panX = drag.cx + x - downX; panY = drag.cy + y - downY; break;
            case Drag.MOVE: shift(px - drag.x, py - drag.y); break;
            case Drag.SCALE: resize(px, py); break;
            case Drag.SIDE: stretch(px, py); break;
            case Drag.TURN: {
                float now = (float) Math.toDegrees(Math.atan2(py - drag.box.centerY(), px - drag.box.centerX()));
                turn(now - drag.turn, 1, drag.box.centerX(), drag.box.centerY(), 0, 0, true);
                break;
            }
        }
        drag.changed = true;
    }

    private void spread(MotionEvent e) {
        float ax = e.getX(0), ay = e.getY(0), bx = e.getX(1), by = e.getY(1), mx = (ax + bx) / 2, my = (ay + by) / 2;
        float k = (float) Math.hypot(ax - bx, ay - by) / drag.spread;
        if (drag.kind == Drag.VIEW) {
            if (mode.equals("crop") && crop != null) { cropZoom(k, mx, my); return; }
            float z = Math.max(.05f, Math.min(20, zoomFrom * k));
            panX = mx - (drag.x - drag.cx) * z / zoomFrom; panY = my - (drag.y - drag.cy) * z / zoomFrom; zoom = z;
            return;
        }
        float a = norm((float) Math.toDegrees(Math.atan2(by - ay, bx - ax)) - drag.turn + 180) - 180;
        // A pinch only starts to turn after a clear twist, so resizing stays straight.
        if (drag.which == 0) { if (Math.abs(a) > 9) { drag.which = 1; drag.turn += Math.signum(a) * 9; a -= Math.signum(a) * 9; } else a = 0; }
        turn(a, k, drag.box.centerX(), drag.box.centerY(), (mx - drag.x) / zoom, (my - drag.y) / zoom, drag.which != 0);
        drag.changed = true;
    }

    private void turn(float a, float k, float cx, float cy, float dx, float dy, boolean snap) {
        if (snap) {
            float base = drag.layers.size() == 1 ? drag.from.get(0)[4] : 0, goal = Math.round((base + a) / 45) * 45f;
            if (Math.abs(base + a - goal) < 4) {
                a = goal - base;
                if (snapTurn != goal) { snapTurn = goal; tick(); }
            } else snapTurn = Float.NaN;
        }
        double r = Math.toRadians(a);
        for (int i = 0; i < drag.layers.size(); i++) {
            Doc.Layer l = drag.layers.get(i); float[] f = drag.from.get(i);
            float ox = (f[0] - cx) * k, oy = (f[1] - cy) * k;
            l.x = cx + dx + (float) (ox * Math.cos(r) - oy * Math.sin(r));
            l.y = cy + dy + (float) (ox * Math.sin(r) + oy * Math.cos(r));
            l.w = Math.max(4, f[2] * k); l.h = Math.max(2, f[3] * k); l.size = Math.max(2, f[5] * k);
            l.rot = norm(f[4] + a);
        }
    }

    private void shift(float dx, float dy) {
        guides.clear();
        RectF b = new RectF(drag.box);
        b.offset(dx, dy);
        float reach = 6 * dp / zoom;
        List<RectF> others = new ArrayList<>();
        for (Doc.Layer l : doc.layers) if (!l.hidden && !picked.contains(l.id) && Math.abs(norm(l.rot + 1) % 90 - 1) < 1.01f) others.add(bounds(l));
        others.add(new RectF(0, 0, doc.width, doc.height));
        float bestX = reach, bestY = reach, lineX = 0, lineY = 0, moveX = 0, moveY = 0;
        RectF withX = null, withY = null;
        float[] mx = {b.centerX(), b.left, b.right}, my = {b.centerY(), b.top, b.bottom};
        for (int o = others.size() - 1; o >= 0; o--) {
            RectF r = others.get(o);
            float[] tx = {r.centerX(), r.left, r.right}, ty = {r.centerY(), r.top, r.bottom};
            for (float m : mx) for (float t : tx) if (Math.abs(t - m) < bestX - .01f) { bestX = Math.abs(t - m); moveX = t - m; lineX = t; withX = r; }
            for (float m : my) for (float t : ty) if (Math.abs(t - m) < bestY - .01f) { bestY = Math.abs(t - m); moveY = t - m; lineY = t; withY = r; }
        }
        if (withX != null) { dx += moveX; if (snapX != lineX) { snapX = lineX; tick(); } } else snapX = Float.NaN;
        if (withY != null) { dy += moveY; if (snapY != lineY) { snapY = lineY; tick(); } } else snapY = Float.NaN;
        b.set(drag.box); b.offset(dx, dy);
        if (withX != null) guides.add(new float[]{0, lineX, Math.min(b.top, withX.top), Math.max(b.bottom, withX.bottom)});
        if (withY != null) guides.add(new float[]{1, lineY, Math.min(b.left, withY.left), Math.max(b.right, withY.right)});
        for (int i = 0; i < drag.layers.size(); i++) { drag.layers.get(i).x = drag.from.get(i)[0] + dx; drag.layers.get(i).y = drag.from.get(i)[1] + dy; }
    }

    private void resize(float px, float py) {
        int sx = drag.which % 2 == 0 ? -1 : 1, sy = drag.which < 2 ? -1 : 1;
        float hw, hh, rot = 0, cx, cy;
        if (drag.layers.size() == 1) { float[] f = drag.from.get(0); hw = f[2] / 2; hh = f[10] / 2; rot = f[4]; cx = f[0]; cy = f[1]; }
        else { hw = drag.box.width() / 2; hh = drag.box.height() / 2; cx = drag.box.centerX(); cy = drag.box.centerY(); }
        double r = Math.toRadians(rot);
        float cos = (float) Math.cos(r), sin = (float) Math.sin(r);
        float ax = cx + (-sx * hw) * cos - (-sy * hh) * sin, ay = cy + (-sx * hw) * sin + (-sy * hh) * cos;
        float vx = 2 * (sx * hw * cos - sy * hh * sin), vy = 2 * (sx * hw * sin + sy * hh * cos);
        float dx = px - drag.x + vx, dy = py - drag.y + vy;
        float k = Math.max(12 * dp / zoom / Math.max(hw * 2, hh * 2), (dx * vx + dy * vy) / Math.max(1, vx * vx + vy * vy));
        for (int i = 0; i < drag.layers.size(); i++) {
            Doc.Layer l = drag.layers.get(i); float[] f = drag.from.get(i);
            l.x = ax + (f[0] - ax) * k; l.y = ay + (f[1] - ay) * k; l.w = f[2] * k; l.h = f[3] * k; l.size = f[5] * k;
        }
    }

    private void stretch(float px, float py) {
        Doc.Layer l = drag.layers.get(0); float[] f = drag.from.get(0);
        double r = Math.toRadians(f[4]);
        float cos = (float) Math.cos(r), sin = (float) Math.sin(r), dx = px - drag.x, dy = py - drag.y, u = dx * cos + dy * sin, v = -dx * sin + dy * cos;
        boolean across = drag.which < 6;
        float sign = drag.which % 2 == 0 ? -1 : 1, least = Math.max(4, l.words() ? f[5] * .8f : 8 * dp / zoom);
        float was = across ? f[2] : f[3], now = Math.max(least, was + sign * (across ? u : v)), by = (now - was) / 2 * sign;
        if (across) l.w = now; else l.h = now;
        float top = l.words() ? (painter.height(l) - f[10]) / 2 : 0;
        l.x = f[0] + (across ? by * cos : -by * sin) - top * sin; l.y = f[1] + (across ? by * sin : by * cos) + top * cos;
        if (l.image() && !l.src.isEmpty()) {
            // The photo keeps its shape. More of it shows, and once it runs out it grows.
            float iw = f[2] / f[8], ih = f[3] / f[9], k = Math.max(1, Math.max(l.w / iw, l.h / ih));
            float cw = l.w / (iw * k), ch = l.h / (ih * k);
            l.cropW = cw; l.cropH = ch;
            l.cropX = clamp(across && sign < 0 ? f[6] + f[8] - cw : across ? f[6] : f[6] + (f[8] - cw) / 2, 0, 1 - cw);
            l.cropY = clamp(!across && sign < 0 ? f[7] + f[9] - ch : !across ? f[7] : f[7] + (f[9] - ch) / 2, 0, 1 - ch);
        }
    }

    static float clamp(float v, float lo, float hi) { return Math.max(lo, Math.min(Math.max(lo, hi), v)); }

    private void finish() {
        Drag d = drag;
        drag = null;
        guides.clear();
        if (d == null) return;
        if (d.kind == Drag.PAN && speed != null && d.changed) {
            speed.computeCurrentVelocity(1000);
            float vx = speed.getXVelocity(), vy = speed.getYVelocity();
            if (Math.hypot(vx, vy) > 400 * dp) look(zoom, panX + vx * .12f, panY + vy * .12f, true);
        }
        if (d.changed && d.kind != Drag.PAN && d.kind != Drag.VIEW) report(d.layers);
    }

    void report(List<Doc.Layer> list) {
        JSONArray items = new JSONArray();
        try {
            for (Doc.Layer l : list) items.put(new JSONObject().put("id", l.id).put("x", r(l.x)).put("y", r(l.y)).put("w", r(l.w)).put("h", r(l.words() ? painter.height(l) : l.h)).put("rot", r(l.rot)).put("size", r(l.size))
                .put("crop", new JSONObject().put("x", l.cropX).put("y", l.cropY).put("w", l.cropW).put("h", l.cropH)));
        } catch (JSONException e) { return; }
        send.send("topMoved", "items", items);
    }
    private static double r(float v) { return Math.round(v * 100) / 100.0; }

    private void pick(Doc.Layer l, boolean add) {
        if (!add) picked.clear();
        if (l != null) {
            boolean off = add && picked.contains(l.id);
            for (Doc.Layer o : doc.layers) if (o.id == l.id || l.group != 0 && o.group == l.group) { if (off) picked.remove(o.id); else picked.add(o.id); }
        }
        JSONArray ids = new JSONArray();
        for (long id : picked) ids.put(id);
        send.send("topPicked", "ids", ids);
    }

    private void tap(float x, float y, long now) {
        float px = toPageX(x), py = toPageY(y);
        if (mode.equals("magic")) { magic.tap(px, py); return; }
        if (!mode.equals("edit")) return;
        if (grip >= 8) return;
        Doc.Layer l = at(px, py);
        boolean twice = now - tapAt < 320 && l != null && tapped == l.id;
        tapAt = now; tapped = l == null ? -1 : l.id;
        if (l != null && twice && !l.locked) { send.send("topOpened", "id", (double) l.id); return; }
        if (l == null && picked.isEmpty() && now - tapAt < 320) fit(true);
        pick(l, multi);
    }
    boolean multi; private boolean waving;

    // ---- lining things up

    void align(String how) {
        List<Doc.Layer> list = chosen();
        if (list.isEmpty()) return;
        RectF to = list.size() == 1 ? new RectF(0, 0, doc.width, doc.height) : bounds(list);
        boolean across = how.equals("spread-x");
        if (across || how.equals("spread-y")) {
            if (list.size() < 3) return;
            list.sort((a, b) -> across ? Float.compare(a.x, b.x) : Float.compare(a.y, b.y));
            float used = 0;
            for (Doc.Layer l : list) { RectF b = bounds(l); used += across ? b.width() : b.height(); }
            float gap = ((across ? to.width() : to.height()) - used) / (list.size() - 1), at = across ? to.left : to.top;
            for (Doc.Layer l : list) { RectF b = bounds(l); if (across) { l.x += at - b.left; at += b.width() + gap; } else { l.y += at - b.top; at += b.height() + gap; } }
        } else for (Doc.Layer l : list) {
            RectF b = bounds(l);
            switch (how) {
                case "left": l.x += to.left - b.left; break;
                case "center": l.x += to.centerX() - b.centerX(); break;
                case "right": l.x += to.right - b.right; break;
                case "top": l.y += to.top - b.top; break;
                case "middle": l.y += to.centerY() - b.centerY(); break;
                case "bottom": l.y += to.bottom - b.bottom; break;
            }
        }
        invalidate();
        report(list);
    }

    // ---- cropping

    private Doc.Layer crop;
    private float[] cropWas;
    private float cropLast = 1;

    private void startCrop() {
        crop = one();
        if (crop != null && (!crop.image() || crop.src.isEmpty())) crop = null;
    }

    private int cropGrip(float x, float y) {
        if (crop == null) return -1;
        float[] at = local(crop, toPageX(x), toPageY(y));
        for (int i = 0; i < 4; i++) if (Math.hypot(at[0] * zoom - (i % 2 == 0 ? -1 : 1) * crop.w * zoom / 2, at[1] * zoom - (i < 2 ? -1 : 1) * crop.h * zoom / 2) < 26 * dp) return i;
        return -1;
    }

    private void cropFrom() { cropWas = new float[]{crop.x, crop.y, crop.w, crop.h, crop.cropX, crop.cropY, crop.cropW, crop.cropH}; }

    private void cropMove(float x, float y) {
        float[] f = cropWas, a = local(crop, toPageX(downX), toPageY(downY)), b = local(crop, toPageX(x), toPageY(y));
        if (f == null) return;
        double r = Math.toRadians(crop.rot);
        if (grip < 0) {
            float[] d = {(x - downX) / zoom, (y - downY) / zoom};
            float u = (float) (d[0] * Math.cos(r) + d[1] * Math.sin(r)) * (crop.flipX ? -1 : 1), v = (float) (-d[0] * Math.sin(r) + d[1] * Math.cos(r)) * (crop.flipY ? -1 : 1);
            crop.cropX = clamp(f[4] - u * f[6] / f[2], 0, 1 - f[6]); crop.cropY = clamp(f[5] - v * f[7] / f[3], 0, 1 - f[7]);
            return;
        }
        float dx = (x - downX) / zoom, dy = (y - downY) / zoom, u = (float) (dx * Math.cos(r) + dy * Math.sin(r)), v = (float) (-dx * Math.sin(r) + dy * Math.cos(r));
        int sx = grip % 2 == 0 ? -1 : 1, sy = grip < 2 ? -1 : 1;
        boolean fromLeft = sx < 0 != crop.flipX, fromTop = sy < 0 != crop.flipY;
        float iw = f[2] / f[6], ih = f[3] / f[7], least = 24 * dp / zoom;
        float w = clamp(f[2] + sx * u, least, (fromLeft ? f[4] + f[6] : 1 - f[4]) * iw), h = clamp(f[3] + sy * v, least, (fromTop ? f[5] + f[7] : 1 - f[5]) * ih);
        if (ratio > 0) { if (w / h > ratio) w = h * ratio; else h = w / ratio; }
        crop.w = w; crop.h = h; crop.cropW = w / iw; crop.cropH = h / ih;
        crop.cropX = fromLeft ? f[4] + f[6] - crop.cropW : f[4]; crop.cropY = fromTop ? f[5] + f[7] - crop.cropH : f[5];
        float ox = sx * (w - f[2]) / 2, oy = sy * (h - f[3]) / 2;
        crop.x = f[0] + (float) (ox * Math.cos(r) - oy * Math.sin(r)); crop.y = f[1] + (float) (ox * Math.sin(r) + oy * Math.cos(r));
    }
    private float ratio;

    private void cropZoom(float k, float mx, float my) {
        if (drag.which == 0) { cropFrom(); drag.which = 1; }
        float[] f = cropWas;
        float most = Math.min(1 / f[6], 1 / f[7]), s = clamp(1 / k, .04f / Math.min(f[6], f[7]), most);
        crop.cropW = f[6] * s; crop.cropH = f[7] * s;
        crop.cropX = clamp(f[4] + (f[6] - crop.cropW) / 2 - (mx - drag.x) / zoom * crop.cropW / crop.w * (crop.flipX ? -1 : 1), 0, 1 - crop.cropW);
        crop.cropY = clamp(f[5] + (f[7] - crop.cropH) / 2 - (my - drag.y) / zoom * crop.cropH / crop.h * (crop.flipY ? -1 : 1), 0, 1 - crop.cropH);
    }

    void cropShape(float to) {
        ratio = to;
        if (crop == null) return;
        float iw = crop.w / crop.cropW, ih = crop.h / crop.cropH;
        if (to == 0) return;
        float a = to < 0 ? iw / ih : to, w = Math.min(iw, ih * a), h = w / a;
        if (to < 0) ratio = 0;
        float keep = Math.min(1, Math.max(crop.w / w, crop.h / h));
        if (to > 0) { w *= keep; h *= keep; }
        float mx = crop.cropX + crop.cropW / 2, my = crop.cropY + crop.cropH / 2;
        crop.w = w; crop.h = h; crop.cropW = w / iw; crop.cropH = h / ih;
        crop.cropX = clamp(mx - crop.cropW / 2, 0, 1 - crop.cropW); crop.cropY = clamp(my - crop.cropH / 2, 0, 1 - crop.cropH);
        invalidate();
    }

    void cropDone() { if (crop != null) report(Collections.singletonList(crop)); crop = null; ratio = 0; }

    private void drawCrop(Canvas c) {
        Bitmap b = painter.picture(crop);
        if (b == null) return;
        c.drawColor(0x99101820);
        c.save();
        enter(c, crop);
        float w = crop.w * zoom, h = crop.h * zoom, iw = w / crop.cropW, ih = h / crop.cropH;
        c.save();
        c.scale(crop.flipX ? -1 : 1, crop.flipY ? -1 : 1);
        rect.set(-w / 2 - crop.cropX * iw, -h / 2 - crop.cropY * ih, -w / 2 - crop.cropX * iw + iw, -h / 2 - crop.cropY * ih + ih);
        paint.setColor(0x66ffffff);
        c.drawBitmap(b, null, rect, paint);
        paint.setColor(0xffffffff);
        c.clipRect(-w / 2, -h / 2, w / 2, h / 2);
        c.drawBitmap(b, null, rect, paint);
        c.restore();
        paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(dp); paint.setColor(0x88ffffff);
        for (int i = 1; i < 3; i++) { c.drawLine(-w / 2 + w * i / 3, -h / 2, -w / 2 + w * i / 3, h / 2, paint); c.drawLine(-w / 2, -h / 2 + h * i / 3, w / 2, -h / 2 + h * i / 3, paint); }
        paint.setColor(0xffffffff); c.drawRect(-w / 2, -h / 2, w / 2, h / 2, paint);
        paint.setStrokeWidth(4 * dp); paint.setStrokeCap(Paint.Cap.ROUND);
        float s = Math.min(18 * dp, Math.min(w, h) / 3);
        for (int i = 0; i < 4; i++) { float x = (i % 2 == 0 ? -1 : 1) * w / 2, y = (i < 2 ? -1 : 1) * h / 2; c.drawLine(x, y, x - Math.signum(x) * s, y, paint); c.drawLine(x, y, x, y - Math.signum(y) * s, paint); }
        c.restore();
    }

    // ---- drawing with a finger

    private Path line;
    private final List<float[]> points = new ArrayList<>();
    private final Set<Long> strokes = new LinkedHashSet<>();

    private void startLine(float x, float y) {
        line = new Path();
        points.clear();
        points.add(new float[]{toPageX(x), toPageY(y)});
        line.moveTo(toPageX(x), toPageY(y));
        if (mode.equals("brush")) line.lineTo(toPageX(x) + .1f, toPageY(y));
        if (pen.equals("eraser")) rub(x, y);
    }

    private void extend(MotionEvent e) {
        for (int i = 0; i <= e.getHistorySize(); i++) {
            boolean last = i == e.getHistorySize();
            float sx = last ? e.getX() : e.getHistoricalX(i), sy = last ? e.getY() : e.getHistoricalY(i), x = toPageX(sx), y = toPageY(sy);
            if (pen.equals("eraser") && mode.equals("draw")) { rub(sx, sy); continue; }
            float[] p = points.get(points.size() - 1);
            if (Math.hypot(x - p[0], y - p[1]) * zoom < 2.5f * dp) continue;
            // Each piece ends halfway to the next point, which keeps the line round.
            line.quadTo(p[0], p[1], (p[0] + x) / 2, (p[1] + y) / 2);
            points.add(new float[]{x, y});
        }
        slid = true;
    }

    private void rub(float x, float y) {
        for (Doc.Layer l : doc.layers) if (l.kind.equals("draw") && !strokes.contains(l.id) && hits(l, toPageX(x), toPageY(y), 0) && near(l, toPageX(x), toPageY(y))) { strokes.add(l.id); tick(); send.send("topRubbed", "id", (double) l.id); return; }
    }

    private boolean near(Doc.Layer l, float px, float py) {
        PathMeasure m = new PathMeasure(Art.parse(l.path), false);
        float[] at = local(l, px, py), p = new float[2];
        float x = (at[0] / l.w + .5f) * l.boxW, y = (at[1] / l.h + .5f) * l.boxH, reach = Math.max(l.strokeW, 14 * dp / zoom * l.boxW / l.w);
        for (float d = 0; d <= m.getLength(); d += Math.max(2, reach / 2)) if (m.getPosTan(d, p, null) && Math.hypot(p[0] - x, p[1] - y) < reach) return true;
        return false;
    }

    private void endLine() {
        List<float[]> list = new ArrayList<>(points);
        Path was = line;
        line = null; points.clear();
        if (mode.equals("brush")) { magic.brush(one(), was, penWidth, pen); return; }
        if (pen.equals("eraser") || list.isEmpty()) return;
        if (list.size() == 1) list.add(new float[]{list.get(0)[0] + .5f, list.get(0)[1] + .5f});
        float x0 = Float.MAX_VALUE, y0 = x0, x1 = -x0, y1 = -x0;
        for (float[] p : list) { x0 = Math.min(x0, p[0]); y0 = Math.min(y0, p[1]); x1 = Math.max(x1, p[0]); y1 = Math.max(y1, p[1]); }
        float pad = penWidth / 2;
        x0 -= pad; y0 -= pad; x1 += pad; y1 += pad;
        StringBuilder d = new StringBuilder("M").append(n(list.get(0)[0] - x0)).append(' ').append(n(list.get(0)[1] - y0));
        for (int i = 1; i < list.size(); i++) {
            float[] a = list.get(i - 1), b = list.get(i);
            d.append('Q').append(n(a[0] - x0)).append(' ').append(n(a[1] - y0)).append(' ').append(n((a[0] + b[0]) / 2 - x0)).append(' ').append(n((a[1] + b[1]) / 2 - y0));
        }
        float[] end = list.get(list.size() - 1);
        d.append('L').append(n(end[0] - x0)).append(' ').append(n(end[1] - y0));
        send.send("topDrawn", "path", d.toString(), "x", (double) (x0 + x1) / 2, "y", (double) (y0 + y1) / 2, "w", (double) (x1 - x0), "h", (double) (y1 - y0));
    }
    private static String n(float v) { return Float.toString(Math.round(v * 10) / 10f); }

    private void drawBrush(Canvas c) {
        Doc.Layer l = one();
        if (l != null) { c.save(); enter(c, l); paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(1.5f * dp); paint.setColor(accent); c.drawRect(-l.w * zoom / 2, -l.h * zoom / 2, l.w * zoom / 2, l.h * zoom / 2, paint); c.restore(); }
        magic.shimmer(c, l);
    }
}

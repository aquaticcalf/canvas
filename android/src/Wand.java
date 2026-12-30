package dev.bloodnative.tour;

import android.graphics.*;
import android.view.MotionEvent;
import java.util.*;
import org.json.*;

/** A finger on a photo while some magic waits for it: lamps that are dragged, arrows, pulls, a line, a strip, and boxes. */
final class Wand {
    private final Stage stage; String kind = ""; private long of; private Spell spell; private List<float[]> parts = new ArrayList<>(); private int held = -1; private boolean fresh, moved, down; private float x0, y0, gx, gy;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    Wand(Stage stage) { this.stage = stage; }

    private int size() { switch (kind) { case "sun": return 3; case "hide": return 5; case "tiny": return 1; default: return 4; } }
    /** Takes over what the design says, unless a finger is changing it right now. */
    void set(String kind, Doc.Layer l) {
        if (down) return; this.kind = kind; spell = l == null ? null : l.spell(kind); of = l == null ? 0 : l.id; parts = new ArrayList<>(); if (spell == null) return; int n = size(); for (int i = 0; i + n <= spell.on.length; i += n) parts.add(Arrays.copyOfRange(spell.on, i, i + n));
    }
    boolean ready() { return spell != null; }
    void stop() { kind = ""; spell = null; parts.clear(); down = false; held = -1; }

    /** From the page into the photo, where everything goes from 0 to 1. */
    private float[] into(Doc.Layer l, float px, float py) { float[] at = stage.local(l, px, py); float h = stage.painter.height(l); return new float[]{l.cropX + (at[0] * (l.flipX ? -1 : 1) / l.w + .5f) * l.cropW, l.cropY + (at[1] * (l.flipY ? -1 : 1) / h + .5f) * l.cropH}; }
    private float[] out(Doc.Layer l, float u, float v) { return new float[]{((u - l.cropX) / l.cropW - .5f) * l.w * (l.flipX ? -1 : 1) * stage.zoom, ((v - l.cropY) / l.cropH - .5f) * stage.painter.height(l) * (l.flipY ? -1 : 1) * stage.zoom}; }

    boolean down(float x, float y) {
        Doc.Layer l = stage.one(); if (l == null || l.id != of || spell == null) return false; float[] p = into(l, stage.toPageX(x), stage.toPageY(y)); if (p[0] < -.02f || p[1] < -.02f || p[0] > 1.02f || p[1] > 1.02f) return false;
        x0 = p[0]; y0 = p[1]; down = true; moved = false; fresh = false; held = -1; float[] here = out(l, p[0], p[1]);
        if (kind.equals("sun")) for (int i = 0; i < parts.size(); i++) { float[] q = out(l, parts.get(i)[0], parts.get(i)[1]); if (Math.hypot(q[0] - here[0], q[1] - here[1]) < 34 * stage.dp) { held = i; gx = parts.get(i)[0] - x0; gy = parts.get(i)[1] - y0; } }
        if (kind.equals("hide")) for (int i = 0; i < parts.size(); i++) { float[] b = parts.get(i); if (x0 >= b[0] && y0 >= b[1] && x0 <= b[0] + b[2] && y0 <= b[1] + b[3]) held = i; }
        if (kind.equals("living") || kind.equals("reshape")) for (int i = 0; i < parts.size(); i++) { float[] b = parts.get(i), q = out(l, b[0] + b[2], b[1] + b[3]); if (Math.hypot(q[0] - here[0], q[1] - here[1]) < 26 * stage.dp) held = i; }
        return true;
    }
    void move(float x, float y) {
        if (kind.equals("pop")) return;
        Doc.Layer l = stage.one(); if (!down || l == null) return; float[] p = into(l, stage.toPageX(x), stage.toPageY(y)); float u = Math.max(0, Math.min(1, p[0])), v = Math.max(0, Math.min(1, p[1])); boolean first = !moved; moved = true;
        switch (kind) {
            case "sun": if (held < 0) return; parts.get(held)[0] = Math.max(-.1f, Math.min(1.1f, p[0] + gx)); parts.get(held)[1] = Math.max(-.1f, Math.min(1.1f, p[1] + gy)); break;
            case "tiny": parts.clear(); parts.add(new float[]{v}); break;
            case "stretch": parts.clear(); parts.add(new float[]{x0, y0, p[0] - x0, p[1] - y0}); break;
            case "hide": if (first) { held = parts.size(); parts.add(new float[5]); } parts.set(held, new float[]{Math.min(x0, u), Math.min(y0, v), Math.abs(u - x0), Math.abs(v - y0), 0}); break;
            default: if (first && held < 0) { if (parts.size() > 23) parts.remove(0); held = parts.size(); fresh = true; parts.add(new float[]{x0, y0, 0, 0}); } float[] a = parts.get(held); a[2] = u - a[0]; a[3] = v - a[1]; if (kind.equals("reshape")) { a[2] = Math.max(-.3f, Math.min(.3f, a[2])); a[3] = Math.max(-.3f, Math.min(.3f, a[3])); }
        }
        // The arrows and pulls are quick. Everything else waits until the last change has been drawn.
        if (kind.equals("reshape") || !kind.equals("living") && Photos.idle()) show(l);
    }
    private void show(Doc.Layer l) { try { stage.swap(l, l.with("spell." + kind + ".on", list())); } catch (JSONException e) { /* Numbers that aren't numbers never get here. */ } }
    private JSONArray list() throws JSONException { JSONArray a = new JSONArray(); for (float[] p : parts) for (float v : p) a.put(Math.round(v * 10000) / 10000.0); return a; }

    void up(boolean keep) {
        if (!down) return; down = false; Doc.Layer l = stage.one(); if (l == null || !keep) { set(kind, l); return; }
        if (!moved) {
            if (kind.equals("pop")) { float u = x0, v = y0; stage.tick(); Brain.run(() -> { try { Bitmap b = Grimoire.photo(Photos.folder, l); int x = Math.max(1, Math.min(b.getWidth() - 2, (int) (u * b.getWidth()))), y = Math.max(1, Math.min(b.getHeight() - 2, (int) (v * b.getHeight()))), r = 0, g = 0, a = 0; for (int i = 0; i < 9; i++) { int c = b.getPixel(x - 1 + i % 3, y - 1 + i / 3); r += c >> 16 & 255; g += c >> 8 & 255; a += c & 255; } double c = 0xff000000L | r / 9 << 16 | g / 9 << 8 | a / 9; stage.post(() -> stage.send.send("topCast", "color", c)); } catch (java.io.IOException | RuntimeException e) { android.util.Log.w("Canvas", "No color there", e); } }); return; }
            stage.tick(); if (kind.equals("sun")) { if (held >= 0) { if (parts.size() < 2) { held = -1; return; } parts.remove(held); } else { if (parts.size() > 3) parts.remove(0); parts.add(new float[]{x0, y0, .8f}); } } else if (kind.equals("tiny")) { parts.clear(); parts.add(new float[]{y0}); } else if (held >= 0) parts.remove(held); else return;
        } else if (kind.equals("hide") && (parts.get(held)[2] < .01f || parts.get(held)[3] < .01f)) parts.remove(held);
        held = -1; try { stage.send.send("topCast", "on", list()); } catch (JSONException e) { /* As above. */ } show(l);
    }

    void draw(Canvas c) {
        Doc.Layer l = stage.one(); if (l == null || spell == null || l.id != of) return; float d = stage.dp; c.save(); stage.enter(c, l); paint.setStyle(Paint.Style.STROKE); paint.setStrokeCap(Paint.Cap.ROUND); paint.setStrokeJoin(Paint.Join.ROUND);
        for (int i = 0; i < parts.size(); i++) {
            float[] p = parts.get(i);
            switch (kind) {
                case "sun": { float[] at = out(l, p[0], p[1]); dot(c, at[0], at[1], 15 * d, spell.color == 0 ? 0xffffd9a0 : spell.color); break; }
                case "tiny": { float[] at = out(l, .5f, p[0]); float w = l.w * stage.zoom / 2; line(c, -w, at[1], w, at[1]); dot(c, 0, at[1], 11 * d, 0xffffffff); break; }
                case "hide": { float[] a = out(l, p[0], p[1]), b = out(l, p[0] + p[2], p[1] + p[3]); RectF r = new RectF(Math.min(a[0], b[0]), Math.min(a[1], b[1]), Math.max(a[0], b[0]), Math.max(a[1], b[1])); for (int k = 0; k < 2; k++) { paint.setStrokeWidth((k == 0 ? 4 : 2) * d); paint.setColor(k == 0 ? 0x66000000 : 0xffffffff); if (p[4] > .5f) c.drawOval(r, paint); else c.drawRoundRect(r, 4 * d, 4 * d, paint); } break; }
                default: {
                    float[] a = out(l, p[0], p[1]), b = out(l, p[0] + p[2], p[1] + p[3]); if (kind.equals("reshape")) { dot(c, b[0], b[1], 7 * d, 0xffffffff); break; } line(c, a[0], a[1], b[0], b[1]); double t = Math.atan2(b[1] - a[1], b[0] - a[0]); for (int e = -1; e < 2; e += 2) line(c, b[0], b[1], b[0] - (float) Math.cos(t + e * .5) * 11 * d, b[1] - (float) Math.sin(t + e * .5) * 11 * d);
                }
            }
        }
        c.restore();
    }
    private void line(Canvas c, float x, float y, float u, float v) { paint.setStyle(Paint.Style.STROKE); for (int k = 0; k < 2; k++) { paint.setStrokeWidth((k == 0 ? 5 : 2.5f) * stage.dp); paint.setColor(k == 0 ? 0x66000000 : 0xffffffff); c.drawLine(x, y, u, v, paint); } }
    private void dot(Canvas c, float x, float y, float r, int color) { paint.setStyle(Paint.Style.FILL); paint.setColor(0x55000000); c.drawCircle(x, y, r + 2.5f * stage.dp, paint); paint.setColor(0xffffffff); c.drawCircle(x, y, r + stage.dp, paint); paint.setColor(color); c.drawCircle(x, y, r - 1.5f * stage.dp, paint); }
}

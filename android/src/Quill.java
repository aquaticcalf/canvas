package dev.bloodnative.tour;

import android.content.Context;
import android.graphics.*;
import android.view.*;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import org.json.*;

/** A sheet to write letters on, one after the other. All of them together become a font. */
final class Quill extends View {
    static final String SIGNS = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789.,!?'-&:()\"/@#+=$%"; static Quill live;
    /** Units of the font: 1000 make a line, the paper shows 1250 of them, and letters stand 330 above its lower end. */
    private static final float TALL = 1250, FOOT = 330, NIB = 62;
    private final Stage.Send send; private final float dp; private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG); private int at, ink = 0xff0b1720, soft = 0x22808080; private boolean down; private String said = "";
    private static Map<String, List<float[]>> all; private List<Float> now;
    Quill(Context c, Stage.Send send) { super(c); this.send = send; dp = getResources().getDisplayMetrics().density; live = this; load(c); for (int i = 0; i < SIGNS.length(); i++) if (!all.containsKey(SIGNS.substring(i, i + 1))) { at = i; break; } setContentDescription("Write the letter here"); }
    void configure(Map<String, Object> p) { ink = Stage.number(p, "ink", ink); soft = Stage.number(p, "soft", soft); invalidate(); if (said.isEmpty()) post(this::tell); }
    @Override protected void onDetachedFromWindow() { super.onDetachedFromWindow(); if (live == this) live = null; }

    private static File file(Context c) { return new File(Library.brand(c), "handwriting.json"); }
    static synchronized void load(Context c) {
        all = new TreeMap<>(); try { JSONObject o = new JSONObject(new String(Files.readAllBytes(file(c).toPath()), StandardCharsets.UTF_8)); for (Iterator<String> k = o.keys(); k.hasNext(); ) { String key = k.next(); JSONArray a = o.getJSONArray(key); List<float[]> s = new ArrayList<>(); for (int i = 0; i < a.length(); i++) { JSONArray l = a.getJSONArray(i); float[] f = new float[l.length()]; for (int j = 0; j < f.length; j++) f[j] = (float) l.getDouble(j); s.add(f); } if (!s.isEmpty()) all.put(key, s); } } catch (IOException | JSONException e) { /* Nothing written yet. */ }
    }
    private void save() { Context c = getContext(); JSONObject o = new JSONObject(); try { for (Map.Entry<String, List<float[]>> e : all.entrySet()) { JSONArray a = new JSONArray(); for (float[] f : e.getValue()) { JSONArray l = new JSONArray(); for (float v : f) l.put(Math.round(v)); a.put(l); } o.put(e.getKey(), a); } File f = file(c), next = new File(f.getPath() + ".new"); f.getParentFile().mkdirs(); Files.write(next.toPath(), o.toString().getBytes(StandardCharsets.UTF_8)); if (!next.renameTo(f)) throw new IOException("rename"); } catch (IOException | JSONException e) { android.util.Log.w("Canvas", "The letters were not kept", e); } }
    private String key() { return SIGNS.substring(at, at + 1); }
    private void tell() { int n = 0; for (int i = 0; i < SIGNS.length(); i++) if (all.containsKey(SIGNS.substring(i, i + 1))) n++; said = key(); send.send("topChosen", "sign", said, "at", at, "done", n, "all", SIGNS.length()); invalidate(); }
    void act(String how) { if (how.equals("next")) at = (at + 1) % SIGNS.length(); else if (how.equals("back")) at = (at + SIGNS.length() - 1) % SIGNS.length(); else if (how.equals("clear")) { all.remove(key()); save(); } tell(); }

    @Override protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight(), k = h / TALL, base = h - FOOT * k; paint.setPathEffect(null); paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(dp); paint.setColor(soft); c.drawLine(16 * dp, base, w - 16 * dp, base, paint); paint.setPathEffect(new DashPathEffect(new float[]{5 * dp, 5 * dp}, 0)); c.drawLine(16 * dp, base - 480 * k, w - 16 * dp, base - 480 * k, paint); c.drawLine(16 * dp, base - 720 * k, w - 16 * dp, base - 720 * k, paint); paint.setPathEffect(null);
        // A faint letter shows where it goes, until there is one.
        List<float[]> s = all.get(key()); if (s == null && now == null) { paint.setStyle(Paint.Style.FILL); paint.setTypeface(Art.face("figtree", 400, false)); paint.setTextSize(1000 * k); paint.setTextAlign(Paint.Align.CENTER); c.drawText(key(), w / 2, base, paint); }
        c.save(); c.translate(w / 2, base); c.scale(k, -k); paint.setColor(ink); paint.setStyle(Paint.Style.STROKE); paint.setStrokeCap(Paint.Cap.ROUND); paint.setStrokeJoin(Paint.Join.ROUND); paint.setStrokeWidth(NIB); if (s != null) for (float[] f : s) c.drawPath(path(f), paint); if (now != null) { float[] f = new float[now.size()]; for (int i = 0; i < f.length; i++) f[i] = now.get(i); c.drawPath(path(f), paint); } c.restore();
    }
    private static Path path(float[] f) { Path p = new Path(); if (f.length < 2) return p; p.moveTo(f[0], f[1]); if (f.length == 2) p.lineTo(f[0] + .5f, f[1]); for (int i = 2; i + 1 < f.length; i += 2) if (i + 3 < f.length) p.quadTo(f[i], f[i + 1], (f[i] + f[i + 2]) / 2, (f[i + 1] + f[i + 3]) / 2); else p.lineTo(f[i], f[i + 1]); return p; }

    @SuppressWarnings("ClickableViewAccessibility") @Override public boolean onTouchEvent(MotionEvent e) {
        float k = getHeight() / TALL, base = getHeight() - FOOT * k;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: getParent().requestDisallowInterceptTouchEvent(true); down = true; now = new ArrayList<>(); add(e.getX(), e.getY(), k, base); break;
            case MotionEvent.ACTION_MOVE: if (!down) return true; for (int i = 0; i < e.getHistorySize(); i++) add(e.getHistoricalX(i), e.getHistoricalY(i), k, base); add(e.getX(), e.getY(), k, base); break;
            case MotionEvent.ACTION_UP: if (!down) return true; down = false; { float[] f = new float[now.size()]; for (int i = 0; i < f.length; i++) f[i] = now.get(i); List<float[]> s = all.get(key()); if (s == null) all.put(key(), s = new ArrayList<>()); if (s.size() < 12) s.add(f); now = null; save(); tell(); } break;
            case MotionEvent.ACTION_CANCEL: case MotionEvent.ACTION_POINTER_DOWN: down = false; now = null; break; default: return true;
        }
        invalidate(); return true;
    }
    private void add(float x, float y, float k, float base) { float u = (x - getWidth() / 2f) / k, v = Math.max(-FOOT + 40, Math.min(TALL - FOOT - 40, (base - y) / k)); int n = now.size(); if (n > 1 && Math.hypot(now.get(n - 2) - u, now.get(n - 1) - v) < 12) return; now.add(u); now.add(v); }

    // ---- the font

    /** Writes everything as a TrueType font. Letters that are missing in one case are borrowed from the other. */
    static synchronized File font(Context c) throws IOException {
        load(c); if (all.size() < 5) throw new IOException("few"); Map<Integer, List<float[]>> signs = new TreeMap<>(); for (Map.Entry<String, List<float[]>> e : all.entrySet()) signs.put((int) e.getKey().charAt(0), e.getValue());
        for (char l = 'a'; l <= 'z'; l++) { int u = l - 32; if (!signs.containsKey((int) l) && signs.containsKey(u)) signs.put((int) l, sized(signs.get(u), .72f)); else if (!signs.containsKey(u) && signs.containsKey((int) l)) signs.put(u, sized(signs.get((int) l), 1.25f)); }
        if (signs.containsKey((int) '\'')) signs.put(0x2019, signs.get((int) '\'')); if (signs.containsKey((int) '-')) signs.put(0x2013, signs.get((int) '-'));
        File at = new File(Library.brand(c), "fonts"); at.mkdirs(); File f = new File(at, "My handwriting.ttf"), next = new File(f.getPath() + ".new"); Files.write(next.toPath(), ttf(signs)); Typeface.createFromFile(next); if (!next.renameTo(f)) throw new IOException("Could not write " + f); Art.forget(); return f;
    }
    private static List<float[]> sized(List<float[]> in, float k) { List<float[]> out = new ArrayList<>(); for (float[] f : in) { float[] g = f.clone(); for (int i = 0; i < g.length; i++) g[i] *= k; out.add(g); } return out; }

    /** The edges of the ink, without anything lying on top of anything. Outer ones turn right and holes turn left. */
    private static List<int[]> edges(List<float[]> strokes) {
        Paint p = new Paint(); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(NIB); p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeJoin(Paint.Join.ROUND); Path ink = new Path(); for (float[] f : strokes) { Path one = new Path(); p.getFillPath(path(f), one); Path sum = new Path(); if (sum.op(ink, one, Path.Op.UNION)) ink = sum; else ink.addPath(one); }
        List<float[]> rings = new ArrayList<>(); PathMeasure m = new PathMeasure(ink, true); do { float n = m.getLength(); if (n < 12) continue; int k = Math.max(6, Math.round(n / 11)); float[] q = new float[2 * k], at = new float[2]; for (int i = 0; i < k; i++) { m.getPosTan(n * i / k, at, null); q[2 * i] = at[0]; q[2 * i + 1] = at[1]; } rings.add(q); } while (m.nextContour());
        List<int[]> out = new ArrayList<>(); for (float[] r : rings) { int in = 0; for (float[] o : rings) if (o != r && has(o, r[0], r[1])) in++; double area = 0; int k = r.length / 2; for (int i = 0; i < k; i++) { int j = (i + 1) % k; area += r[2 * i] * r[2 * j + 1] - r[2 * j] * r[2 * i + 1]; } boolean right = area < 0, want = in % 2 == 0; List<Integer> keep = new ArrayList<>(); int lx = 0, ly = 0;
            for (int s = 0; s < k; s++) { int i = right == want ? s : k - 1 - s, a = (i + k - 1) % k, b = (i + 1) % k; double bend = Math.abs((r[2 * i] - r[2 * a]) * (r[2 * b + 1] - r[2 * i + 1]) - (r[2 * i + 1] - r[2 * a + 1]) * (r[2 * b] - r[2 * i])); if (bend < 1.2 && s % 6 != 0) continue; int x = Math.round(r[2 * i]), y = Math.round(r[2 * i + 1]); if (!keep.isEmpty() && x == lx && y == ly) continue; keep.add(x); keep.add(y); lx = x; ly = y; }
            if (keep.size() >= 6) { int[] q = new int[keep.size()]; for (int i = 0; i < q.length; i++) q[i] = keep.get(i); out.add(q); } }
        return out;
    }
    private static boolean has(float[] r, float x, float y) { boolean in = false; for (int i = 0, n = r.length / 2, j = n - 1; i < n; j = i++) if (r[2 * i + 1] > y != r[2 * j + 1] > y && x < (r[2 * j] - r[2 * i]) * (y - r[2 * i + 1]) / (r[2 * j + 1] - r[2 * i + 1]) + r[2 * i]) in = !in; return in; }

    private static byte[] ttf(Map<Integer, List<float[]>> signs) throws IOException {
        List<int[]> codes = new ArrayList<>(); int n = 2 + signs.size(); int[] wide = new int[n], left = new int[n], loca = new int[n + 1]; wide[0] = 500; wide[1] = 280; ByteArrayOutputStream glyf = new ByteArrayOutputStream(); int g = 2, most = 0, rings = 0, X0 = 0, Y0 = -300, X1 = 1000, Y1 = 900; codes.add(new int[]{32, 1}); Map<List<float[]>, Integer> known = new IdentityHashMap<>();
        for (Map.Entry<Integer, List<float[]>> e : signs.entrySet()) {
            List<int[]> all = edges(e.getValue()); int x0 = 9999, y0 = 9999, x1 = -9999, y1 = -9999, count = 0; for (int[] r : all) for (int i = 0; i < r.length; i += 2) { x0 = Math.min(x0, r[i]); x1 = Math.max(x1, r[i]); y0 = Math.min(y0, r[i + 1]); y1 = Math.max(y1, r[i + 1]); count++; }
            // A tail that swings below the line, like that of a y, doesn't push the neighbours away.
            int b0 = 9999, b1 = -9999; for (int[] r : all) for (int i = 0; i < r.length; i += 2) if (r[i + 1] > -10) { b0 = Math.min(b0, r[i]); b1 = Math.max(b1, r[i]); } if (b1 < b0) { b0 = x0; b1 = x1; }
            loca[g] = glyf.size(); codes.add(new int[]{e.getKey(), g}); if (count > 0) {
                int move = 34 - b0; left[g] = x0 + move; wide[g] = b1 - b0 + 68; ByteBuffer b = ByteBuffer.allocate(10 + 2 * all.size() + 2 + 5 * count + 3); b.putShort((short) all.size()).putShort((short) (x0 + move)).putShort((short) y0).putShort((short) (x1 + move)).putShort((short) y1); int end = -1; for (int[] r : all) b.putShort((short) (end += r.length / 2)); b.putShort((short) 0); for (int i = 0; i < count; i++) b.put((byte) 1); int was = 0; for (int[] r : all) for (int i = 0; i < r.length; i += 2) { b.putShort((short) (r[i] + move - was)); was = r[i] + move; } was = 0; for (int[] r : all) for (int i = 1; i < r.length; i += 2) { b.putShort((short) (r[i] - was)); was = r[i]; } while (b.position() % 4 != 0) b.put((byte) 0); glyf.write(b.array(), 0, b.position()); most = Math.max(most, count); rings = Math.max(rings, all.size()); X0 = Math.min(X0, x0 + move); X1 = Math.max(X1, x1 + move); Y0 = Math.min(Y0, y0); Y1 = Math.max(Y1, y1);
            } else wide[g] = 300; g++;
        }
        loca[1] = loca[2] = 0; loca[n] = glyf.size(); codes.sort((a, b) -> a[0] - b[0]); TreeMap<String, byte[]> t = new TreeMap<>(); t.put("glyf", glyf.toByteArray()); ByteBuffer b = ByteBuffer.allocate(4 * (n + 1)); for (int l : loca) b.putInt(l); t.put("loca", b.array()); b = ByteBuffer.allocate(4 * n); int top = 0; for (int i = 0; i < n; i++) { b.putShort((short) wide[i]).putShort((short) left[i]); top = Math.max(top, wide[i]); } t.put("hmtx", b.array());
        b = ByteBuffer.allocate(54); b.putInt(0x10000).putInt(0x10000).putInt(0).putInt(0x5f0f3cf5).putShort((short) 3).putShort((short) 1000).putLong(3800000000L).putLong(3800000000L).putShort((short) X0).putShort((short) Y0).putShort((short) X1).putShort((short) Y1).putShort((short) 0).putShort((short) 8).putShort((short) 2).putShort((short) 1).putShort((short) 0); t.put("head", b.array());
        b = ByteBuffer.allocate(36); b.putInt(0x10000).putShort((short) 920).putShort((short) -300).putShort((short) 0).putShort((short) top).putShort((short) 0).putShort((short) 0).putShort((short) X1).putShort((short) 1).position(34); b.putShort((short) n); t.put("hhea", b.array()); b = ByteBuffer.allocate(32); b.putInt(0x10000).putShort((short) n).putShort((short) most).putShort((short) rings).putInt(0).putShort((short) 2); t.put("maxp", b.array());
        int seg = codes.size() + 1, near = Integer.highestOneBit(seg) * 2; b = ByteBuffer.allocate(12 + 16 + 8 * seg); b.putShort((short) 0).putShort((short) 1).putShort((short) 3).putShort((short) 1).putInt(12); b.putShort((short) 4).putShort((short) (16 + 8 * seg)).putShort((short) 0).putShort((short) (2 * seg)).putShort((short) near).putShort((short) (31 - Integer.numberOfLeadingZeros(near / 2))).putShort((short) (2 * seg - near)); for (int[] q : codes) b.putShort((short) q[0]); b.putShort((short) 0xffff).putShort((short) 0); for (int[] q : codes) b.putShort((short) q[0]); b.putShort((short) 0xffff); for (int[] q : codes) b.putShort((short) (q[1] - q[0])); b.putShort((short) 1); for (int i = 0; i < seg; i++) b.putShort((short) 0); t.put("cmap", b.array());
        b = ByteBuffer.allocate(96); b.putShort((short) 3).putShort((short) 480).putShort((short) 400).putShort((short) 5); b.putShort(26, (short) 50); b.putShort(28, (short) 300); b.position(42); b.putInt(1).position(62); b.putShort((short) 0x40).putShort((short) 32).putShort((short) 0x2019).putShort((short) 920).putShort((short) -300).putShort((short) 0).putShort((short) 920).putShort((short) 300).putInt(1).putInt(0).putShort((short) 480).putShort((short) 720).putShort((short) 0).putShort((short) 32).putShort((short) 0); t.put("OS/2", b.array()); b = ByteBuffer.allocate(32); b.putInt(0x30000); b.putShort(8, (short) -100); b.putShort(10, (short) 50); t.put("post", b.array());
        String[] names = {null, "My handwriting", "Regular", "My handwriting", "My handwriting", null, "MyHandwriting-Regular"}; ByteArrayOutputStream text = new ByteArrayOutputStream(); b = ByteBuffer.allocate(6 + 12 * 5); b.putShort((short) 0).putShort((short) 5).putShort((short) 66); for (int i = 0; i < names.length; i++) if (names[i] != null) { byte[] s = names[i].getBytes(StandardCharsets.UTF_16BE); b.putShort((short) 3).putShort((short) 1).putShort((short) 0x409).putShort((short) i).putShort((short) s.length).putShort((short) text.size()); text.write(s); } ByteArrayOutputStream name = new ByteArrayOutputStream(); name.write(b.array()); name.write(text.toByteArray()); t.put("name", name.toByteArray());
        int many = t.size(), high = Integer.highestOneBit(many), at = 12 + 16 * many, size = at; for (byte[] x : t.values()) size += (x.length + 3) / 4 * 4; ByteBuffer o = ByteBuffer.allocate(size); o.putInt(0x10000).putShort((short) many).putShort((short) (high * 16)).putShort((short) (31 - Integer.numberOfLeadingZeros(high))).putShort((short) ((many - high) * 16)); int head = 0; for (Map.Entry<String, byte[]> e : t.entrySet()) { byte[] x = e.getValue(); if (e.getKey().equals("head")) head = at; o.put(e.getKey().getBytes(StandardCharsets.US_ASCII)).putInt(sum(x)).putInt(at).putInt(x.length); int back = o.position(); o.position(at); o.put(x); o.position(back); at += (x.length + 3) / 4 * 4; } o.putInt(head + 8, 0xb1b0afba - sum(o.array())); return o.array();
    }
    private static int sum(byte[] x) { int s = 0; for (int i = 0; i < x.length; i++) s += (x[i] & 255) << 8 * (3 - i % 4); return s; }
}

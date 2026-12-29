package dev.bloodnative.tour;

import android.content.Context;
import android.graphics.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;

/** Fonts, icons, shapes and stickers from the app's own files. Everything is parsed once and kept. */
final class Art {
    private static Context app;
    private static JSONObject icons, shapes, stickers;
    private static final Map<String, Path> paths = new HashMap<>();
    private static final Map<String, Typeface> faces = new HashMap<>();
    static final RectF UNIT = new RectF(0, 0, 100, 100);

    static final class Piece { final Path path; final int color; Piece(Path p, int c) { path = p; color = c; } }
    private static final Map<String, Piece[]> pieces = new HashMap<>();

    static synchronized void open(Context context) {
        if (app != null) return;
        app = context.getApplicationContext();
        icons = json("icons.json"); shapes = json("shapes.json"); stickers = json("stickers.json");
    }

    /** A big file of the app as it lies in there, without a copy of it in memory. */
    static java.nio.ByteBuffer map(String asset) throws IOException {
        try (android.content.res.AssetFileDescriptor f = app.getAssets().openFd(asset); FileInputStream in = f.createInputStream()) {
            return in.getChannel().map(java.nio.channels.FileChannel.MapMode.READ_ONLY, f.getStartOffset(), f.getLength());
        } catch (IOException e) { byte[] all = bytes(asset); java.nio.ByteBuffer b = java.nio.ByteBuffer.allocateDirect(all.length); b.put(all); b.rewind(); return b; }
    }

    static byte[] bytes(String asset) throws IOException {
        try (InputStream in = app.getAssets().open(asset)) { return all(in); }
    }

    static byte[] all(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream(Math.max(8192, in.available()));
        byte[] buffer = new byte[65536];
        for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
        return out.toByteArray();
    }

    static JSONObject json(String asset) {
        try { return new JSONObject(new String(bytes(asset), StandardCharsets.UTF_8)); }
        catch (IOException | JSONException e) { throw new IllegalStateException(asset, e); }
    }

    static synchronized Path shape(String name) {
        Path p = paths.get(name);
        if (p == null) paths.put(name, p = parse(shapes.optString(name, shapes.optString("square"))));
        return p;
    }

    static synchronized Path icon(String name) {
        Path p = paths.get("i:" + name);
        if (p != null) return p;
        p = new Path();
        JSONArray parts = icons.optJSONArray(name);
        for (int i = 0; parts != null && i < parts.length(); i++) p.addPath(parse(parts.optString(i)));
        paths.put("i:" + name, p);
        return p;
    }

    static synchronized Piece[] sticker(String name) {
        Piece[] list = pieces.get(name);
        if (list != null) return list;
        JSONArray raw = stickers.optJSONArray(name);
        list = new Piece[raw == null ? 0 : raw.length()];
        for (int i = 0; i < list.length; i++) {
            JSONArray one = raw.optJSONArray(i);
            list[i] = new Piece(parse(one.optString(0)), Color.parseColor(one.optString(1)));
        }
        pieces.put(name, list);
        return list;
    }

    /** The nearest weight the family has. Letters a font lacks come from the phone's own fonts. */
    static synchronized Typeface face(String family, int weight, boolean italic) {
        String key = family + weight + italic;
        Typeface face = faces.get(key);
        if (face != null) return face;
        if (family.startsWith("own/")) {
            File f = Library.font(family); Typeface own = Typeface.DEFAULT;
            if (f.exists()) try { own = new Typeface.Builder(f).build(); } catch (RuntimeException e) { android.util.Log.w("Canvas", "Not a font: " + f, e); }
            if (own == null) own = Typeface.DEFAULT;
            face = Typeface.create(own, (italic ? Typeface.ITALIC : 0) | (weight >= 600 ? Typeface.BOLD : 0));
            faces.put(key, face);
            return face;
        }
        int found = 0;
        for (int w : new int[]{400, 500, 600, 700, 800}) {
            if (Math.abs(w - weight) < Math.abs(found - weight) && has("fonts/" + family + "-" + w + ".ttf")) found = w;
        }
        Typeface base = Typeface.DEFAULT;
        if (found > 0) base = Typeface.createFromAsset(app.getAssets(), "fonts/" + family + "-" + found + ".ttf");
        boolean fake = found > 0 && weight - found >= 200;
        face = italic || fake ? Typeface.create(base, (italic ? Typeface.ITALIC : 0) | (fake ? Typeface.BOLD : 0)) : base;
        faces.put(key, face);
        return face;
    }

    static synchronized void forget() { faces.clear(); }

    private static Set<String> files;
    private static boolean has(String asset) {
        if (files == null) {
            files = new HashSet<>();
            try { for (String f : app.getAssets().list("fonts")) files.add("fonts/" + f); }
            catch (IOException e) { throw new IllegalStateException(e); }
        }
        return files.contains(asset);
    }

    /** Reads SVG path data. Handles every command, including packed arc flags. */
    static Path parse(String d) {
        Path p = new Path();
        int i = 0, n = d.length();
        char op = 0;
        float x = 0, y = 0, sx = 0, sy = 0, cx = 0, cy = 0;
        char last = 0;
        float[] a = new float[7];
        while (true) {
            while (i < n && (d.charAt(i) == ' ' || d.charAt(i) == ',' || d.charAt(i) == '\n')) i++;
            if (i >= n) break;
            char c = d.charAt(i);
            if (Character.isLetter(c)) { op = c; i++; }
            char up = Character.toUpperCase(op);
            boolean rel = op != up;
            if (up == 'Z') { p.close(); x = sx; y = sy; last = 'Z'; continue; }
            int need = up == 'H' || up == 'V' ? 1 : up == 'S' || up == 'Q' ? 4 : up == 'C' ? 6 : up == 'A' ? 7 : 2;
            for (int k = 0; k < need; k++) {
                while (i < n && (d.charAt(i) == ' ' || d.charAt(i) == ',' || d.charAt(i) == '\n')) i++;
                if (i >= n) return p;
                if (up == 'A' && (k == 3 || k == 4)) { a[k] = d.charAt(i++) - '0'; continue; }
                int from = i;
                if (d.charAt(i) == '-' || d.charAt(i) == '+') i++;
                boolean dot = false;
                while (i < n) {
                    char q = d.charAt(i);
                    if (q == '.' && !dot) dot = true;
                    else if (q == 'e' || q == 'E') { i++; if (i < n && (d.charAt(i) == '-' || d.charAt(i) == '+')) i++; continue; }
                    else if (q < '0' || q > '9') break;
                    i++;
                }
                if (from == i) return p;
                a[k] = Float.parseFloat(d.substring(from, i));
            }
            float bx = rel ? x : 0, by = rel ? y : 0;
            switch (up) {
                case 'M': x = bx + a[0]; y = by + a[1]; p.moveTo(x, y); sx = x; sy = y; op = rel ? 'l' : 'L'; break;
                case 'L': x = bx + a[0]; y = by + a[1]; p.lineTo(x, y); break;
                case 'H': x = bx + a[0]; p.lineTo(x, y); break;
                case 'V': y = by + a[0]; p.lineTo(x, y); break;
                case 'C': p.cubicTo(bx + a[0], by + a[1], bx + a[2], by + a[3], bx + a[4], by + a[5]); cx = bx + a[2]; cy = by + a[3]; x = bx + a[4]; y = by + a[5]; break;
                case 'S': {
                    float qx = last == 'C' || last == 'S' ? 2 * x - cx : x, qy = last == 'C' || last == 'S' ? 2 * y - cy : y;
                    p.cubicTo(qx, qy, bx + a[0], by + a[1], bx + a[2], by + a[3]); cx = bx + a[0]; cy = by + a[1]; x = bx + a[2]; y = by + a[3]; break;
                }
                case 'Q': p.quadTo(bx + a[0], by + a[1], bx + a[2], by + a[3]); cx = bx + a[0]; cy = by + a[1]; x = bx + a[2]; y = by + a[3]; break;
                case 'T': {
                    cx = last == 'Q' || last == 'T' ? 2 * x - cx : x; cy = last == 'Q' || last == 'T' ? 2 * y - cy : y;
                    x = bx + a[0]; y = by + a[1]; p.quadTo(cx, cy, x, y); break;
                }
                case 'A': arc(p, x, y, a[0], a[1], a[2], a[3] != 0, a[4] != 0, bx + a[5], by + a[6]); x = bx + a[5]; y = by + a[6]; break;
                default: return p;
            }
            last = up;
        }
        return p;
    }

    private static void arc(Path p, float x0, float y0, float rx, float ry, float turn, boolean large, boolean sweep, float x1, float y1) {
        if (x0 == x1 && y0 == y1) return;
        rx = Math.abs(rx); ry = Math.abs(ry);
        if (rx == 0 || ry == 0) { p.lineTo(x1, y1); return; }
        double phi = Math.toRadians(turn), cos = Math.cos(phi), sin = Math.sin(phi);
        double dx = (x0 - x1) / 2, dy = (y0 - y1) / 2, u = cos * dx + sin * dy, v = -sin * dx + cos * dy;
        double over = u * u / (rx * rx) + v * v / (ry * ry);
        if (over > 1) { rx *= Math.sqrt(over); ry *= Math.sqrt(over); }
        double top = (double) rx * rx * ry * ry - (double) rx * rx * v * v - (double) ry * ry * u * u;
        double k = Math.sqrt(Math.max(0, top / ((double) rx * rx * v * v + (double) ry * ry * u * u))) * (large == sweep ? -1 : 1);
        double cu = k * rx * v / ry, cv = -k * ry * u / rx;
        double a0 = Math.atan2((v - cv) / ry, (u - cu) / rx), a1 = Math.atan2((-v - cv) / ry, (-u - cu) / rx), da = a1 - a0;
        if (sweep && da < 0) da += 2 * Math.PI;
        if (!sweep && da > 0) da -= 2 * Math.PI;
        double mx = cos * cu - sin * cv + (x0 + x1) / 2.0, my = sin * cu + cos * cv + (y0 + y1) / 2.0;
        int parts = Math.max(1, (int) Math.ceil(Math.abs(da) / (Math.PI / 2) - 1e-6));
        double step = da / parts, t = 4 / 3.0 * Math.tan(step / 4);
        for (int i = 0; i < parts; i++) {
            double a = a0 + i * step, b = a + step;
            double ax = Math.cos(a) - t * Math.sin(a), ay = Math.sin(a) + t * Math.cos(a), bx = Math.cos(b) + t * Math.sin(b), by = Math.sin(b) - t * Math.cos(b);
            double ex = Math.cos(b), ey = Math.sin(b);
            p.cubicTo((float) (cos * rx * ax - sin * ry * ay + mx), (float) (sin * rx * ax + cos * ry * ay + my),
                (float) (cos * rx * bx - sin * ry * by + mx), (float) (sin * rx * bx + cos * ry * by + my),
                i == parts - 1 ? x1 : (float) (cos * rx * ex - sin * ry * ey + mx), i == parts - 1 ? y1 : (float) (sin * rx * ex + cos * ry * ey + my));
        }
    }
}

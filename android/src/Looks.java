package dev.bloodnative.tour;

import android.graphics.*;
import java.io.*;
import java.util.*;
import org.json.*;

/** Looks at a page the way a designer does: what lies behind the words, and which words are in a picture. */
final class Looks {
    private Looks() { }

    /** For every text: the usual color behind it, how busy that is, and how tall the text really is. */
    static JSONArray seen(JSONObject d, int page) throws IOException, JSONException {
        JSONObject p = d.getJSONArray("pages").getJSONObject(page); float w = (float) d.getDouble("width"), h = (float) d.getDouble("height"), k = 480 / Math.max(w, h); Doc doc = new Doc(p, w, h, null); Bitmap b = Bitmap.createBitmap(Math.max(1, Math.round(w * k)), Math.max(1, Math.round(h * k)), Bitmap.Config.ARGB_8888); Canvas c = new Canvas(b); c.scale(k, k);
        Painter paint = new Painter(); paint.wait = true; paint.side = 480; paint.doc = doc; paint.background(c, doc); JSONArray out = new JSONArray(); int[] px = new int[b.getWidth() * b.getHeight()];
        for (Doc.Layer l : doc.layers) {
            if (l.hidden) continue; if (!l.words()) { paint.layer(c, l); continue; } float tall = paint.height(l); b.getPixels(px, 0, b.getWidth(), 0, 0, b.getWidth(), b.getHeight()); int x0 = Math.max(0, (int) ((l.x - l.w / 2) * k)), x1 = Math.min(b.getWidth(), (int) ((l.x + l.w / 2) * k) + 1), y0 = Math.max(0, (int) ((l.y - tall / 2) * k)), y1 = Math.min(b.getHeight(), (int) ((l.y + tall / 2) * k) + 1); long r = 0, g = 0, bl = 0; int n = 0; double sum = 0, two = 0;
            for (int y = y0; y < y1; y++) for (int x = x0; x < x1; x++) { int q = px[y * b.getWidth() + x]; r += q >> 16 & 255; g += q >> 8 & 255; bl += q & 255; float v = Drift.light(q); sum += v; two += v * v; n++; } if (n == 0) continue; out.put(new JSONObject().put("id", l.id).put("tone", 0xff000000L | r / n << 16 | g / n << 8 | bl / n).put("busy", Math.sqrt(Math.max(0, two / n - sum / n * sum / n))).put("h", tall)); paint.layer(c, l);
        }
        return out;
    }

    /** Takes the words out of a picture, so that they can be written again. Places go from 0 to 1 of the picture. */
    static JSONObject unpack(File home, Doc.Layer l) throws Exception {
        Bitmap b = Grimoire.photo(home, l); int w = b.getWidth(), h = b.getHeight(); List<Eyes.Row> rows = new ArrayList<>(); for (Eyes.Row r : Eyes.read(b)) if (r.sure > .6f && !r.text.trim().isEmpty() && r.h * h > 6) rows.add(r); if (rows.isEmpty()) throw new IOException("nothing"); rows.sort((x, y) -> Float.compare(x.y, y.y)); int[] px = Brain.pixels(b); boolean[] hole = new boolean[w * h]; JSONArray out = new JSONArray(); Paint m = new Paint(Paint.ANTI_ALIAS_FLAG);
        for (Eyes.Row r : rows) {
            int x0 = clamp((int) (r.x * w), w), y0 = clamp((int) (r.y * h), h), x1 = clamp((int) ((r.x + r.w) * w), w), y1 = clamp((int) ((r.y + r.h) * h), h); if (x1 - x0 < 4 || y1 - y0 < 4) continue;
            // What lies around the row is the background, and what is furthest from it is the ink.
            int[] edge = {0, 0, 0}; int n = 0; for (int x = x0; x <= x1; x++) for (int y : new int[]{y0, y1}) { int q = px[y * w + x]; edge[0] += q >> 16 & 255; edge[1] += q >> 8 & 255; edge[2] += q & 255; n++; } for (int i = 0; i < 3; i++) edge[i] /= n; int far = 0; for (int y = y0; y <= y1; y++) for (int x = x0; x <= x1; x++) far = Math.max(far, off(px[y * w + x], edge)); long[] sum = new long[3]; int in = 0, all = 0, top = y1, end = y0, lx = x1, rx = x0;
            for (int y = y0; y <= y1; y++) for (int x = x0; x <= x1; x++) { int q = px[y * w + x], o = off(q, edge); all++; if (o > far * .72f) { sum[0] += q >> 16 & 255; sum[1] += q >> 8 & 255; sum[2] += q & 255; in++; } if (o > far * .4f) { top = Math.min(top, y); end = Math.max(end, y); lx = Math.min(lx, x); rx = Math.max(rx, x); } } if (in == 0) continue;
            int grow = Math.max(3, (y1 - y0) / 6); for (int y = Math.max(0, y0 - grow); y <= Math.min(h - 1, y1 + grow); y++) for (int x = Math.max(0, x0 - grow); x <= Math.min(w - 1, x1 + grow); x++) hole[y * w + x] = true; boolean bold = in / (float) Math.max(1, (rx - lx) * (end - top)) > .2f; m.setTypeface(Art.face("inter", bold ? 700 : 400, false)); m.setTextSize(100); float size = 100f * (rx - lx) / Math.max(1, m.measureText(r.text)); size = Math.max((end - top) * .8f, Math.min((end - top) * 1.6f, size));
            out.put(new JSONObject().put("x", (lx + rx) / 2f / w).put("y", (top + end) / 2f / h).put("w", (rx - lx) / (float) w).put("h", (end - top) / (float) h).put("size", size / w).put("text", r.text).put("bold", bold).put("color", 0xff000000L | sum[0] / in << 16 | sum[1] / in << 8 | sum[2] / in));
        }
        if (out.length() == 0) throw new IOException("nothing");
        // Row by row, because the eraser works best on small places.
        for (int i = 0; i < rows.size(); i++) { if (Film.stop) throw new IOException("stopped"); Eyes.Row r = rows.get(i); boolean[] one = new boolean[w * h]; int grow = Math.max(3, (int) (r.h * h / 6)); boolean any = false; for (int y = Math.max(0, (int) (r.y * h) - grow); y <= Math.min(h - 1, (int) ((r.y + r.h) * h) + grow); y++) for (int x = Math.max(0, (int) (r.x * w) - grow); x <= Math.min(w - 1, (int) ((r.x + r.w) * w) + grow); x++) if (hole[y * w + x]) any = one[y * w + x] = true; if (any && !flat(px, w, h, one, r)) try { Brain.fill(px, w, h, one, Brain.model("eraser")); } catch (OutOfMemoryError | Exception e) { Heal.fill(px, w, h, one); } Store.progress((i + 1.0) / rows.size()); }
        String to = Magic.name("photo", b.hasAlpha() ? ".png" : ".jpg"); Store.picture(Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888), b.hasAlpha() ? Bitmap.CompressFormat.PNG : Bitmap.CompressFormat.JPEG, 94, new File(home, to)); return new JSONObject().put("src", to).put("rows", out);
    }
    private static int clamp(int v, int n) { return Math.max(0, Math.min(n - 1, v)); }
    private static int off(int q, int[] e) { return Math.abs((q >> 16 & 255) - e[0]) + Math.abs((q >> 8 & 255) - e[1]) + Math.abs((q & 255) - e[2]); }
    /** Words on one plain color need no model: the color goes over them. */
    private static boolean flat(int[] px, int w, int h, boolean[] hole, Eyes.Row r) {
        int grow = Math.max(3, (int) (r.h * h / 6)), x0 = clamp((int) (r.x * w) - grow, w), x1 = clamp((int) ((r.x + r.w) * w) + grow, w), y0 = clamp((int) (r.y * h) - grow, h), y1 = clamp((int) ((r.y + r.h) * h) + grow, h); int[] lo = {255, 255, 255}, hi = {0, 0, 0}; long[] s = new long[3]; int n = 0;
        for (int y = y0; y <= y1; y++) for (int x = x0; x <= x1; x += y == y0 || y == y1 ? 1 : Math.max(1, x1 - x0)) { int q = px[y * w + x]; int[] v = {q >> 16 & 255, q >> 8 & 255, q & 255}; for (int i = 0; i < 3; i++) { lo[i] = Math.min(lo[i], v[i]); hi[i] = Math.max(hi[i], v[i]); s[i] += v[i]; } n++; } for (int i = 0; i < 3; i++) if (hi[i] - lo[i] > 14) return false; int c = 0xff000000 | (int) (s[0] / n) << 16 | (int) (s[1] / n) << 8 | (int) (s[2] / n); for (int i = 0; i < hole.length; i++) if (hole[i]) px[i] = c; return true;
    }
}

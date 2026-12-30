package dev.bloodnative.tour;

import android.graphics.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import org.json.*;

/** Remembers how a design came to be, one line per change, and shows it as a film. */
final class Steps {
    static final String NAME = ".steps.jsonl"; private static final long MOST = 5 << 20;
    private Steps() { }

    /** Called on the disk thread right after a design was saved. */
    static void add(File at, JSONObject d) {
        File f = new File(at, NAME);
        try {
            byte[] line = (new JSONObject().put("w", d.get("width")).put("h", d.get("height")).put("pages", d.getJSONArray("pages")).toString() + "\n").getBytes(StandardCharsets.UTF_8); if (line.length > MOST / 8) return;
            if (f.length() + line.length > MOST) { List<String> all = read(at); StringBuilder half = new StringBuilder(); for (int i = 0; i < all.size(); i += 2) half.append(all.get(i)).append('\n'); Files.write(f.toPath(), half.toString().getBytes(StandardCharsets.UTF_8)); } Files.write(f.toPath(), line, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException | JSONException | RuntimeException e) { android.util.Log.w("Canvas", "Didn't remember this step", e); }
    }
    static List<String> read(File at) throws IOException { File f = new File(at, NAME); List<String> out = new ArrayList<>(); if (!f.exists()) return out; try (BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8))) { for (String l, was = ""; (l = r.readLine()) != null; was = l) if (!l.isEmpty() && !l.equals(was)) out.add(l); } return out; }

    /** Which page each step is about, in the order things happened. */
    static List<Doc> docs(File at) throws IOException, JSONException {
        List<Doc> out = new ArrayList<>(); Map<Integer, String> before = new HashMap<>(); String last = "";
        for (String l : read(at)) { JSONObject d; try { d = new JSONObject(l); } catch (JSONException e) { continue; } JSONArray p = d.getJSONArray("pages"); for (int i = 0; i < p.length(); i++) { JSONObject one = p.optJSONObject(i); if (one == null) continue; String now = one.toString(); if (now.equals(before.get(i))) continue; before.put(i, now); if (now.equals(last)) continue; last = now; out.add(new Doc(one, (float) d.getDouble("w"), (float) d.getDouble("h"), null)); } }
        return out;
    }

    static JSONObject make(File at, double seconds) throws IOException, JSONException {
        List<Doc> all = docs(at); if (all.size() < 4) throw new IOException("short"); Doc end = all.get(all.size() - 1); int w = Math.round(end.width), h = Math.round(end.height); String to = Magic.name("video", ".mp4");
        JSONObject layer = new JSONObject().put("id", 1).put("kind", "image").put("x", w / 2f).put("y", h / 2f).put("w", w).put("h", h).put("src", NAME).put("clip", "made").put("clip_from", 0).put("clip_to", seconds).put("clip_long", seconds).put("volume", 0), doc = new JSONObject().put("width", w).put("height", h).put("pages", new JSONArray().put(new JSONObject().put("id", 1).put("seconds", seconds).put("layers", new JSONArray().put(layer))));
        Film.mp4(new Reel(doc, at), new File(at, to), Math.min(1080, Math.min(w, h)), 30, Store::progress); return new JSONObject().put("src", to).put("w", w).put("h", h).put("long", seconds);
    }

    /** The film itself: every step gets the same time, and the last one stays for a moment. */
    static final class Making extends Clip {
        private final List<Doc> all; private final Bitmap[] two = new Bitmap[2]; private final int[] who = {-1, -1}; private final Bitmap out; private final Canvas on; private final Painter painter = new Painter(); private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG); private final float scale; private double shown = -1;
        Making(File f, int side) throws IOException {
            try { all = docs(f.getParentFile()); } catch (JSONException e) { throw new IOException(e); } if (all.isEmpty()) throw new IOException("short"); Doc end = all.get(all.size() - 1); scale = Math.min(1080, side) / Math.max(end.width, end.height); w = Math.max(2, Math.round(end.width * scale)); h = Math.max(2, Math.round(end.height * scale)); out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); on = new Canvas(out); painter.wait = true; painter.home = f.getParentFile(); painter.side = Math.max(w, h); seconds = 8;
        }
        private Bitmap page(int i) { for (int k = 0; k < 2; k++) if (who[k] == i) return two[k]; int k = who[0] < who[1] ? 0 : 1; if (two[k] == null) two[k] = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); two[k].eraseColor(0xffffffff); Canvas c = new Canvas(two[k]); Doc d = all.get(i); float s = Math.min(w / d.width, h / d.height); c.translate((w - d.width * s) / 2, (h - d.height * s) / 2); c.scale(s, s); painter.page(c, d, false); who[k] = i; return two[k]; }
        @Override boolean seek(double t) {
            if (Math.abs(t - shown) < 1e-6) return false; shown = t; double go = Math.max(.5, seconds - 1.4), at = Math.min(all.size() - 1, Math.max(0, t / go * all.size())); int i = (int) at; float p = (float) (at - i) * 2.4f; Bitmap now = page(i); if (i > 0 && p < 1) { on.drawBitmap(page(i - 1), 0, 0, null); paint.setAlpha(Math.round(255 * p * p * (3 - 2 * p))); on.drawBitmap(now, 0, 0, paint); } else on.drawBitmap(now, 0, 0, null);
            if (px == null) px = new int[w * h]; out.getPixels(px, 0, w, 0, 0, w, h); return true;
        }
        @Override public void close() { for (Bitmap b : two) if (b != null) b.recycle(); out.recycle(); }
    }
}

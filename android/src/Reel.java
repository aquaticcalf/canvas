package dev.bloodnative.tour;

import android.graphics.*;
import java.io.*;
import java.util.*;
import org.json.*;

/** A design as a film: its pages one after the other, what moves on them, and what is heard. */
final class Reel {
    /** A page without clips stays this long. The same number is in model.blood. */
    static final double REST = 5;
    final JSONObject json; final File home;
    final float width, height;
    final List<Doc> pages = new ArrayList<>();
    /** When each page starts, and the end after the last. */
    final double[] starts;

    Reel(JSONObject d, File home) {
        json = d; this.home = home;
        width = (float) d.optDouble("width", 1080); height = (float) d.optDouble("height", 1080);
        JSONArray list = d.optJSONArray("pages"); int n = list == null ? 0 : list.length();
        starts = new double[n + 1];
        for (int i = 0; i < n; i++) { JSONObject p = list.optJSONObject(i); pages.add(new Doc(p, width, height, null)); starts[i + 1] = starts[i] + seconds(p, pages.get(i)); }
    }

    double seconds() { return starts[starts.length - 1]; }
    int page(double t) { int i = pages.size() - 1; while (i > 0 && t < starts[i]) i--; return i; }

    /** How long a page stays: what was chosen, or as long as its longest clip. */
    static double seconds(JSONObject p, Doc d) {
        double own = p.optDouble("seconds", 0); if (own > 0) return own;
        double most = 0;
        for (Doc.Layer l : d.layers) if (l.moves() && !l.hidden) most = Math.max(most, l.starts + (l.clipTo - l.clipFrom) / l.speed);
        return most > .1 ? most : REST;
    }

    /** Where a clip is when its page has been shown for t seconds. Short clips start over. */
    static double inside(Doc.Layer l, double t) {
        double long_ = Math.max(.02, l.clipTo - l.clipFrom), p = Math.max(0, t - l.starts) * l.speed;
        return l.clipFrom + (p >= long_ ? p % long_ : p);
    }

    boolean moves() { for (Doc d : pages) if (moves(d)) return true; return false; }
    static boolean moves(Doc d) { for (Doc.Layer l : d.layers) if (!l.hidden && l.alive()) return true; return false; }
    boolean sounds() { return !tracks(false).isEmpty(); }

    List<Sounds.Track> tracks(boolean wait) {
        List<Sounds.Track> all = Sounds.tracks(json.optJSONArray("sounds"), home, wait);
        for (int i = 0; i < pages.size(); i++) for (Doc.Layer l : pages.get(i).layers) {
            if (!l.clip.equals("video") || l.hidden || l.volume <= 0) continue;
            File f = new File(home, l.src); Sounds.Pcm p = wait ? Sounds.get(f) : Sounds.peek(f);
            if (p == null) { if (!wait) Sounds.prepare(f, null); continue; }
            Sounds.Track t = new Sounds.Track(); t.pcm = p; t.at = starts[i] + l.starts; t.end = l.ends > 0 ? Math.min(starts[i + 1], starts[i] + l.ends) : starts[i + 1]; t.from = l.clipFrom; t.to = l.clipTo; t.speed = l.speed; t.volume = l.volume; t.again = true;
            // A few thousandths of a second, so that a cut never clicks.
            t.fadeIn = t.fadeOut = .012;
            all.add(t);
        }
        return all;
    }

    /** The open videos of one page. */
    static final class Clips implements Closeable {
        private static final class One { Clip clip; Bitmap[] of = new Bitmap[3]; int turn; int[] work; String look = ""; }
        private final Map<Long, One> open = new HashMap<>();
        private final File home; private final int side;
        /** How many dots one step of the design gets. With 0 every clip is as big as `side`. */
        private final float scale;
        Clips(File home, int side, float scale) { this.home = home; this.side = side; this.scale = scale; }
        /** No more dots than will be seen. Shrinking twice makes fine lines crawl. */
        private int side(Doc.Layer l) { return scale <= 0 ? side : Math.max(32, Math.min(side, (int) Math.ceil(scale * Math.max(l.w / Math.max(.05f, l.cropW), l.h / Math.max(.05f, l.cropH))))); }

        /** The clip's picture at a moment of its page. The same bitmap comes back while nothing changed. */
        Bitmap at(Doc.Layer l, double t) {
            One o = open.get(l.id);
            try {
                String of = l.src + "|" + l.clip;
                if (o != null && !o.look.startsWith(of + "|")) { if (o.clip != null) o.clip.close(); o = null; }
                if (o == null) { open.put(l.id, o = new One()); o.look = of + "|"; o.clip = Clip.open(new File(home, l.src), l.clip, side(l)); }
                if (o.clip == null) return null;
                boolean fresh = o.clip.seek(inside(l, t));
                String look = of + "|" + l.look;
                if (!fresh && look.equals(o.look) && o.of[o.turn] != null) return o.of[o.turn];
                o.look = look;
                int w = o.clip.w, h = o.clip.h; int[] px = o.clip.px;
                if (px == null) return null;
                float[] fx = Fx.mix(l.fx, l.filter, l.filterAmount); boolean duo = l.duoA != 0 || l.duoB != 0;
                if (!Fx.plain(fx) || duo) { if (o.work == null) o.work = new int[px.length]; System.arraycopy(px, 0, o.work, 0, px.length); Fx.apply(o.work, w, h, fx, l.duoA, l.duoB); px = o.work; }
                // Three in turn, because the screen may still be reading the one before.
                o.turn = (o.turn + 1) % 3;
                Bitmap b = o.of[o.turn];
                if (b == null) b = o.of[o.turn] = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                if (l.clip.equals("video")) b.setHasAlpha(false);
                b.setPixels(px, 0, w, 0, 0, w, h);
                return b;
            } catch (IOException | RuntimeException e) {
                android.util.Log.w("Canvas", "A clip stopped", e);
                if (o != null) { if (o.clip != null) o.clip.close(); o.clip = null; o.look = l.src + "|" + l.clip + "|"; return o.of[o.turn]; }
                return null;
            }
        }
        /** Closes the clips that aren't on this page, because phones can only play a few at a time. */
        void keep(Doc d) { open.entrySet().removeIf(e -> { if (d.find(e.getKey()) != null) return false; if (e.getValue().clip != null) e.getValue().clip.close(); return true; }); }
        @Override public void close() { for (One o : open.values()) if (o.clip != null) o.clip.close(); open.clear(); }
    }

    /** Draws moments of the film into one bitmap. What stands still is drawn once and kept. */
    static final class Frames implements Closeable {
        final Bitmap out; private final Canvas canvas; private final Reel reel; private final boolean clear; private final Clips clips; private final float scale;
        private final Painter painter = new Painter(); private int page = -1; private final List<Object> parts = new ArrayList<>();
        final int[] px;
        Frames(Reel reel, int w, int h, boolean clear) {
            this.reel = reel; this.clear = clear; scale = w / reel.width;
            out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); canvas = new Canvas(out); px = new int[w * h];
            painter.wait = true; painter.side = Math.max(480, Math.min(2048, Math.round(Math.max(w, h) * 1.25f)));
            clips = new Clips(reel.home, 2 * Math.max(w, h), scale);
        }
        private void part(Doc d) {
            parts.clear(); painter.last.clear(); clips.keep(d);
            Bitmap still = Bitmap.createBitmap(out.getWidth(), out.getHeight(), Bitmap.Config.ARGB_8888); Canvas c = new Canvas(still); c.scale(scale, out.getHeight() / reel.height);
            painter.time = -1; painter.film = null;
            if (!clear) painter.background(c, d);
            boolean first = true, any = true;
            for (Doc.Layer l : d.layers) {
                if (l.hidden) continue;
                // Blending needs what is below it, so it only joins the first stack.
                if (l.alive() || !first && Painter.blend(l.blend) != null) {
                    if (any) parts.add(still);
                    parts.add(l); first = false; any = false; still = null;
                } else {
                    if (still == null) { still = Bitmap.createBitmap(out.getWidth(), out.getHeight(), Bitmap.Config.ARGB_8888); c = new Canvas(still); c.scale(scale, out.getHeight() / reel.height); any = true; }
                    painter.layer(c, l);
                }
            }
            if (any && still != null) parts.add(still);
        }
        /** True when this moment looks different from the one before. */
        void draw(double t) {
            int p = reel.page(t); Doc d = reel.pages.get(p); double in = t - reel.starts[p];
            if (p != page) { part(d); page = p; }
            out.eraseColor(0);
            painter.time = (float) in; painter.film = clips;
            for (Object o : parts) {
                if (o instanceof Bitmap) canvas.drawBitmap((Bitmap) o, 0, 0, null);
                else { canvas.save(); canvas.scale(scale, out.getHeight() / reel.height); painter.layer(canvas, (Doc.Layer) o); canvas.restore(); }
            }
        }
        int[] pixels() { out.getPixels(px, 0, out.getWidth(), 0, 0, out.getWidth(), out.getHeight()); return px; }
        @Override public void close() { clips.close(); }
    }
}

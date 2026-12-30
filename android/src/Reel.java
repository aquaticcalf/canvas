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
    /** How each page comes in, and when the beat falls. */
    final String[] turns; final double[] beats;
    static final double TURN = .6;

    Reel(JSONObject d, File home) {
        json = d; this.home = home;
        width = (float) d.optDouble("width", 1080); height = (float) d.optDouble("height", 1080);
        JSONArray list = d.optJSONArray("pages"); int n = list == null ? 0 : list.length();
        starts = new double[n + 1]; turns = new String[n];
        for (int i = 0; i < n; i++) { JSONObject p = list.optJSONObject(i); turns[i] = i == 0 ? "" : p.optString("turn"); pages.add(new Doc(p, width, height, null)); starts[i + 1] = starts[i] + seconds(p, pages.get(i)); }
        beats = beats(d.optJSONArray("sounds"));
    }
    /** The beats of every sound that has them, in seconds of the film. */
    static double[] beats(JSONArray sounds) {
        List<Double> all = new ArrayList<>();
        for (int i = 0; sounds != null && i < sounds.length(); i++) { JSONObject o = sounds.optJSONObject(i); JSONArray b = o == null ? null : o.optJSONArray("beats"); double at = o == null ? 0 : o.optDouble("at"), from = o == null ? 0 : o.optDouble("from"), to = o == null ? 0 : o.optDouble("to"); for (int j = 0; b != null && j < b.length(); j++) { double t = b.optDouble(j); if (t >= from && t < to) all.add(at + t - from); } }
        Collections.sort(all); double[] out = new double[all.size()]; for (int i = 0; i < out.length; i++) out[i] = all.get(i); return out;
    }
    /** Seconds since the last beat, or a lot when there is none. */
    float since(double t) { int i = Arrays.binarySearch(beats, t + 1e-4); if (i < 0) i = -i - 2; return i < 0 ? 99 : (float) (t - beats[i]); }
    private List<Loud> loud;
    /** How loud the low, middle and high tones of the music are, from 0 to 1. */
    float[] loud(double t) { if (loud == null) loud = Loud.of(json.optJSONArray("sounds"), home); return Loud.at(loud, t); }
    double turn(int page) { return page < turns.length && !turns[page].isEmpty() ? Math.min(TURN, (starts[page + 1] - starts[page]) * .8) : 0; }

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
        if (l.frozen) return l.clipFrom;
        double long_ = Math.max(.02, l.clipTo - l.clipFrom), p = Math.max(0, t - l.starts) * l.speed; if (p >= long_) p %= long_;
        float[] ramp = Beat.ramp(l.ramp);
        return l.clipFrom + (ramp == null ? p : Beat.along(ramp, p / long_) * long_);
    }

    boolean moves() { for (Doc d : pages) if (moves(d)) return true; return false; }
    static boolean moves(Doc d) { if (!d.live.isEmpty() && d.photo == null) return true; for (Doc.Layer l : d.layers) if (!l.hidden && l.alive()) return true; return false; }
    boolean sounds() { return !tracks(false).isEmpty(); }

    List<Sounds.Track> tracks(boolean wait) {
        List<Sounds.Track> all = Sounds.tracks(json.optJSONArray("sounds"), home, wait);
        for (int i = 0; i < pages.size(); i++) for (Doc.Layer l : pages.get(i).layers) {
            if (!l.clip.equals("video") || l.hidden || l.volume <= 0 || l.frozen) continue;
            File f = new File(home, l.src); Sounds.Pcm p = wait ? Sounds.get(f, l.voice) : Sounds.peek(f, l.voice);
            if (p == null) { if (!wait) Sounds.prepare(f, l.voice, null); continue; }
            Sounds.Track t = new Sounds.Track(); t.pcm = p; t.at = starts[i] + l.starts; t.end = l.ends > 0 ? Math.min(starts[i + 1], starts[i] + l.ends) : starts[i + 1]; t.from = l.clipFrom; t.to = l.clipTo; t.speed = l.speed; t.volume = l.volume; t.again = true; t.talk = true; t.ramp = Beat.ramp(l.ramp);
            // A few thousandths of a second, so that a cut never clicks.
            t.fadeIn = t.fadeOut = .012;
            all.add(t);
        }
        Sounds.duck(all, seconds());
        return all;
    }

    /** The open videos of one page. */
    static final class Clips implements Closeable {
        private static final class One { Clip clip; Echo echo; Bitmap[] of = new Bitmap[3]; int turn; int[] work; String look = ""; }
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
                Spell past = l.spell("trail") != null ? l.spell("trail") : l.spell("slice");
                if (past != null && !l.frozen) { if (o.work == null) o.work = new int[px.length]; if (o.echo == null) o.echo = new Echo(w, h); if (o.echo.wear(o.clip, past, inside(l, t), l.clipFrom, o.work)) px = o.work; } else o.echo = null;
                float[] fx = Fx.mix(l.fx, l.filter, l.filterAmount); boolean duo = l.duoA != 0 || l.duoB != 0, through = l.keyColor != 0;
                if (!Fx.plain(fx) || duo || l.keyColor != 0 || !l.matteHow.isEmpty() || l.painted()) { if (o.work == null) o.work = new int[px.length]; if (px != o.work) System.arraycopy(px, 0, o.work, 0, px.length); Fx.key(o.work, h, l.keyColor, l.keyNear); if (!Fx.plain(fx) || duo) Fx.apply(o.work, w, h, fx, l.duoA, l.duoB); if (l.painted()) try { Spell.cast(o.work, w, h, l, home, l.src + l.clipFrom); } catch (IOException | RuntimeException e) { android.util.Log.w("Canvas", "The magic failed", e); } if (!l.matteHow.isEmpty()) try { through = Matte.read(new File(home, l.matte)).wear(o.work, w, h, l.matteHow, inside(l, t)); } catch (IOException e) { android.util.Log.w("Canvas", "Nobody to follow", e); } px = o.work; }
                // Three in turn, because the screen may still be reading the one before.
                o.turn = (o.turn + 1) % 3;
                Bitmap b = o.of[o.turn];
                if (b == null) b = o.of[o.turn] = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                if (l.clip.equals("video")) b.setHasAlpha(through);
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
        private final Painter painter = new Painter(); private int page = -1; private Bitmap before; private final List<Object> parts = new ArrayList<>();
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
            painter.time = -1; painter.film = null; painter.doc = d;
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
            // The page before stays for a moment, so that this one can come in over it.
            if (p != page) { before = page >= 0 && p == page + 1 && reel.turn(p) > 0 ? out.copy(Bitmap.Config.ARGB_8888, false) : null; part(d); page = p; }
            if (before != null && in >= reel.turn(p)) before = null;
            out.eraseColor(0);
            painter.time = (float) in; painter.film = clips; painter.since = reel.since(t); painter.loud = reel.loud(t);
            if (before != null) painter.turning(canvas, reel.turns[p], (float) (in / reel.turn(p)), before, out.getWidth(), out.getHeight(), this::now); else now();
        }
        private void now() {
            for (Object o : parts) {
                if (o instanceof Bitmap) canvas.drawBitmap((Bitmap) o, 0, 0, null);
                else { canvas.save(); canvas.scale(scale, out.getHeight() / reel.height); painter.layer(canvas, (Doc.Layer) o); canvas.restore(); }
            }
        }
        int[] pixels() { out.getPixels(px, 0, out.getWidth(), 0, 0, out.getWidth(), out.getHeight()); return px; }
        @Override public void close() { clips.close(); }
    }
}

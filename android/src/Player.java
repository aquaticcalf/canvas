package dev.bloodnative.tour;

import android.content.Context;
import android.graphics.Bitmap;
import android.media.*;
import android.os.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

/** Plays the open design on the stage. The sound sets the pace, and the pictures follow it. */
final class Player {
    private static final Handler main = new Handler(Looper.getMainLooper());
    private static final ExecutorService frames = Executors.newSingleThreadExecutor(r -> new Thread(r, "frames"));
    private static final AtomicInteger turn = new AtomicInteger();
    private static Reel reel; private static Object reelOf;
    /** Where the playhead is, in seconds of the whole film. */
    private static double head;
    private static volatile boolean playing, waiting;
    private static boolean open;
    private static volatile long base;
    private static volatile double from;
    private static Reel.Clips clips;
    static final Set<Runnable> watchers = new LinkedHashSet<>();

    static Reel reel() {
        Object d = Store.doc;
        if (d == null) return null;
        if (reel == null || reelOf != d) { reel = new Reel(Store.doc, Photos.folder); reelOf = d; }
        return reel;
    }
    static boolean playing() { return playing; }
    /** The page shows itself as it is at the playhead, not as it is while editing. */
    static boolean live() { return playing || open; }

    static double time() {
        if (!playing) return head;
        return waiting ? from : from + (System.nanoTime() - base) / 1e9;
    }

    /** Opens or closes the timeline. */
    static void timeline(boolean yes) {
        if (open == yes) return;
        open = yes;
        Reel r = reel();
        if (yes && r != null) { int p = Store.now.page(); if (r.page(head) != p || head > r.seconds()) head = r.starts[Math.min(p, r.starts.length - 1)]; seek(head); r.tracks(false); }
        else if (!playing) rest();
    }

    static void changed() { if (open && !playing) main.post(() -> { if (open && !playing) seek(head); }); }

    static void toggle(boolean muted) { if (playing) stop(); else play(muted); }

    /** Shows a moment of the page, to see what was just chosen. */
    static void taste(double at) {
        Reel r = reel(); if (r == null || open) return;
        if (playing) stop();
        int p = Math.min(Store.now.page(), r.pages.size() - 1); double end = p + 1 < r.pages.size() ? r.starts[p + 1] : r.seconds();
        play(true, Math.min(r.starts[p] + at, end - .1), Math.min(end, r.starts[p] + at + 2.2));
    }
    private static volatile double until;
    static void play(boolean muted) { play(muted, -1, 0); }
    private static void play(boolean muted, double at, double end) {
        Reel r = reel(); Stage s = Stage.live;
        if (r == null || s == null || r.pages.isEmpty()) return;
        hush();
        if (!open) head = r.starts[Math.min(Store.now.page(), r.pages.size() - 1)];
        if (at >= 0) head = at;
        if (head >= r.seconds() - .05) head = 0;
        until = end;
        from = head; playing = true; int mine = turn.incrementAndGet();
        waiting = true; base = System.nanoTime();
        s.playing(r.page(head));
        s.send.send("topPlaying", "on", true, "page", (double) r.page(head));
        new Thread(() -> sound(r, mine, muted), "sound").start();
        frames.execute(() -> {
            Reel.Clips c = clips(r);
            while (playing && turn.get() == mine) {
                long began = System.nanoTime();
                double t = time(), last = until > 0 ? until : Sounds.recording() ? Double.MAX_VALUE : r.seconds();
                // The end comes even when the screen isn't being drawn.
                if (t >= last + .1) { main.post(() -> { if (turn.get() == mine) stop(); }); return; }
                show(r, c, t);
                long left = 30 - (System.nanoTime() - began) / 1_000_000;
                try { if (left > 0) Thread.sleep(left); } catch (InterruptedException e) { return; }
            }
        });
        s.invalidate(); tell();
    }

    static void stop() {
        if (!playing) return;
        head = Math.max(0, time()); playing = false; turn.incrementAndGet();
        Reel r = reel(); if (r != null && head >= r.seconds()) head = 0;
        Stage s = Stage.live;
        if (s != null) s.send.send("topPlaying", "on", false, "page", (double) Store.now.page());
        if (open) seek(head); else rest();
        tell();
    }

    /** Back to how the page looks while editing. */
    private static void rest() {
        turn.incrementAndGet();
        frames.execute(() -> { if (!live() && clips != null) { clips.close(); clips = null; } });
        Stage s = Stage.live; if (s != null) s.still();
    }
    static void close() { open = false; if (playing) stop(); else rest(); head = 0; reel = null; reelOf = null; hush(); }

    private static Reel.Clips clips(Reel r) { if (clips == null) clips = new Reel.Clips(r.home, 900, 0); return clips; }

    static void seek(double t) {
        Reel r = reel(); Stage s = Stage.live;
        if (r == null || s == null) return;
        if (playing) stop();
        head = Math.max(0, Math.min(r.seconds() - .001, t));
        int p = r.page(head);
        if (p != Store.now.page()) { Store.now.turn(p); s.send.send("topPlaying", "on", false, "page", (double) p); }
        s.invalidate(); tell();
        int mine = turn.incrementAndGet(); double at = head;
        frames.execute(() -> { if (turn.get() == mine && live()) show(r, clips(r), at); });
    }

    private static final class Shown { final int page; final Map<Long, Bitmap> of; Shown(int page, Map<Long, Bitmap> of) { this.page = page; this.of = of; } }
    private static final java.util.concurrent.atomic.AtomicReference<Shown> fresh = new java.util.concurrent.atomic.AtomicReference<>();
    private static void show(Reel r, Reel.Clips c, double t) {
        int p = r.page(t); Doc d = r.pages.get(p);
        c.keep(d);
        Map<Long, Bitmap> now = new HashMap<>();
        for (Doc.Layer l : d.layers) if (l.moves() && !l.hidden) { Bitmap b = c.at(l, t - r.starts[p]); if (b != null) now.put(l.id, b); }
        // Only the newest frames wait for the screen. A slow phone skips some instead of falling behind.
        if (fresh.getAndSet(new Shown(p, now)) == null) main.post(() -> { Shown f = fresh.getAndSet(null); Stage s = Stage.live; if (f != null && s != null && live()) s.frames(f.page, f.of); });
    }

    /** Called for every picture on the screen while the film plays. */
    static double beat() {
        Reel r = reel; double t = time();
        if (playing && r != null) {
            if (until > 0 && t >= until) { main.post(Player::stop); return until - .001; }
            if (t >= r.seconds() && !Sounds.recording()) { main.post(Player::stop); return r.seconds() - .001; }
            int p = r.page(t);
            if (p != Store.now.page()) { if (p == Store.now.page() + 1 && r.turn(p) > 0 && Stage.live != null) Stage.live.leave(r.turns[p], (float) (r.starts[p] - r.starts[p - 1] - .001)); Store.now.turn(p); if (Stage.live != null) Stage.live.send.send("topPlaying", "on", true, "page", (double) p); }
        }
        return t;
    }
    static float[] loud(double t) { Reel r = reel; return r == null ? Loud.QUIET : r.loud(t); }
    static float since(double t) { Reel r = reel; return r == null ? 99 : r.since(t); }
    /** How far a page has come in, from 0 to 1. */
    static float turned(double t) { Reel r = reel; if (r == null || !playing || r.pages.isEmpty()) return 1; int p = r.page(t); double d = r.turn(p); return d <= 0 ? 1 : (float) Math.min(1, (t - r.starts[p]) / d); }
    /** Shows how one page comes in after another. */
    static void tasteTurn(int p) { Reel r = reel(); if (r == null || p < 1 || p >= r.pages.size()) return; if (playing) stop(); play(true, Math.max(r.starts[p - 1], r.starts[p] - .7), Math.min(r.starts[p + 1], r.starts[p] + 1.3)); }
    /** Seconds since the page that shows at t began. */
    static float inside(double t) { Reel r = reel(); if (r == null) return 0; int p = r.page(t); double s = t - r.starts[p];
        // Standing still on the start of a page would show it before anything has arrived, so it shows how it looks after that.
        return (float) (!playing && s < .001 ? Math.min(.75, r.seconds() - t - .001) : s); }

    private static void sound(Reel r, int mine, boolean muted) {
        android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_AUDIO);
        List<Sounds.Track> tracks = muted ? new ArrayList<>() : r.tracks(true);
        if (turn.get() != mine) return;
        if (tracks.isEmpty()) { base = System.nanoTime(); waiting = false; return; }
        AudioTrack a = null;
        try {
            int size = Math.max(AudioTrack.getMinBufferSize(Sounds.RATE, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT), Sounds.RATE / 10 * 4);
            a = new AudioTrack.Builder().setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MOVIE).build())
                .setAudioFormat(new AudioFormat.Builder().setSampleRate(Sounds.RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build())
                .setBufferSizeInBytes(size).setTransferMode(AudioTrack.MODE_STREAM).build();
            a.play();
            float[] mixed = new float[2 * 960]; short[] out = new short[2 * 960]; long start = Math.round(from * Sounds.RATE), done = 0, began = System.nanoTime(); AudioTimestamp ts = new AudioTimestamp();
            while (playing && turn.get() == mine) {
                Sounds.mix(tracks, start + done, mixed, 960);
                for (int i = 0; i < out.length; i++) out[i] = (short) mixed[i];
                if (a.write(out, 0, out.length) < 0) break;
                done += 960;
                long now = System.nanoTime();
                if (a.getTimestamp(ts) && ts.framePosition > 0) {
                    // What is heard this moment decides what is seen.
                    long want = ts.nanoTime - ts.framePosition * 1_000_000_000L / Sounds.RATE;
                    if (waiting || Math.abs(want - base) > 120_000_000L) base = want; else base += (want - base) / 8;
                    waiting = false;
                } else if (waiting && now - began > 500_000_000L) { base = now; waiting = false; }
            }
        } catch (RuntimeException e) { android.util.Log.w("Canvas", "No sound", e); }
        finally { if (a != null) { try { a.pause(); a.flush(); } catch (IllegalStateException e) { /* never started */ } a.release(); } }
        if (waiting && turn.get() == mine) { base = System.nanoTime(); waiting = false; }
    }

    private static void tell() { for (Runnable w : new ArrayList<>(watchers)) w.run(); }

    // ---- listening to one sound before choosing it

    private static MediaPlayer one;
    static void listen(Context c, String src) {
        hush();
        if (src.isEmpty()) return;
        if (playing) stop();
        MediaPlayer m = new MediaPlayer(); one = m;
        try {
            m.setDataSource(Library.sound(c, src).getPath());
            m.setOnCompletionListener(x -> heard(x));
            m.setOnErrorListener((x, a, b) -> { heard(x); return true; });
            m.prepare(); m.start();
        } catch (IOException | RuntimeException e) { heard(m); }
    }
    private static void heard(MediaPlayer m) { if (one != m) return; hush(); if (Stage.live != null) Stage.live.send.send("topHeard"); }
    static void hush() { MediaPlayer m = one; one = null; if (m != null) m.release(); }
}

package dev.bloodnative.tour;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** Hears what is said and when, in English, with a small Whisper that lives in the app. */
final class Ears {
    private static native long open(ByteBuffer model);
    private static native void close(long at);
    private static native int part();
    static native void stop();
    private static native byte[] hear(long at, float[] sound, int threads);

    static final class Word { final String text; final double from; double to; Word(String t, double a, double b) { text = t; from = a; to = b; } }
    private static boolean ready;

    /** Phones since 2018 or so have faster sums for this, and the older ones would trip over them. */
    private static synchronized void load() throws IOException {
        if (ready) return; boolean quick = false;
        try { String all = new String(Files.readAllBytes(Paths.get("/proc/cpuinfo")), StandardCharsets.UTF_8); quick = all.contains("asimddp") && all.contains("asimdhp"); } catch (IOException | RuntimeException e) { /* The slower one works everywhere. */ }
        try { if (quick) try { System.loadLibrary("ears82"); ready = true; return; } catch (UnsatisfiedLinkError e) { /* Then the other one. */ } System.loadLibrary("ears"); ready = true; } catch (UnsatisfiedLinkError e) { throw new IOException(e); }
    }

    /** The words between two moments of a sound, in seconds of the file. */
    static List<Word> words(Sounds.Pcm p, double from, double to, Brain.Told told, Brain.BooleanSupplier halt) throws IOException {
        load(); int a = Math.max(0, (int) (from * 16000)), b = Math.min(p.frames / 3, (int) (to * 16000)); if (b - a < 1600) return Collections.emptyList();
        // Three samples become one. A second of silence at the end keeps the last word whole.
        float[] x = new float[Math.max(b - a, 0) + 16000]; for (int i = a; i < b; i++) { int s = 0; for (int k = 0; k < 6; k++) s += p.of.get(6 * i + k); x[i - a] = s / (6 * 32768f); }
        long at = open(Art.map("models/ears.bin")); if (at == 0) throw new IOException("The ears did not open");
        Timer clock = new Timer(true); clock.schedule(new TimerTask() { @Override public void run() { if (halt.getAsBoolean()) Ears.stop(); else told.at(part() / 100.0); } }, 300, 300);
        byte[] got; try { got = hear(at, x, Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors() / 2))); } finally { clock.cancel(); close(at); }
        if (got == null) throw new IOException(halt.getAsBoolean() ? "stopped" : "deaf");
        return read(new String(got, StandardCharsets.UTF_8), from, to);
    }

    /** Puts the pieces together into words. The time of a piece is when it has been said, so a word begins when the piece before it is done. */
    static List<Word> read(String lines, double from, double to) {
        List<Word> out = new ArrayList<>(); StringBuilder now = new StringBuilder(); double begins = 0, last = -1; boolean skip = false;
        for (String line : (lines + "-1 0 0 1| \n").split("\n")) {
            int cut = line.indexOf('|'); if (cut < 0) continue; String[] n = line.substring(0, cut).split(" "); String text = line.substring(cut + 1), s = text.trim(); long d = Long.parseLong(n[0]);
            double t = d >= 0 ? d / 100.0 : Math.max(last, Long.parseLong(n[2]) / 100.0);
            if (text.startsWith(" ") && now.length() > 0) { out.add(new Word(now.toString(), from + begins, Math.min(to, from + Math.max(last, begins + .08)))); now.setLength(0); }
            // [music] and (laughs) are not words.
            if (s.startsWith("[") || s.startsWith("(")) skip = true;
            if (!skip && !s.isEmpty()) { if (now.length() == 0) begins = Math.max(0, last < 0 ? t - .4 : Math.max(last, t - .5)); now.append(s); }
            if (s.endsWith("]") || s.endsWith(")")) skip = false;
            if (!s.isEmpty()) last = Math.max(last, t);
        }
        return out;
    }
}

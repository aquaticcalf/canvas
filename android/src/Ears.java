package dev.bloodnative.tour;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;

/** Hears what is said and when, in English, with Telegram's tinyasr, which lives in the app. */
final class Ears {
    private static native long open(ByteBuffer model, ByteBuffer speaking);
    private static native void close(long at);
    private static native int part();
    static native void stop();
    private static native byte[] hear(long at, float[] sound, int threads);

    static final class Word { final String text; final double from, to; Word(String t, double a, double b) { text = t; from = a; to = b; } }
    private static boolean ready;
    private static synchronized void load() throws IOException { if (!ready) try { System.loadLibrary("ears"); ready = true; } catch (UnsatisfiedLinkError e) { throw new IOException(e); } }

    /** The words between two moments of a sound, in seconds of the file. */
    static List<Word> words(Sounds.Pcm p, double from, double to, Brain.Told told, Brain.BooleanSupplier halt) throws IOException {
        load(); int a = Math.max(0, (int) (from * 16000)), b = Math.min(p.frames / 3, (int) (to * 16000)); if (b - a < 1600) return Collections.emptyList();
        // Three samples become one.
        float[] x = new float[b - a]; for (int i = a; i < b; i++) { int s = 0; for (int k = 0; k < 6; k++) s += p.of.get(6 * i + k); x[i - a] = s / (6 * 32768f); }
        level(x);
        long at = open(Art.map("models/ears.bin"), Art.map("models/speaking.onnx")); if (at == 0) throw new IOException("The ears did not open");
        Timer clock = new Timer(true); clock.schedule(new TimerTask() { @Override public void run() { if (halt.getAsBoolean()) Ears.stop(); else told.at(part() / 100.0); } }, 300, 300);
        byte[] got; try { got = hear(at, x, Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors() / 2))); } finally { clock.cancel(); close(at); }
        if (got == null) throw new IOException(halt.getAsBoolean() ? "stopped" : "deaf");
        List<Word> out = new ArrayList<>();
        try {
            JSONArray l = new JSONArray(new String(got, StandardCharsets.UTF_8));
            for (int i = 0; i < l.length(); i++) { JSONObject w = l.getJSONObject(i); String t = w.getString("text").trim(); double f = from + w.getDouble("start"); if (!t.isEmpty()) out.add(new Word(t, f, Math.min(to, Math.max(f + .08, from + w.getDouble("end"))))); }
        } catch (JSONException e) { throw new IOException(e); }
        return out;
    }

    /** Whispers and far away voices are missed unless they are as loud as others. One knock on the phone doesn't count as loud. */
    static void level(float[] x) {
        int[] many = new int[1025]; for (float v : x) many[(int) (Math.min(1, Math.abs(v)) * 1024 * 16) > 1024 ? 1024 : (int) (Math.abs(v) * 1024 * 16)]++;
        // Only what is quiet needs help: the loudest hundredth stays under a sixteenth.
        int left = x.length / 100, at = 1024; while (at > 0 && (left -= many[at]) >= 0) at--;
        if (at == 1024 || at == 0) return;
        float g = Math.min(200, .25f / ((at + 1) / (1024 * 16f))); for (int i = 0; i < x.length; i++) x[i] = Math.max(-1, Math.min(1, x[i] * g));
    }
}

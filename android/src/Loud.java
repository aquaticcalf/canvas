package dev.bloodnative.tour;

import java.io.File;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import org.json.*;

/** How loud a piece of music is at every moment, in low, middle and high tones, for layers that dance to it. */
final class Loud {
    private static final int STEPS = 50; static final float[] QUIET = {0, 0, 0};
    private static final Map<String, float[][]> known = new ConcurrentHashMap<>();
    private final double at, from, to; private final File file;
    private Loud(double at, double from, double to, File file) { this.at = at; this.from = from; this.to = to; this.file = file; }

    static List<Loud> of(JSONArray sounds, File home) {
        List<Loud> out = new ArrayList<>(); for (int i = 0; sounds != null && i < sounds.length(); i++) { JSONObject o = sounds.optJSONObject(i); if (o != null && !o.optString("kind").equals("effect")) out.add(new Loud(o.optDouble("at"), o.optDouble("from"), o.optDouble("to"), new File(home, o.optString("src")))); } return out;
    }
    static float[] at(List<Loud> all, double t) {
        float[] out = null; for (Loud l : all) { double in = t - l.at + l.from; if (in < l.from || in >= l.to) continue; float[][] v = l.read(); if (v == null) continue; double p = in * STEPS; int i = Math.max(0, Math.min(v.length - 1, (int) p)), j = Math.min(v.length - 1, i + 1); float f = (float) (p - i); if (out == null) out = new float[3]; for (int k = 0; k < 3; k++) out[k] = Math.max(out[k], v[i][k] + (v[j][k] - v[i][k]) * f); } return out == null ? QUIET : out;
    }
    private float[][] read() {
        String k = file.getPath() + file.length(); float[][] v = known.get(k); if (v != null) return v; Sounds.Pcm p = Sounds.peek(file); if (p == null) { Sounds.prepare(file, null); return null; } known.put(k, v = levels(p)); return v;
    }
    static float[][] levels(Sounds.Pcm p) {
        int hop = Sounds.RATE / STEPS, n = Math.max(1, p.frames / hop); float[][] v = new float[n][3]; float low = 0, mid = 0; float[] now = new float[3];
        for (int i = 0; i < n; i++) { double a = 0, b = 0, c = 0; for (int j = i * hop; j < (i + 1) * hop && j < p.frames; j += 2) { float s = (p.of.get(2 * j) + p.of.get(2 * j + 1)) / 65536f; low += (s - low) * .04f; mid += (s - mid) * .35f; float m = mid - low, h = s - mid; a += low * low; b += m * m; c += h * h; } double[] e = {a, b, c}; for (int q = 0; q < 3; q++) v[i][q] = (float) Math.sqrt(e[q] * 2 / hop); }
        for (int q = 0; q < 3; q++) {
            float[] order = new float[n]; for (int i = 0; i < n; i++) order[i] = v[i][q]; Arrays.sort(order); float floor = order[n / 5], top = Math.max(floor + 1e-4f, order[Math.min(n - 1, n * 97 / 100)]); float held = 0;
            // Up at once and down slowly, the way a drum feels.
            for (int i = 0; i < n; i++) { float x = Math.max(0, Math.min(1.15f, (v[i][q] - floor) / (top - floor))); held = Math.max(x, held * .84f); v[i][q] = held; }
        }
        return v;
    }
}

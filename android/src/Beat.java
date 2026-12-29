package dev.bloodnative.tour;

import java.io.*;
import java.nio.*;
import java.util.*;
import org.json.*;

/** Listens to sounds: where the beat falls, where nobody talks, and how a voice could sound instead. */
final class Beat {
    /** Moments of the beat, in seconds of the file. Empty when there is none to find. */
    static double[] beats(Sounds.Pcm p) {
        // How much louder each hundredth of a second gets, in low, middle and high tones.
        int hop = Sounds.RATE / 100, n = p.frames / hop; if (n < 200) return new double[0];
        float[] rise = new float[n], last = new float[3]; float low = 0, mid = 0;
        for (int i = 0; i < n; i++) {
            double a = 0, b = 0, c = 0;
            for (int j = i * hop; j < (i + 1) * hop; j += 2) { float v = (p.of.get(2 * j) + p.of.get(2 * j + 1)) / 65536f; low += (v - low) * .04f; mid += (v - mid) * .35f; float m = mid - low, h = v - mid; a += low * low; b += m * m; c += h * h; }
            float[] now = {(float) Math.log1p(4000 * a / hop), (float) Math.log1p(4000 * b / hop), (float) Math.log1p(4000 * c / hop)};
            for (int k = 0; k < 3; k++) { if (i > 0) rise[i] += Math.max(0, now[k] - last[k]) * (k == 0 ? 1.6f : 1); last[k] = now[k]; }
        }
        float[] sum = new float[n + 1]; for (int i = 0; i < n; i++) sum[i + 1] = sum[i] + rise[i];
        for (int i = n - 1; i >= 0; i--) rise[i] = Math.max(0, rise[i] - (sum[Math.min(n, i + 60)] - sum[Math.max(0, i - 60)]) / (Math.min(n, i + 60) - Math.max(0, i - 60)));
        double most = 0; for (float v : rise) most = Math.max(most, v); if (most < .05) return new double[0];
        // The tempo is the step at which the sound looks most like itself. Around 120 a minute feels right, so it counts for more.
        double best = 0, step = 50; int many = Math.min(n, 6000);
        for (double s = 33; s <= 100; s += .25) { double v = 0; for (int k = 1; k <= 8; k *= 2) { double q = 0; int c = 0; for (int i = 0; i + s * k + 1 < many; i++) { double at = i + s * k; int w = (int) at; double f = at - w; q += rise[i] * (rise[w] * (1 - f) + rise[w + 1] * f); c++; } if (c > 0) v += q / c / k; } double o = Math.log(s / 50) / Math.log(2); v *= Math.exp(-.5 * o * o / 1.2); if (v > best) { best = v; step = s; } }
        // Then the path of steps that meets the most of what gets louder.
        double[] score = new double[n]; int[] from = new int[n]; double spread = 0; for (float v : rise) spread += v * v; spread = Math.sqrt(spread / n);
        for (int i = 0; i < n; i++) {
            double top = 0; from[i] = -1;
            for (int j = (int) (i - 2 * step); j <= i - step / 2; j++) if (j >= 0) { double o = Math.log((i - j) / step), v = score[j] - 100 * o * o; if (v > top) { top = v; from[i] = j; } }
            score[i] = rise[i] / spread + .98 * top;
        }
        int at = n - 1; for (int i = Math.max(0, n - (int) step); i < n; i++) if (score[i] > score[at]) at = i;
        ArrayDeque<Double> out = new ArrayDeque<>(); for (; at >= 0; at = from[at]) out.addFirst(at / 100.0);
        // Before the music starts and after it has faded nothing beats.
        List<Double> kept = new ArrayList<>(); for (double t : out) { int k = (int) (t * 100), loud = 0; for (int j = Math.max(0, k - 20); j < Math.min(p.peaks.length, k + 20); j++) loud = Math.max(loud, p.peaks[j]); if (loud > 3) kept.add(t); }
        double[] all = new double[kept.size()]; for (int i = 0; i < all.length; i++) all[i] = kept.get(i); return all;
    }

    /** The parts between `from` and `to` in which something is said, as pairs of seconds. */
    static List<double[]> talk(Sounds.Pcm p, double from, double to) {
        int hop = Sounds.RATE / 100, a = (int) (from * 100), n = Math.min(p.frames / hop, (int) (to * 100)) - a; List<double[]> out = new ArrayList<>(); if (n < 5) return out;
        float[] loud = new float[n];
        for (int i = 0; i < n; i++) { double s = 0; for (int j = (a + i) * hop; j < (a + i + 1) * hop; j += 2) { double v = p.of.get(2 * j) / 32768.0; s += v * v; } loud[i] = (float) Math.sqrt(s / (hop / 2)); }
        float[] order = loud.clone(); Arrays.sort(order);
        // The room itself is never quite silent, so what counts is how far the voice stands out of it.
        float room = order[n / 10], voice = order[Math.min(n - 1, n * 95 / 100)], least = Math.max(.0015f, Math.min(voice * .25f, Math.max(room * 2.2f, voice * .07f)));
        int start = -1, last = -1;
        for (int i = 0; i <= n; i++) {
            boolean on = i < n && loud[i] > least;
            if (on) { if (start < 0) start = i; last = i; }
            else if (start >= 0 && (i == n || i - last > 45)) { if (last - start >= 6) out.add(new double[]{Math.max(from, (a + start - 10) / 100.0), Math.min(to, (a + last + 16) / 100.0)}); start = -1; }
        }
        return out;
    }

    // ---- other voices

    /** Writes the sound as another voice would say it. It stays exactly as long. */
    static void voice(Sounds.Pcm p, String how, File to) throws IOException {
        int n = p.frames; if (n > 48000 * 60 * 12) throw new IOException("Too long");
        try (OutputStream out = new BufferedOutputStream(new FileOutputStream(to), 1 << 16)) {
            Way w = way(how); float[] v = new float[2]; byte[] b = new byte[4];
            for (int i = 0; i < n; i++) {
                v[0] = p.of.get(2 * i); v[1] = p.of.get(2 * i + 1); w.next(v);
                for (int k = 0; k < 2; k++) { float x = v[k], m = Math.abs(x); if (m > 26000) x = Math.signum(x) * (26000 + 6700 * (float) Math.tanh((m - 26000) / 6700)); int s = Math.round(x); b[2 * k] = (byte) s; b[2 * k + 1] = (byte) (s >> 8); }
                out.write(b);
            }
        }
    }
    private interface Way { void next(float[] v); }
    private static Way way(String how) {
        switch (how) {
            case "high": return pitch(1.5f);
            case "low": return pitch(.72f);
            case "robot": { Way p = pitch(.94f); float[] line = new float[2 * 384]; int[] at = {0, 0}; return v -> { p.next(v); float ring = .55f + .45f * (float) Math.sin(at[1]++ * 2 * Math.PI * 55 / Sounds.RATE); for (int k = 0; k < 2; k++) { float d = line[2 * at[0] + k], x = v[k] + d * .72f; line[2 * at[0] + k] = x; v[k] = x * ring * 1.3f; } at[0] = (at[0] + 1) % 384; }; }
            case "echo": { int len = (int) (.27 * Sounds.RATE); float[] line = new float[2 * len]; int[] at = {0}; return v -> { for (int k = 0; k < 2; k++) { float d = line[2 * at[0] + k]; line[2 * at[0] + k] = v[k] + d * .42f; v[k] = v[k] * .9f + d * .55f; } at[0] = (at[0] + 1) % len; }; }
            case "phone": { float[] z = new float[8]; float lo = (float) (1 - Math.exp(-2 * Math.PI * 420 / Sounds.RATE)), hi = (float) (1 - Math.exp(-2 * Math.PI * 2900 / Sounds.RATE)); return v -> { float x = (v[0] + v[1]) / 2; z[0] += (x - z[0]) * lo; x -= z[0]; z[1] += (x - z[1]) * lo; x -= z[1]; z[2] += (x - z[2]) * hi; z[3] += (z[2] - z[3]) * hi; v[0] = v[1] = 15000 * (float) Math.tanh(z[3] * 2.6 / 15000); }; }
            case "hall": return hall();
            default: return v -> { };
        }
    }
    /** Two heads read a short loop faster or slower than it is written, and fade over before either runs out. */
    private static Way pitch(float k) {
        int len = 2400; float[] line = new float[2 * len * 2]; int size = len * 2; int[] at = {0}; double[] gone = {0};
        return v -> {
            line[2 * at[0]] = v[0]; line[2 * at[0] + 1] = v[1]; double a = gone[0], b = (a + len / 2.0) % len; float x = 0, y = 0;
            for (int h = 0; h < 2; h++) { double d = h == 0 ? a : b; float g = (float) (.5 - .5 * Math.cos(2 * Math.PI * d / len)); double p = at[0] - d - 2; while (p < 0) p += size; int i = (int) p, j = (i + 1) % size; float f = (float) (p - i); x += g * (line[2 * i] * (1 - f) + line[2 * j] * f); y += g * (line[2 * i + 1] * (1 - f) + line[2 * j + 1] * f); }
            gone[0] += 1 - k; if (gone[0] < 0) gone[0] += len; if (gone[0] >= len) gone[0] -= len;
            at[0] = (at[0] + 1) % size; v[0] = x; v[1] = y;
        };
    }
    private static Way hall() {
        int[] comb = {1687, 1601, 2053, 2251, 1777, 1931}, pass = {347, 113}; float[][] c = new float[12][], a = new float[4][]; int[] i = new int[16]; float[] soft = new float[12];
        for (int k = 0; k < 12; k++) c[k] = new float[comb[k % 6] + (k > 5 ? 37 : 0)]; for (int k = 0; k < 4; k++) a[k] = new float[pass[k % 2] + (k > 1 ? 23 : 0)];
        return v -> { float in = (v[0] + v[1]) * .5f; for (int s = 0; s < 2; s++) {
            float sum = 0; for (int k = 6 * s; k < 6 * s + 6; k++) { float d = c[k][i[k]]; soft[k] += (d - soft[k]) * .6f; c[k][i[k]] = in + soft[k] * .84f; i[k] = (i[k] + 1) % c[k].length; sum += d; } sum /= 6;
            for (int k = 2 * s; k < 2 * s + 2; k++) { float d = a[k][i[12 + k]], x = sum + d * .5f; a[k][i[12 + k]] = x; sum = d - x * .5f; i[12 + k] = (i[12 + k] + 1) % a[k].length; }
            v[s] = v[s] * .8f + sum * .75f; } };
    }

    // ---- speed that changes on the way

    /** How fast it runs at the start, a quarter in, half way, and so on. The whole still takes as long as before. */
    static float[] ramp(String name) {
        switch (name) {
            case "in": return new float[]{.35f, .5f, .9f, 1.6f, 2.4f};
            case "out": return new float[]{2.4f, 1.6f, .9f, .5f, .35f};
            case "bullet": return new float[]{2.6f, 1.1f, .22f, 1.1f, 2.6f};
            case "hero": return new float[]{.4f, 1.4f, 2.6f, 1.4f, .4f};
            case "jumps": return new float[]{2.4f, .35f, 2.4f, .35f, 2.4f};
            default: return null;
        }
    }
    /** From how much of the time has passed to how much of the clip has been shown, both from 0 to 1. */
    static double along(float[] m, double x) {
        double all = 0, sum = 0, at = Math.max(0, Math.min(1, x)) * 4; for (int i = 0; i < 4; i++) { all += (m[i] + m[i + 1]) / 2; double f = Math.max(0, Math.min(1, at - i)); sum += m[i] * f + (m[i + 1] - m[i]) * f * f / 2; }
        return sum / all;
    }
}

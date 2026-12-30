package dev.bloodnative.tour;

import java.io.IOException;
import java.util.*;

/** Hears which notes someone hums or whistles, and plays them on another instrument. */
final class Hum {
    static final class Note { double from, to; int key; float loud; }

    static List<Note> notes(Sounds.Pcm p, double from, double to) {
        int rate = 16000, a = (int) (from * rate), n = Math.min(p.frames / 3, (int) (to * rate)) - a, hop = 160, wide = 640, far = 230; List<Note> out = new ArrayList<>(); if (n < wide + far) return out;
        float[] x = new float[n]; for (int i = 0; i < n; i++) { int s = 0; for (int k = 0; k < 6; k++) s += p.of.get(6 * (a + i) + k); x[i] = s / 196608f; }
        int many = (n - wide - far) / hop; float[] pitch = new float[many], loud = new float[many]; float top = 0;
        for (int f = 0; f < many; f++) {
            int o = f * hop; double e = 0; for (int i = 0; i < wide; i++) e += x[o + i] * x[o + i]; loud[f] = (float) Math.sqrt(e / wide); top = Math.max(top, loud[f]); float[] d = new float[far]; float sum = 0; int best = 0;
            for (int t = 1; t < far; t++) { float s = 0; for (int i = 0; i < wide; i += 2) { float v = x[o + i] - x[o + i + t]; s += v * v; } sum += s; d[t] = sum == 0 ? 1 : s * t / sum; }
            // The first deep valley is the note itself. Deeper ones after it are the same note, octaves down.
            for (int t = 13; t < far - 1; t++) if (d[t] < .16f) { while (t + 1 < far - 1 && d[t + 1] < d[t]) t++; best = t; break; } if (best == 0) continue; float l = d[best - 1], m = d[best], r = d[best + 1], off = l + r - 2 * m == 0 ? 0 : (l - r) / (2 * (l + r - 2 * m)); pitch[f] = (float) (69 + 12 * Math.log(rate / (best + off) / 440.0) / Math.log(2));
        }
        float[] calm = new float[many]; for (int i = 0; i < many; i++) { float[] w = new float[7]; int c = 0; for (int k = Math.max(0, i - 3); k <= Math.min(many - 1, i + 3); k++) if (pitch[k] > 0) w[c++] = pitch[k]; if (c < 3 || loud[i] < top * .06f) continue; Arrays.sort(w, 0, c); calm[i] = w[c / 2]; }
        // Nobody hums exactly in tune, so everything first moves to where it is most in tune.
        double sx = 0, sy = 0; for (float v : calm) if (v > 0) { sx += Math.cos(v * 2 * Math.PI); sy += Math.sin(v * 2 * Math.PI); } double tune = Math.atan2(sy, sx) / (2 * Math.PI); int start = -1; double mean = 0; int c = 0; List<float[]> raw = new ArrayList<>();
        for (int i = 0; i <= many; i++) {
            float v = i < many && calm[i] > 0 ? (float) (calm[i] - tune) : 0; boolean dip = i < many && i > 4 && start >= 0 && i - start > 9 && loud[i] > loud[i - 2] * 1.35f && loud[i - 2] < loud[Math.max(start, i - 7)] * .72f;
            if (start >= 0 && (v == 0 || Math.abs(v - mean / c) > .62 || dip)) { if (i - start >= 8) raw.add(new float[]{start, i, (float) (mean / c), dip ? 1 : 0}); start = -1; } if (v > 0) { if (start < 0) { start = i; mean = 0; c = 0; } mean += v; c++; }
        }
        // The scale that has most of the notes pulls the others in.
        double[] had = new double[12]; for (float[] r : raw) had[((Math.round(r[2]) % 12) + 12) % 12] += r[1] - r[0]; int[] major = {0, 2, 4, 5, 7, 9, 11}; int home = 0; double most = -1; for (int k = 0; k < 12; k++) { double s = 0; for (int m : major) s += had[(k + m) % 12]; if (s > most) { most = s; home = k; } }
        boolean fresh = false; for (float[] r : raw) { int key = Math.round(r[2]); boolean in = false; for (int m : major) if ((home + m) % 12 == ((key % 12) + 12) % 12) in = true; if (!in && Math.abs(r[2] - key) > .22f) key += r[2] > key ? 1 : -1; float l = 0; for (int i = (int) r[0]; i < r[1]; i++) l = Math.max(l, loud[i]); Note q = new Note(); q.from = r[0] * hop / (double) rate; q.to = (r[1] * hop + wide / 2) / (double) rate; q.key = key; q.loud = l / top; Note was = out.isEmpty() ? null : out.get(out.size() - 1); boolean again = fresh; fresh = r[3] == 1; if (was != null && !again && was.key == key && q.from - was.to < .02) { was.to = q.to; continue; } out.add(q); }
        return out;
    }

    /** The same tune as sound, 48000 a second in one channel. */
    static float[] play(List<Note> notes, double seconds, String how) throws IOException {
        if (notes.isEmpty()) throw new IOException("silent"); int rate = Sounds.RATE; float[] out = new float[(int) ((seconds + 1.4) * rate)]; int[] keys = new int[notes.size()]; for (int i = 0; i < keys.length; i++) keys[i] = notes.get(i).key; Arrays.sort(keys); int mid = keys[keys.length / 2], up = 0, want = how.equals("bass") ? 40 : how.equals("bells") ? 76 : how.equals("strings") ? 60 : 66; while (mid + up < want - 6) up += 12; while (mid + up > want + 6) up -= 12; Random dice = new Random(7);
        for (Note q : notes) {
            double f = 440 * Math.pow(2, (q.key + up - 69) / 12.0), long_ = q.to - q.from; float v = .35f + .65f * q.loud; int at = (int) (q.from * rate); double ring = how.equals("piano") ? .5 : how.equals("bells") ? 1.3 : how.equals("guitar") ? .7 : .12; int n = Math.min(out.length - at, (int) ((long_ + ring) * rate)), hold = (int) (long_ * rate); float[] string = null; int len = 0; float low = 0; double ph = 0, p2 = 0;
            if (how.equals("guitar")) { len = Math.max(2, (int) Math.round(rate / f)); string = new float[len]; float l = 0; for (int i = 0; i < len; i++) { l += ((float) dice.nextDouble() * 2 - 1 - l) * .55f; string[i] = l; } }
            for (int i = 0; i < n; i++) {
                double t = i / (double) rate, end = i < hold ? 1 : Math.exp(-(i - hold) / (rate * ring * .28)); float s; ph += f / rate; ph -= Math.floor(ph);
                switch (how) {
                    case "bells": s = (float) (Math.sin(2 * Math.PI * f * t + 2.2 * Math.exp(-t * 5) * Math.sin(2 * Math.PI * f * 3.5 * t)) * Math.exp(-t * 2.6)) * .5f; break;
                    case "bass": low += ((float) (2 * ph - 1) - low) * (float) Math.min(.5, f * (2 + 5 * Math.exp(-t * 7)) * 6.28 / rate); s = low * .75f * (float) Math.min(1, t * 160); break;
                    case "strings": { p2 += f * 1.006 / rate; p2 -= Math.floor(p2); double p3 = (f * .995 * t) % 1; low += ((float) ((2 * ph - 1) + (2 * p2 - 1) + (2 * p3 - 1)) / 3 - low) * .13f; s = low * .8f * (float) Math.min(1, t * 9); break; }
                    case "flute": { double wob = t > .25 ? Math.sin(t * 33) * .012 : 0; s = (float) ((Math.sin(2 * Math.PI * (ph + wob)) + .22 * Math.sin(4 * Math.PI * ph) + .06 * Math.sin(6 * Math.PI * ph)) * .5 + (dice.nextDouble() - .5) * .035) * (float) Math.min(1, t * 22); break; }
                    case "game": s = (ph < .25 ? .32f : -.32f) * (float) Math.min(1, t * 400); break;
                    case "guitar": { int j = i % len; s = string[j] * 1.5f; string[j] = (string[j] + string[(j + 1) % len]) * .4985f; break; }
                    default: { s = 0; for (int k = 1; k <= 7; k++) { double g = f * k * Math.sqrt(1 + .0004 * k * k); if (g > 16000) break; s += (float) (Math.sin(2 * Math.PI * g * t) * Math.exp(-t * (1.1 + k * .75) * Math.sqrt(f / 260)) / Math.pow(k, 1.25)); } s *= .55f * (float) Math.min(1, t * 500); }
                }
                out[at + i] += s * v * (float) end;
            }
        }
        // A small room around it.
        int[] back = {1557, 2617, 3491, 4422}; float[] wet = new float[out.length]; for (int b : back) { float[] line = new float[out.length]; for (int i = b; i < out.length; i++) { line[i] = out[i - b] + line[i - b] * .55f; wet[i] += line[i] * .05f; } } float most = 1e-4f; for (int i = 0; i < out.length; i++) { out[i] += wet[i]; most = Math.max(most, Math.abs(out[i])); } for (int i = 0; i < out.length; i++) out[i] *= .8f / most; return out;
    }
}

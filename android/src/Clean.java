package dev.bloodnative.tour;

import ai.onnxruntime.*;
import java.io.*;
import java.nio.*;
import java.util.*;

/** Takes the noise out of a voice with DeepFilterNet 3. The network says how loud each band should be and how to rebuild the low tones, the rest is done here. */
final class Clean {
    private static final int N = 960, HOP = 480, BINS = 481, BANDS = 32, LOW = 96, ORDER = 5;
    private static final int[] WIDE = {2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 5, 5, 7, 7, 8, 10, 12, 13, 15, 18, 20, 24, 28, 31, 37, 42, 50, 56, 67};
    /** This many hundredths of a second at once, and so many before them so that the network knows the room already. */
    private static final int CHUNK = 1500, WARM = 200;
    private static final float[] window = new float[N];
    static { for (int i = 0; i < N; i++) { double s = Math.sin(Math.PI * (i + .5) / N); window[i] = (float) Math.sin(.5 * Math.PI * s * s); } }

    /** One channel in, one channel out, both from -1 to 1 at 48 kHz and just as long. */
    static float[] run(float[] in, OrtSession model) throws OrtException {
        int frames = (in.length + N + HOP - 1) / HOP; float[] re = new float[frames * BINS], im = new float[frames * BINS];
        Fft fft = new Fft(N); float[] a = new float[N], b = new float[N];
        for (int t = 0; t < frames; t++) {
            int at = (t - 1) * HOP; for (int i = 0; i < N; i++) { int j = at + i; a[i] = j >= 0 && j < in.length ? in[j] * window[i] : 0; b[i] = 0; }
            fft.run(a, b); for (int i = 0; i < BINS; i++) { re[t * BINS + i] = fft.re[i] / N; im[t * BINS + i] = fft.im[i] / N; }
        }
        // What the network listens to: how loud each band is, and the low tones, both compared to how they were lately.
        float[] loud = new float[frames * BANDS], low = new float[2 * frames * LOW], mean = new float[BANDS], unit = new float[LOW];
        for (int i = 0; i < BANDS; i++) mean[i] = -60 - 30f * i / (BANDS - 1); for (int i = 0; i < LOW; i++) unit[i] = .001f - .0009f * i / (LOW - 1);
        for (int t = 0; t < frames; t++) {
            for (int k = 0, i = t * BINS; k < BANDS; k++) { float e = 0; for (int j = 0; j < WIDE[k]; j++, i++) e += re[i] * re[i] + im[i] * im[i]; float db = 10 * (float) Math.log10(e / WIDE[k] + 1e-10f); mean[k] = db * .01f + mean[k] * .99f; loud[t * BANDS + k] = (db - mean[k]) / 40; }
            for (int i = 0; i < LOW; i++) { float x = re[t * BINS + i], y = im[t * BINS + i]; unit[i] = (float) Math.hypot(x, y) * .01f + unit[i] * .99f; float k = (float) Math.sqrt(unit[i]); low[t * LOW + i] = x / k; low[(frames + t) * LOW + i] = y / k; }
        }
        float[] or = new float[re.length], oi = new float[im.length];
        for (int from = 0; from < frames; from += CHUNK) {
            int first = Math.max(0, from - WARM), end = Math.min(frames, from + CHUNK), last = Math.min(frames, end + 10), n = last - first;
            FloatBuffer e = Brain.floats(n * BANDS), s = Brain.floats(2 * n * LOW); e.put(loud, first * BANDS, n * BANDS).rewind(); s.put(low, first * LOW, n * LOW).put(low, (frames + first) * LOW, n * LOW).rewind();
            OrtEnvironment env = OrtEnvironment.getEnvironment(); Map<String, OnnxTensor> feed = new HashMap<>();
            try (OnnxTensor p = OnnxTensor.createTensor(env, e, new long[]{1, 1, n, BANDS}); OnnxTensor q = OnnxTensor.createTensor(env, s, new long[]{1, 2, n, LOW})) {
                feed.put("feat_erb", p); feed.put("feat_spec", q);
                try (OrtSession.Result r = model.run(feed, new LinkedHashSet<>(Arrays.asList("erb_mask", "df_coefs")))) {
                    FloatBuffer gain = ((OnnxTensor) r.get(0)).getFloatBuffer(), coef = ((OnnxTensor) r.get(1)).getFloatBuffer();
                    for (int t = from; t < end; t++) {
                        int row = t * BINS, u = t - first; for (int k = 0, i = 0; k < BANDS; k++) { float g = gain.get(u * BANDS + k); for (int j = 0; j < WIDE[k]; j++, i++) { or[row + i] = re[row + i] * g; oi[row + i] = im[row + i] * g; } }
                        for (int i = 0; i < LOW; i++) {
                            float x = 0, y = 0;
                            for (int o = 0; o < ORDER; o++) { int f = t + o - 2; if (f < 0 || f >= frames) continue; int c = ((o * n + u) * LOW + i) * 2; float cr = coef.get(c), ci = coef.get(c + 1), sr = re[f * BINS + i], si = im[f * BINS + i]; x += sr * cr - si * ci; y += sr * ci + si * cr; }
                            or[row + i] = x; oi[row + i] = y;
                        }
                    }
                }
            }
        }
        float[] out = new float[in.length];
        for (int t = 0; t < frames; t++) {
            // Turned around, the same sum goes back from tones to samples.
            for (int i = 0; i < N; i++) { int k = i < BINS ? i : N - i; a[i] = or[t * BINS + k]; b[i] = i < BINS ? -oi[t * BINS + k] : oi[t * BINS + k]; }
            fft.run(a, b); int at = (t - 1) * HOP; for (int i = 0; i < N; i++) { int j = at + i; if (j >= 0 && j < out.length) out[j] += fft.re[i] * window[i]; }
        }
        return out;
    }

    static void voice(Sounds.Pcm p, OrtSession model, File to) throws IOException, OrtException {
        int n = p.frames, part = 48000 * 60;
        try (OutputStream out = new BufferedOutputStream(new FileOutputStream(to), 1 << 16)) {
            byte[] b = new byte[4];
            // A minute at a time, with a second on both sides that is thrown away again.
            for (int from = 0; from < n; from += part) {
                int a = Math.max(0, from - 48000), e = Math.min(n, from + part + 48000), end = Math.min(n, from + part); float[] x = new float[e - a];
                for (int i = a; i < e; i++) x[i - a] = (p.of.get(2 * i) + p.of.get(2 * i + 1)) / 65536f;
                float[] y = run(x, model);
                for (int i = from; i < end; i++) { int s = Math.max(-32767, Math.min(32767, Math.round(y[i - a] * 32767))); b[0] = b[2] = (byte) s; b[1] = b[3] = (byte) (s >> 8); out.write(b); }
            }
        }
    }

    /** A Fourier transform for sizes made of 2, 3 and 5. */
    static final class Fft {
        final float[] re, im; private final int n; private final float[] c, s, tr = new float[5], ti = new float[5];
        Fft(int n) { this.n = n; re = new float[n]; im = new float[n]; c = new float[n]; s = new float[n]; for (int i = 0; i < n; i++) { c[i] = (float) Math.cos(2 * Math.PI * i / n); s[i] = (float) -Math.sin(2 * Math.PI * i / n); } }
        void run(float[] a, float[] b) { go(a, b, 0, 1, 0, n); }
        private void go(float[] a, float[] b, int from, int step, int to, int m) {
            if (m == 1) { re[to] = a[from]; im[to] = b[from]; return; }
            int r = m % 2 == 0 ? 2 : m % 3 == 0 ? 3 : 5, q = m / r; for (int k = 0; k < r; k++) go(a, b, from + k * step, step * r, to + k * q, q);
            int w = n / m;
            for (int i = 0; i < q; i++) {
                for (int k = 0; k < r; k++) { int z = k * i * w; float x = re[to + k * q + i], y = im[to + k * q + i]; tr[k] = x * c[z] - y * s[z]; ti[k] = x * s[z] + y * c[z]; }
                for (int j = 0; j < r; j++) { float x = tr[0], y = ti[0]; for (int k = 1; k < r; k++) { int z = j * k % r * (n / r); x += tr[k] * c[z] - ti[k] * s[z]; y += tr[k] * s[z] + ti[k] * c[z]; } re[to + j * q + i] = x; im[to + j * q + i] = y; }
            }
        }
    }
}

package dev.bloodnative.tour;

import ai.onnxruntime.*;
import java.io.*;
import java.nio.*;
import java.util.*;

/** Takes a song apart into its drums, bass, voice and everything else. */
final class Parts {
    static final String[] NAMES = {"drums", "bass", "rest", "vocals"};
    private static final int RATE = 44100, N = 4096, HOP = 1024, LONG = 485100, STEPS = 476, BINS = N / 2 + 1, LAP = 22050; private static final float K = 1 / 64f;

    /** Writes four files of raw samples, 48000 a second, left and right. */
    static void split(Sounds.Pcm p, File[] to) throws OrtException, IOException {
        double long_ = p.frames / (double) Sounds.RATE; int all = (int) (long_ * RATE), step = LONG - LAP, many = Math.max(1, (int) Math.ceil((all - LAP) / (double) step)); float[][][] tail = null; Out[] out = new Out[4];
        try {
            for (int i = 0; i < 4; i++) out[i] = new Out(to[i]);
            for (int c = 0; c < many; c++) {
                if (Film.stop) throw new IOException("stopped"); int at = c * step; float[][] x = new float[2][LONG]; for (int i = 0; i < LONG && at + i < all; i++) { double q = (at + i) * (Sounds.RATE / (double) RATE); int j = (int) q; float f = (float) (q - j); int k = Math.min(p.frames - 1, j + 1); j = Math.min(p.frames - 1, j); for (int s = 0; s < 2; s++) { float a = p.of.get(2 * j + s); x[s][i] = (a + (p.of.get(2 * k + s) - a) * f) / 32768; } }
                float[][][] y = one(x); boolean last = c == many - 1; int n = last ? Math.min(LONG, all - at) : step;
                for (int i = 0; i < 4; i++) for (int j = 0; j < n; j++) { float l = y[i][0][j], r = y[i][1][j]; if (tail != null && j < LAP) { float f = j / (float) LAP; l = tail[i][0][j] * (1 - f) + l * f; r = tail[i][1][j] * (1 - f) + r * f; } out[i].add(l, r); }
                tail = new float[4][2][]; for (int i = 0; i < 4; i++) for (int s = 0; s < 2; s++) tail[i][s] = Arrays.copyOfRange(y[i][s], step, LONG); Store.progress((c + 1.0) / many);
            }
        } finally { for (Out o : out) if (o != null) o.close(); }
    }
    /** From 44100 a second to 48000, straight into a file. */
    private static final class Out implements Closeable {
        private final OutputStream f; private final byte[] b = new byte[1 << 16]; private int n; private float l, r; private double at; private boolean any;
        Out(File to) throws IOException { f = new FileOutputStream(to); }
        void add(float a, float c) throws IOException { if (!any) { any = true; l = a; r = c; } while (at < 1) { put(l + (a - l) * (float) at); put(r + (c - r) * (float) at); at += RATE / (double) Sounds.RATE; } at -= 1; l = a; r = c; }
        private void put(float v) throws IOException { int s = Math.max(-32768, Math.min(32767, Math.round(v * 32767))); b[n++] = (byte) s; b[n++] = (byte) (s >> 8); if (n == b.length) { f.write(b); n = 0; } }
        @Override public void close() throws IOException { f.write(b, 0, n); f.close(); }
    }

    private static float[][][] one(float[][] x) throws OrtException, IOException {
        int full = (STEPS - 1) * HOP; float[] re = new float[N], im = new float[N]; FloatBuffer in = Brain.floats(4 * BINS * STEPS); int block = BINS * STEPS;
        for (int t = 0; t < STEPS; t++) { for (int i = 0; i < N; i++) { int j = t * HOP + i - N / 2; if (j < 0) j = -j; if (j >= full) j = 2 * full - 2 - j; re[i] = j < LONG ? x[0][j] : 0; im[i] = j < LONG ? x[1][j] : 0; } fft(re, im, false); for (int k = 0; k < BINS; k++) { int m = (N - k) % N, o = k * STEPS + t; in.put(o, (re[k] + re[m]) * .5f * K); in.put(block + o, (im[k] - im[m]) * .5f * K); in.put(2 * block + o, (im[k] + im[m]) * .5f * K); in.put(3 * block + o, (re[m] - re[k]) * .5f * K); } }
        float[][][] y = new float[4][2][LONG]; OrtSession s = Brain.model("parts");
        try (OnnxTensor a = OnnxTensor.createTensor(OrtEnvironment.getEnvironment(), in, new long[]{1, 4, BINS, STEPS}); OrtSession.Result r = s.run(Collections.singletonMap("spec", a))) {
            FloatBuffer v = ((OnnxTensor) r.get(0)).getFloatBuffer(); float[] sum = new float[full + N]; for (int t = 0; t < STEPS; t++) for (int i = 0; i < N; i++) sum[t * HOP + i]++;
            for (int p = 0; p < 4; p++) {
                float[] l = new float[full + N], c = new float[full + N]; int o = 4 * p * block;
                for (int t = 0; t < STEPS; t++) {
                    // Left and right go back together as one: left is the real part, right the other.
                    for (int k = 0; k < BINS; k++) { int i = o + k * STEPS + t; float a1 = v.get(i), b1 = v.get(i + block), a2 = v.get(i + 2 * block), b2 = v.get(i + 3 * block); if (k == 0 || k == N / 2) b1 = b2 = 0; re[k] = a1 - b2; im[k] = b1 + a2; if (k > 0 && k < N / 2) { re[N - k] = a1 + b2; im[N - k] = a2 - b1; } }
                    fft(re, im, true); for (int i = 0; i < N; i++) { l[t * HOP + i] += re[i]; c[t * HOP + i] += im[i]; }
                }
                float k = 1 / (K * N); for (int i = 0; i < LONG; i++) { float q = k / sum[i + N / 2]; y[p][0][i] = l[i + N / 2] * q; y[p][1][i] = c[i + N / 2] * q; }
            }
        }
        return y;
    }

    private static float[] cos, sin;
    /** Takes a sound apart into its tones, or puts it back together (without dividing by how many). */
    static void fft(float[] re, float[] im, boolean back) {
        int n = re.length; if (cos == null || cos.length != n / 2) { float[] c = new float[n / 2], s = new float[n / 2]; for (int i = 0; i < n / 2; i++) { c[i] = (float) Math.cos(2 * Math.PI * i / n); s[i] = (float) Math.sin(2 * Math.PI * i / n); } sin = s; cos = c; }
        for (int i = 1, j = 0; i < n; i++) { int b = n >> 1; for (; (j & b) != 0; b >>= 1) j ^= b; j ^= b; if (i < j) { float t = re[i]; re[i] = re[j]; re[j] = t; t = im[i]; im[i] = im[j]; im[j] = t; } }
        for (int len = 2; len <= n; len <<= 1) { int h = len / 2, step = n / len; for (int i = 0; i < n; i += len) for (int k = 0; k < h; k++) { float c = cos[k * step], s = back ? sin[k * step] : -sin[k * step]; int a = i + k, b = a + h; float x = re[b] * c - im[b] * s, y = re[b] * s + im[b] * c; re[b] = re[a] - x; im[b] = im[a] - y; re[a] += x; im[a] += y; } }
    }
}

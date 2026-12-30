package dev.bloodnative.tour;

import android.graphics.Bitmap;
import java.io.*;
import java.util.*;

/** Reads and writes moving GIFs. Frames are unpacked one after the other, so a long one doesn't fill the memory. */
final class Gif {
    private final byte[] in;
    final int w, h;
    private final int[] global;
    private static final class Frame { int at, x, y, w, h, wait, clear = -1, after; int[] colors; boolean laced; }
    private final List<Frame> frames = new ArrayList<>();
    /** When each frame starts, in seconds, and the end after the last. */
    final float[] starts;
    private int[] now, kept;
    private int drawn = -1;

    Gif(byte[] bytes) throws IOException {
        in = bytes;
        if (in.length < 13 || in[0] != 'G' || in[1] != 'I' || in[2] != 'F') throw new IOException("Not a GIF");
        w = two(6); h = two(8);
        if (w < 1 || h < 1 || (long) w * h > 16_000_000) throw new IOException("A GIF of " + w + " by " + h);
        int p = 13, flags = in[10];
        int[] all = null;
        if ((flags & 0x80) != 0) { int n = 2 << (flags & 7); all = colors(p, n); p += 3 * n; }
        global = all;
        Frame next = new Frame();
        try {
            while (p < in.length) {
                int b = in[p++] & 255;
                if (b == 0x3b) break;
                if (b == 0x21) {
                    int kind = in[p++] & 255;
                    if (kind == 0xf9) { int f = in[p + 1]; next.after = f >> 2 & 7; next.wait = two(p + 2); next.clear = (f & 1) != 0 ? in[p + 4] & 255 : -1; }
                    p = skip(p);
                } else if (b == 0x2c) {
                    next.x = two(p); next.y = two(p + 2); next.w = two(p + 4); next.h = two(p + 6);
                    int f = in[p + 8]; p += 9; next.laced = (f & 0x40) != 0;
                    if ((f & 0x80) != 0) { int n = 2 << (f & 7); next.colors = colors(p, n); p += 3 * n; } else next.colors = global;
                    next.at = p;
                    p = skip(p + 1);
                    if (next.colors != null && next.w > 0 && next.h > 0) frames.add(next);
                    next = new Frame();
                } else break;
            }
        } catch (ArrayIndexOutOfBoundsException e) { /* A file that was cut short still shows what is there. */ }
        if (frames.isEmpty()) throw new IOException("An empty GIF");
        starts = new float[frames.size() + 1];
        // Like browsers, waits too short to be meant are a tenth of a second.
        for (int i = 0; i < frames.size(); i++) starts[i + 1] = starts[i] + (frames.get(i).wait < 2 ? 10 : frames.get(i).wait) / 100f;
    }

    private int two(int p) { return in[p] & 255 | (in[p + 1] & 255) << 8; }
    private int skip(int p) { while ((in[p] & 255) != 0) p += (in[p] & 255) + 1; return p + 1; }
    private int[] colors(int p, int n) { int[] c = new int[n]; for (int i = 0; i < n; i++) c[i] = 0xff000000 | (in[p + 3 * i] & 255) << 16 | (in[p + 3 * i + 1] & 255) << 8 | in[p + 3 * i + 2] & 255; return c; }

    int count() { return frames.size(); }
    float seconds() { return starts[starts.length - 1]; }
    int index(float t) {
        t %= seconds(); if (t < 0) t += seconds();
        int i = Arrays.binarySearch(starts, t);
        return Math.min(frames.size() - 1, i >= 0 ? i : -i - 2);
    }

    /** The whole picture at a frame. The same array is used again for the next one. */
    int[] frame(int i) {
        if (now == null || i < drawn) { now = new int[w * h]; kept = null; drawn = -1; }
        while (drawn < i) {
            if (drawn >= 0) after(frames.get(drawn));
            Frame f = frames.get(++drawn);
            if (f.after == 3) kept = now.clone();
            draw(f);
        }
        return now;
    }
    private void after(Frame f) {
        if (f.after == 3 && kept != null) System.arraycopy(kept, 0, now, 0, now.length);
        else if (f.after == 2) for (int y = f.y; y < Math.min(h, f.y + f.h); y++) { int a = y * w + Math.min(w, f.x), b = y * w + Math.min(w, f.x + f.w); Arrays.fill(now, a, b, 0); }
    }

    private void draw(Frame f) {
        int first = in[f.at] & 255, p = f.at + 1, clear = 1 << first, end = clear + 1, next = end + 1, width = first + 1, old = -1, last = 0;
        if (first > 11) return;
        short[] before = new short[4096]; byte[] tail = new byte[4096], stack = new byte[4097];
        for (int i = 0; i < clear; i++) tail[i] = (byte) i;
        int bits = 0, held = 0, left = 0, x = 0, row = 0, pass = 0, y = 0;
        int[] from = {0, 4, 2, 1}, by = {8, 8, 4, 2};
        try {
            while (true) {
                while (held < width) {
                    if (left == 0) { left = in[p++] & 255; if (left == 0) return; }
                    bits |= (in[p++] & 255) << held; held += 8; left--;
                }
                int code = bits & (1 << width) - 1; bits >>>= width; held -= width;
                if (code == clear) { width = first + 1; next = end + 1; old = -1; continue; }
                if (code == end) return;
                int top = 0, c = code;
                if (c >= next) { if (old < 0) return; stack[top++] = (byte) last; c = old; }
                while (c >= clear) { stack[top++] = tail[c]; c = before[c]; }
                last = tail[c] & 255; stack[top++] = (byte) last;
                if (old >= 0 && next < 4096) { before[next] = (short) old; tail[next] = (byte) last; next++; if (next == 1 << width && width < 12) width++; }
                old = code;
                while (top > 0) {
                    int k = stack[--top] & 255;
                    int px = f.x + x, py = f.y + y;
                    if (k != f.clear && k < f.colors.length && px < w && py < h) now[py * w + px] = f.colors[k];
                    if (++x == f.w) {
                        x = 0; row++;
                        if (!f.laced) y = row;
                        else { y += by[pass]; while (y >= f.h && pass < 3) y = from[++pass]; }
                        if (row >= f.h) return;
                    }
                }
            }
        } catch (ArrayIndexOutOfBoundsException e) { /* cut short */ }
    }

    static boolean moves(byte[] b) { try { return new Gif(b).count() > 1; } catch (IOException e) { return false; } }

    // ---- writing

    static final class Writer implements Closeable {
        private final OutputStream out;
        private final int w, h;
        private int[] before;
        Writer(OutputStream out, int w, int h) throws IOException {
            this.out = out; this.w = w; this.h = h;
            out.write("GIF89a".getBytes("US-ASCII")); two(w); two(h); out.write(0); out.write(0); out.write(0);
            out.write(new byte[]{0x21, (byte) 0xff, 11}); out.write("NETSCAPE2.0".getBytes("US-ASCII")); out.write(new byte[]{3, 1, 0, 0, 0});
        }
        private void two(int v) throws IOException { out.write(v & 255); out.write(v >> 8 & 255); }

        /** `wait` is in hundredths of a second. Only the dots that really changed are written, so grain in a video doesn't boil. */
        void frame(int[] px, int wait) throws IOException {
            boolean holes = false;
            for (int p : px) if (p >>> 24 < 128) { holes = true; break; }
            int x0 = 0, y0 = 0, x1 = w, y1 = h; int[] now = px;
            // A picture with holes has to be drawn whole, because a GIF can't rub out a single dot.
            if (before != null && !holes) {
                x0 = w; y0 = h; x1 = 0; y1 = 0; now = new int[px.length];
                for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
                    int i = y * w + x, p = px[i], q = before[i];
                    if (Math.abs((p >> 16 & 255) - (q >> 16 & 255)) <= SAME && Math.abs((p >> 8 & 255) - (q >> 8 & 255)) <= SAME && Math.abs((p & 255) - (q & 255)) <= SAME) continue;
                    now[i] = before[i] = p; x0 = Math.min(x0, x); x1 = Math.max(x1, x + 1); y0 = Math.min(y0, y); y1 = Math.max(y1, y + 1);
                }
                if (x1 <= x0) { x0 = y0 = 0; x1 = y1 = 1; }
            }
            boolean through = holes || before != null; int fw = x1 - x0, fh = y1 - y0;
            int[] colors = palette(now, x0, y0, fw, fh);
            byte[] of = map(now, x0, y0, fw, fh, colors);
            out.write(new byte[]{0x21, (byte) 0xf9, 4, (byte) ((holes ? 2 : 1) << 2 | (through ? 1 : 0))}); two(wait); out.write(255); out.write(0);
            out.write(0x2c); two(x0); two(y0); two(fw); two(fh); out.write(0x87);
            byte[] table = new byte[768];
            for (int i = 0; i < 255; i++) { table[3 * i] = (byte) (colors[i] >> 16); table[3 * i + 1] = (byte) (colors[i] >> 8); table[3 * i + 2] = (byte) colors[i]; }
            out.write(table);
            pack(of);
            if (holes) before = null; else if (before == null) before = px.clone();
        }
        /** A colour that moved by less than this is left as it is. */
        private static final int SAME = 5;

        /** The 255 colours that fit best: the biggest box of colours is cut in half until there are enough. */
        private int[] palette(int[] px, int x0, int y0, int fw, int fh) {
            int[] many = new int[32768]; long[] sums = new long[3 * 32768];
            for (int y = y0; y < y0 + fh; y++) for (int x = x0; x < x0 + fw; x++) {
                int p = px[y * w + x]; if (p >>> 24 < 128) continue;
                int k = (p >> 19 & 31) << 10 | (p >> 11 & 31) << 5 | p >> 3 & 31;
                many[k]++; sums[3 * k] += p >> 16 & 255; sums[3 * k + 1] += p >> 8 & 255; sums[3 * k + 2] += p & 255;
            }
            int n = 0; for (int m : many) if (m > 0) n++;
            Integer[] keys = new Integer[n]; n = 0; for (int k = 0; k < many.length; k++) if (many[k] > 0) keys[n++] = k;
            List<int[]> boxes = new ArrayList<>(); if (n > 0) boxes.add(new int[]{0, n});
            while (boxes.size() < 255) {
                int best = -1, axis = 0; double most = 0;
                for (int i = 0; i < boxes.size(); i++) {
                    int[] b = boxes.get(i); if (b[1] - b[0] < 2) continue;
                    long total = 0; int[] lo = {31, 31, 31}, hi = {0, 0, 0};
                    for (int j = b[0]; j < b[1]; j++) { int k = keys[j]; total += many[k]; for (int a = 0; a < 3; a++) { int v = k >> 10 - 5 * a & 31; lo[a] = Math.min(lo[a], v); hi[a] = Math.max(hi[a], v); } }
                    for (int a = 0; a < 3; a++) { double s = (hi[a] - lo[a]) * (a == 1 ? 1.2 : a == 0 ? 1 : .8) * Math.sqrt(total); if (s > most) { most = s; best = i; axis = a; } }
                }
                if (best < 0) break;
                int[] b = boxes.get(best); int shift = 10 - 5 * axis;
                Arrays.sort(keys, b[0], b[1], (p, q) -> Integer.compare(p >> shift & 31, q >> shift & 31));
                long total = 0, half = 0; for (int j = b[0]; j < b[1]; j++) total += many[keys[j]];
                int cut = b[0] + 1; for (int j = b[0]; j < b[1] - 1; j++) { half += many[keys[j]]; cut = j + 1; if (half * 2 >= total) break; }
                boxes.set(best, new int[]{b[0], cut}); boxes.add(new int[]{cut, b[1]});
            }
            int[] colors = new int[256];
            for (int i = 0; i < boxes.size(); i++) {
                long r = 0, g = 0, bl = 0, t = 0;
                for (int j = boxes.get(i)[0]; j < boxes.get(i)[1]; j++) { int k = keys[j]; t += many[k]; r += sums[3 * k]; g += sums[3 * k + 1]; bl += sums[3 * k + 2]; }
                colors[i] = (int) (r / t) << 16 | (int) (g / t) << 8 | (int) (bl / t);
            }
            for (int i = boxes.size(); i < 255; i++) colors[i] = colors[0];
            return colors;
        }

        /** Dots of two colours stand in for the ones between. The pattern stays still, so nothing swims while it plays. */
        private byte[] map(int[] px, int x0, int y0, int fw, int fh, int[] colors) {
            byte[] out = new byte[fw * fh]; short[] near = NEAR; Arrays.fill(near, (short) -1);
            for (int y = 0; y < fh; y++) for (int x = 0; x < fw; x++) {
                int p = px[(y0 + y) * w + x0 + x];
                if (p >>> 24 < 128) { out[y * fw + x] = (byte) 255; continue; }
                int e = near(near, p >> 16 & 255, p >> 8 & 255, p & 255, colors), c = colors[e];
                // How far off the closest colour is decides how much of the pattern shows. Flat areas stay clean.
                int d = DOTS[(y0 + y & 7) << 3 | x0 + x & 7];
                int r = push(p >> 16 & 255, c >> 16 & 255, d), g = push(p >> 8 & 255, c >> 8 & 255, d), b = push(p & 255, c & 255, d);
                out[y * fw + x] = (byte) (r == (p >> 16 & 255) && g == (p >> 8 & 255) && b == (p & 255) ? e : near(near, r, g, b, colors));
            }
            return out;
        }
        private final short[] NEAR = new short[1 << 18];
        private static final int[] DOTS = new int[64];
        static { for (int y = 0; y < 8; y++) for (int x = 0; x < 8; x++) { int v = 0; for (int i = 0; i < 3; i++) { int a = x >> i & 1, b = y >> i & 1; v |= (a ^ b) << 5 - 2 * i | b << 4 - 2 * i; } DOTS[y << 3 | x] = v; } }
        private static int push(int v, int c, int d) { return Math.max(0, Math.min(255, v + (v - c) * d / 32)); }
        private static int near(short[] near, int r, int g, int b, int[] colors) {
            int k = r >> 2 << 12 | g >> 2 << 6 | b >> 2;
            if (near[k] >= 0) return near[k];
            int cr = r & 252 | 2, cg = g & 252 | 2, cb = b & 252 | 2, least = Integer.MAX_VALUE, at = 0;
            for (int i = 0; i < 255; i++) { int e = cr - (colors[i] >> 16 & 255), f = cg - (colors[i] >> 8 & 255), q = cb - (colors[i] & 255), s = 3 * e * e + 4 * f * f + 2 * q * q; if (s < least) { least = s; at = i; } }
            near[k] = (short) at; return at;
        }

        private void pack(byte[] of) throws IOException {
            out.write(8);
            byte[] block = new byte[255]; int n = 0, bits = 0, held = 0, width = 9, next = 258;
            int[] table = new int[1 << 14]; Arrays.fill(table, -1); int[] codes = new int[1 << 14];
            int code = 256; int cur = of[0] & 255; boolean started = false; int i = 1;
            while (true) {
                int emit;
                if (!started) { emit = 256; started = true; }
                else {
                    emit = -1;
                    while (i < of.length) {
                        int c = of[i] & 255, key = cur << 8 | c, at = (key * 0x9E3779B1) >>> 18;
                        while (table[at] >= 0 && table[at] != key) at = at + 1 & (1 << 14) - 1;
                        if (table[at] == key) { cur = codes[at]; i++; continue; }
                        emit = cur;
                        table[at] = key; codes[at] = next;
                        cur = c; i++;
                        break;
                    }
                    if (emit < 0) { emit = cur; i = of.length + 1; }
                }
                bits |= emit << held; held += width;
                while (held >= 8) { block[n++] = (byte) bits; bits >>>= 8; held -= 8; if (n == 255) { out.write(255); out.write(block); n = 0; } }
                if (emit == 256 && next == 258) continue;
                if (i > of.length) {
                    // The reader has just learned one more word, which may make the last code a bit longer.
                    if (next == 1 << width && width < 12) width++;
                    bits |= 257 << held; held += width;
                    while (held > 0) { block[n++] = (byte) bits; bits >>>= 8; held -= 8; if (n == 255) { out.write(255); out.write(block); n = 0; } }
                    if (n > 0) { out.write(n); out.write(block, 0, n); }
                    out.write(0);
                    return;
                }
                if (next == 1 << width && width < 12) width++;
                if (++next == 4096) {
                    bits |= 256 << held; held += width;
                    while (held >= 8) { block[n++] = (byte) bits; bits >>>= 8; held -= 8; if (n == 255) { out.write(255); out.write(block); n = 0; } }
                    Arrays.fill(table, -1); next = 258; width = 9;
                }
            }
        }
        @Override public void close() throws IOException { out.write(0x3b); out.close(); }
    }

    static Bitmap bitmap(int[] px, int w, int h) { return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888); }
}

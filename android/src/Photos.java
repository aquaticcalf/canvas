package dev.bloodnative.tour;

import android.graphics.*;
import android.media.ExifInterface;
import android.os.*;
import android.util.LruCache;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;

/** Decoded photos with their adjustments applied. Nothing here runs on the UI thread except looking in the cache. */
final class Photos {
    static final int SCREEN = 1440, DRAFT = 480;
    static volatile File folder = new File("/");
    private static final Handler main = new Handler(Looper.getMainLooper());
    private static final ExecutorService worker = Executors.newFixedThreadPool(2, r -> { Thread t = new Thread(r, "photos"); t.setDaemon(true); return t; });
    private static final LruCache<String, Bitmap> cache = new LruCache<String, Bitmap>((int) Math.min(192L << 20, Runtime.getRuntime().maxMemory() / 3)) {
        @Override protected int sizeOf(String key, Bitmap b) { return b.getAllocationByteCount(); }
    };
    private static final Set<String> busy = new HashSet<>();
    private static final Map<String, List<Runnable>> waiting = new HashMap<>();

    static File file(String src) { return src.startsWith("/") ? new File(src) : new File(folder, src); }
    static void forget() { cache.evictAll(); }
    static Bitmap peek(String key) { return cache.get(key); }

    /** Returns the picture if it is there. If not, makes it in the background and calls done on the UI thread. */
    static Bitmap get(String key, Callable<Bitmap> make, Runnable done) {
        Bitmap b = cache.get(key);
        if (b != null) return b;
        if (done != null) waiting.computeIfAbsent(key, k -> new ArrayList<>()).add(done);
        if (!busy.add(key)) return null;
        worker.execute(() -> {
            Bitmap made = null;
            try { made = make.call(); }
            catch (OutOfMemoryError e) { cache.evictAll(); }
            catch (Exception e) { android.util.Log.w("Canvas", "Could not make " + key, e); }
            Bitmap ready = made;
            if (ready != null) cache.put(key, ready);
            main.post(() -> {
                busy.remove(key);
                List<Runnable> list = waiting.remove(key);
                if (list != null && ready != null) for (Runnable r : list) r.run();
            });
        });
        return null;
    }

    static Bitmap look(Doc.Layer l, int side, Runnable done) {
        File at = folder;
        return get(at.getPath() + "|" + l.look + "@" + side, () -> make(at, l, side), done);
    }

    static Bitmap make(File at, Doc.Layer l, int side) throws IOException {
        File of = l.src.startsWith("/") ? new File(l.src) : new File(at, l.src);
        Bitmap raw = l.moves() ? Clip.still(of, l.clip, l.clipFrom, side) : decode(of, side);
        float[] fx = Fx.mix(l.fx, l.filter, l.filterAmount);
        boolean duo = l.duoA != 0 || l.duoB != 0;
        if (Fx.plain(fx) && !duo && l.mask.isEmpty() && l.keyColor == 0 && (l.depth.isEmpty() || l.soft <= 0) && l.matteHow.isEmpty() && !l.painted()) return raw;
        int w = raw.getWidth(), h = raw.getHeight();
        int[] px = new int[w * h];
        raw.getPixels(px, 0, w, 0, 0, w, h);
        raw.recycle();
        Fx.key(px, h, l.keyColor, l.keyNear);
        if (!Fx.plain(fx) || duo) Fx.apply(px, w, h, fx, l.duoA, l.duoB);
        if (!l.depth.isEmpty() && l.soft > 0) try { Depth.soften(px, w, h, decodeMask(new File(at, l.depth), w, h), l.soft, l.focus); } catch (IOException e) { android.util.Log.w("Canvas", "No depth", e); }
        if (l.painted()) try { Spell.cast(px, w, h, l, at, l.src + (l.moves() ? l.clipFrom : 0)); } catch (IOException | RuntimeException e) { android.util.Log.w("Canvas", "The magic failed", e); }
        if (!l.matteHow.isEmpty()) try { Matte.read(new File(at, l.matte)).wear(px, w, h, l.matteHow, l.clipFrom); } catch (IOException e) { android.util.Log.w("Canvas", "Nobody to follow", e); }
        if (!l.mask.isEmpty()) mask(px, w, h, decodeMask(new File(at, l.mask), w, h));
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888);
    }

    private static void mask(int[] px, int w, int h, int[] m) {
        Fx.rows(h, (a, b) -> {
            for (int i = a * w; i < b * w; i++) px[i] = px[i] & 0xffffff | ((px[i] >>> 24) * (m[i] >> 8 & 255) / 255) << 24;
        });
    }

    /** Masks are grey pictures: white stays, black goes. */
    static int[] decodeMask(File f, int w, int h) throws IOException {
        Bitmap m = BitmapFactory.decodeFile(f.getPath());
        if (m == null) throw new IOException("No mask " + f);
        Bitmap fit = m.getWidth() == w && m.getHeight() == h ? m : Bitmap.createScaledBitmap(m, w, h, true);
        int[] px = new int[w * h];
        fit.getPixels(px, 0, w, 0, 0, w, h);
        return px;
    }

    static int[] size(File f) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(f.getPath(), o);
        int turn = turn(f);
        return turn == 90 || turn == 270 ? new int[]{o.outHeight, o.outWidth} : new int[]{o.outWidth, o.outHeight};
    }

    private static int turn(File f) {
        try {
            int v = new ExifInterface(f.getPath()).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1);
            return v == 6 ? 90 : v == 3 ? 180 : v == 8 ? 270 : 0;
        } catch (IOException | RuntimeException e) { return 0; }
    }

    static Bitmap decode(File f, int side) throws IOException {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(f.getPath(), o);
        int big = Math.max(o.outWidth, o.outHeight);
        if (big <= 0) throw new IOException("Not a picture: " + f);
        o.inJustDecodeBounds = false;
        o.inSampleSize = 1;
        while (big / (o.inSampleSize * 2) >= side) o.inSampleSize *= 2;
        Bitmap b = BitmapFactory.decodeFile(f.getPath(), o);
        if (b == null) throw new IOException("Not a picture: " + f);
        float k = Math.min(1, side / (float) Math.max(b.getWidth(), b.getHeight()));
        int turn = turn(f);
        if (k < 1 || turn != 0) {
            Matrix m = new Matrix();
            m.postScale(k, k);
            m.postRotate(turn);
            b = Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true);
        }
        return b;
    }

    /** A soft silhouette for shadows, or a hard and wider one for sticker outlines. Alpha only and small. */
    static Bitmap halo(Doc.Layer l, Bitmap from, String look, float spread, float soft, Runnable done, boolean now) {
        // It belongs to this very picture. While a new look is still being made, the old one is on the page.
        String key = folder.getPath() + "|halo|" + look + "|" + from.getGenerationId() + "x" + from.getWidth() + "|" + spread + "|" + soft + "|" + l.cropX + "|" + l.cropY + "|" + l.cropW + "|" + l.cropH;
        Bitmap b = cache.get(key);
        if (b != null) return b;
        if (now) return cacheNow(key, halo(part(l, from), spread, soft));
        return get(key, () -> halo(part(l, from), spread, soft), done);
    }
    /** Only what the crop shows. What is cropped away may not get an outline. */
    private static Bitmap part(Doc.Layer l, Bitmap b) {
        int w = b.getWidth(), h = b.getHeight(), x = Math.max(0, Math.min(w - 1, Math.round(l.cropX * w))), y = Math.max(0, Math.min(h - 1, Math.round(l.cropY * h)));
        return Bitmap.createBitmap(b, x, y, Math.max(1, Math.min(w - x, Math.round(l.cropW * w))), Math.max(1, Math.min(h - y, Math.round(l.cropH * h))));
    }
    private static Bitmap cacheNow(String key, Bitmap b) { cache.put(key, b); return b; }
    static Bitmap keep(String key, Bitmap b) { return cacheNow(key, b); }
    /** Nothing is being made right now. */
    static boolean idle() { return busy.isEmpty(); }

    static final float ROOM = .25f;

    /** The result has a quarter of the longer side as extra room on every edge. */
    static Bitmap halo(Bitmap from, float spread, float soft) {
        int side = spread > 0 ? 900 : 256;
        float k = Math.min(1, side / (float) Math.max(from.getWidth(), from.getHeight()));
        int iw = Math.max(1, Math.round(from.getWidth() * k)), ih = Math.max(1, Math.round(from.getHeight() * k));
        int room = Math.round(Math.max(iw, ih) * ROOM), w = iw + 2 * room, h = ih + 2 * room;
        Bitmap small = Bitmap.createScaledBitmap(from, iw, ih, true);
        int[] in = new int[iw * ih];
        small.getPixels(in, 0, iw, 0, 0, iw, ih);
        float[] a = new float[w * h];
        for (int y = 0; y < ih; y++) for (int x = 0; x < iw; x++) a[(y + room) * w + x + room] = (in[y * iw + x] >>> 24) / 255f;
        if (spread > 0) {
            float r = spread * Math.max(iw, ih), more = r * .6f;
            lone(a, w, h);
            // Out a little too far and back again. That closes thin gaps, like the ones between hairs, and rounds the inner corners.
            float[] d = distance(a, w, h);
            for (int i = 0; i < a.length; i++) a[i] = Math.max(0, Math.min(1, d[i] - r - more + .5f));
            d = distance(a, w, h);
            for (int i = 0; i < a.length; i++) a[i] = Math.max(0, Math.min(1, d[i] - more + .5f));
        }
        int s = Math.round(soft * Math.max(iw, ih));
        if (s > 0) for (int pass = 0; pass < 3; pass++) Fx.box(a.clone(), a, w, h, s);
        int[] out = new int[w * h];
        for (int i = 0; i < out.length; i++) out[i] = Math.round(a[i] * 255) << 24;
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888);
    }

    /** Specks that the cutout left behind would each get a big white blob, so they don't count. */
    static void lone(float[] a, int w, int h) {
        int[] of = new int[a.length], todo = new int[a.length]; List<Integer> sizes = new ArrayList<>(); int most = 0;
        for (int i = 0; i < a.length; i++) {
            if (a[i] <= .5f || of[i] != 0) continue;
            int n = 0, to = 0, id = sizes.size() + 1; todo[to++] = i; of[i] = id;
            while (n < to) {
                int p = todo[n++], x = p % w;
                if (x > 0 && of[p - 1] == 0 && a[p - 1] > .5f) { of[p - 1] = id; todo[to++] = p - 1; }
                if (x < w - 1 && of[p + 1] == 0 && a[p + 1] > .5f) { of[p + 1] = id; todo[to++] = p + 1; }
                if (p >= w && of[p - w] == 0 && a[p - w] > .5f) { of[p - w] = id; todo[to++] = p - w; }
                if (p + w < a.length && of[p + w] == 0 && a[p + w] > .5f) { of[p + w] = id; todo[to++] = p + w; }
            }
            sizes.add(to); most = Math.max(most, to);
        }
        for (int i = 0; i < a.length; i++) if (of[i] != 0 && sizes.get(of[i] - 1) < most * .004f) a[i] = 0;
    }

    /** The exact distance from every pixel to the shape, columns first and then rows. An edge pixel knows how much of it is covered. */
    static float[] distance(float[] a, int w, int h) {
        float far = 1e9f; float[] d = new float[a.length];
        for (int i = 0; i < d.length; i++) { float in = a[i] > .5f ? Math.max(0, 1 - a[i]) : far; d[i] = in == far ? far : in * in; }
        int n = Math.max(w, h); float[] f = new float[n], z = new float[n + 1]; int[] v = new int[n];
        for (int x = 0; x < w; x++) { for (int y = 0; y < h; y++) f[y] = d[y * w + x]; near(f, h, v, z); for (int y = 0, k = 0; y < h; y++) { while (z[k + 1] < y) k++; float t = y - v[k]; d[y * w + x] = t * t + f[v[k]]; } }
        for (int y = 0; y < h; y++) { System.arraycopy(d, y * w, f, 0, w); near(f, w, v, z); for (int x = 0, k = 0; x < w; x++) { while (z[k + 1] < x) k++; float t = x - v[k]; d[y * w + x] = (float) Math.sqrt(t * t + f[v[k]]); } }
        return d;
    }
    /** Which parabola is the lowest where. */
    private static void near(float[] f, int n, int[] v, float[] z) {
        int k = 0; v[0] = 0; z[0] = Float.NEGATIVE_INFINITY; z[1] = Float.POSITIVE_INFINITY;
        for (int q = 1; q < n; q++) {
            float s;
            while (true) { int p = v[k]; s = (float) (((double) f[q] + (double) q * q - f[p] - (double) p * p) / (2.0 * (q - p))); if (s > z[k] || k == 0) break; k--; }
            if (s <= z[k]) { v[k] = q; } else { v[++k] = q; z[k] = s; }
            z[k + 1] = Float.POSITIVE_INFINITY;
        }
    }

    static void run(Runnable work) { worker.execute(work); }
}

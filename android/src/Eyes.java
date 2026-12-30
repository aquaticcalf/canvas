package dev.bloodnative.tour;

import ai.onnxruntime.*;
import android.graphics.*;
import java.io.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Sees faces and reads what is written in a photo. Everything stays on the phone. */
final class Eyes {
    /** A face: where it is, its two eyes, and how sure that is. Everything goes from 0 to 1. */
    static final class Face { float x, y, w, h, ax, ay, bx, by, sure; }
    /** A row of words, turned the way it was found. */
    static final class Row { float x, y, w, h; String text = ""; float sure; }

    static List<Face> faces(Bitmap photo) throws OrtException, IOException {
        final int n = 640; float k = n / (float) Math.max(photo.getWidth(), photo.getHeight()); int w = Math.max(1, Math.round(photo.getWidth() * k)), h = Math.max(1, Math.round(photo.getHeight() * k)); int[] px = Brain.pixels(Bitmap.createScaledBitmap(photo, w, h, true)); FloatBuffer in = Brain.floats(3 * n * n);
        for (int q = 0; q <= 16; q += 8) for (int y = 0; y < n; y++) for (int x = 0; x < n; x++) in.put(x < w && y < h ? px[y * w + x] >> q & 255 : 0); in.rewind(); List<Face> all = new ArrayList<>(); OrtSession s = Brain.model("faces");
        try (OnnxTensor t = OnnxTensor.createTensor(OrtEnvironment.getEnvironment(), in, new long[]{1, 3, n, n}); OrtSession.Result r = s.run(Collections.singletonMap(s.getInputNames().iterator().next(), t))) {
            for (int step = 8; step <= 32; step *= 2) {
                FloatBuffer cls = of(r, "cls_" + step), obj = of(r, "obj_" + step), box = of(r, "bbox_" + step), eyes = of(r, "kps_" + step); int side = n / step;
                for (int i = 0; i < side * side; i++) {
                    float sure = (float) Math.sqrt(Math.max(0, Math.min(1, cls.get(i))) * Math.max(0, Math.min(1, obj.get(i)))); if (sure < .6f) continue; int cx = i % side, cy = i / side; Face f = new Face(); f.sure = sure; f.w = (float) Math.exp(box.get(4 * i + 2)) * step / w; f.h = (float) Math.exp(box.get(4 * i + 3)) * step / h; f.x = (cx + box.get(4 * i)) * step / w - f.w / 2; f.y = (cy + box.get(4 * i + 1)) * step / h - f.h / 2;
                    f.ax = (cx + eyes.get(10 * i)) * step / w; f.ay = (cy + eyes.get(10 * i + 1)) * step / h; f.bx = (cx + eyes.get(10 * i + 2)) * step / w; f.by = (cy + eyes.get(10 * i + 3)) * step / h; all.add(f);
                }
            }
        }
        all.sort((a, b) -> Float.compare(b.sure, a.sure)); List<Face> kept = new ArrayList<>(); for (Face f : all) { boolean twin = false; for (Face g : kept) { float u = Math.min(f.x + f.w, g.x + g.w) - Math.max(f.x, g.x), v = Math.min(f.y + f.h, g.y + g.h) - Math.max(f.y, g.y); if (u > 0 && v > 0 && u * v > .35f * Math.min(f.w * f.h, g.w * g.h)) twin = true; } if (!twin && kept.size() < 40) kept.add(f); } return kept;
    }
    private static FloatBuffer of(OrtSession.Result r, String name) throws OrtException { return ((OnnxTensor) r.get(name).get()).getFloatBuffer(); }

    /** Finds rows of words, and reads them. */
    static List<Row> read(Bitmap photo) throws OrtException, IOException {
        int pw = photo.getWidth(), ph = photo.getHeight(); float k = Math.min(1.6f, 1216f / Math.max(pw, ph)); int w = Math.max(1, Math.round(pw * k / 32)) * 32, h = Math.max(1, Math.round(ph * k / 32)) * 32; int[] px = Brain.pixels(Bitmap.createScaledBitmap(photo, w, h, true)); FloatBuffer in = Brain.floats(3 * w * h);
        float[] mean = {.485f, .456f, .406f}, dev = {.229f, .224f, .225f}; for (int q = 0; q < 3; q++) for (int c : px) in.put(((c >> 8 * q & 255) / 255f - mean[q]) / dev[q]); in.rewind(); float[] sure = new float[w * h]; OrtSession s = Brain.model("lines");
        try (OnnxTensor t = OnnxTensor.createTensor(OrtEnvironment.getEnvironment(), in, new long[]{1, 3, h, w}); OrtSession.Result r = s.run(Collections.singletonMap(s.getInputNames().iterator().next(), t))) { ((OnnxTensor) r.get(0)).getFloatBuffer().get(sure); }
        List<Row> rows = new ArrayList<>(); boolean[] been = new boolean[sure.length]; int[] todo = new int[sure.length];
        for (int i = 0; i < sure.length; i++) {
            if (been[i] || sure[i] < .3f) continue; int n = 0, x0 = w, y0 = h, x1 = 0, y1 = 0; float sum = 0; todo[n++] = i; been[i] = true;
            for (int j = 0; j < n; j++) { int p = todo[j], x = p % w, y = p / w; x0 = Math.min(x0, x); x1 = Math.max(x1, x); y0 = Math.min(y0, y); y1 = Math.max(y1, y); sum += sure[p]; for (int e = 0; e < 4; e++) { int u = x + (e == 0 ? 1 : e == 1 ? -1 : 0), v = y + (e == 2 ? 1 : e == 3 ? -1 : 0); if (u < 0 || v < 0 || u >= w || v >= h) continue; int m = v * w + u; if (!been[m] && sure[m] >= .3f) { been[m] = true; todo[n++] = m; } } }
            if (n < 24 || sum / n < .5f) continue; float bw = x1 - x0 + 1, bh = y1 - y0 + 1; if (bh < 5 || bw < 5) continue;
            // What is found is only the middle of the letters, so it grows by what the letters are likely to be.
            float grow = n * 1.75f / (2 * (bw + bh)) + 1; Row r = new Row(); r.x = Math.max(0, x0 - grow) / w; r.y = Math.max(0, y0 - grow) / h; r.w = Math.min(w, x1 + 1 + grow) / w - r.x; r.h = Math.min(h, y1 + 1 + grow) / h - r.y; rows.add(r);
        }
        rows.sort((a, b) -> Float.compare(a.y + a.h / 2, b.y + b.h / 2)); if (rows.size() > 60) rows = new ArrayList<>(rows.subList(0, 60));
        for (Row r : rows) spell(photo, r); rows.removeIf(r -> r.text.trim().isEmpty() || r.sure < .5f); return rows;
    }
    private static String[] letters;
    private static void spell(Bitmap photo, Row r) throws OrtException, IOException {
        if (letters == null) letters = new String(Art.bytes("models/letters.txt"), StandardCharsets.UTF_8).split("\n", -1); int pw = photo.getWidth(), ph = photo.getHeight(), x = Math.max(0, Math.round(r.x * pw)), y = Math.max(0, Math.round(r.y * ph)), bw = Math.max(2, Math.min(pw - x, Math.round(r.w * pw))), bh = Math.max(2, Math.min(ph - y, Math.round(r.h * ph))); Bitmap part = Bitmap.createBitmap(photo, x, y, bw, bh);
        if (bh > bw * 1.6f) { Matrix m = new Matrix(); m.postRotate(-90); part = Bitmap.createBitmap(part, 0, 0, bw, bh, m, true); int t = bw; bw = bh; bh = t; } int w = Math.max(48, Math.min(2400, Math.round(48f * bw / bh))); int[] px = Brain.pixels(Bitmap.createScaledBitmap(part, w, 48, true)); int wide = Math.max(320, w); FloatBuffer in = Brain.floats(3 * 48 * wide);
        for (int q = 0; q < 3; q++) for (int v = 0; v < 48; v++) for (int u = 0; u < wide; u++) in.put(u < w ? (px[v * w + u] >> 8 * q & 255) / 127.5f - 1 : 0); in.rewind(); OrtSession s = Brain.model("letters"); StringBuilder out = new StringBuilder(); float sum = 0; int n = 0;
        try (OnnxTensor t = OnnxTensor.createTensor(OrtEnvironment.getEnvironment(), in, new long[]{1, 3, 48, wide}); OrtSession.Result res = s.run(Collections.singletonMap(s.getInputNames().iterator().next(), t))) {
            OnnxTensor o = (OnnxTensor) res.get(0); long[] shape = o.getInfo().getShape(); int steps = (int) shape[1], many = (int) shape[2], last = 0; FloatBuffer v = o.getFloatBuffer(); for (int i = 0; i < steps; i++) { int best = 0; float most = -1; for (int j = 0; j < many; j++) { float e = v.get(i * many + j); if (e > most) { most = e; best = j; } } if (best != 0 && best != last) { out.append(best - 1 < letters.length && !letters[best - 1].isEmpty() ? letters[best - 1] : " "); sum += most; n++; } last = best; }
        }
        r.text = out.toString().trim(); r.sure = n == 0 ? 0 : sum / n;
    }

    /** Whether a stranger could use this to call, find, write to or pay someone. */
    static boolean secret(String s) {
        String t = s.trim(); int digits = 0; for (char c : t.toCharArray()) if (Character.isDigit(c)) digits++;
        if (t.contains("@") && t.length() > 4) return true; if (digits >= 5) return true;
        // Number plates mix a few letters with a few digits.
        if (t.length() >= 5 && t.length() <= 11 && digits >= 2 && t.matches("[A-Z0-9 .\\-]+") && t.matches(".*[A-Z].*")) return true;
        return t.toLowerCase(Locale.ROOT).matches(".*\\d+[a-z]?,? .*\\b(street|st|road|rd|avenue|ave|lane|ln|drive|dr|boulevard|blvd|court|ct|square|sq|way|place|pl|close|flat|apt|apartment)\\b.*|.*\\b(street|road|avenue|lane|boulevard)\\b.*\\d.*|.*\\b(password|passport|account|card no|iban|pin)\\b.*");
    }
}

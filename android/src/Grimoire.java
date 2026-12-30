package dev.bloodnative.tour;

import android.graphics.Bitmap;
import java.io.*;
import java.util.*;
import org.json.*;

/** Looks at a photo before some magic starts, and says with which numbers it should start. */
final class Grimoire {
    static Bitmap photo(File home, Doc.Layer l) throws IOException { return l.moves() ? Clip.still(new File(home, l.src), l.clip, l.clipFrom, Photos.SCREEN) : Photos.decode(new File(home, l.src), Photos.SCREEN); }
    static float[] deep(File home, Doc.Layer l, Bitmap b, JSONObject o) throws Exception {
        float[] d; if (!l.depth.isEmpty() && new File(home, l.depth).exists()) { int[] m = Photos.decodeMask(new File(home, l.depth), b.getWidth(), b.getHeight()); d = new float[m.length]; for (int i = 0; i < d.length; i++) d[i] = (m[i] >> 8 & 255) / 255f; o.put("src", l.depth); return d; }
        String to = Magic.name("depth", ".png"); d = Brain.depth(b); Brain.save(d, b.getWidth(), b.getHeight(), new File(home, to)); o.put("src", to); return d;
    }
    /** Who or what the photo is about, as a file. Empty when there is nobody. */
    static String subject(File home, Doc.Layer l, Bitmap b) throws Exception {
        if (!l.mask.isEmpty()) return l.mask; float[] a = Brain.subject(b); if (a == null) return ""; String to = Magic.name("mask", ".png"); Brain.save(a, b.getWidth(), b.getHeight(), new File(home, to)); return to;
    }
    /** The strongest color that there is enough of. */
    private static int loudest(int[] px) {
        float[] sum = new float[24]; double[][] mean = new double[24][4]; for (int i = 0; i < px.length; i += 11) { float[] c = Depth.lab(px[i]); float l = (float) Math.hypot(c[1], c[2]); if (l < .06f) continue; int k = (int) ((Math.atan2(c[2], c[1]) / Math.PI + 1) * 11.999); sum[k] += l * l; mean[k][0] += px[i] >> 16 & 255; mean[k][1] += px[i] >> 8 & 255; mean[k][2] += px[i] & 255; mean[k][3]++; } int best = 0; for (int i = 1; i < 24; i++) if (sum[i] > sum[best]) best = i; double n = mean[best][3]; return n == 0 ? 0xffe0402c : 0xff000000 | (int) (mean[best][0] / n) << 16 | (int) (mean[best][1] / n) << 8 | (int) (mean[best][2] / n);
    }
    static JSONObject cast(File home, Doc.Layer l, String kind, String how) throws Exception {
        Bitmap b = photo(home, l); JSONObject o = new JSONObject().put("kind", kind).put("how", how); int w = b.getWidth(), h = b.getHeight();
        switch (kind) {
            case "sun": deep(home, l, b, o); o.put("a", .6).put("b", .55).put("color", 0xffffd9a0L).put("on", new JSONArray().put(.76).put(.24).put(.85)); break;
            case "weather": deep(home, l, b, o); o.put("a", .55).put("b", .58); break;
            case "sky": { JSONObject rest = new JSONObject(); float[] sky = Spell.above(b, deep(home, l, b, rest)); if (sky == null) throw new IOException("sky"); String to = Magic.name("mask", ".png"); Brain.save(sky, w, h, new File(home, to)); o.put("src", to).put("a", .8).put("b", .4); break; }
            case "pop": if (how.equals("one")) { o.put("a", 1).put("color", 0xffffffffL & loudest(Brain.pixels(b))); break; } { String m = subject(home, l, b); if (m.isEmpty()) throw new IOException("nothing"); o.put("src", m).put("a", 1); break; }
            case "stretch": {
                String m = subject(home, l, b); float x = .5f, y = .5f; if (!m.isEmpty()) { int[] px = Photos.decodeMask(new File(home, m), 64, 64); float sx = 0, sy = 0, n = 0; for (int i = 0; i < px.length; i++) if ((px[i] >> 8 & 255) > 127) { sx += i % 64; sy += i / 64; n++; } if (n > 0) { x = (sx / n + .5f) / 64; y = (sy / n + .5f) / 64; } }
                o.put("src", m).put("a", .5).put("on", new JSONArray().put(x).put(y).put(x > .5 ? -x : 1 - x).put(0)); break;
            }
            case "hide": {
                JSONArray on = new JSONArray(); for (Eyes.Face f : Eyes.faces(b)) { double g = .12; on.put(f.x - f.w * g).put(f.y - f.h * g * .6).put(f.w * (1 + 2 * g)).put(f.h * (1 + 1.4 * g)).put(1); }
                for (Eyes.Row r : Eyes.read(b)) if (Eyes.secret(r.text)) on.put(r.x).put(r.y).put(r.w).put(r.h).put(0);
                o.put("a", .5).put("on", on); break;
            }
        }
        return o;
    }
}

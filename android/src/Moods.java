package dev.bloodnative.tour;

import android.graphics.*;
import java.io.*;
import org.json.*;

/** Makes a whole design of stickers out of one photo: the same face in eight moods. */
final class Moods {
    /** The words, the font, the color of the letters and of what is around them, how the cutout is turned, and an emoji for the corner. */
    private static final Object[][] ALL = {
        {"yes!", "fredoka", 0xffffffffL, 0xff0b4ddbL, -6, "👍"}, {"nope", "anton", 0xffffffffL, 0xffff5a3cL, 5, "🙅"}, {"LOL", "bangers", 0xffffc91fL, 0xff0b1720L, -10, "😂"}, {"love it", "pacifico", 0xffffffffL, 0xffff4d8dL, 4, "❤️"},
        {"good night", "caveat", 0xffffffffL, 0xff3b2f7fL, 90, "🌙"}, {"what?!", "bangers", 0xffffffffL, 0xff1f9e9aL, 12, "❓"}, {"party!", "shrikhand", 0xffffc145L, 0xff0b1720L, -4, "🎉"}, {"", "", 0L, 0L, 0, "✨"}};

    static JSONObject make(File root, File from, Doc.Layer l, Bitmap photo, String mask, String name) throws IOException, JSONException {
        File at = new File(root, Store.free(root, name + " stickers")); File assets = new File(at, "assets"); if (!assets.mkdirs()) throw new IOException("Could not make " + at);
        Store.copy(new File(from, l.src), new File(at, l.src));
        // Only the part with the subject in it.
        int w = photo.getWidth(), h = photo.getHeight(), x0 = w, y0 = h, x1 = 0, y1 = 0; int[] m = Photos.decodeMask(new File(from, mask), w, h); for (int i = 0; i < m.length; i++) if ((m[i] & 255) > 127) { x0 = Math.min(x0, i % w); x1 = Math.max(x1, i % w); y0 = Math.min(y0, i / w); y1 = Math.max(y1, i / w); }
        // A sticker has a clean edge, without the faint bits a soft cutout keeps.
        float[] crisp = new float[m.length]; for (int i = 0; i < m.length; i++) crisp[i] = Math.max(0, Math.min(1, ((m[i] & 255) / 255f - .4f) / .3f)); Brain.save(crisp, w, h, new File(at, mask));
        if (x1 <= x0 || y1 <= y0) throw new IOException("nothing");
        double cw = (x1 - x0 + 1) / (double) w, ch = (y1 - y0 + 1) / (double) h; JSONObject crop = new JSONObject().put("x", x0 / (double) w).put("y", y0 / (double) h).put("w", cw).put("h", ch); JSONArray pages = new JSONArray();
        for (int i = 0; i < ALL.length; i++) {
            Object[] a = ALL[i]; String text = (String) a[0]; boolean plain = text.isEmpty(); int turn = (Integer) a[4]; boolean lies = turn == 90; double wide = 440, tall = plain ? 440 : 350, k = Math.min((lies ? tall : wide) / (cw * w), (lies ? wide : tall) / (ch * h)), iw = cw * w * k, ih = ch * h * k, seen = lies ? iw : ih;
            JSONArray layers = new JSONArray().put(new JSONObject().put("id", 1).put("kind", "image").put("src", l.src).put("mask", mask).put("crop", crop).put("x", 256).put("y", plain ? 256 : Math.max(26 + seen / 2, 372 - seen / 2)).put("w", iw).put("h", ih).put("rot", turn).put("outline_w", 7).put("outline_color", 0xffffffffL).put("flip_x", i % 3 == 2));
            if (!plain) layers.put(new JSONObject().put("id", 2).put("kind", "text").put("text", text).put("font", a[1]).put("bold", true).put("size", text.length() > 7 ? 92 : 112).put("leading", 1.05).put("x", 256).put("y", 432).put("w", 500).put("h", 118).put("rot", i % 2 == 0 ? -4 : 3).put("fill", a[2]).put("effect", "outline").put("effect_color", a[3]).put("amount", .55));
            layers.put(new JSONObject().put("id", 3).put("kind", "emoji").put("text", a[5]).put("x", i % 2 == 0 ? 428 : 84).put("y", 92).put("w", 104).put("h", 104).put("rot", i % 2 == 0 ? 12 : -12));
            pages.put(new JSONObject().put("id", i + 1).put("color", 0xffffffffL).put("layers", layers));
        }
        JSONObject d = new JSONObject().put("name", name + " stickers").put("width", 512).put("height", 512).put("pages", pages); Store.write(at, d); return new JSONObject().put("slug", Store.path(root, at)).put("doc", d);
    }
}

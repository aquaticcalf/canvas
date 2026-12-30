package dev.bloodnative.tour;

import android.graphics.*;
import android.os.Build;
import java.util.*;
import org.json.*;

/** One page as the canvas sees it. Blood owns the document; this is the read-only copy that gets drawn. */
final class Doc {
    /** Captions take turns. While nothing plays only one of them is there: the chosen one, or else the first. */
    boolean shows(Layer l, java.util.Collection<?> picked) {
        if (!l.caption) return true; Layer one = null;
        for (Layer x : layers) if (x.caption && !x.hidden) { if (picked != null && picked.contains(x.id)) return picked.contains(l.id); if (one == null || x.starts < one.starts) one = x; }
        return one == null || one.id == l.id;
    }

    static final class Layer {
        final JSONObject json;
        final long id, group;
        final String kind, src, mask, shape, text, font, align, effect, blend, filter, path, pen, list, clip, enter, sway, ramp, border, voice, depth, matte, matteHow;
        final float soft, focus;
        /** When each word of a caption is said, counted from when it appears. */
        final float[] said; final boolean caption;
        /** Stops of a path through the page: when, x, y, width, turn and how solid. */
        final float[][] keys;
        final int keyColor;
        final float keyNear;
        final boolean frozen;
        final float clipFrom, clipTo, speed, volume, starts, ends;
        float x, y, w, h, rot, cropX, cropY, cropW, cropH;
        final float opacity, radius, angle, strokeW, dash, spacing, leading, amount, curve;
        final float shadowDist, shadowAngle, shadowBlur, shadowAlpha, outlineW, filterAmount, boxW, boxH;
        float size;
        final boolean flipX, flipY, locked, hidden, bold, italic, underline, upper, shadow;
        final int fill, fill2, stroke, effectColor, shadowColor, outlineColor, duoA, duoB;
        final float[] fx; final Spell[] spells;
        final String look;
        Painter.Words words;
        Object node;
        String nodeKey = "";

        Layer(JSONObject o) {
            json = o;
            id = o.optLong("id"); group = o.optLong("group");
            kind = o.optString("kind"); src = o.optString("src"); mask = o.optString("mask"); shape = o.optString("shape");
            text = o.optString("text"); font = o.optString("font", "inter"); align = o.optString("align", "center"); effect = o.optString("effect");
            blend = o.optString("blend"); filter = o.optString("filter"); path = o.optString("path"); pen = o.optString("pen"); list = o.optString("list");
            clip = o.optString("clip"); enter = o.optString("enter"); sway = o.optString("sway");
            clipFrom = f(o, "clip_from", 0); clipTo = Math.max(clipFrom + .05f, f(o, "clip_to", 0)); speed = Math.max(.1f, f(o, "speed", 1)); volume = f(o, "volume", 1); starts = f(o, "starts", 0); ends = f(o, "ends", 0);
            x = f(o, "x", 0); y = f(o, "y", 0); w = f(o, "w", 100); h = f(o, "h", 100); rot = f(o, "rot", 0); size = f(o, "size", 48);
            opacity = f(o, "opacity", 1);
            ramp = o.optString("ramp"); border = o.optString("border"); voice = o.optString("voice"); frozen = o.optBoolean("frozen"); depth = o.optString("depth"); matte = o.optString("matte"); matteHow = matte.isEmpty() ? "" : o.optString("matte_how"); soft = f(o, "soft", 0); caption = !o.optString("caption").isEmpty(); focus = f(o, "focus", 1);
            JSONArray words = o.optJSONArray("said"); said = new float[words == null ? 0 : words.length()]; for (int i = 0; i < said.length; i++) said[i] = (float) words.optDouble(i); keyColor = color(o, "key_color", 0); keyNear = f(o, "key_near", .4f);
            JSONArray stops = o.optJSONArray("keys"); keys = new float[stops == null ? 0 : stops.length()][];
            for (int i = 0; i < keys.length; i++) { JSONObject k = stops.optJSONObject(i); keys[i] = new float[]{f(k, "at", 0), f(k, "x", x), f(k, "y", y), f(k, "w", w), f(k, "rot", rot), f(k, "opacity", 1)}; }
            JSONObject crop = o.optJSONObject("crop");
            cropX = f(crop, "x", 0); cropY = f(crop, "y", 0); cropW = f(crop, "w", 1); cropH = f(crop, "h", 1);
            radius = f(o, "radius", 0); angle = f(o, "angle", 0); strokeW = f(o, "stroke_w", 0); dash = f(o, "dash", 0);
            spacing = f(o, "spacing", 0); leading = f(o, "leading", 1.2f); amount = f(o, "amount", .5f); curve = f(o, "curve", 0);
            shadowDist = f(o, "shadow_dist", .3f); shadowAngle = f(o, "shadow_angle", 45); shadowBlur = f(o, "shadow_blur", .4f); shadowAlpha = f(o, "shadow_alpha", .4f);
            outlineW = f(o, "outline_w", 0); filterAmount = f(o, "filter_amount", 1); boxW = f(o, "box_w", 100); boxH = f(o, "box_h", 100);
            flipX = o.optBoolean("flip_x"); flipY = o.optBoolean("flip_y"); locked = o.optBoolean("locked"); hidden = o.optBoolean("hidden");
            bold = o.optBoolean("bold"); italic = o.optBoolean("italic"); underline = o.optBoolean("underline"); upper = o.optBoolean("upper"); shadow = o.optBoolean("shadow");
            fill = color(o, "fill", 0xff0b1720); fill2 = color(o, "fill2", 0); stroke = color(o, "stroke", 0xff0b1720);
            effectColor = color(o, "effect_color", 0xffff6a4d); shadowColor = color(o, "shadow_color", 0xff000000); outlineColor = color(o, "outline_color", 0xffffffff);
            duoA = color(o, "duo_a", 0); duoB = color(o, "duo_b", 0);
            fx = Fx.read(o.optJSONObject("fx"));
            spells = Spell.read(o.optJSONArray("spells")); StringBuilder magic = new StringBuilder(); for (Spell s : spells) if (s.inside()) magic.append('|').append(s.key);
            look = kind.equals("image") ? src + "|" + mask + "|" + Arrays.hashCode(fx) + "|" + filter + filterAmount + "|" + duoA + "," + duoB + (keyColor == 0 ? "" : "|" + keyColor + "," + keyNear) + (clip.isEmpty() ? "" : "|" + clip + clipFrom) + (depth.isEmpty() || soft <= 0 ? "" : "|" + depth + soft + "," + focus) + (matteHow.isEmpty() ? "" : "|" + matte + matteHow) + magic : "";
        }

        boolean image() { return kind.equals("image"); }
        /** A video or a moving GIF. */
        boolean moves() { return !clip.isEmpty() && !src.isEmpty(); }
        /** Whether it looks different at different moments. */
        boolean alive() { return moves() || !enter.isEmpty() || !sway.isEmpty() || starts > 0 || ends > 0 || keys.length > 0 || stirs(); }
        /** Never stands still while time runs, because of its magic. */
        boolean stirs() { for (Spell s : spells) if (s.stirs()) return true; return false; }
        Spell spell(String kind) { for (Spell s : spells) if (s.kind.equals(kind)) return s; return null; }
        boolean painted() { for (Spell s : spells) if (s.inside()) return true; return false; }
        /** Where the path is at a moment of the page. It leaves and arrives softly. */
        static float[] pose(float[][] k, float t) {
            if (t <= k[0][0] || k.length == 1) return k[0].clone();
            int i = 0; while (i + 1 < k.length && k[i + 1][0] <= t) i++;
            if (i + 1 >= k.length) return k[k.length - 1].clone();
            float p = (t - k[i][0]) / Math.max(.001f, k[i + 1][0] - k[i][0]); p = p * p * (3 - 2 * p); float[] out = new float[6];
            for (int j = 1; j < 6; j++) out[j] = k[i][j] + (k[i + 1][j] - k[i][j]) * p; out[0] = t; return out;
        }
        boolean words() { return kind.equals("text"); }

        /** The same layer with one value changed, for showing a slider while it moves. */
        Layer with(String key, Object value) {
            try {
                JSONObject o = new JSONObject(json.toString());
                o.put("x", x).put("y", y).put("w", w).put("h", h).put("rot", rot).put("size", size);
                int dot = key.indexOf('.');
                if (key.startsWith("spell.")) { String[] part = key.split("\\."); JSONArray list = o.optJSONArray("spells"); for (int i = 0; list != null && i < list.length(); i++) if (list.getJSONObject(i).optString("kind").equals(part[1])) list.getJSONObject(i).put(part[2], value); return new Layer(o); }
                if (key.equals("path_at")) { if (keys.length > 0) { float[] q = pose(keys, ((Number) value).floatValue()); float k = q[3] / Math.max(1, w); o.put("x", q[1]).put("y", q[2]).put("w", q[3]).put("h", h * k).put("size", size * k).put("rot", q[4]).put("opacity", q[5]); } }
                else if (dot < 0) o.put(key, value);
                else {
                    JSONObject in = o.optJSONObject(key.substring(0, dot));
                    if (in == null) o.put(key.substring(0, dot), in = new JSONObject());
                    in.put(key.substring(dot + 1), value);
                }
                return new Layer(o);
            } catch (JSONException e) { return this; }
        }
    }

    static float f(JSONObject o, String k, float d) { return o == null ? d : (float) o.optDouble(k, d); }
    static int color(JSONObject o, String k, int d) { return o.has(k) ? (int) o.optLong(k, d) : d; }

    final float width, height;
    int color, color2;
    /** How the background moves, or nothing. */
    final String live;
    float angle;
    final Layer photo;
    final List<Layer> layers = new ArrayList<>();

    /** Keeps the old Layer objects, and what was recorded for them, wherever nothing changed. */
    Doc(JSONObject o, float width, float height, Doc old) {
        this.width = width; this.height = height;
        color = color(o, "color", 0xffffffff); color2 = color(o, "color2", 0); angle = f(o, "angle", 0); live = o.optString("live");
        String src = o.optString("photo");
        Layer back = null;
        if (!src.isEmpty()) {
            back = reuse(cover(src, f(o, "photo_w", 1), f(o, "photo_h", 1), width, height, f(o, "photo_dim", 0)), old == null ? null : old.photo);
        }
        photo = back;
        Map<Long, Layer> before = new HashMap<>();
        if (old != null) for (Layer l : old.layers) before.put(l.id, l);
        JSONArray list = o.optJSONArray("layers");
        for (int i = 0; list != null && i < list.length(); i++) {
            JSONObject item = list.optJSONObject(i);
            if (item != null) layers.add(reuse(item, before.get(item.optLong("id"))));
        }
    }

    private static Layer reuse(JSONObject o, Layer old) {
        if (old != null && old.json.length() == o.length() && old.json.toString().equals(o.toString())) {
            JSONObject crop = o.optJSONObject("crop");
            old.cropX = f(crop, "x", 0); old.cropY = f(crop, "y", 0); old.cropW = f(crop, "w", 1); old.cropH = f(crop, "h", 1);
            old.x = f(o, "x", 0); old.y = f(o, "y", 0); old.w = f(o, "w", 100); old.h = f(o, "h", 100); old.rot = f(o, "rot", 0); old.size = f(o, "size", 48);
            old.node = null;
            return old;
        }
        return new Layer(o);
    }

    static JSONObject cover(String src, float pw, float ph, float w, float h, float dim) {
        float cw = 1, ch = 1, a = w / h, p = pw / ph;
        if (p > a) cw = a / p; else ch = p / a;
        try {
            return new JSONObject().put("id", -1).put("kind", "image").put("src", src).put("x", w / 2).put("y", h / 2).put("w", w).put("h", h).put("fx", new JSONObject().put("brightness", -dim))
                .put("crop", new JSONObject().put("x", (1 - cw) / 2).put("y", (1 - ch) / 2).put("w", cw).put("h", ch));
        } catch (JSONException e) { throw new IllegalStateException(e); }
    }

    Layer find(long id) {
        for (Layer l : layers) if (l.id == id) return l;
        return null;
    }
}

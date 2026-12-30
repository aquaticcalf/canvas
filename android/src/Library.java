package dev.bloodnative.tour;

import android.content.Context;
import android.database.Cursor;
import android.graphics.*;
import android.net.Uri;
import android.provider.OpenableColumns;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import org.json.*;

/**
 * What every design shares, as plain files next to the designs: .library/uploads, .library/brand, .library/stickers.
 * A design that uses something gets its own copy, so a design's folder is always whole.
 */
final class Library {
    static File home(Context c) { return new File(Store.root(c), ".library"); }
    static File uploads(Context c) { return new File(home(c), "uploads"); }
    static File brand(Context c) { return new File(home(c), "brand"); }

    /** A name that any file system takes, close to what was typed. */
    static String clean(String s) {
        s = s.replaceAll("[\\p{Cntrl}/\\\\:*?\"<>|]+", " ").replaceAll("\\s+", " ").trim();
        while (s.startsWith(".")) s = s.substring(1).trim();
        while (s.getBytes(StandardCharsets.UTF_8).length > 80) s = s.substring(0, s.length() - 1).trim();
        return s;
    }
    static File free(File in, String name, String end) {
        File f = new File(in, name + end);
        for (int i = 2; f.exists(); i++) f = new File(in, name + " " + i + end);
        return f;
    }

    static String kind(String name) {
        String n = name.toLowerCase(Locale.ROOT);
        if (n.matches(".*\\.(jpg|jpeg|png|webp|heic|heif|bmp|avif)")) return "photo";
        if (n.endsWith(".gif")) return "gif";
        if (n.matches(".*\\.(mp4|m4v|mov|webm|mkv|3gp)")) return "video";
        if (n.matches(".*\\.(mp3|m4a|aac|ogg|oga|opus|wav|flac|amr|mid)")) return "sound";
        return "";
    }

    // Sizes and lengths take a while to read, so they are read once for each file.
    private static final Map<String, float[]> known = new HashMap<>();
    /** Width, height, seconds and 1 for a clip. Null when the file can't be used. */
    private static float[] facts(File f) {
        String key = f.getPath() + "|" + f.length() + "|" + f.lastModified();
        synchronized (known) { if (known.containsKey(key)) return known.get(key); }
        float[] out = null; String kind = kind(f.getName());
        if (kind.equals("photo")) { int[] s = Photos.size(f); if (s[0] > 0) out = new float[]{s[0], s[1], 0}; }
        else if (kind.equals("gif")) { try { Gif g = new Gif(Files.readAllBytes(f.toPath())); out = new float[]{g.w, g.h, g.count() > 1 ? g.seconds() : 0}; } catch (IOException e) { /* not one */ } }
        else if (!kind.isEmpty()) { float[] v = Clip.facts(f); if (v != null && (kind.equals("sound") ? v[3] > 0 : v[0] > 0)) out = new float[]{Math.max(1, v[0]), Math.max(1, v[1]), v[2]}; }
        synchronized (known) { known.put(key, out); }
        return out;
    }
    static JSONObject tell(File f, String src) throws JSONException {
        float[] s = facts(f); if (s == null) return null;
        String kind = kind(f.getName()), name = f.getName(); int dot = name.lastIndexOf('.');
        // A GIF with one frame is just a photo.
        return new JSONObject().put("src", src).put("name", dot > 0 ? name.substring(0, dot) : name).put("clip", s[2] <= 0 ? "" : kind.equals("photo") ? "" : kind).put("w", s[0]).put("h", s[1]).put("long", Math.round(s[2] * 1000) / 1000.0);
    }

    private static List<File> files(File at) {
        File[] f = at.listFiles(x -> x.isFile() && !x.getName().startsWith(".")); List<File> out = f == null ? new ArrayList<>() : new ArrayList<>(Arrays.asList(f));
        out.sort((a, b) -> Long.compare(b.lastModified(), a.lastModified())); return out;
    }
    /** All uploads, newest first, and the folders they are in. */
    static JSONObject list(Context c) throws JSONException {
        JSONArray items = new JSONArray(), folders = new JSONArray(); File at = uploads(c); List<JSONObject> all = new ArrayList<>(); List<File> places = new ArrayList<>(); places.add(at);
        File[] in = at.listFiles(x -> x.isDirectory() && !x.getName().startsWith(".")); if (in != null) { Arrays.sort(in, (a, b) -> a.getName().compareToIgnoreCase(b.getName())); for (File f : in) { places.add(f); folders.put(f.getName()); } }
        for (File p : places) for (File f : files(p)) { JSONObject o = tell(f, f.getPath()); if (o != null) all.add(o.put("folder", p == at ? "" : p.getName()).put("at", f.lastModified())); }
        all.sort((a, b) -> Long.compare(b.optLong("at"), a.optLong("at"))); for (JSONObject o : all) items.put(o);
        return new JSONObject().put("folders", folders).put("items", items);
    }
    static File folder(Context c, String name) throws IOException {
        String s = clean(name); File at = uploads(c);
        File f = s.isEmpty() ? at : new File(at, s);
        if (!f.isDirectory() && !f.mkdirs()) throw new IOException("Could not make " + f); return f;
    }
    /** Only things inside the library may be touched from here. */
    static File mine(Context c, String src) throws IOException {
        File f = new File(src).getCanonicalFile(), root = home(c).getCanonicalFile();
        if (!f.getPath().startsWith(root.getPath() + "/")) throw new IOException("Not in the library"); return f;
    }

    /** Copies something from the phone into `to`, under the name it had. */
    static File bring(Context c, File to, Uri u) throws IOException {
        String type = String.valueOf(c.getContentResolver().getType(u)), name = "";
        try (Cursor q = c.getContentResolver().query(u, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) { if (q != null && q.moveToFirst() && q.getString(0) != null) name = q.getString(0); } catch (RuntimeException e) { /* It has no name. */ }
        if (name.isEmpty() && u.getLastPathSegment() != null) name = new File(u.getLastPathSegment()).getName();
        int dot = name.lastIndexOf('.'); String end = dot > 0 ? name.substring(dot).toLowerCase(Locale.ROOT) : "", stem = clean(dot > 0 ? name.substring(0, dot) : name);
        to.mkdirs(); File raw = File.createTempFile(".in", "", to);
        try {
            try (InputStream in = c.getContentResolver().openInputStream(u); OutputStream out = new FileOutputStream(raw)) { if (in == null) throw new IOException("Empty"); byte[] b = new byte[65536]; for (int n; (n = in.read(b)) > 0; ) out.write(b, 0, n); }
            byte[] head = new byte[12]; try (InputStream in = new FileInputStream(raw)) { if (in.read(head) < 12) throw new IOException("Empty"); }
            String kind = head[0] == 'G' && head[1] == 'I' && head[2] == 'F' ? "gif" : type.startsWith("video/") ? "video" : type.startsWith("audio/") || type.equals("application/ogg") ? "sound" : type.startsWith("image/") ? "photo" : kind(name);
            if (kind.isEmpty()) kind = "photo";
            if (stem.isEmpty()) stem = kind;
            File f;
            if (kind.equals("photo")) {
                int[] s = Photos.size(raw); if (s[0] <= 0) throw new IOException("Not a picture");
                boolean clear = type.equals("image/png") || type.equals("image/webp") || end.equals(".png") || end.equals(".webp"), jpeg = (head[0] & 255) == 0xff && (head[1] & 255) == 0xd8, png = (head[0] & 255) == 0x89 && head[1] == 'P';
                f = free(to, stem, jpeg ? ".jpg" : clear || png ? ".png" : ".jpg");
                // Big camera photos are kept at a size that still prints well.
                if (Math.max(s[0], s[1]) > 4096 || !jpeg && !png) { Bitmap b = Photos.decode(raw, 4096); Store.picture(b, f.getName().endsWith(".png") ? Bitmap.CompressFormat.PNG : Bitmap.CompressFormat.JPEG, 94, f); return f; }
            } else if (kind.equals("gif")) { new Gif(Files.readAllBytes(raw.toPath())); f = free(to, stem, ".gif"); }
            else {
                float[] v = Clip.facts(raw); if (v == null || (kind.equals("video") ? v[0] <= 0 : v[3] <= 0)) throw new IOException("Not something to play");
                String std = kind.equals("video") ? type.contains("webm") ? ".webm" : type.contains("matroska") ? ".mkv" : ".mp4" : type.contains("mpeg") ? ".mp3" : type.contains("wav") ? ".wav" : type.contains("flac") ? ".flac" : type.contains("ogg") || type.contains("opus") ? ".ogg" : ".m4a";
                f = free(to, stem, kind(end.isEmpty() ? "x" : "x" + end).equals(kind) ? end : std);
            }
            if (!raw.renameTo(f)) throw new IOException("Could not keep " + f);
            return f;
        } finally { raw.delete(); }
    }

    /** Puts a copy into the design. The same file twice is kept once. */
    static JSONObject use(File design, File f) throws IOException, JSONException {
        String name = f.getName(), end = name.substring(Math.max(0, name.lastIndexOf('.'))).toLowerCase(Locale.ROOT), kind = kind(name);
        String src = "assets/" + (kind.equals("photo") ? "photo" : kind.equals("sound") ? "sound" : "clip") + "-" + Long.toString(Math.abs((name + f.length()).hashCode()), 36) + Long.toString(f.lastModified(), 36) + end;
        File to = new File(design, src);
        if (to.length() != f.length()) { to.getParentFile().mkdirs(); File next = new File(to.getPath() + ".new"); Store.copy(f, next); if (!next.renameTo(to)) throw new IOException("Could not write " + to); }
        JSONObject o = tell(f, src); if (o == null) throw new IOException("Not usable: " + f); return o;
    }

    // ---- sounds that come with the app

    /** A sound by its path, by its place in the design, or by its name in the app. */
    static File sound(Context c, String src) throws IOException {
        if (src.startsWith("tune:")) {
            String n = src.substring(5).replaceAll("[^a-z-]", ""); File f = new File(c.getCacheDir(), "tunes/" + n + ".ogg");
            if (!f.exists()) { f.getParentFile().mkdirs(); File next = new File(f.getPath() + ".new"); Files.write(next.toPath(), Art.bytes("tunes/" + n + ".ogg")); next.renameTo(f); }
            return f;
        }
        return src.startsWith("/") ? new File(src) : new File(Photos.folder, src);
    }

    // ---- the brand

    static JSONObject kit(Context c) throws JSONException {
        JSONObject o = new JSONObject(); File at = brand(c);
        try { o = new JSONObject(new String(Files.readAllBytes(new File(at, "brand.json").toPath()), StandardCharsets.UTF_8)); } catch (IOException | JSONException e) { /* Not made yet. */ }
        JSONArray fonts = new JSONArray(), logos = new JSONArray();
        for (File f : files(new File(at, "fonts"))) if (f.getName().matches("(?i).*\\.(ttf|otf)")) fonts.put(new JSONObject().put("key", "own/" + f.getName()).put("name", f.getName().replaceAll("\\.[^.]*$", "").replace('_', ' ')));
        for (File f : files(new File(at, "logos"))) { JSONObject one = tell(f, f.getPath()); if (one != null) logos.put(one); }
        return new JSONObject().put("colors", o.optJSONArray("colors") == null ? new JSONArray() : o.optJSONArray("colors")).put("fonts", fonts).put("logos", logos).put("styles", o.optJSONArray("styles") == null ? new JSONArray() : o.optJSONArray("styles"));
    }
    static void colors(Context c, JSONArray list) throws IOException, JSONException { keep(c, "colors", list); }
    /** Changes one part of the brand and leaves the rest as it is. */
    static void keep(Context c, String key, JSONArray list) throws IOException, JSONException {
        File at = brand(c), next = new File(at, "brand.json.new"); at.mkdirs();
        JSONObject o = new JSONObject(); File is = new File(at, "brand.json"); if (is.exists()) try { o = new JSONObject(new String(Files.readAllBytes(is.toPath()), StandardCharsets.UTF_8)); } catch (JSONException e) { /* It was broken, so it is written anew. */ }
        Files.write(next.toPath(), o.put(key, list).toString().getBytes(StandardCharsets.UTF_8));
        if (!next.renameTo(new File(at, "brand.json"))) throw new IOException("Could not write " + at);
    }
    static void font(Context c, Uri u) throws IOException {
        String name = "";
        try (Cursor q = c.getContentResolver().query(u, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) { if (q != null && q.moveToFirst() && q.getString(0) != null) name = q.getString(0); }
        if (name.isEmpty() && u.getLastPathSegment() != null) name = new File(u.getLastPathSegment()).getName();
        File at = new File(brand(c), "fonts"); at.mkdirs(); File raw = File.createTempFile(".in", "", at);
        try {
            try (InputStream in = c.getContentResolver().openInputStream(u); OutputStream out = new FileOutputStream(raw)) { if (in == null) throw new IOException("Empty"); byte[] b = new byte[65536]; for (int n; (n = in.read(b)) > 0; ) out.write(b, 0, n); }
            byte[] head = Arrays.copyOf(Files.readAllBytes(raw.toPath()), 4); int k = java.nio.ByteBuffer.wrap(head).getInt();
            if (k != 0x00010000 && k != 0x4f54544f && k != 0x74727565) throw new IOException("Not a font");
            String stem = clean(name.replaceAll("\\.[^.]*$", "")); File f = new File(at, (stem.isEmpty() ? "Font" : stem) + (k == 0x4f54544f ? ".otf" : ".ttf"));
            if (!raw.renameTo(f)) throw new IOException("Could not keep " + f);
        } finally { raw.delete(); }
        Art.forget();
    }
    /** A font of the brand, or the copy a design carries. */
    static File font(String key) {
        String name = new File(key).getName();
        File f = Store.place == null ? null : new File(Store.place, ".library/brand/fonts/" + name);
        return f != null && f.exists() ? f : new File(Photos.folder, "fonts/" + name);
    }
}

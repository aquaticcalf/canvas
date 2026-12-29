package dev.bloodnative.tour;

import android.content.*;
import android.database.*;
import android.graphics.*;
import android.media.*;
import android.net.Uri;
import java.io.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import org.json.*;

/** Sticker packs for WhatsApp, made to its rules: github.com/WhatsApp/stickers */
final class Stickers {
    static final int SIDE = 512, MOST = 30, LEAST = 3;
    private static final int STILL = 100 * 1024, MOVING = 500 * 1024, HEARD = 100 * 1024;
    /** Pictures a second, tried from smooth to coarse until the sticker is light enough. */
    private static final int[] PACE = {15, 12, 10, 8};
    static final double LONG = 10;

    static File home(Context c) { return new File(Library.home(c), "stickers"); }

    static File pack(Context c, String id) throws IOException {
        if (!id.matches("[a-zA-Z0-9_-]{1,64}")) throw new IOException("No such pack");
        return new File(home(c), id);
    }
    static JSONObject read(File at) throws IOException { try { return new JSONObject(new String(Files.readAllBytes(new File(at, "pack.json").toPath()), StandardCharsets.UTF_8)); } catch (JSONException e) { throw new IOException(e); } }
    private static void write(File at, JSONObject o) throws IOException {
        File next = new File(at, "pack.json.new");
        try { o.put("version", o.optInt("version") + 1); } catch (JSONException e) { throw new IOException(e); }
        Files.write(next.toPath(), o.toString().getBytes(StandardCharsets.UTF_8));
        if (!next.renameTo(new File(at, "pack.json"))) throw new IOException("Could not write " + at);
    }

    static List<JSONObject> all(Context c) {
        List<JSONObject> out = new ArrayList<>(); File[] list = home(c).listFiles(File::isDirectory);
        if (list != null) { Arrays.sort(list, (a, b) -> Long.compare(b.lastModified(), a.lastModified())); for (File f : list) try { out.add(read(f)); } catch (IOException e) { android.util.Log.w("Canvas", "Not a pack: " + f); } }
        return out;
    }
    /** For the app: the same, with where the pictures are. */
    static JSONArray list(Context c) throws JSONException {
        JSONArray out = new JSONArray();
        for (JSONObject o : all(c)) { JSONArray s = o.optJSONArray("stickers"); for (int i = 0; s != null && i < s.length(); i++) s.getJSONObject(i).put("src", new File(home(c), o.getString("id") + "/" + s.getJSONObject(i).getString("file")).getPath()); out.put(o); }
        return out;
    }

    /** Makes a sticker of every page asked for and puts them into a pack. An empty id starts a new one. */
    static JSONObject add(Context c, Reel reel, String id, String name, String emoji, int first, int last, boolean clear, boolean edge, boolean heard, Film.Progress p) throws IOException, JSONException {
        Film.stop = false;
        boolean moving = false; for (int i = first; i <= last; i++) moving |= Reel.moves(reel.pages.get(i));
        File at; JSONObject o; boolean fresh = id.isEmpty();
        if (fresh) {
            id = "calf-" + Long.toString(System.currentTimeMillis(), 36); at = pack(c, id);
            if (!at.mkdirs()) throw new IOException("Could not make " + at);
            o = new JSONObject().put("id", id).put("name", name).put("publisher", "Calf Canvas").put("moving", moving).put("stickers", new JSONArray());
        } else { at = pack(c, id); o = read(at); if (moving && !o.optBoolean("moving")) throw new IOException("kind"); moving = o.optBoolean("moving"); }
        JSONArray list = o.getJSONArray("stickers");
        if (list.length() + last - first + 1 > MOST) throw new IOException("full");
        List<File> made = new ArrayList<>();
        try {
            for (int i = first; i <= last; i++) {
                int page = i; String key = Long.toString(System.currentTimeMillis(), 36) + "-" + i;
                File f = new File(at, key + ".webp"); made.add(f);
                double length = Math.min(LONG, reel.starts[i + 1] - reel.starts[i]);
                List<Sounds.Track> tracks = heard ? reel.tracks(true) : new ArrayList<>();
                tracks.removeIf(t -> t.end <= reel.starts[page] || t.at >= reel.starts[page] + length);
                byte[] picture = moving ? moving(c, reel, i, length, clear, edge, !tracks.isEmpty(), q -> p.at((page - first + q) / (last - first + 1))) : still(reel, i, clear, edge);
                Files.write(f.toPath(), picture);
                JSONObject s = new JSONObject().put("file", f.getName()).put("emoji", emoji).put("text", label(reel, i));
                if (!tracks.isEmpty()) { File so = new File(at, key + ".opus"); made.add(so); sound(tracks, reel.starts[i], reel.starts[i] + length, so); s.put("sound", so.getName()); }
                list.put(s);
            }
            if (!new File(at, "tray.png").exists()) tray(reel, first, clear, new File(at, "tray.png"));
            write(at, o);
        } catch (IOException | RuntimeException | OutOfMemoryError e) { for (File f : made) f.delete(); if (fresh) { new File(at, "tray.png").delete(); at.delete(); } throw e; }
        return o;
    }

    /** What screen readers say: the words on the sticker. */
    private static String label(Reel reel, int i) {
        StringBuilder b = new StringBuilder(); for (Doc.Layer l : reel.pages.get(i).layers) if (!l.hidden && l.words()) b.append(b.length() > 0 ? " " : "").append(l.text.replace('\n', ' '));
        String s = b.length() == 0 ? "Sticker" : b.toString(); return s.length() > 120 ? s.substring(0, 120) : s;
    }

    static void remove(Context c, String id, String file) throws IOException, JSONException {
        File at = pack(c, id); JSONObject o = read(at); JSONArray list = o.getJSONArray("stickers"), rest = new JSONArray();
        for (int i = 0; i < list.length(); i++) { JSONObject s = list.getJSONObject(i); if (!s.getString("file").equals(file)) rest.put(s); else { new File(at, new File(file).getName()).delete(); if (s.has("sound")) new File(at, s.getString("sound")).delete(); } }
        if (rest.length() == 0) { drop(c, id); return; }
        write(at, o.put("stickers", rest));
    }
    static void drop(Context c, String id) throws IOException { File at = pack(c, id); File[] f = at.listFiles(); if (f != null) for (File x : f) x.delete(); at.delete(); }

    // ---- the pictures

    private static final int EDGE = 8;
    private final static Paint white = new Paint(Paint.FILTER_BITMAP_FLAG);
    static { white.setColorFilter(new PorterDuffColorFilter(0xffffffff, PorterDuff.Mode.SRC_IN)); }

    /** The page in the middle of a square, with a white edge around what isn't see-through. */
    private static Bitmap square(Bitmap page, int side, boolean edge) {
        Bitmap b = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888); Canvas c = new Canvas(b); int x = (side - page.getWidth()) / 2, y = (side - page.getHeight()) / 2;
        float r = EDGE * side / (float) SIDE;
        if (edge) for (int i = 0; i < 24; i++) c.drawBitmap(page, x + r * (float) Math.cos(i * Math.PI / 12), y + r * (float) Math.sin(i * Math.PI / 12), white);
        c.drawBitmap(page, x, y, null);
        return b;
    }
    private static Reel.Frames frames(Reel reel, int side, boolean clear, boolean edge) {
        float room = side - (edge ? 2 * EDGE * side / (float) SIDE + 2 : 0), k = room / Math.max(reel.width, reel.height);
        return new Reel.Frames(reel, Math.max(1, Math.round(reel.width * k)), Math.max(1, Math.round(reel.height * k)), clear);
    }
    /** The moment when everything on the page has arrived. */
    private static double whole(Reel reel, int i, double length) {
        double t = 0; for (Doc.Layer l : reel.pages.get(i).layers) if (!l.hidden) t = Math.max(t, l.starts + (l.enter.isEmpty() ? 0 : .75));
        return Math.min(t, Math.max(0, length - .05));
    }

    @SuppressWarnings("deprecation")
    private static byte[] webp(Bitmap b, int quality) { ByteArrayOutputStream out = new ByteArrayOutputStream(); b.compress(Bitmap.CompressFormat.WEBP, quality, out); return out.toByteArray(); }

    static byte[] still(Reel reel, int page, boolean clear, boolean edge) throws IOException {
        try (Reel.Frames f = frames(reel, SIDE, clear, edge)) {
            f.draw(reel.starts[page] + whole(reel, page, reel.starts[page + 1] - reel.starts[page]));
            Bitmap b = square(f.out, SIDE, edge);
            for (int q = 95; q >= 5; q -= 10) { byte[] w = webp(b, q); if (w.length <= STILL) return w; }
        }
        throw new IOException("heavy");
    }

    @SuppressWarnings("deprecation")
    private static void tray(Reel reel, int page, boolean clear, File to) throws IOException {
        try (Reel.Frames f = frames(reel, 96, clear, false)) {
            f.draw(reel.starts[page] + whole(reel, page, reel.starts[page + 1] - reel.starts[page]));
            ByteArrayOutputStream out = new ByteArrayOutputStream(); square(f.out, 96, false).compress(Bitmap.CompressFormat.PNG, 100, out);
            if (out.size() > 50 * 1024) throw new IOException("heavy");
            Files.write(to.toPath(), out.toByteArray());
        }
    }

    static byte[] moving(Context c, Reel reel, int page, double length, boolean clear, boolean edge, boolean heard, Film.Progress p) throws IOException {
        File kept = File.createTempFile("sticker", ".raw", c.getCacheDir());
        try (RandomAccessFile raw = new RandomAccessFile(kept, "rw")) {
            int fps = PACE[0], count = Math.max(2, (int) Math.floor(length * fps));
            byte[] row = new byte[SIDE * SIDE * 4]; IntBuffer ints = ByteBuffer.wrap(row).asIntBuffer(); int[] px = new int[SIDE * SIDE];
            double whole = whole(reel, page, length);
            // The first picture is the one people see when it doesn't move, so it has to be complete.
            int shift = heard ? 0 : (int) Math.ceil(whole * fps) % count;
            try (Reel.Frames f = frames(reel, SIDE, clear, edge)) {
                for (int i = 0; i < count; i++) {
                    if (Film.stop) throw new Film.Stopped();
                    f.draw(reel.starts[page] + (heard && i == 0 ? whole : (i + shift) % count / (double) fps));
                    Bitmap b = square(f.out, SIDE, edge); b.getPixels(px, 0, SIDE, 0, 0, SIDE, SIDE); b.recycle();
                    ints.position(0); ints.put(px); raw.write(row);
                    p.at(i * .6 / count);
                }
            }
            int quality = 70; byte[] best = null;
            for (int turn = 0, pace = 0; turn < 9; turn++) {
                byte[] w = join(raw, count, fps, PACE[pace], quality, MOVING);
                p.at(.6 + .4 * (turn + 1) / 9);
                if (w != null) { best = w; break; }
                if (quality > 35) quality -= 18; else if (pace + 1 < PACE.length) { pace++; quality = 40; } else if (quality > 4) quality = Math.max(1, quality / 2); else break;
            }
            if (best == null) throw new IOException("heavy");
            return best;
        } finally { kept.delete(); }
    }

    /** Joins the kept pictures at a slower pace. Null when they weigh more than `most`. */
    private static byte[] join(RandomAccessFile raw, int count, int fps, int pace, int quality, int most) throws IOException {
        int n = Math.max(2, (int) Math.round(count * pace / (double) fps)); long total = Math.round(count * 1000.0 / fps);
        int[] now = new int[SIDE * SIDE], before = null; byte[] row = new byte[now.length * 4]; IntBuffer ints = ByteBuffer.wrap(row).asIntBuffer();
        List<byte[]> parts = new ArrayList<>(); List<int[]> where = new ArrayList<>(); int sum = 0;
        for (int i = 0; i < n; i++) {
            raw.seek((long) (i * (long) count / n) * row.length); raw.readFully(row); ints.position(0); ints.get(now);
            int wait = (int) (total * (i + 1) / n - total * i / n), x0 = 0, y0 = 0, x1 = SIDE, y1 = SIDE;
            if (before != null) {
                x0 = y0 = SIDE; x1 = y1 = 0;
                for (int y = 0; y < SIDE; y++) for (int x = 0; x < SIDE; x++) if (now[y * SIDE + x] != before[y * SIDE + x]) { x0 = Math.min(x0, x); x1 = Math.max(x1, x + 1); y0 = Math.min(y0, y); y1 = Math.max(y1, y + 1); }
                if (x1 <= x0 && where.size() > 1) { where.get(where.size() - 1)[4] += wait; continue; }
                if (x1 <= x0) { x0 = y0 = 0; x1 = y1 = 2; }
                x0 &= ~1; y0 &= ~1; x1 = Math.min(SIDE, x1 + 1 & ~1); y1 = Math.min(SIDE, y1 + 1 & ~1);
            }
            int w = x1 - x0, h = y1 - y0; int[] cut = new int[w * h];
            for (int y = 0; y < h; y++) System.arraycopy(now, (y0 + y) * SIDE + x0, cut, y * w, w);
            byte[] one = webp(Bitmap.createBitmap(cut, w, h, Bitmap.Config.ARGB_8888), quality);
            sum += one.length + 24; if (sum + 100 > most) return null;
            parts.add(one); where.add(new int[]{x0, y0, w, h, wait}); before = now.clone();
        }
        return animated(parts, where);
    }

    private static void three(ByteArrayOutputStream o, int v) { o.write(v); o.write(v >> 8); o.write(v >> 16); }
    private static void four(ByteArrayOutputStream o, int v) { three(o, v); o.write(v >> 24); }
    private static void chunk(ByteArrayOutputStream o, String name, byte[] of) throws IOException { o.write(name.getBytes("US-ASCII")); four(o, of.length); o.write(of); if (of.length % 2 == 1) o.write(0); }

    /** Puts single WebP pictures into one that moves and never ends. */
    static byte[] animated(List<byte[]> parts, List<int[]> where) throws IOException {
        ByteArrayOutputStream all = new ByteArrayOutputStream(), x = new ByteArrayOutputStream();
        x.write(0x12); x.write(0); x.write(0); x.write(0); three(x, SIDE - 1); three(x, SIDE - 1); chunk(all, "VP8X", x.toByteArray());
        chunk(all, "ANIM", new byte[6]);
        for (int i = 0; i < parts.size(); i++) {
            int[] r = where.get(i); ByteArrayOutputStream f = new ByteArrayOutputStream();
            three(f, r[0] / 2); three(f, r[1] / 2); three(f, r[2] - 1); three(f, r[3] - 1); three(f, r[4]); f.write(2);
            byte[] w = parts.get(i); ByteBuffer b = ByteBuffer.wrap(w).order(ByteOrder.LITTLE_ENDIAN);
            for (int at = 12; at + 8 <= w.length; ) { String name = new String(w, at, 4, "US-ASCII"); int n = b.getInt(at + 4), whole = 8 + n + (n & 1); if (name.equals("ALPH") || name.equals("VP8 ") || name.equals("VP8L")) f.write(w, at, Math.min(whole, w.length - at)); at += whole; }
            chunk(all, "ANMF", f.toByteArray());
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream(); out.write("RIFF".getBytes("US-ASCII")); four(out, all.size() + 4); out.write("WEBP".getBytes("US-ASCII")); all.writeTo(out);
        return out.toByteArray();
    }

    static void sound(List<Sounds.Track> tracks, double from, double to, File f) throws IOException {
        for (int bits = 64000; bits >= 16000; bits /= 2) {
            Sounds.Packed p = Sounds.pack(tracks, from, to, MediaFormat.MIMETYPE_AUDIO_OPUS, 1, bits);
            int skip = 312; ByteBuffer head = p.format == null ? null : p.format.getByteBuffer("csd-0");
            if (head != null) { byte[] b = new byte[head.remaining()]; head.duplicate().get(b); int at = new String(b, StandardCharsets.ISO_8859_1).indexOf("OpusHead"); if (at >= 0 && b.length >= at + 12) skip = b[at + 10] & 255 | (b[at + 11] & 255) << 8; }
            ByteArrayOutputStream out = new ByteArrayOutputStream(); Sounds.ogg(p.parts, 1, skip, Math.round((to - from) * Sounds.RATE), out);
            if (out.size() <= HEARD) { Files.write(f.toPath(), out.toByteArray()); return; }
        }
        throw new IOException("heavy");
    }

    // ---- handing them over

    static final String[] APPS = {"com.whatsapp", "com.whatsapp.w4b"};
    static Intent send(Context c, String id) throws IOException {
        JSONObject o = read(pack(c, id));
        if (o.optJSONArray("stickers").length() < LEAST) throw new IOException("few");
        List<String> have = new ArrayList<>();
        for (String app : APPS) try { c.getPackageManager().getPackageInfo(app, 0); have.add(app); } catch (android.content.pm.PackageManager.NameNotFoundException e) { /* not here */ }
        if (have.isEmpty()) throw new IOException("none");
        Intent go = new Intent("com.whatsapp.intent.action.ENABLE_STICKER_PACK").putExtra("sticker_pack_id", id).putExtra("sticker_pack_authority", c.getPackageName() + ".stickers").putExtra("sticker_pack_name", o.optString("name"));
        if (have.size() == 1) return go.setPackage(have.get(0));
        return Intent.createChooser(go, null);
    }
}

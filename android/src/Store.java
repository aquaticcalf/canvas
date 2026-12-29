package dev.bloodnative.tour;

import android.Manifest;
import android.app.Activity;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.graphics.pdf.PdfDocument;
import android.net.Uri;
import android.os.*;
import android.provider.*;
import android.util.JsonReader;
import android.util.JsonWriter;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;

/** Designs are plain folders: ~/.aquaticcalf/canvas/<slug>/ with design.json, assets and thumb.webp. */
final class Store {
    private static final int PICK = 4701, CAMERA = 4702, ACCESS = 4703, WRITE = 4704;
    static Store now;
    static volatile JSONObject doc;
    static volatile String slug = "";
    private final Activity activity;
    private final Engine engine;
    private final Handler main = new Handler(Looper.getMainLooper());
    private static final ScheduledExecutorService disk = Executors.newSingleThreadScheduledExecutor(r -> new Thread(r, "disk"));
    private ScheduledFuture<?> saving, drawing;
    private volatile boolean dirty, undrawn;
    private int asking, picking;
    private Uri shot;

    Store(Activity activity, Engine engine) { this.activity = activity; this.engine = engine; Art.open(activity); place = access(activity) ? shared() : inside(activity); }

    static boolean access(Context c) {
        if (Build.VERSION.SDK_INT >= 30) return Environment.isExternalStorageManager();
        return c.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
    }
    private static File shared() { return new File(Environment.getExternalStorageDirectory(), ".aquaticcalf/canvas"); }
    private static File inside(Context c) { return new File(c.getFilesDir(), ".aquaticcalf/canvas"); }
    /** Changes only while no design is open, so an open design never moves under its photos. */
    private static volatile File place;
    static File root(Context c) { File at = place; return at != null ? at : access(c) ? shared() : inside(c); }

    private void ok(int token, Object body) { engine.reply(token, true, 200, String.valueOf(body)); }
    private interface Work { Object run() throws Exception; }
    private void work(int token, Work w) {
        disk.execute(() -> {
            try { ok(token, w.run()); }
            catch (Exception | OutOfMemoryError e) { android.util.Log.w("Canvas", "Could not do that", e); engine.reply(token, false, 500, String.valueOf(e.getMessage())); }
        });
    }

    boolean call(int token, String module, String method, JSONArray a) {
        if (module.equals("stage")) { stage(method, a); engine.reply(token, true, 200, ""); return true; }
        if (!module.equals("store")) return false;
        Context c = activity;
        switch (method) {
            case "list": work(token, () -> { adopt(); purge(root(c)); return list(root(c)); }); return true;
            case "grant": grant(token); return true;
            case "manage": manage(token); return true;
            // Kept out of backups, so a new phone asks again.
            case "offered": work(token, () -> new File(c.getNoBackupFilesDir(), "offered").createNewFile()); return true;
            case "about": work(token, () -> new JSONObject().put("offered", new File(c.getNoBackupFilesDir(), "offered").exists()).put("version", c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName)); return true;
            case "access": work(token, () -> access(c)); return true;
            case "templates": work(token, () -> new String(Art.bytes("templates.json"), StandardCharsets.UTF_8)); return true;
            case "create": work(token, () -> {
                String from = a.getString(3);
                JSONObject d;
                if (from.isEmpty()) d = new JSONObject().put("name", a.getString(0)).put("width", a.getDouble(1)).put("height", a.getDouble(2)).put("pages", new JSONArray().put(new JSONObject().put("id", 1).put("color", 0xffffffffL).put("layers", new JSONArray())));
                else { JSONObject t = Art.json("templates/" + from + ".json"); d = new JSONObject().put("name", t.getString("name")).put("width", t.get("width")).put("height", t.get("height")).put("pages", t.getJSONArray("pages")); }
                String s = free(root(c), d.getString("name"));
                File at = new File(root(c), s);
                if (!new File(at, "assets").mkdirs()) throw new IOException("Could not make " + at);
                write(at, d);
                preview(at, d);
                return new JSONObject().put("slug", s).put("doc", d);
            }); return true;
            case "open": work(token, () -> new JSONObject().put("slug", a.getString(0)).put("doc", read(folder(a.getString(0))))); return true;
            case "rename": work(token, () -> {
                File at = folder(a.getString(0)); JSONObject d = read(at); d.put("name", a.getString(1)); write(at, d);
                String s = free(root(c), a.getString(1));
                return slugOf(a.getString(1)).equals(a.getString(0)) || !at.renameTo(new File(root(c), s)) ? a.getString(0) : s;
            }); return true;
            case "copy": work(token, () -> {
                File at = folder(a.getString(0)); JSONObject d = read(at); d.put("name", d.optString("name") + " copy");
                File to = new File(root(c), free(root(c), d.getString("name")));
                copy(at, to); write(to, d);
                return to.getName();
            }); return true;
            case "remove": work(token, () -> {
                File bin = bin(root(c)), at = folder(a.getString(0));
                // Two designs of the same name both keep their place in the trash.
                File to = new File(bin, free(bin, at.getName()));
                mark(at);
                if (!at.renameTo(to)) { new File(at, MARK).delete(); throw new IOException("Could not move " + at); }
                return to.getName();
            }); return true;
            case "restore": work(token, () -> {
                File from = trashed(a.getString(0)), to = new File(root(c), free(root(c), from.getName()));
                if (!from.renameTo(to)) throw new IOException("Could not move " + from);
                new File(to, MARK).delete();
                return to.getName();
            }); return true;
            case "trash": work(token, () -> { purge(root(c)); return trash(root(c)); }); return true;
            case "erase": work(token, () -> {
                JSONArray names = a.getJSONArray(0);
                boolean all = true;
                for (int i = 0; i < names.length(); i++) { File f = new File(bin(root(c)), plain(names.getString(i))); if (f.equals(bin(root(c)))) continue; delete(f); all &= !f.exists(); }
                if (!all) throw new IOException("Some of it is still there");
                return names.length();
            }); return true;
            case "photos": work(token, () -> {
                JSONArray out = new JSONArray();
                File[] files = new File(folder(a.getString(0)), "assets").listFiles((d, n) -> !n.startsWith("mask-"));
                if (files != null) { Arrays.sort(files, (x, y) -> Long.compare(y.lastModified(), x.lastModified())); for (File f : files) { int[] s = Photos.size(f); if (s[0] > 0) out.put(new JSONObject().put("src", "assets/" + f.getName()).put("w", s[0]).put("h", s[1])); } }
                return out;
            }); return true;
            case "pick": pick(token, a.optInt(0, 1)); return true;
            case "camera": camera(token); return true;
            case "auto": {
                Doc.Layer l = Stage.live == null ? null : Stage.live.one();
                if (l == null) { engine.reply(token, false, 404, ""); return true; }
                File home = Photos.folder;
                work(token, () -> { float[] v = Fx.auto(Brain.pixels(Photos.decode(new File(home, l.src), 480))); JSONObject o = new JSONObject(); for (int i = 0; i < v.length; i++) o.put(Fx.KEYS[i], Math.round(v[i] * 100) / 100.0); return o; });
                return true;
            }
            case "cutout": {
                Doc.Layer l = Stage.live == null ? null : Stage.live.one();
                if (l == null) { engine.reply(token, false, 404, ""); return true; }
                File home = Photos.folder;
                Brain.run(() -> {
                    try {
                        Bitmap photo = Photos.decode(new File(home, l.src), Photos.SCREEN);
                        float[] alpha = Brain.subject(photo);
                        if (alpha == null) { engine.reply(token, false, 422, "nothing"); return; }
                        String mask = Magic.name("mask", ".png");
                        Brain.save(alpha, photo.getWidth(), photo.getHeight(), new File(home, mask));
                        ok(token, mask);
                    } catch (Throwable e) { android.util.Log.e("Canvas", "Cutout failed", e); engine.reply(token, false, 500, String.valueOf(e.getMessage())); }
                });
                return true;
            }
            case "export": export(token, a); return true;
            default: return false;
        }
    }

    // ---- what is open now

    private void stage(String method, JSONArray a) {
        Stage s = Stage.live;
        switch (method) {
            case "load":
                flush();
                slug = a.optString(0); doc = a.optJSONObject(1); Photos.folder = folder(slug);
                if (doc != null) show(a.optInt(2), true);
                return;
            case "page": case "all": {
                JSONObject d = doc;
                if (d == null) return;
                try {
                    // Copied rather than changed, because the disk thread may be writing the old one.
                    JSONObject next = new JSONObject();
                    for (Iterator<String> k = d.keys(); k.hasNext(); ) { String key = k.next(); next.put(key, d.get(key)); }
                    if (method.equals("page")) {
                        JSONArray pages = d.getJSONArray("pages"), list = new JSONArray();
                        for (int i = 0; i < pages.length(); i++) list.put(i == a.getInt(0) ? a.getJSONObject(1) : pages.get(i));
                        next.put("pages", list);
                    } else { JSONObject n = a.getJSONObject(1); for (Iterator<String> k = n.keys(); k.hasNext(); ) { String key = k.next(); next.put(key, n.get(key)); } }
                    doc = next;
                } catch (JSONException e) { android.util.Log.e("Canvas", "Bad page", e); return; }
                show(a.optInt(0), false);
                later();
                return;
            }
            case "show": show(a.optInt(0), true); return;
            case "close": flush(); doc = null; slug = ""; Photos.forget(); return;
        }
        if (s == null) return;
        switch (method) {
            case "align": s.align(a.optString(0)); break;
            case "fit": s.fit(true); break;
            case "many": s.multi = a.optBoolean(0); break;
            case "ratio": s.cropShape((float) a.optDouble(0)); break;
            case "cropped": s.cropDone(); break;
            case "magic":
                switch (a.optString(0)) {
                    case "clear": s.magic.clear(); break;
                    case "add": s.magic.adding(true); break;
                    case "less": s.magic.adding(false); break;
                    case "size": s.magic.size(a.optInt(1)); break;
                    case "all": s.magic.everything(); break;
                    case "lift": s.magic.lift(true); break;
                    case "keep": s.magic.lift(false); break;
                }
        }
    }

    private int page;
    private void show(int i, boolean fresh) {
        page = i;
        Stage s = Stage.live;
        JSONObject d = doc;
        if (s == null || d == null) return;
        JSONArray pages = d.optJSONArray("pages");
        if (pages != null && i < pages.length()) s.show(pages.optJSONObject(i), (float) d.optDouble("width", 1080), (float) d.optDouble("height", 1080), fresh);
    }
    void attach(Stage s) { show(page, true); }

    private void later() {
        dirty = true; undrawn = true;
        if (saving != null) saving.cancel(false);
        saving = disk.schedule(this::save, 350, TimeUnit.MILLISECONDS);
        if (drawing != null) drawing.cancel(false);
        String at = slug;
        drawing = disk.schedule(() -> { if (at.equals(slug)) { undrawn = false; preview(folder(at), doc); } }, 1800, TimeUnit.MILLISECONDS);
    }

    private void save() {
        JSONObject d = doc; String at = slug;
        if (!dirty || d == null || at.isEmpty()) return;
        dirty = false;
        try { write(folder(at), d); } catch (IOException e) { dirty = true; android.util.Log.e("Canvas", "Could not save", e); }
    }

    void flush() {
        if (!dirty && !undrawn) return;
        JSONObject d = doc; String at = slug; boolean write = dirty; dirty = false; undrawn = false;
        if (saving != null) saving.cancel(false);
        if (drawing != null) drawing.cancel(false);
        disk.execute(() -> { try { if (write) write(folder(at), d); preview(folder(at), d); } catch (IOException e) { android.util.Log.e("Canvas", "Could not save", e); } });
    }

    // ---- files

    private static String plain(String s) { return s.replace("/", "").replace("..", ""); }
    private File folder(String s) { return new File(root(activity), plain(s)); }

    static String slugOf(String name) {
        String s = java.text.Normalizer.normalize(name, java.text.Normalizer.Form.NFKD).toLowerCase(Locale.ROOT).replaceAll("\\p{M}", "").replaceAll("[^a-z0-9]+", "-").replaceAll("^-|-$", "");
        return s.isEmpty() ? "design" : s.length() > 48 ? s.substring(0, 48) : s;
    }
    static String free(File root, String name) {
        String s = slugOf(name);
        if (!new File(root, s).exists()) return s;
        for (int i = 2; ; i++) if (!new File(root, s + "-" + i).exists()) return s + "-" + i;
    }

    private static byte[] all(File f) throws IOException { try (InputStream in = new FileInputStream(f)) { return Art.all(in); } }

    static JSONObject read(File at) throws IOException, JSONException {
        File f = new File(at, "design.json"), old = new File(at, "design.json.old");
        try { return new JSONObject(new String(all(f), StandardCharsets.UTF_8)); }
        catch (IOException | JSONException e) { if (!old.exists()) throw e; return new JSONObject(new String(all(old), StandardCharsets.UTF_8)); }
    }

    /** Written next to the old one and then swapped, so a crash can never leave half a design. */
    static void write(File at, JSONObject d) throws IOException {
        File next = new File(at, "design.json.new"), f = new File(at, "design.json"), old = new File(at, "design.json.old");
        JSONObject first = new JSONObject();
        try {
            JSONArray pages = d.getJSONArray("pages");
            // The short facts come first, so that listing designs never reads the long part.
            first.put("format", 1).put("name", d.optString("name")).put("width", d.get("width")).put("height", d.get("height")).put("count", pages.length()).put("pages", pages);
        } catch (JSONException e) { throw new IOException(e); }
        try (FileOutputStream out = new FileOutputStream(next)) { out.write(first.toString().getBytes(StandardCharsets.UTF_8)); out.getFD().sync(); }
        if (f.exists() && !f.renameTo(old)) throw new IOException("Could not keep " + f);
        if (!next.renameTo(f)) throw new IOException("Could not write " + f);
    }

    static JSONArray list(File root) throws JSONException {
        File[] folders = root.listFiles(f -> f.isDirectory() && !f.getName().startsWith("."));
        List<JSONObject> all = new ArrayList<>();
        if (folders != null) for (File at : folders) {
            File f = new File(at, "design.json");
            if (!f.exists()) f = new File(at, "design.json.old");
            if (!f.exists()) continue;
            JSONObject o = new JSONObject().put("slug", at.getName()).put("name", at.getName()).put("width", 1080).put("height", 1080).put("pages", 1).put("changed", Math.max(f.lastModified(), new File(at, "thumb.webp").lastModified()));
            try (JsonReader r = new JsonReader(new BufferedReader(new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8), 1024))) {
                r.beginObject();
                while (r.hasNext()) {
                    String k = r.nextName();
                    if (k.equals("name")) o.put("name", r.nextString());
                    else if (k.equals("width") || k.equals("height")) o.put(k, r.nextDouble());
                    else if (k.equals("count")) { o.put("pages", r.nextInt()); break; }
                    else if (k.equals("pages")) break;
                    else r.skipValue();
                }
            } catch (IOException | IllegalStateException | NumberFormatException e) { continue; }
            all.add(o);
        }
        all.sort((a, b) -> Long.compare(b.optLong("changed"), a.optLong("changed")));
        return new JSONArray(all);
    }

    // ---- the trash

    static final int DAYS = 30;
    /** Says when a design was thrown away. The folder's own date can't be trusted, it changes with its files. */
    private static final String MARK = ".trashed";
    private static File bin(File root) { File bin = new File(root, ".trash"); bin.mkdirs(); return bin; }
    private File trashed(String s) throws IOException { File f = new File(bin(root(activity)), plain(s)); if (plain(s).isEmpty() || !f.isDirectory()) throw new IOException("Not in the trash"); return f; }
    private static void mark(File at) throws IOException { try (FileOutputStream out = new FileOutputStream(new File(at, MARK))) { out.write(String.valueOf(System.currentTimeMillis()).getBytes(StandardCharsets.UTF_8)); } }
    private static long since(File at) {
        try { return Long.parseLong(new String(all(new File(at, MARK)), StandardCharsets.UTF_8).trim()); }
        catch (IOException | NumberFormatException e) { return at.lastModified(); }
    }
    private static void purge(File root) {
        File[] old = bin(root).listFiles(File::isDirectory);
        if (old != null) for (File f : old) if (System.currentTimeMillis() - since(f) > DAYS * 86400000L) delete(f);
    }
    /** What is in the trash, last thrown away first, each with the days it has left. */
    private static JSONArray trash(File root) throws JSONException {
        JSONArray found = list(bin(root));
        List<JSONObject> all = new ArrayList<>();
        for (int i = 0; i < found.length(); i++) {
            JSONObject o = found.getJSONObject(i); long at = since(new File(bin(root), o.getString("slug")));
            all.add(o.put("at", at).put("left", Math.max(1, DAYS - (System.currentTimeMillis() - at) / 86400000L)));
        }
        all.sort((a, b) -> Long.compare(b.optLong("at"), a.optLong("at")));
        return new JSONArray(all);
    }

    /** Designs made before access was given move over to the shared folder. */
    private void adopt() {
        File from = inside(activity), to = access(activity) ? shared() : from;
        to.mkdirs();
        place = to;
        if (from.equals(to)) return;
        File[] list = from.listFiles(f -> !f.getName().startsWith("."));
        if (list != null) for (File f : list) {
            File at = new File(to, free(to, f.getName()));
            try { copy(f, at); delete(f); } catch (IOException e) { android.util.Log.w("Canvas", "Could not move " + f, e); delete(at); }
        }
        File[] old = new File(from, ".trash").listFiles(File::isDirectory);
        if (old != null) for (File f : old) {
            File at = new File(bin(to), free(bin(to), f.getName()));
            try { if (!new File(f, MARK).exists()) mark(f); copy(f, at); delete(f); } catch (IOException e) { android.util.Log.w("Canvas", "Could not move " + f, e); delete(at); }
        }
    }

    private static void copy(File from, File to) throws IOException {
        if (from.isDirectory()) {
            if (!to.isDirectory() && !to.mkdirs()) throw new IOException("Could not make " + to);
            File[] list = from.listFiles();
            if (list != null) for (File f : list) copy(f, new File(to, f.getName()));
            return;
        }
        try (InputStream in = new FileInputStream(from); OutputStream out = new FileOutputStream(to)) { byte[] b = new byte[65536]; for (int n; (n = in.read(b)) > 0; ) out.write(b, 0, n); }
    }
    private static void delete(File f) { File[] list = f.listFiles(); if (list != null) for (File x : list) delete(x); f.delete(); }

    static void picture(Bitmap b, Bitmap.CompressFormat as, int quality, File to) throws IOException {
        File next = new File(to.getPath() + ".new");
        next.getParentFile().mkdirs();
        try (OutputStream out = new BufferedOutputStream(new FileOutputStream(next))) { if (!b.compress(as, quality, out)) throw new IOException("Could not write " + to); }
        if (!next.renameTo(to)) throw new IOException("Could not write " + to);
    }

    // ---- previews and exports

    static Bitmap preview(JSONObject d, int page, int side) throws IOException {
        if (d == null) throw new IOException("Closed");
        JSONObject p = d.optJSONArray("pages").optJSONObject(page);
        if (p == null) throw new IOException("No page " + page);
        float w = (float) d.optDouble("width"), h = (float) d.optDouble("height");
        return render(new Doc(p, w, h, null), side / Math.max(w, h), false, Math.max(side, 240));
    }

    static Bitmap render(Doc d, float scale, boolean clear, int photos) {
        Bitmap b = Bitmap.createBitmap(Math.max(1, Math.round(d.width * scale)), Math.max(1, Math.round(d.height * scale)), Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        c.scale(b.getWidth() / d.width, b.getHeight() / d.height);
        Painter p = new Painter();
        p.wait = true; p.side = photos;
        p.page(c, d, clear);
        return b;
    }

    @SuppressWarnings("deprecation")
    private static void preview(File at, JSONObject d) {
        if (d == null) return;
        try { picture(preview(d, 0, 640), Bitmap.CompressFormat.WEBP, 88, new File(at, "thumb.webp")); }
        catch (IOException | RuntimeException | OutOfMemoryError e) { android.util.Log.w("Canvas", "No preview", e); }
    }

    /** format, size, quality, clear, which page or -1 for all, share */
    @SuppressWarnings("deprecation")
    private void export(int token, JSONArray a) {
        JSONObject d = doc;
        String name = slug;
        if (d == null) { engine.reply(token, false, 404, ""); return; }
        if (Build.VERSION.SDK_INT < 29 && !access(activity)) { engine.reply(token, false, 403, "access"); return; }
        work(token, () -> {
            String format = a.getString(0); float scale = (float) a.getDouble(1); int quality = a.getInt(2); boolean clear = a.getBoolean(3), share = a.getBoolean(5);
            JSONArray pages = d.getJSONArray("pages");
            float w = (float) d.getDouble("width"), h = (float) d.getDouble("height");
            scale = Math.min(scale, Math.min(8192 / Math.max(w, h), (float) Math.sqrt(40e6 / (w * h))));
            int first = a.getInt(4), last = first < 0 ? pages.length() - 1 : first;
            first = Math.max(0, first);
            ArrayList<Uri> made = new ArrayList<>();
            String mime = format.equals("pdf") ? "application/pdf" : format.equals("jpg") ? "image/jpeg" : "image/" + format;
            if (format.equals("pdf")) {
                PdfDocument pdf = new PdfDocument();
                for (int i = first; i <= last; i++) {
                    PdfDocument.Page p = pdf.startPage(new PdfDocument.PageInfo.Builder(Math.round(w * .75f), Math.round(h * .75f), i + 1).create());
                    p.getCanvas().scale(.75f, .75f);
                    Painter painter = new Painter(); painter.wait = true; painter.side = 2048;
                    painter.page(p.getCanvas(), new Doc(pages.getJSONObject(i), w, h, null), false);
                    pdf.finishPage(p);
                }
                made.add(put(name + ".pdf", mime, pdf::writeTo));
                pdf.close();
            } else for (int i = first; i <= last; i++) {
                Bitmap b = render(new Doc(pages.getJSONObject(i), w, h, null), scale, clear && !format.equals("jpg"), Math.round(Math.max(1600, Math.min(4096, Math.max(w, h) * scale * 1.5f))));
                Bitmap.CompressFormat as = format.equals("jpg") ? Bitmap.CompressFormat.JPEG : format.equals("webp") ? Bitmap.CompressFormat.WEBP : Bitmap.CompressFormat.PNG;
                made.add(put(name + (first == last ? "" : "-" + (i + 1)) + "." + format, mime, out -> b.compress(as, quality, out)));
                b.recycle();
            }
            if (share) main.post(() -> {
                Intent go = made.size() == 1 ? new Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, made.get(0)) : new Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, made);
                go.setType(mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                go.setClipData(ClipData.newRawUri("", made.get(0)));
                activity.startActivity(Intent.createChooser(go, null));
            });
            return made.size();
        });
    }

    private interface Out { void write(OutputStream out) throws IOException; }

    private Uri put(String name, String mime, Out write) throws IOException {
        ContentResolver r = activity.getContentResolver();
        boolean image = mime.startsWith("image/");
        ContentValues v = new ContentValues();
        v.put(MediaStore.MediaColumns.DISPLAY_NAME, name); v.put(MediaStore.MediaColumns.MIME_TYPE, mime);
        Uri to;
        if (Build.VERSION.SDK_INT >= 29) {
            v.put(MediaStore.MediaColumns.RELATIVE_PATH, (image ? Environment.DIRECTORY_PICTURES : Environment.DIRECTORY_DOWNLOADS) + "/Canvas"); v.put(MediaStore.MediaColumns.IS_PENDING, 1);
            to = r.insert(image ? MediaStore.Images.Media.EXTERNAL_CONTENT_URI : MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
        } else {
            File at = new File(Environment.getExternalStoragePublicDirectory(image ? Environment.DIRECTORY_PICTURES : Environment.DIRECTORY_DOWNLOADS), "Canvas"); at.mkdirs();
            v.put("_data", new File(at, name).getPath());
            to = r.insert(image ? MediaStore.Images.Media.EXTERNAL_CONTENT_URI : MediaStore.Files.getContentUri("external"), v);
        }
        if (to == null) throw new IOException("Could not save " + name);
        try (OutputStream out = r.openOutputStream(to)) { write.write(out); }
        catch (IOException | RuntimeException e) { r.delete(to, null, null); throw e; }
        if (Build.VERSION.SDK_INT >= 29) { ContentValues done = new ContentValues(); done.put(MediaStore.MediaColumns.IS_PENDING, 0); r.update(to, done, null, null); }
        return to;
    }

    // ---- asking the phone

    private void grant(int token) {
        if (access(activity)) { ok(token, "true"); return; }
        if (Build.VERSION.SDK_INT >= 30) { manage(token); return; }
        if (asking != 0) engine.reply(asking, false, 409, "");
        asking = token;
        activity.requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE, Manifest.permission.READ_EXTERNAL_STORAGE}, WRITE);
    }
    /** Android's own page, where access can be turned on and off. */
    private void manage(int token) {
        if (asking != 0) engine.reply(asking, false, 409, "");
        asking = token;
        if (Build.VERSION.SDK_INT < 30) { activity.startActivityForResult(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + activity.getPackageName())), ACCESS); return; }
        try { activity.startActivityForResult(new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:" + activity.getPackageName())), ACCESS); }
        catch (ActivityNotFoundException e) { activity.startActivityForResult(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION), ACCESS); }
    }
    void granted(int code) { if ((code == ACCESS || code == WRITE) && asking != 0) { int t = asking; asking = 0; ok(t, access(activity)); } }

    private void pick(int token, int most) {
        if (picking != 0) engine.reply(picking, false, 409, "");
        picking = token;
        Intent go;
        if (Build.VERSION.SDK_INT >= 33) { go = new Intent(MediaStore.ACTION_PICK_IMAGES).setType("image/*"); if (most > 1) go.putExtra(MediaStore.EXTRA_PICK_IMAGES_MAX, most); }
        else go = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*").putExtra(Intent.EXTRA_ALLOW_MULTIPLE, most > 1);
        start(go, PICK);
    }
    private void camera(int token) {
        if (picking != 0) engine.reply(picking, false, 409, "");
        picking = token;
        ContentValues v = new ContentValues(); v.put(MediaStore.MediaColumns.DISPLAY_NAME, "canvas-" + System.currentTimeMillis() + ".jpg"); v.put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg");
        try { shot = activity.getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v); } catch (RuntimeException e) { shot = null; }
        start(new Intent(MediaStore.ACTION_IMAGE_CAPTURE).putExtra(MediaStore.EXTRA_OUTPUT, shot).addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION), CAMERA);
    }
    private void start(Intent go, int code) {
        try { activity.startActivityForResult(go, code); }
        catch (ActivityNotFoundException | SecurityException e) { int t = picking; picking = 0; engine.reply(t, false, 503, "Nothing on this phone can do that"); }
    }

    void result(int code, int result, Intent data) {
        granted(code);
        if (code != PICK && code != CAMERA || picking == 0) return;
        int token = picking; picking = 0;
        List<Uri> from = new ArrayList<>();
        if (result == Activity.RESULT_OK) {
            if (code == CAMERA) { if (shot != null) from.add(shot); }
            else if (data != null) { ClipData clip = data.getClipData(); if (clip != null) for (int i = 0; i < clip.getItemCount(); i++) from.add(clip.getItemAt(i).getUri()); else if (data.getData() != null) from.add(data.getData()); }
        } else if (code == CAMERA && shot != null) activity.getContentResolver().delete(shot, null, null);
        File home = Photos.folder;
        work(token, () -> { JSONArray out = new JSONArray(); for (Uri u : from) out.put(bring(home, u)); return out; });
    }

    JSONObject bring(File home, Uri u) throws IOException, JSONException {
        String type = activity.getContentResolver().getType(u);
        boolean clear = type != null && (type.equals("image/png") || type.equals("image/webp"));
        String name = Magic.name("photo", clear ? ".png" : ".jpg");
        File to = new File(home, name);
        to.getParentFile().mkdirs();
        try (InputStream in = activity.getContentResolver().openInputStream(u); OutputStream out = new FileOutputStream(to)) { if (in == null) throw new IOException("Empty"); byte[] b = new byte[65536]; for (int n; (n = in.read(b)) > 0; ) out.write(b, 0, n); }
        int[] s = Photos.size(to);
        if (s[0] <= 0) { to.delete(); throw new IOException("Not a picture"); }
        // Big camera photos are kept at a size that still prints well.
        if (Math.max(s[0], s[1]) > 4096 || type == null || !(type.equals("image/png") || type.equals("image/jpeg"))) {
            Bitmap b = Photos.decode(to, 4096);
            picture(b, clear ? Bitmap.CompressFormat.PNG : Bitmap.CompressFormat.JPEG, 94, to);
            s = new int[]{b.getWidth(), b.getHeight()};
        }
        return new JSONObject().put("src", name).put("w", s[0]).put("h", s[1]);
    }
}

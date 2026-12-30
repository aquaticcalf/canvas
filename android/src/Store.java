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
    private static final int PICK = 4701, CAMERA = 4702, ACCESS = 4703, WRITE = 4704, MIC = 4705, FONT = 4706, PACK = 4707, CAMERA_TOO = 4708, SHOOT = 4709, COLOR = 4710;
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

    Store(Activity activity, Engine engine) { this.activity = activity; this.engine = engine; Art.open(activity); Sounds.open(activity); place = access(activity) ? shared() : inside(activity); }

    static boolean access(Context c) {
        if (Build.VERSION.SDK_INT >= 30) return Environment.isExternalStorageManager();
        return c.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
    }
    private static File shared() { return new File(Environment.getExternalStorageDirectory(), ".aquaticcalf/canvas"); }
    private static File inside(Context c) { return new File(c.getFilesDir(), ".aquaticcalf/canvas"); }
    /** Changes only while no design is open, so an open design never moves under its photos. */
    static volatile File place;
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
            case "list": work(token, () -> { adopt(); purge(root(c)); JSONArray folders = new JSONArray(), items = all(root(c), "", folders); return new JSONObject().put("items", items).put("folders", folders); }); return true;
            case "folder": work(token, () -> {
                File in = a.getString(0).isEmpty() ? root(c) : folder(a.getString(0)); String name = Library.clean(a.getString(1));
                if (name.isEmpty()) throw new IOException("empty");
                File f = new File(in, name); if (f.exists()) throw new IOException("taken");
                if (!f.mkdirs()) throw new IOException("Could not make " + f); return path(root(c), f);
            }); return true;
            case "folder_name": work(token, () -> {
                File f = folder(a.getString(0)); String name = Library.clean(a.getString(1)); if (name.isEmpty()) throw new IOException("empty");
                File to = new File(f.getParentFile(), name); if (to.equals(f)) return a.getString(0); if (to.exists()) throw new IOException("taken");
                if (!holds(f) || !f.renameTo(to)) throw new IOException("Could not rename " + f); return path(root(c), to);
            }); return true;
            // The folder goes, what was in it moves one up.
            case "folder_drop": work(token, () -> {
                File f = folder(a.getString(0)), up = f.getParentFile(); if (!holds(f)) throw new IOException("Not a folder");
                File[] in = f.listFiles(); if (in != null) for (File x : in) { File to = new File(up, x.getName()); for (int i = 2; to.exists(); i++) to = new File(up, x.getName() + "-" + i); if (!x.renameTo(to)) throw new IOException("Could not move " + x); }
                if (!f.delete()) throw new IOException("Could not delete " + f); return path(root(c), up);
            }); return true;
            case "move": work(token, () -> {
                File f = folder(a.getString(0)), in = a.getString(1).isEmpty() ? root(c) : folder(a.getString(1));
                if (in.equals(f.getParentFile())) return a.getString(0);
                File to = new File(in, f.getName()); for (int i = 2; to.exists(); i++) to = new File(in, f.getName() + "-" + i);
                if (!in.isDirectory() || !f.renameTo(to)) throw new IOException("Could not move " + f); return path(root(c), to);
            }); return true;
            case "uploads": work(token, () -> Library.list(c)); return true;
            case "upload_folder": work(token, () -> { String name = Library.clean(a.getString(0)); if (name.isEmpty()) throw new IOException("empty"); if (new File(Library.uploads(c), name).exists()) throw new IOException("taken"); return Library.folder(c, name).getName(); }); return true;
            case "upload_folder_drop": work(token, () -> { File f = Library.folder(c, a.getString(0)); if (f.equals(Library.uploads(c))) throw new IOException("Not a folder"); File[] in = f.listFiles(); if (in != null) for (File x : in) { int dot = x.getName().lastIndexOf('.'); x.renameTo(Library.free(Library.uploads(c), dot > 0 ? x.getName().substring(0, dot) : x.getName(), dot > 0 ? x.getName().substring(dot) : "")); } if (!f.delete()) throw new IOException("Could not delete " + f); return ""; }); return true;
            case "upload_move": work(token, () -> { File f = Library.mine(c, a.getString(0)), in = Library.folder(c, a.getString(1)); int dot = f.getName().lastIndexOf('.'); if (!f.getParentFile().equals(in.getCanonicalFile()) && !f.renameTo(Library.free(in, f.getName().substring(0, dot), f.getName().substring(dot)))) throw new IOException("Could not move " + f); return ""; }); return true;
            case "upload_drop": work(token, () -> { File f = Library.mine(c, a.getString(0)); if (!f.delete()) throw new IOException("Could not delete " + f); return ""; }); return true;
            case "use": { File home = Photos.folder; work(token, () -> Library.use(home, Library.mine(c, a.getString(0)))); return true; }
            case "sound": { File home = Photos.folder; double at = Player.time(); work(token, () -> { File f = Library.sound(c, a.getString(0)); JSONObject o = Library.use(home, f).put("at", at); if (!a.optString(1).isEmpty()) o.put("name", a.getString(1)); Sounds.prepare(new File(home, o.getString("src")), null); return o; }); return true; }
            case "brand": work(token, () -> Library.kit(c)); return true;
            case "brand_colors": work(token, () -> { Library.colors(c, a.getJSONArray(0)); return ""; }); return true;
            case "brand_styles": work(token, () -> { Library.keep(c, "styles", a.getJSONArray(0)); return ""; }); return true;
            // Where the line of the timeline is, for cutting there.
            case "now": { Reel r = Player.reel(); if (r == null || r.pages.isEmpty()) { engine.reply(token, false, 404, ""); return true; } double t = Player.time(); int p = r.page(t); if (Player.playing()) Player.stop(); try { ok(token, new JSONObject().put("page", p).put("at", t - r.starts[p]).put("from", t)); } catch (JSONException e) { engine.reply(token, false, 500, ""); } return true; }
            case "beats": { File home = Photos.folder; work(token, () -> { Sounds.Pcm p = Sounds.get(new File(home, a.getString(0))); if (p == null) throw new IOException("silent"); JSONArray out = new JSONArray(); for (double t : Beat.beats(p)) out.put(Math.round(t * 1000) / 1000.0); if (out.length() < 4) throw new IOException("none"); return out; }); return true; }
            case "talk": { File home = Photos.folder; work(token, () -> { Sounds.Pcm p = Sounds.get(new File(home, a.getString(0))); if (p == null) throw new IOException("silent"); JSONArray out = new JSONArray(); for (double[] t : Beat.talk(p, a.getDouble(1), a.getDouble(2))) out.put(new JSONArray().put(Math.round(t[0] * 1000) / 1000.0).put(Math.round(t[1] * 1000) / 1000.0)); return out; }); return true; }
            case "key": {
                Doc.Layer l = Stage.live == null ? null : Stage.live.one(); if (l == null) { engine.reply(token, false, 404, ""); return true; }
                File home = Photos.folder;
                work(token, () -> { Bitmap b = l.moves() ? Clip.still(new File(home, l.src), l.clip, l.clipFrom, 200) : Photos.decode(new File(home, l.src), 200); return Fx.screen(Brain.pixels(b), b.getWidth(), b.getHeight()) & 0xffffffffL; });
                return true;
            }
            case "brand_drop": work(token, () -> { File f = Library.mine(c, a.getString(0).startsWith("own/") ? Library.font(a.getString(0)).getPath() : a.getString(0)); if (!f.delete()) throw new IOException("Could not delete " + f); return ""; }); return true;
            // A design carries its fonts, so that it looks the same on another phone.
            case "font_in": { File home = Photos.folder; work(token, () -> { File f = Library.font(a.getString(0)), to = new File(home, "fonts/" + f.getName()); if (!to.exists()) { to.getParentFile().mkdirs(); copy(f, to); } return ""; }); return true; }
            case "font": if (picking != 0) engine.reply(picking, false, 409, ""); picking = token; start(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*").putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"font/*", "application/x-font-ttf", "application/x-font-otf", "application/vnd.ms-opentype", "application/font-sfnt", "application/octet-stream"}), FONT); return true;
            case "ideas": work(token, () -> Ideas.list(c)); return true;
            case "idea_save": work(token, () -> Ideas.save(c, a.getJSONObject(0))); return true;
            case "idea_drop": work(token, () -> { Ideas.drop(c, a.getString(0)); return ""; }); return true;
            case "story": work(token, () -> {
                JSONObject d = Ideas.design(a.getJSONObject(0)); File at = new File(root(c), free(root(c), d.getString("name"))); if (!new File(at, "assets").mkdirs()) throw new IOException("Could not make " + at); write(at, d); return new JSONObject().put("slug", path(root(c), at)).put("doc", d);
            }); return true;
            case "film": film(token); return true;
            case "filmed": { File home = Photos.folder, from = new File(a.optString(0)); work(token, () -> {
                // Only what the camera of the app has just made.
                if (!from.getCanonicalFile().getParentFile().equals(c.getCacheDir().getCanonicalFile())) throw new IOException("Not a film: " + from);
                File in = Library.uploads(c); if (!in.exists() && !in.mkdirs()) throw new IOException("Could not make " + in); File to = Library.free(in, "Filmed " + new java.text.SimpleDateFormat("d MMM HH.mm", Locale.ENGLISH).format(new Date()), ".mp4"); copy(from, to); from.delete(); return Library.use(home, to);
            }); return true; }
            case "voice": voice(token); return true;
            case "color": color(token); return true;
            case "voiced": {
                Player.stop(); File f = Sounds.recordEnd(); double at = Tape.began;
                work(token, () -> { if (f == null) throw new IOException("short"); JSONObject o = Library.tell(f, "assets/" + f.getName()); if (o == null) { f.delete(); throw new IOException("short"); } return o.put("name", "Voice").put("at", at); });
                return true;
            }
            case "packs": work(token, () -> Stickers.list(c)); return true;
            case "pack_drop": work(token, () -> { Stickers.drop(c, a.getString(0)); return ""; }); return true;
            case "sticker_drop": work(token, () -> { Stickers.remove(c, a.getString(0), a.getString(1)); return ""; }); return true;
            case "sticker": {
                JSONObject d = doc; File home = Photos.folder; if (d == null) { engine.reply(token, false, 404, ""); return true; }
                film(token, () -> { Reel reel = new Reel(d, home); int p = a.getInt(3); return Stickers.add(c, reel, a.getString(0), a.getString(1), a.getString(2), Math.max(0, p), p < 0 ? reel.pages.size() - 1 : p, a.getBoolean(4), a.getBoolean(5), a.getBoolean(6), Store::progress); });
                return true;
            }
            case "pack_send": {
                if (picking != 0) engine.reply(picking, false, 409, "");
                try { Intent go = Stickers.send(c, a.optString(0)); picking = token; start(go, PACK); } catch (IOException e) { engine.reply(token, false, 409, String.valueOf(e.getMessage())); }
                return true;
            }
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
                else { JSONObject t = Art.json("templates/" + from + ".json"); d = new JSONObject().put("name", t.getString("name")).put("width", t.get("width")).put("height", t.get("height")).put("pages", t.getJSONArray("pages")).put("sounds", t.optJSONArray("sounds") == null ? new JSONArray() : t.getJSONArray("sounds")); }
                File in = a.optString(4).isEmpty() ? root(c) : folder(a.getString(4)); in.mkdirs();
                File at = new File(in, free(in, d.getString("name"))); String s = path(root(c), at);
                if (!new File(at, "assets").mkdirs()) throw new IOException("Could not make " + at);
                tunes(c, at, d.optJSONArray("sounds"));
                write(at, d);
                preview(at, d);
                return new JSONObject().put("slug", s).put("doc", d);
            }); return true;
            case "open": work(token, () -> new JSONObject().put("slug", a.getString(0)).put("doc", read(folder(a.getString(0))))); return true;
            case "rename": work(token, () -> {
                File at = folder(a.getString(0)); JSONObject d = read(at); d.put("name", a.getString(1)); write(at, d);
                File in = at.getParentFile(), to = new File(in, free(in, a.getString(1)));
                return slugOf(a.getString(1)).equals(at.getName()) || !at.renameTo(to) ? a.getString(0) : path(root(c), to);
            }); return true;
            case "copy": work(token, () -> {
                File at = folder(a.getString(0)); JSONObject d = read(at); d.put("name", d.optString("name") + " copy");
                File in = at.getParentFile(), to = new File(in, free(in, d.getString("name")));
                copy(at, to); write(to, d);
                return path(root(c), to);
            }); return true;
            case "remove": work(token, () -> {
                File bin = bin(root(c)), at = folder(a.getString(0));
                // Two designs of the same name both keep their place in the trash.
                File to = new File(bin, free(bin, at.getName()));
                mark(at, path(root(c), at.getParentFile()));
                if (!at.renameTo(to)) { new File(at, MARK).delete(); throw new IOException("Could not move " + at); }
                return to.getName();
            }); return true;
            case "restore": work(token, () -> {
                File from = trashed(a.getString(0)), home = home(from), to = new File(home, free(home, from.getName()));
                if (!from.renameTo(to)) throw new IOException("Could not move " + from);
                new File(to, MARK).delete();
                return path(root(c), to);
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
                File[] files = new File(folder(a.getString(0)), "assets").listFiles((d, n) -> !n.startsWith("mask-") && !n.startsWith("depth-") && !Library.kind(n).isEmpty() && !Library.kind(n).equals("sound"));
                if (files != null) { Arrays.sort(files, (x, y) -> Long.compare(y.lastModified(), x.lastModified())); for (File f : files) { JSONObject o = Library.tell(f, "assets/" + f.getName()); if (o != null) out.put(o); } }
                return out;
            }); return true;
            case "pick": case "bring": case "logo": case "songs": into = a.optString(1); wanted = a.optString(2, "media"); pick(token, a.optInt(0, 1)); return true;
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
            case "captions": {
                File home = Photos.folder; double from = a.optDouble(1), to = a.optDouble(2); float[] ramp = Beat.ramp(a.optString(3)); Film.stop = false;
                think(token, () -> {
                    Sounds.Pcm p = Sounds.get(new File(home, a.getString(0))); if (p == null) throw new IOException("silent");
                    List<Ears.Word> words = Ears.words(p, from, to, Store::progress, () -> Film.stop); JSONArray out = new JSONArray();
                    for (Ears.Word w : words) out.put(new JSONObject().put("t", w.text).put("a", flat(ramp, w.from, from, to)).put("b", flat(ramp, w.to, from, to)));
                    return out;
                });
                return true;
            }
            case "clean": { File home = Photos.folder; work(token, () -> { if (Sounds.get(new File(home, a.getString(0))) == null) throw new IOException("silent"); Sounds.get(new File(home, a.getString(0)), "clean"); return ""; }); return true; }
            case "tones": { File home = Photos.folder; work(token, () -> { JSONArray out = new JSONArray(); for (int t : Depth.tones(Brain.pixels(Photos.decode(new File(home, a.getString(0)), 240)))) out.put(t & 0xffffffffL); return out; }); return true; }
            case "tag": { File home = Photos.folder; work(token, () -> { JSONArray out = new JSONArray(); for (double[] p : Matte.read(new File(home, a.getString(0))).path()) out.put(new JSONArray().put(p[0]).put(p[1]).put(p[2])); return out; }); return true; }
            case "sharpen": case "depth": case "behind": case "pack_from": case "follow": {
                Doc.Layer l = Stage.live == null ? null : Stage.live.one(); if (l == null || l.src.isEmpty()) { engine.reply(token, false, 404, ""); return true; }
                File home = Photos.folder; List<float[]> points = method.equals("follow") ? Stage.live.magic.inside() : null; Film.stop = false;
                think(token, () -> {
                    switch (method) {
                        case "sharpen": return sharpen(home, l);
                        case "depth": { Bitmap b = Photos.decode(new File(home, l.src), Photos.SCREEN); String to = Magic.name("depth", ".png"); Brain.save(Brain.depth(b), b.getWidth(), b.getHeight(), new File(home, to)); return to; }
                        case "follow": {
                            if (points.isEmpty()) throw new IOException("nothing"); Brain.letGo(); String to = Magic.name("matte", ".bin");
                            try (Clip clip = Clip.open(new File(home, l.src), l.clip, 720)) { Matte.make(clip, l.clipFrom, l.clipTo, points, Brain.follow(), Store::progress, () -> Film.stop).save(new File(home, to)); } finally { Brain.letGo(); }
                            return new JSONObject().put("matte", to);
                        }
                        default: {
                            String mask = l.mask; Bitmap b = Photos.decode(new File(home, l.src), Photos.SCREEN);
                            if (mask.isEmpty()) { float[] alpha = Brain.subject(b); if (alpha == null) throw new IOException("nothing"); mask = Magic.name("mask", ".png"); Brain.save(alpha, b.getWidth(), b.getHeight(), new File(home, mask)); }
                            return method.equals("behind") ? new JSONObject().put("mask", mask).put("y", hides(l, Photos.decodeMask(new File(home, mask), b.getWidth(), b.getHeight()), b.getWidth(), b.getHeight())) : Moods.make(root(c), home, l, b, mask, a.optString(0));
                        }
                    }
                });
                return true;
            }
            case "parts": {
                File home = Photos.folder; Film.stop = false; think(token, () -> {
                    Sounds.Pcm p = Sounds.get(new File(home, a.getString(0))); if (p == null) throw new IOException("silent"); if (p.seconds() > 420) throw new IOException("long"); File[] raw = new File[4]; for (int i = 0; i < 4; i++) raw[i] = File.createTempFile("part", ".raw", c.getCacheDir());
                    try { Parts.split(p, raw); JSONArray out = new JSONArray(); for (int i = 0; i < 4; i++) { File f = Sounds.keep(raw[i], home, "sound"); Sounds.prepare(f, null); out.put(new JSONObject().put("name", Parts.NAMES[i]).put("src", "assets/" + f.getName()).put("long", p.seconds())); } return out; } finally { for (File f : raw) f.delete(); Brain.letGo(); }
                }); return true;
            }
            case "say": {
                File home = Photos.folder; Film.stop = false; think(token, () -> {
                    JSONArray out = new JSONArray(), all = a.getJSONArray(0); for (int i = 0; i < all.length(); i++) { float[] x = Speech.say(all.getString(i), a.getInt(1), (float) a.getDouble(2)); String to = Magic.name("sound", ".wav"); Sounds.write(x, Speech.RATE, new File(home, to)); Sounds.prepare(new File(home, to), null); out.put(new JSONObject().put("src", to).put("name", all.getString(i)).put("long", x.length / (double) Speech.RATE)); } return out;
                }); return true;
            }
            case "hum": {
                File home = Photos.folder; work(token, () -> {
                    Sounds.Pcm p = Sounds.get(new File(home, a.getString(0))); if (p == null) throw new IOException("silent"); double from = a.getDouble(1), to = a.getDouble(2); float[] x = Hum.play(Hum.notes(p, from, to), to - from, a.getString(3)); String f = Magic.name("sound", ".wav"); Sounds.write(x, Sounds.RATE, new File(home, f)); Sounds.prepare(new File(home, f), null); return new JSONObject().put("src", f).put("long", x.length / (double) Sounds.RATE);
                }); return true;
            }
            case "hits": { File home = Photos.folder; work(token, () -> { JSONArray out = new JSONArray(); for (int i = 0; i < a.length(); i++) { JSONObject o = Library.use(home, Library.sound(c, "tune:" + a.getString(i))); Sounds.prepare(new File(home, o.getString("src")), null); out.put(o.put("name", a.getString(i))); } return out; }); return true; }
            // Designs that grow out of the open one get everything it has, and then their own pages.
            case "branch": {
                String from = slug; flush(); work(token, () -> {
                    File at = folder(from), in = at.getParentFile(); JSONArray made = new JSONArray(); for (int i = 0; i < a.length(); i++) { JSONObject d = a.getJSONObject(i); File to = new File(in, free(in, d.getString("name"))); copy(at, to); new File(to, Steps.NAME).delete(); new File(to, "design.json.old").delete(); write(to, d); preview(to, d); made.put(path(root(c), to)); } return made;
                }); return true;
            }
            case "mock": {
                File home = Photos.folder; JSONObject d = doc; work(token, () -> { Bitmap b = preview(d, a.getInt(0), 1400); String to = Magic.name("photo", ".jpg"); Bitmap m = Mock.draw(b, a.getString(1), (int) a.getLong(2)); picture(m, Bitmap.CompressFormat.JPEG, 94, new File(home, to)); return new JSONObject().put("src", to).put("w", m.getWidth()).put("h", m.getHeight()); }); return true;
            }
            case "seen": { JSONObject d = doc; work(token, () -> Looks.seen(d, a.getInt(0))); return true; }
            case "unpack": {
                Doc.Layer l = Stage.live == null ? null : Stage.live.doc.find(a.optLong(0)); if (l == null || l.src.isEmpty()) { engine.reply(token, false, 404, ""); return true; } File home = Photos.folder; Film.stop = false; think(token, () -> Looks.unpack(home, l)); return true;
            }
            case "made": { File home = Photos.folder; Film.stop = false; flush(); film(token, () -> Steps.make(home, a.getDouble(0))); return true; }
            case "handwrite": work(token, () -> { File f = Quill.font(c); return new JSONObject().put("key", "own/" + f.getName()).put("name", "My handwriting"); }); return true;
            case "pin": {
                Doc.Layer l = Stage.live == null ? null : Stage.live.one(), v = l == null ? null : Painter.film(Stage.live.doc, l); if (v == null) { engine.reply(token, false, 404, "none"); return true; }
                File home = Photos.folder; double now = Player.live() ? Player.inside(Player.time()) : 0; Film.stop = false; double r = Math.toRadians(-v.rot); float dx = l.x - v.x, dy = l.y - v.y; float x = (float) (dx * Math.cos(r) - dy * Math.sin(r)) / v.w * (v.flipX ? -1 : 1) + .5f, y = (float) (dx * Math.sin(r) + dy * Math.cos(r)) / v.h * (v.flipY ? -1 : 1) + .5f, u = v.cropX + x * v.cropW, w = v.cropY + y * v.cropH;
                film(token, () -> new JSONObject().put("video", v.id).put("at", Scenes.pin(new File(home, v.src), v.clip, v.clipFrom, v.clipTo, Reel.inside(v, now), u, w))); return true;
            }
            case "loop": case "middle": case "clones": case "smooth": {
                Doc.Layer l = Stage.live == null ? null : Stage.live.one(); if (l == null || !l.moves()) { engine.reply(token, false, 404, ""); return true; } File home = Photos.folder; Film.stop = false; double now = Player.live() ? Reel.inside(l, Player.inside(Player.time())) : l.clipFrom;
                think(token, () -> { switch (method) {
                    case "loop": return Scenes.loop(new File(home, l.src), l.clip, l.clipFrom, l.clipTo);
                    case "middle": return Scenes.middle(new File(home, l.src), l.clip, l.clipFrom, l.clipTo);
                    case "smooth": return Scenes.smooth(home, l, (float) a.getDouble(0));
                    default: int n = a.getInt(0); double[] at = new double[Math.max(1, n)]; if (n < 1) at[0] = now; else for (int i = 0; i < n; i++) at[i] = l.clipFrom + (l.clipTo - l.clipFrom) * (i + .5) / (n + .3); return Scenes.clones(home, l, at);
                } }); return true;
            }
            case "match": {
                // Each clip is asked who is in it at one moment, so that the next one can start where the last one ended.
                File home = Photos.folder; think(token, () -> { JSONArray out = new JSONArray(); for (int i = 0; i < a.length(); i++) { JSONObject o = a.getJSONObject(i); android.graphics.Bitmap b = o.optString("clip").isEmpty() ? Photos.decode(new File(home, o.getString("src")), 640) : Clip.still(new File(home, o.getString("src")), o.getString("clip"), o.getDouble("at"), 640); float[] w = Scenes.who(b); out.put(w == null ? new JSONArray() : new JSONArray().put(w[0]).put(w[1]).put(w[2]).put(w[3])); } return out; }); return true;
            }
            case "cast": { Doc.Layer l = Stage.live == null ? null : Stage.live.one(); if (l == null) { engine.reply(token, false, 404, ""); return true; } File home = Photos.folder; think(token, () -> Grimoire.cast(home, l, a.getString(0), a.optString(1))); return true; }
            case "export": export(token, a); return true;
            default: return false;
        }
    }

    /** Something for a model, on its own thread. */
    private void think(int token, Work w) {
        Brain.run(() -> {
            try { ok(token, w.run()); }
            catch (Throwable e) { android.util.Log.w("Canvas", "A model could not do that", e); if (e instanceof OutOfMemoryError) Brain.letGo(); engine.reply(token, false, 500, String.valueOf(e.getMessage())); }
        });
    }

    /** How far down a row of big words is hidden just enough by who is in front: you see someone stand there, and can still read it. */
    private static double hides(Doc.Layer l, int[] mask, int w, int h) {
        int x0 = Math.round(l.cropX * w), y0 = Math.round(l.cropY * h), cw = Math.max(1, Math.min(w - x0, Math.round(l.cropW * w))), ch = Math.max(1, Math.min(h - y0, Math.round(l.cropH * h))); double[] rows = new double[ch + 1];
        for (int y = 0; y < ch; y++) { int n = 0; for (int x = 0; x < cw; x++) if ((mask[(y0 + y) * w + x0 + x] & 255) > 127) n++; rows[y + 1] = rows[y] + n / (double) cw; }
        double tall = Math.min(.6, .4 * l.w / l.h), best = .3, least = 9;
        for (double at = -tall * .3; at < .75; at += .01) { double a = Math.max(0, at - tall / 2), b = Math.min(1, at + tall / 2), seen = b <= a ? 0 : (rows[(int) (b * ch)] - rows[(int) (a * ch)]) / (tall * ch), off = Math.abs(seen - .38) + at * .08; if (off < least) { least = off; best = at; } }
        return best;
    }

    /** A moment of a clip whose speed changes, as if it didn't. */
    private static double flat(float[] ramp, double t, double from, double to) {
        if (ramp == null || to <= from) return t; double p = (t - from) / (to - from), lo = 0, hi = 1; for (int i = 0; i < 24; i++) { double m = (lo + hi) / 2; if (Beat.along(ramp, m) < p) lo = m; else hi = m; } return from + lo * (to - from);
    }

    private static String sharpen(File home, Doc.Layer l) throws Exception {
        int[] size = Photos.size(new File(home, l.src)); int long_ = Math.max(size[0], size[1]); if (long_ > 2400) throw new IOException("big");
        Bitmap b = Photos.decode(new File(home, l.src), Math.min(long_, 1280)); int w = b.getWidth(), h = b.getHeight(), times = Math.max(w, h) <= 640 ? 4 : 2; boolean clear = b.hasAlpha();
        int[] out = Brain.sharpen(Brain.pixels(b), w, h, times, Brain.model("sharpen"), Store::progress, () -> Film.stop); if (out == null) throw new IOException("stopped");
        String to = Magic.name("photo", clear ? ".png" : ".jpg"); picture(Bitmap.createBitmap(out, w * times, h * times, Bitmap.Config.ARGB_8888), clear ? Bitmap.CompressFormat.PNG : Bitmap.CompressFormat.JPEG, 94, new File(home, to)); return to;
    }

    /** The music of a look is copied into the design, with its beat. */
    private static void tunes(Context c, File at, JSONArray sounds) throws JSONException {
        for (int i = sounds == null ? -1 : sounds.length() - 1; i >= 0; i--) {
            JSONObject o = sounds.getJSONObject(i);
            try {
                JSONObject f = Library.use(at, Library.sound(c, o.getString("src"))); double all = f.getDouble("long"); o.put("src", f.getString("src")).put("long", all).put("to", Math.min(all, o.optDouble("to", all)));
                Sounds.Pcm p = Sounds.get(new File(at, f.getString("src"))); JSONArray beats = new JSONArray(); if (p != null) for (double t : Beat.beats(p)) beats.put(Math.round(t * 1000) / 1000.0); o.put("beats", beats);
            } catch (IOException | RuntimeException e) { android.util.Log.w("Canvas", "A look without its music", e); sounds.remove(i); }
        }
    }

    // ---- what is open now

    private void stage(String method, JSONArray a) {
        Stage s = Stage.live;
        switch (method) {
            case "load":
                flush(); Player.close();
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
                    Player.changed();
                } catch (JSONException e) { android.util.Log.e("Canvas", "Bad page", e); return; }
                show(a.optInt(0), false);
                later();
                return;
            }
            case "show": show(a.optInt(0), true); if (Player.live()) { Reel r = Player.reel(); if (r != null && r.page(Player.time()) != page && page < r.pages.size()) Player.seek(r.starts[page]); } return;
            case "play": Player.toggle(false); return;
            case "taste_turn": Player.tasteTurn(a.optInt(0)); return;
            case "taste": Player.taste(a.optDouble(0, 0)); return;
            case "pause": Player.stop(); return;
            case "start": Player.seek(0); return;
            case "lens": if (Lens.live != null) Lens.live.act(a.optString(0)); return;
            case "quill": if (Quill.live != null) Quill.live.act(a.optString(0)); return;
            case "listen": Player.listen(activity, a.optString(0)); return;
            case "stop": Film.stop = true; return;
            case "close": Player.close(); Sounds.drop(); flush(); doc = null; slug = ""; Photos.forget(); return;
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
                    case "boom": s.magic.everything(true); break;
                    case "lift": s.magic.lift(true); break;
                    case "wipe": s.magic.wipe(a.optInt(1) == 1); break;
                    case "keep": s.magic.lift(false); break;
                }
        }
    }

    private int page;
    int page() { return page; }
    /** The film went on to another page by itself. */
    void turn(int i) { if (Stage.live != null) Stage.live.turned(); show(i, false); }
    /** The app went out of sight. */
    void rest() { if (!Sounds.recording()) Player.stop(); Player.hush(); flush(); }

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
        try { write(folder(at), d); Steps.add(folder(at), d); } catch (IOException e) { dirty = true; android.util.Log.e("Canvas", "Could not save", e); }
    }

    void flush() {
        if (!dirty && !undrawn) return;
        JSONObject d = doc; String at = slug; boolean write = dirty; dirty = false; undrawn = false;
        if (saving != null) saving.cancel(false);
        if (drawing != null) drawing.cancel(false);
        disk.execute(() -> { try { if (write) { write(folder(at), d); Steps.add(folder(at), d); } preview(folder(at), d); } catch (IOException e) { android.util.Log.e("Canvas", "Could not save", e); } });
    }

    // ---- files

    /** A path inside the designs, without any way out of there. */
    private static String plain(String s) {
        StringBuilder b = new StringBuilder();
        for (String p : s.split("/")) { if (p.isEmpty() || p.startsWith(".")) continue; if (b.length() > 0) b.append('/'); b.append(p); }
        return b.toString();
    }
    static String path(File root, File f) { return f.equals(root) ? "" : f.getPath().substring(root.getPath().length() + 1); }
    /** A folder for designs, and not a design itself. */
    private static boolean holds(File f) { return f.isDirectory() && !new File(f, "design.json").exists() && !new File(f, "design.json.old").exists(); }
    /** Every design below a folder, newest first, each with the folder it is in. */
    private static JSONArray all(File root, String in, JSONArray folders) throws JSONException {
        File at = in.isEmpty() ? root : new File(root, in); List<JSONObject> out = new ArrayList<>(); JSONArray here = list(at);
        for (int i = 0; i < here.length(); i++) { JSONObject o = here.getJSONObject(i); if (!in.isEmpty()) o.put("slug", in + "/" + o.getString("slug")); out.add(o.put("folder", in)); }
        File[] more = at.listFiles(f -> !f.getName().startsWith(".") && holds(f));
        if (more != null) { Arrays.sort(more, (a, b) -> a.getName().compareToIgnoreCase(b.getName())); for (File f : more) { String p = path(root, f); folders.put(p); JSONArray got = all(root, p, folders); for (int i = 0; i < got.length(); i++) out.add(got.getJSONObject(i)); } }
        out.sort((a, b) -> Long.compare(b.optLong("changed"), a.optLong("changed")));
        return new JSONArray(out);
    }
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
            first.put("format", 1).put("name", d.optString("name")).put("width", d.get("width")).put("height", d.get("height")).put("count", pages.length()).put("pages", pages).put("sounds", d.optJSONArray("sounds") == null ? new JSONArray() : d.getJSONArray("sounds"));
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
    private static void mark(File at, String from) throws IOException { try (FileOutputStream out = new FileOutputStream(new File(at, MARK))) { out.write((System.currentTimeMillis() + "\n" + from).getBytes(StandardCharsets.UTF_8)); } }
    private static long since(File at) {
        try { return Long.parseLong(new String(all(new File(at, MARK)), StandardCharsets.UTF_8).trim().split("\n")[0]); }
        catch (IOException | NumberFormatException e) { return at.lastModified(); }
    }
    /** The folder a design was thrown away from, if that still exists. */
    private File home(File at) {
        File root = root(activity);
        try { String[] s = new String(all(new File(at, MARK)), StandardCharsets.UTF_8).split("\n", 2); if (s.length > 1) { File f = new File(root, plain(s[1])); if (f.isDirectory()) return f; } }
        catch (IOException e) { /* Thrown away before folders. */ }
        return root;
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
            File at = holds(f) ? new File(to, f.getName()) : new File(to, free(to, f.getName()));
            try { copy(f, at); delete(f); } catch (IOException e) { android.util.Log.w("Canvas", "Could not move " + f, e); delete(at); }
        }
        File library = new File(from, ".library");
        if (library.isDirectory()) try { copy(library, new File(to, ".library")); delete(library); } catch (IOException e) { android.util.Log.w("Canvas", "Could not move the library", e); }
        File[] old = new File(from, ".trash").listFiles(File::isDirectory);
        if (old != null) for (File f : old) {
            File at = new File(bin(to), free(bin(to), f.getName()));
            try { if (!new File(f, MARK).exists()) mark(f, ""); copy(f, at); delete(f); } catch (IOException e) { android.util.Log.w("Canvas", "Could not move " + f, e); delete(at); }
        }
    }

    static void copy(File from, File to) throws IOException {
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

    // ---- films take long, so they have a thread of their own

    private static final ExecutorService films = Executors.newSingleThreadExecutor(r -> new Thread(r, "film"));
    private void film(int token, Work w) {
        films.execute(() -> {
            try { ok(token, w.run()); }
            catch (Exception | OutOfMemoryError e) { android.util.Log.w("Canvas", "Could not make the film", e); engine.reply(token, false, 500, e instanceof Film.Stopped ? "stopped" : e instanceof OutOfMemoryError ? "memory" : Film.reason(e) + " (" + Build.MODEL + ", Android " + Build.VERSION.RELEASE + ")"); }
        });
    }
    static void progress(double part) { new Handler(Looper.getMainLooper()).post(() -> { if (Stage.live != null) Stage.live.send.send("topProgress", "at", part); }); }

    private void share(List<Uri> made, String mime) {
        main.post(() -> {
            Intent go = made.size() == 1 ? new Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, made.get(0)) : new Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, new ArrayList<>(made));
            go.setType(mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            go.setClipData(ClipData.newRawUri("", made.get(0)));
            activity.startActivity(Intent.createChooser(go, null));
        });
    }

    /** format, size, quality, clear, which page or -1 for all, share. For films the size is lines, and the quality is pictures a second. */
    @SuppressWarnings("deprecation")
    private void export(int token, JSONArray a) {
        JSONObject d = doc;
        String name = slug.substring(slug.lastIndexOf('/') + 1); File home = Photos.folder;
        if (d == null) { engine.reply(token, false, 404, ""); return; }
        if (Build.VERSION.SDK_INT < 29 && !access(activity)) { engine.reply(token, false, 403, "access"); return; }
        String kind = a.optString(0);
        if (kind.equals("mp4") || kind.equals("gif")) {
            film(token, () -> {
                File made = File.createTempFile("film", "." + kind, activity.getCacheDir());
                try {
                    Reel reel = new Reel(d, home);
                    boolean heard = true;
                    if (kind.equals("mp4")) heard = Film.mp4(reel, made, a.getInt(1), a.getInt(2), Store::progress); else Film.gif(reel, made, a.getInt(1), a.getBoolean(3), Store::progress);
                    String mime = kind.equals("mp4") ? "video/mp4" : "image/gif";
                    Uri to = put(name + "." + kind, mime, out -> { try (InputStream in = new FileInputStream(made)) { byte[] b = new byte[65536]; for (int n; (n = in.read(b)) > 0; ) out.write(b, 0, n); } });
                    if (a.getBoolean(5)) share(Collections.singletonList(to), mime);
                    return heard ? "1" : "quiet";
                } finally { made.delete(); }
            });
            return;
        }
        work(token, () -> {
            String format = a.getString(0); float scale = (float) a.getDouble(1); int quality = a.getInt(2); boolean clear = a.getBoolean(3), share = a.getBoolean(5);
            JSONArray pages = d.getJSONArray("pages");
            float w = (float) d.getDouble("width"), h = (float) d.getDouble("height");
            scale = Math.min(scale, Math.min(8192 / Math.max(w, h), (float) Math.sqrt(40e6 / (w * h))));
            int first = a.getInt(4), last = first < 0 ? pages.length() - 1 : first;
            first = Math.max(0, first);
            List<Uri> made = new ArrayList<>();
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
            if (share) share(made, mime);
            return made.size();
        });
    }

    private interface Out { void write(OutputStream out) throws IOException; }

    private Uri put(String name, String mime, Out write) throws IOException {
        ContentResolver r = activity.getContentResolver();
        boolean image = mime.startsWith("image/"), video = mime.startsWith("video/"); String place = (image ? Environment.DIRECTORY_PICTURES : video ? Environment.DIRECTORY_MOVIES : Environment.DIRECTORY_DOWNLOADS);
        ContentValues v = new ContentValues();
        v.put(MediaStore.MediaColumns.DISPLAY_NAME, name); v.put(MediaStore.MediaColumns.MIME_TYPE, mime);
        Uri to;
        if (Build.VERSION.SDK_INT >= 29) {
            v.put(MediaStore.MediaColumns.RELATIVE_PATH, place + "/Canvas"); v.put(MediaStore.MediaColumns.IS_PENDING, 1);
            to = r.insert(image ? MediaStore.Images.Media.EXTERNAL_CONTENT_URI : video ? MediaStore.Video.Media.EXTERNAL_CONTENT_URI : MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
        } else {
            File at = new File(Environment.getExternalStoragePublicDirectory(place), "Canvas"); at.mkdirs();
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
    /** Records once the phone allows it. The film runs along without its own sound. */
    private void voice(int token) {
        if (activity.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) { speak(token); return; }
        if (speaking != 0) engine.reply(speaking, false, 409, "");
        speaking = token; activity.requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, MIC);
    }
    private int speaking, filming, shooting;
    /** Asks for the camera and the microphone together. A film without sound is fine, one without a picture is not. */
    private void film(int token) {
        List<String> want = new ArrayList<>(); for (String s : new String[]{Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO}) if (activity.checkSelfPermission(s) != PackageManager.PERMISSION_GRANTED) want.add(s);
        Player.stop(); if (want.isEmpty()) { ok(token, ""); return; }
        if (filming != 0) engine.reply(filming, false, 409, ""); filming = token; activity.requestPermissions(want.toArray(new String[0]), CAMERA_TOO);
    }
    private void speak(int token) {
        try {
            Player.stop(); Tape.began = Player.reel() != null && Player.time() < Player.reel().seconds() - .1 ? Player.time() : 0; if (Tape.began == 0) Player.seek(0);
            Sounds.record(new File(Photos.folder, Magic.name("voice", ".m4a"))); Player.play(true); ok(token, "on");
        } catch (IOException e) { engine.reply(token, false, 503, "busy"); }
    }
    void granted(int code) {
        if (code == SHOOT && shooting != 0) { int t = shooting; shooting = 0; if (activity.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) camera(t); else engine.reply(t, false, 403, "camera"); return; }
        if (code == CAMERA_TOO && filming != 0) { int t = filming; filming = 0; if (activity.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) ok(t, ""); else engine.reply(t, false, 403, "camera"); return; }
        if (code == MIC && speaking != 0) { int t = speaking; speaking = 0; if (activity.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) speak(t); else engine.reply(t, false, 403, "mic"); return; }
        answer(code);
    }
    private void answer(int code) { if ((code == ACCESS || code == WRITE) && asking != 0) { int t = asking; asking = 0; ok(t, access(activity)); } }

    /** The folder of the uploads that new things go to, or logo, and what may be chosen: media, photo or sound. */
    private String into = "", wanted = "media";
    private void pick(int token, int most) {
        if (picking != 0) engine.reply(picking, false, 409, "");
        picking = token;
        boolean sound = wanted.equals("sound"), photo = wanted.equals("photo");
        Intent go;
        if (Build.VERSION.SDK_INT >= 33 && !sound) { go = new Intent(MediaStore.ACTION_PICK_IMAGES); if (photo) go.setType("image/*"); if (most > 1) go.putExtra(MediaStore.EXTRA_PICK_IMAGES_MAX, most); }
        else {
            go = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(sound ? "audio/*" : photo ? "image/*" : "*/*").putExtra(Intent.EXTRA_ALLOW_MULTIPLE, most > 1);
            if (!sound && !photo) go.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"image/*", "video/*"});
        }
        start(go, PICK);
    }
    /** Android 17 lets you take a color from any app, and tells us only that color. Before that, it comes from this app. */
    private void color(int token) {
        if (dropping != 0) engine.reply(dropping, false, 409, ""); dropping = token;
        if (Build.VERSION.SDK_INT >= 37) try { activity.startActivityForResult(new Intent("android.intent.action.OPEN_EYE_DROPPER"), COLOR); return; } catch (ActivityNotFoundException | SecurityException e) { android.util.Log.w("Canvas", "No dropper on this phone", e); }
        Dropper.open(activity, c -> dropped(token, c));
    }
    private void dropped(int token, int c) { if (dropping != token) return; dropping = 0; ok(token, c == Dropper.NONE ? "" : String.format(Locale.ROOT, "%06X", c & 0xffffff)); }
    private int dropping;
    private void camera(int token) {
        // Android wants this allowed even for its own camera app, as soon as an app can film by itself.
        if (activity.checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) { if (shooting != 0) engine.reply(shooting, false, 409, ""); shooting = token; activity.requestPermissions(new String[]{Manifest.permission.CAMERA}, SHOOT); return; }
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
        if (code == COLOR) { dropped(dropping, result == Activity.RESULT_OK && data != null && data.hasExtra("android.intent.extra.COLOR") ? data.getIntExtra("android.intent.extra.COLOR", 0) | 0xff000000 : Dropper.NONE); return; }
        if (code != PICK && code != CAMERA && code != FONT && code != PACK || picking == 0) return;
        int token = picking; picking = 0;
        if (code == PACK) { String why = data == null ? null : data.getStringExtra("validation_error"); if (why != null) { android.util.Log.w("Canvas", "WhatsApp said no: " + why); engine.reply(token, false, 422, "refused"); } else ok(token, result == Activity.RESULT_OK ? "yes" : "no"); return; }
        List<Uri> from = new ArrayList<>();
        if (result == Activity.RESULT_OK) {
            if (code == CAMERA) { if (shot != null) from.add(shot); }
            else if (data != null) { ClipData clip = data.getClipData(); if (clip != null) for (int i = 0; i < clip.getItemCount(); i++) from.add(clip.getItemAt(i).getUri()); else if (data.getData() != null) from.add(data.getData()); }
        } else if (code == CAMERA && shot != null) activity.getContentResolver().delete(shot, null, null);
        if (code == FONT) { work(token, () -> { for (Uri u : from) Library.font(activity, u); return from.size(); }); return; }
        File home = Photos.folder; String to = into; boolean open = !slug.isEmpty(); double when = Player.time(); into = "";
        work(token, () -> {
            JSONArray out = new JSONArray(); Exception last = null; File at = to.equals("logo") ? new File(Library.brand(activity), "logos") : Library.folder(activity, to);
            for (Uri u : from) try {
                File f = Library.bring(activity, at, u); JSONObject o = open ? Library.use(home, f) : Library.tell(f, f.getPath()); if (o != null) out.put(o.put("at", when));
                if (open && Library.kind(f.getName()).equals("sound")) Sounds.prepare(new File(home, o.getString("src")), null);
            } catch (IOException e) { last = e; android.util.Log.w("Canvas", "Could not add " + u, e); }
            if (out.length() == 0 && last != null) throw last;
            return out;
        });
    }
}

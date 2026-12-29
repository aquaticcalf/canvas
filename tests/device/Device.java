package dev.bloodnative.tour;

import android.content.*;
import android.content.res.AssetManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Looper;
import java.io.*;
import java.nio.file.Files;
import java.util.*;
import org.json.*;

/** Runs on a real Android, because videos, sounds and encoders only exist there. See tests/device/run.sh. */
public final class Device extends ContextWrapper {
    private interface Test { void run() throws Exception; }
    private int bad; private File in, home; private String only;
    private final File at; private final AssetManager assets;
    /** Android without an app around it: folders, and the files of the APK. */
    private Device(File at, String apk) throws Exception {
        super(null); this.at = at; in = new File(at, "in"); assets = AssetManager.class.getDeclaredConstructor().newInstance();
        AssetManager.class.getMethod("addAssetPath", String.class).invoke(assets, apk);
    }
    private File folder(String name) { File f = new File(at, name); f.mkdirs(); return f; }
    @Override public Context getApplicationContext() { return this; }
    @Override public File getFilesDir() { return folder("files"); }
    @Override public File getCacheDir() { return folder("cache"); }
    @Override public File getExternalFilesDir(String s) { return in; }
    @Override public AssetManager getAssets() { return assets; }
    @Override public Object getSystemService(String s) { return null; }
    @Override public String getPackageName() { return "com.aquaticcalf.canvas"; }
    @Override public int checkSelfPermission(String s) { return -1; }
    @Override public int checkCallingOrSelfPermission(String s) { return -1; }
    @Override public android.content.pm.ApplicationInfo getApplicationInfo() { return new android.content.pm.ApplicationInfo(); }

    /** args: a folder, the APK, the library, and the tests to run. */
    public static void main(String[] a) {
        Looper.prepareMainLooper();
        new Thread(() -> {
            int code = 1;
            try { System.load(a[2]); Device d = new Device(new File(a[0]), a[1]); d.only = a.length > 3 ? a[3] : ""; code = d.go(); } catch (Throwable e) { e.printStackTrace(); }
            System.out.flush(); System.exit(code);
        }).start();
        Looper.loop();
    }
    private void say(String s) { System.out.println(s); }
    private void test(String name, Test t) {
        if (!only.isEmpty() && !Arrays.asList(only.split(",")).contains(name)) return;
        long began = System.nanoTime();
        try { t.run(); say("ok   " + name + " " + (System.nanoTime() - began) / 1_000_000 + " ms"); }
        catch (Throwable e) { bad++; StringWriter w = new StringWriter(); e.printStackTrace(new PrintWriter(w)); say("FAIL " + name + " " + w); }
    }
    private static void near(double a, double b, double most, String what) { if (Math.abs(a - b) > most) throw new AssertionError(what + ": " + a + ", expected " + b); }
    private static int grey(Clip c) { return c.px[c.h / 2 * c.w + c.w / 2] >> 8 & 255; }
    private void copy(String from, String to) throws IOException { File f = new File(home, to); f.getParentFile().mkdirs(); Files.write(f.toPath(), Files.readAllBytes(new File(in, from).toPath())); }

    private int go() {
        Context c = this; home = folder("design"); Art.open(c); Sounds.open(c); Photos.folder = home; Store.place = folder("place");
        test("video", () -> {
            try (Clip k = Clip.open(new File(in, "grey.mp4"), "video", 400)) {
                near(k.w, 320, 0, "width"); near(k.h, 180, 0, "height"); near(k.seconds, 2, .1, "seconds");
                // Frame i is as bright as 40 + 3i. Forward, far ahead, and back again.
                for (int i : new int[]{0, 1, 2, 10, 45, 59, 5, 30, 31}) { long t = System.nanoTime(); k.seek(i / 30.0 + .002); say("     frame " + i + " " + (System.nanoTime() - t) / 1_000_000 + " ms, grey " + grey(k)); near(grey(k), 40 + 3 * i, 4, "frame " + i); }
            }
        });
        test("turned", () -> { try (Clip k = Clip.open(new File(in, "turned.mp4"), "video", 160)) { near(k.w, 90, 1, "width"); near(k.h, 160, 1, "height"); k.seek(0); int p = k.px[8 * k.w + k.w / 2], q = k.px[(k.h - 8) * k.w + k.w / 2]; say("     top " + Integer.toHexString(p) + " bottom " + Integer.toHexString(q)); if ((p >> 16 & 255) < 180 || (q & 255) < 180) throw new AssertionError("The wrong way up"); } });
        test("sound", () -> {
            Sounds.Pcm p = Sounds.get(new File(in, "tone.mp3")); near(p.seconds(), 3, .15, "seconds");
            int turns = 0; for (int i = 48000; i < 96000; i++) if (p.of.get(2 * i) < 0 && p.of.get(2 * i + 2) >= 0) turns++;
            near(turns, 440, 2, "tone");
            if (Sounds.get(new File(in, "grey.mp4")) != null) throw new AssertionError("Sound from a silent video");
        });
        JSONObject[] film = {null};
        test("make", () -> {
            for (String f : new String[]{"grey.mp4", "tone.mp3", "talk.mp4", "ball.gif"}) copy(f, "assets/" + f);
            film[0] = new JSONObject(new String(Files.readAllBytes(new File(in, "film.json").toPath()), "UTF-8"));
        });
        test("mp4", () -> { long t = System.nanoTime(); Film.mp4(new Reel(film[0], home), new File(in, "out.mp4"), 360, 30, x -> {}); say("     " + (System.nanoTime() - t) / 1_000_000 + " ms for " + new Reel(film[0], home).seconds() + " s"); });
        test("gif", () -> Film.gif(new Reel(film[0], home), new File(in, "out.gif"), 240, false, x -> {}));
        String[] id = {""};
        test("sticker", () -> {
            Reel r = new Reel(film[0], home); JSONObject o = Stickers.add(c, r, "", "Moo", "\uD83D\uDC2E", 0, 1, true, true, true, x -> {}); id[0] = o.getString("id");
            Stickers.add(c, r, id[0], "", "\uD83D\uDE02", 0, 0, false, false, false, x -> {});
        });
        test("still", () -> {
            JSONObject d = new JSONObject(film[0].toString()); d.put("pages", new JSONArray().put(d.getJSONArray("pages").getJSONObject(2))).put("sounds", new JSONArray());
            Stickers.add(c, new Reel(d, home), "", "Quiet", "\uD83D\uDC2E", 0, 0, true, true, true, x -> {});
        });
        test("shelf", () -> {
            for (JSONObject o : Stickers.all(c)) if (o.getString("name").equals("Moo")) id[0] = o.getString("id");
            StickerShelf s = new StickerShelf(); android.content.pm.ProviderInfo info = new android.content.pm.ProviderInfo(); info.authority = "com.aquaticcalf.canvas.stickers"; s.attachInfo(c, info);
            Uri u = Uri.parse("content://com.aquaticcalf.canvas.stickers");
            try (Cursor q = s.query(Uri.withAppendedPath(u, "metadata"), null, null, null, null)) { near(q.getCount(), 1, 0, "packs"); q.moveToFirst(); StringBuilder b = new StringBuilder(); for (int i = 0; i < q.getColumnCount(); i++) b.append(q.getColumnName(i)).append('=').append(q.getString(i)).append(' '); say("     " + b); }
            int n = 0; File out = new File(in, "pack"); out.mkdirs();
            try (Cursor q = s.query(Uri.withAppendedPath(u, "stickers/" + id[0]), null, null, null, null)) {
                List<String> all = new ArrayList<>(); all.add("tray.png");
                while (q.moveToNext()) { all.add(q.getString(0)); if (q.getString(3) != null) all.add(q.getString(3)); say("     " + q.getString(0) + " " + q.getString(1) + " " + q.getString(2) + " " + q.getString(3)); n++; }
                for (String f : all) try (InputStream a = s.openAssetFile(Uri.withAppendedPath(u, "stickers_asset/" + id[0] + "/" + f), "r").createInputStream()) { byte[] b = Art.all(a); Files.write(new File(out, f).toPath(), b); say("     " + f + " " + b.length + " " + s.getType(Uri.withAppendedPath(u, "stickers_asset/" + id[0] + "/" + f))); }
            }
            near(n, 3, 0, "stickers");
            try { s.openAssetFile(Uri.withAppendedPath(u, "stickers_asset/" + id[0] + "/pack.json"), "r"); throw new AssertionError("It gave away pack.json"); } catch (FileNotFoundException e) { /* right */ }
            for (JSONObject o : Stickers.all(c)) if (o.getString("name").equals("Quiet")) Files.copy(new File(Stickers.pack(c, o.getString("id")), o.getJSONArray("stickers").getJSONObject(0).getString("file")).toPath(), new File(out, "quiet.webp").toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        });
        System.out.println(bad == 0 ? "all good" : bad + " failed");
        return bad;
    }
}

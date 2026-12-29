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
        // Encoders ask this service who is calling, and wait for it forever while the rest of Android sleeps.
        try { Class<?> all = Class.forName("android.os.ServiceManager"); if (all.getMethod("checkService", String.class).invoke(null, "package_native") == null) all.getMethod("addService", String.class, android.os.IBinder.class).invoke(null, "package_native", new android.os.Binder()); } catch (ReflectiveOperationException e) { System.out.println("no stand-in " + e); }
        // An app gets its fonts from the process it is made of. This one has to load them.
        try { android.graphics.Typeface.class.getMethod("loadPreinstalledSystemFontMap").invoke(null); } catch (ReflectiveOperationException e) { /* Older Androids do it by themselves. */ }
        new Thread(() -> {
            int code = 1;
            try { System.load(a[2]); Device d = new Device(new File(a[0]), a[1]); d.pretend(); d.only = a.length > 3 ? a[3] : ""; code = d.go(); } catch (Throwable e) { e.printStackTrace(); }
            System.out.flush(); System.exit(code);
        }).start();
        Looper.loop();
    }
    /** Newer Androids ask the app itself before they lay out a line of text. */
    private void pretend() {
        try {
            Class<?> k = Class.forName("android.app.ActivityThread"); Object t = k.getMethod("currentActivityThread").invoke(null);
            if (t == null) { Class<?> u = Class.forName("sun.misc.Unsafe"); java.lang.reflect.Field one = u.getDeclaredField("theUnsafe"); one.setAccessible(true); t = u.getMethod("allocateInstance", Class.class).invoke(one.get(null), k); java.lang.reflect.Field f = k.getDeclaredField("sCurrentActivityThread"); f.setAccessible(true); f.set(null, t);
                for (java.lang.reflect.Field g : k.getDeclaredFields()) if (g.getName().endsWith("Lock") && g.getType() == Object.class && !java.lang.reflect.Modifier.isStatic(g.getModifiers())) { g.setAccessible(true); g.set(t, new Object()); } }
            android.app.Application app = new android.app.Application(); java.lang.reflect.Method m = ContextWrapper.class.getDeclaredMethod("attachBaseContext", Context.class); m.setAccessible(true); m.invoke(app, this);
            java.lang.reflect.Field f = k.getDeclaredField("mInitialApplication"); f.setAccessible(true); f.set(t, app);
        } catch (ReflectiveOperationException | RuntimeException e) { say("     no app " + e + " " + e.getCause()); }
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
        // Transitions, green screens, paths, speeds, frozen moments, frames and lines that draw themselves.
        test("looks", () -> {
            for (String f : new String[]{"green.mp4", "grey.mp4", "tone.mp3", "talk.mp4"}) copy(f, "assets/" + f);
            Reel r = new Reel(new JSONObject(new String(Files.readAllBytes(new File(in, "looks.json").toPath()), "UTF-8")), home); near(r.seconds(), 5.5, .001, "seconds");
            Doc.Layer still = r.pages.get(2).layers.get(0), slow = r.pages.get(1).layers.get(0); near(Reel.inside(still, 1), 1.5, 0, "frozen"); near(Reel.inside(slow, 1), 1, .01, "half way"); near(Reel.inside(slow, 1.98f), 1.96, .05, "the end");
            File to = new File(in, "looks"); to.mkdirs();
            try (Reel.Frames f = new Reel.Frames(r, 320, 320, false)) {
                double[] at = {.2, .6, 1.5, 2, 2.15, 2.3, 2.45, 3, 3.9, 4, 4.2, 4.4, 5, 5.4};
                for (int i = 0; i < at.length; i++) {
                    f.draw(at[i]); int[] px = f.pixels();
                    if (i == 2) { int p = px[110 * 320 + 60]; if ((p >> 16 & 255) != (0xff0b4ddb >> 16 & 255) && Math.abs((p >> 8 & 255) - (r.pages.get(0).color >> 8 & 255)) > 8) throw new AssertionError("Still green: " + Integer.toHexString(p)); }
                    try (OutputStream o = new FileOutputStream(new File(to, String.format("%02d.png", i)))) { f.out.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, o); }
                }
            }
            List<Sounds.Track> all = r.tracks(true); float[] gain = null; for (Sounds.Track t : all) if (t.duck) gain = t.gain;
            near(gain[50], 1, .01, "before the voice"); near(gain[150], .22, .02, "during the voice"); near(gain[320], 1, .01, "after it");
        });
        test("said", () -> {
            copy("said.wav", "assets/said.wav"); File f = new File(home, "assets/said.wav"); Sounds.Pcm p = Sounds.get(f); double[] far = {0};
            List<Ears.Word> words = Ears.words(p, 0, p.seconds(), x -> far[0] = x, () -> false); StringBuilder all = new StringBuilder(); for (Ears.Word w : words) all.append(String.format("%s@%.1f ", w.text, w.from)); say("     " + all);
            for (String w : new String[]{"fellow", "Americans", "country"}) if (all.indexOf(w) < 0) throw new AssertionError("Didn't hear " + w); if (far[0] <= 0) throw new AssertionError("Didn't say how far it is");
            try { Ears.words(p, 0, p.seconds(), x -> {}, () -> true); throw new AssertionError("Didn't stop"); } catch (IOException e) { if (!"stopped".equals(e.getMessage())) throw e; }
            Sounds.Pcm q = Sounds.get(f, "clean"); near(q.seconds(), p.seconds(), .05, "seconds"); int most = 0; for (byte b : q.peaks) most = Math.max(most, b); if (most < 30) throw new AssertionError("The voice is gone: " + most);
        });
        test("follow", () -> {
            copy("cat.mp4", "assets/cat.mp4"); Matte m; File at = new File(home, "assets/m.bin");
            try (Clip k = Clip.open(new File(home, "assets/cat.mp4"), "video", 720)) { m = Matte.make(k, 0, 1, Collections.singletonList(new float[]{180 / 640f, 240 / 480f, 1}), Brain.follow(), x -> {}, () -> false); } finally { Brain.letGo(); }
            m.save(at); say("     " + m.at.length + " looks, " + at.length() + " bytes"); m = Matte.read(at);
            for (double t : new double[]{0, .4, .75, .95}) { float[] a = m.alpha(t, 320, 240); double x = 0, y = 0, n = 0; for (int i = 0; i < a.length; i++) { x += a[i] * (i % 320); y += a[i] * (i / 320); n += a[i]; } near(x / n * 2, 180 + 80 * t, 9, "x at " + t); near(y / n * 2, 240 + 60 * Math.sin(2 * t), 9, "y at " + t); near(n * 4, Math.PI * 90 * 70, 2200, "size at " + t); }
            File to = new File(in, "matte"); to.mkdirs();
            for (String how : new String[]{"cut", "hide", "blur", "color", "glow", "dark"}) {
                Reel r = new Reel(new JSONObject("{\"width\":640,\"height\":480,\"pages\":[{\"id\":1,\"color\":4294946117,\"layers\":[{\"id\":1,\"kind\":\"image\",\"src\":\"assets/cat.mp4\",\"clip\":\"video\",\"clip_to\":1,\"clip_long\":4,\"x\":320,\"y\":240,\"w\":640,\"h\":480,\"matte\":\"assets/m.bin\",\"matte_how\":\"" + how + "\"}]}]}"), home);
                try (Reel.Frames f = new Reel.Frames(r, 640, 480, false); OutputStream o = new FileOutputStream(new File(to, how + ".png"))) { f.draw(.77); f.out.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, o); }
            }
        });
        test("beats", () -> { for (String t : new String[]{"sunny", "bounce", "strut"}) { double[] b = Beat.beats(Sounds.get(Library.sound(c, "tune:" + t))); double step = (b[b.length - 1] - b[0]) / (b.length - 1); say("     " + t + " " + 60 / step); near(60 / step, t.equals("sunny") ? 112 : t.equals("bounce") ? 124 : 96, 2, t); } });
        test("voices", () -> { for (String v : new String[]{"high", "low", "robot", "echo", "phone", "hall"}) { Sounds.Pcm p = Sounds.get(new File(in, "tone.mp3"), v); near(p.frames, Sounds.get(new File(in, "tone.mp3")).frames, 0, v); int turns = 0; for (int i = 48000; i < 96000; i++) if (p.of.get(2 * i) < 0 && p.of.get(2 * i + 2) >= 0) turns++; say("     " + v + " " + turns); if (v.equals("high")) near(turns, 660, 25, v); if (v.equals("low")) near(turns, 317, 25, v); } });
        test("mp4", () -> { long t = System.nanoTime(); if (!Film.mp4(new Reel(film[0], home), new File(in, "out.mp4"), 360, 30, x -> {})) throw new AssertionError("no sound"); say("     " + (System.nanoTime() - t) / 1_000_000 + " ms for " + new Reel(film[0], home).seconds() + " s"); });
        test("ways", () -> {
            JSONObject d = new JSONObject(film[0].toString()); d.put("pages", new JSONArray().put(d.getJSONArray("pages").getJSONObject(2).put("seconds", .5))).put("sounds", new JSONArray());
            for (android.media.MediaCodecInfo e : Film.encoders("video/avc")) for (boolean chip : new boolean[]{true, false}) {
                String name = e.getName() + (chip ? " chip" : " hand"); File f = new File(in, chip ? "chip.mp4" : "hand.mp4"); Reel r = new Reel(d, home);
                Film.make(e, chip, r, f, 1080, 30, r.seconds(), null, x -> {}); float[] facts = Clip.facts(f); say("     " + name + " " + facts[0] + "x" + facts[1]); near(facts[2], .5, .05, "seconds");
            }
        });
        test("gif", () -> Film.gif(new Reel(film[0], home), new File(in, "out.gif"), 240, false, x -> {}));
        // The phone's own reader has to see the same pictures as ours.
        test("gifs", () -> {
            Gif g = new Gif(Files.readAllBytes(new File(in, "out.gif").toPath())); int[] px = g.frame(0);
            android.graphics.Bitmap b = android.graphics.BitmapFactory.decodeFile(new File(in, "out.gif").getPath()); near(b.getWidth(), g.w, 0, "width"); near(b.getHeight(), g.h, 0, "height");
            int bad = 0; for (int i = 0; i < px.length; i++) if (px[i] != b.getPixel(i % g.w, i / g.w)) bad++; near(bad, 0, 0, "other dots");
        });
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

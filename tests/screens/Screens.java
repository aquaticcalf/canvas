package dev.bloodnative.tour;

import android.app.Activity;
import android.graphics.*;
import android.os.Looper;
import android.os.SystemClock;
import android.widget.*;
import android.view.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.function.BooleanSupplier;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowLooper;

/** Runs the whole app, Blood core and models included, on this computer. Taps it by the names a screen reader hears. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, shadows = Disk.class, qualifiers = "w393dp-h852dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
public class Screens {
    static final File shots = new File(System.getProperty("shots"));
    ActivityController<MainActivity> controller;
    Activity app;
    ViewGroup root;
    File home;

    @Rule public org.junit.rules.TemporaryFolder card = new org.junit.rules.TemporaryFolder();

    @Before public void open() {
        Disk.allowed = false; Disk.shared = card.getRoot();
        if (Boolean.getBoolean("loud")) org.robolectric.shadows.ShadowLog.stream = System.out;
        controller = Robolectric.buildActivity(MainActivity.class).setup();
        app = controller.get();
        controller.windowFocusChanged(true);
        root = (ViewGroup) app.getWindow().getDecorView();
        home = new File(app.getFilesDir(), ".aquaticcalf/canvas");
        settle();
    }

    void settle() { settle(500); }

    /** Lets the screen clock run, and gives background work real time to finish. */
    void settle(int ms) {
        for (int t = 0; t < ms; t += 20) {
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(20));
            try { Thread.sleep(4); } catch (InterruptedException e) { throw new RuntimeException(e); }
        }
    }

    void until(String what, BooleanSupplier done) {
        long end = System.nanoTime() + 15_000_000_000L;
        while (!done.getAsBoolean()) {
            if (System.nanoTime() > end) { shot("stuck"); throw new AssertionError("Waited too long for " + what); }
            settle(60);
        }
    }

    View find(View v, String name) {
        if (v.getVisibility() != View.VISIBLE) return null;
        if (v.getContentDescription() != null && v.getContentDescription().toString().equals(name) && v.getWidth() > 0) return v;
        if (v instanceof ViewGroup) for (int i = ((ViewGroup) v).getChildCount() - 1; i >= 0; i--) { View got = find(((ViewGroup) v).getChildAt(i), name); if (got != null) return got; }
        return null;
    }
    boolean has(String name) { return find(root, name) != null; }

    float[] middle(String name) {
        View v = find(root, name);
        if (v == null) { shot("missing"); throw new AssertionError("Can't see " + name + " in " + names(root, new ArrayList<>())); }
        Rect seen = new Rect();
        if (!v.getGlobalVisibleRect(seen) || seen.width() < v.getWidth() || seen.height() < v.getHeight()) { v.requestRectangleOnScreen(new Rect(0, 0, v.getWidth(), v.getHeight()), true); settle(500); }
        int[] at = new int[2]; v.getLocationInWindow(at);
        return new float[]{at[0] + v.getWidth() / 2f, at[1] + v.getHeight() / 2f};
    }
    List<String> names(View v, List<String> out) {
        if (v.getContentDescription() != null) out.add(v.getContentDescription().toString());
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) names(((ViewGroup) v).getChildAt(i), out);
        return out;
    }

    long down;
    void touch(int action, float... xy) {
        long now = SystemClock.uptimeMillis();
        if (action == MotionEvent.ACTION_DOWN) down = now;
        int n = xy.length / 2;
        MotionEvent.PointerProperties[] p = new MotionEvent.PointerProperties[n]; MotionEvent.PointerCoords[] c = new MotionEvent.PointerCoords[n];
        for (int i = 0; i < n; i++) { p[i] = new MotionEvent.PointerProperties(); p[i].id = i; p[i].toolType = MotionEvent.TOOL_TYPE_FINGER; c[i] = new MotionEvent.PointerCoords(); c[i].x = xy[2 * i]; c[i].y = xy[2 * i + 1]; c[i].pressure = 1; c[i].size = 1; }
        MotionEvent e = MotionEvent.obtain(down, now, action, n, p, c, 0, 0, 1, 1, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0);
        root.dispatchTouchEvent(e); e.recycle();
    }
    void tap(float x, float y) { touch(MotionEvent.ACTION_DOWN, x, y); settle(40); touch(MotionEvent.ACTION_UP, x, y); settle(450); }
    void tap(String name) { float[] at = middle(name); tap(at[0], at[1]); }
    void drag(float x, float y, float x2, float y2) {
        touch(MotionEvent.ACTION_DOWN, x, y); settle(20);
        for (int i = 1; i <= 12; i++) { touch(MotionEvent.ACTION_MOVE, x + (x2 - x) * i / 12, y + (y2 - y) * i / 12); settle(20); }
        touch(MotionEvent.ACTION_UP, x2, y2); settle(450);
    }
    /** A place on the page, in the design's own units. */
    float[] on(float x, float y) {
        Stage s = Stage.live; int[] at = new int[2]; s.getLocationInWindow(at);
        float[] p = {s.panX + x * s.zoom, s.panY + y * s.zoom};
        return new float[]{at[0] + p[0], at[1] + p[1]};
    }
    void tapPage(float x, float y) { float[] p = on(x, y); tap(p[0], p[1]); }
    void dragPage(float x, float y, float x2, float y2) { float[] a = on(x, y), b = on(x2, y2); drag(a[0], a[1], b[0], b[1]); }

    Bitmap shot(String name) {
        // Pictures load when they are first drawn, and then fade in.
        Bitmap b = Bitmap.createBitmap(root.getWidth(), root.getHeight(), Bitmap.Config.ARGB_8888);
        for (int i = 0; i < 3; i++) { root.draw(new Canvas(b)); settle(400); }
        root.draw(new Canvas(b));
        shots.mkdirs();
        try (OutputStream out = new FileOutputStream(new File(shots, name + ".png"))) { b.compress(Bitmap.CompressFormat.PNG, 100, out); } catch (IOException e) { throw new UncheckedIOException(e); }
        return b;
    }

    /** Adds a photo the way the phone's picker would. */
    void add(File photo) {
        tap("Photos"); tap(has("Add from your phone") ? "Add from your phone" : "Choose a photo");
        android.net.Uri uri = android.net.Uri.parse("content://photos/" + photo.getName());
        try { Shadows.shadowOf(app.getContentResolver()).registerInputStreamSupplier(uri, () -> { try { return new FileInputStream(photo); } catch (IOException e) { throw new UncheckedIOException(e); } }); } catch (RuntimeException e) { throw e; }
        org.robolectric.shadows.ShadowActivity.IntentForResult asked = Shadows.shadowOf(app).getNextStartedActivityForResult();
        Shadows.shadowOf(app).receiveResult(asked.intent, Activity.RESULT_OK, new android.content.Intent().setData(uri));
        settle(300);
        until("the photo", () -> has("Lift") && Stage.live.one() != null);
        settle(400);
    }

    void begin() {
        until("home", () -> has("New Square post"));
        settle(200);
        tap("New Square post");
        until("the editor", () -> has("Elements"));
    }

    Doc.Layer layer(long id) { return Stage.live.doc.find(id); }
    int layers() { return Stage.live.doc.layers.size(); }
    static File photo(String name) { return new File(System.getProperty("photos"), name); }

    /** Tap a cup, lift it out, and the photo and the cup are two layers. */
    @Test public void lift() {
        begin(); add(photo("coffee.png")); shot("photo");
        tap("Lift"); until("the photo to be read", () -> has("Page 1") && Stage.live.magic.state.equals("ready")); shot("lift-ready");
        Doc.Layer l = layer(1);
        tapPage(l.x - l.w / 2 + l.w * .5f, l.y - l.h / 2 + l.h * .45f);
        until("a piece", () -> Stage.live.magic.state.equals("found")); settle(300); shot("lift-found");
        tap("Lift out"); until("two layers", () -> layers() == 2); settle(600); shot("lift-done");
        dragPage(layer(2).x, layer(2).y, layer(2).x + 120, layer(2).y - 330); shot("lift-moved");
        tap("Undo"); tap("Undo"); Assert.assertEquals(1, layers());
    }

    @Test public void cutout() {
        begin(); add(photo("chelsea.png"));
        tap("Cut out"); until("the cutout", () -> !layer(1).mask.isEmpty()); settle(500); shot("cutout");
        tap("Edges"); shot("edges"); tap("Done");
        tap("Filters"); settle(800); shot("filters"); tap("Ember"); settle(500); shot("ember"); tap("Done");
        tap("Adjust"); shot("adjust"); tap("Auto"); settle(900); shot("auto");
    }

    @Test public void heal() {
        begin(); add(photo("coffee.png")); tap("Erase"); shot("brush");
        Doc.Layer l = layer(1); String src = l.src;
        dragPage(l.x + l.w * .15f, l.y + l.h * .28f, l.x + l.w * .24f, l.y + l.h * .12f); 
        until("the healing", () -> !layer(1).src.equals(src)); settle(500); shot("healed");
    }

    static String read(File f) { try { return new String(Files.readAllBytes(f.toPath()), "UTF-8"); } catch (IOException e) { throw new UncheckedIOException(e); } }

    /** Everything is a plain file, it survives closing the app, and it moves to the shared folder once that is allowed. */
    @Test public void files() throws Exception {
        begin(); add(photo("chelsea.png"));
        tap("Done with this layer");
        File at = new File(home, "square-post"), design = new File(at, "design.json");
        until("the save", () -> design.exists() && read(design).contains("\"image\""));
        org.json.JSONObject o = new org.json.JSONObject(read(design));
        String src = o.getJSONArray("pages").getJSONObject(0).getJSONArray("layers").getJSONObject(0).getString("src");
        Assert.assertTrue(src, new File(at, src).length() > 1000);
        tap("Back to your designs"); until("the list", () -> has("Square post, design")); until("the picture", () -> new File(at, "thumb.webp").exists()); shot("home-designs");
        tap("Designs"); tap("More for Square post"); shot("menu"); tap("Make a copy"); until("the copy", () -> new File(home, "square-post-copy/design.json").exists());
        Disk.allowed = true;
        controller.pause().stop(); controller.restart().start().resume(); controller.windowFocusChanged(true);
        // Coming back is told to the app by its lifecycle, and the list is read again.
        File moved = new File(Disk.shared, ".aquaticcalf/canvas/square-post/design.json");
        until("the move", moved::exists);
        until("the card to go", () -> !has("Keep designs in your own folder"));
        Assert.assertFalse(design.exists());
        Assert.assertTrue(new File(moved.getParentFile(), src).exists());
        // A design someone else wrote, with almost nothing in it.
        File hand = new File(Disk.shared, ".aquaticcalf/canvas/by-hand/design.json"); hand.getParentFile().mkdirs();
        Files.write(hand.toPath(), "{\"name\":\"By hand\",\"width\":600,\"height\":600,\"pages\":[{\"layers\":[{\"id\":1,\"kind\":\"text\",\"text\":\"hi\",\"x\":300,\"y\":300}]}]}".getBytes("UTF-8"));
        controller.pause().stop(); controller.restart().start().resume(); controller.windowFocusChanged(true);
        until("the new one", () -> has("By hand, design")); tap("By hand, design"); until("the editor", () -> has("Elements"));
        Assert.assertEquals("hi", layer(1).text);
    }

    @Test public void touch() {
        begin(); tap("Draw"); 
        dragPage(200, 300, 800, 420); until("a line", () -> layers() == 1); dragPage(250, 700, 700, 500); until("two lines", () -> layers() == 2); shot("draw");
        tap("Rub out"); dragPage(500, 200, 500, 500); until("one less", () -> layers() == 1); tap("Done");
        tap("Elements"); tap("circle"); until("a circle", () -> layers() == 2);
        long id = Stage.live.doc.layers.get(1).id; float x = layer(id).x, y = layer(id).y, w = layer(id).w;
        dragPage(x, y, x + 200, y + 150); Assert.assertEquals(x + 200, layer(id).x, 25); Assert.assertEquals(y + 150, layer(id).y, 25);
        // Two fingers make it bigger and turn it.
        float[] a = on(layer(id).x - 60, layer(id).y), b = on(layer(id).x + 60, layer(id).y);
        touch(MotionEvent.ACTION_DOWN, a[0], a[1]); touch(MotionEvent.ACTION_POINTER_DOWN | 1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT, a[0], a[1], b[0], b[1]);
        for (int i = 1; i <= 10; i++) { touch(MotionEvent.ACTION_MOVE, a[0] - 6 * i, a[1] - 5 * i, b[0] + 6 * i, b[1] + 5 * i); settle(20); }
        shot("pinch");
        touch(MotionEvent.ACTION_POINTER_UP | 1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT, a[0] - 60, a[1] - 50, b[0] + 60, b[1] + 50); touch(MotionEvent.ACTION_UP, a[0] - 60, a[1] - 50); settle(400);
        Assert.assertTrue(layer(id).w + " > " + w, layer(id).w > w * 1.3f); Assert.assertTrue("" + layer(id).rot, layer(id).rot > 10);
        tap("Undo"); Assert.assertEquals(w, layer(id).w, .1f); tap("Undo"); Assert.assertEquals(x, layer(id).x, .1f);
    }

    @Test public void crop() {
        begin(); add(photo("coffee.png")); float w = layer(1).w;
        tap("Crop"); shot("crop"); tap("1:1"); shot("crop-square"); tap("Done"); until("the crop", () -> Math.abs(layer(1).w - layer(1).h) < 1); shot("cropped");
        Assert.assertTrue(layer(1).cropW < .8f);
        tap("Undo"); Assert.assertEquals(w, layer(1).w, 1);
    }

    @Test public void pages() {
        until("home", () -> has("Pitch slides template") || has("New Square post")); tap("Templates"); tap("Slides"); tap("Pitch slides template");
        until("the editor", () -> has("Elements")); shot("slides"); tap("Next page"); shot("slides-2"); tap("Pages"); settle(600); shot("pages");
        tap("Done"); tap("Background"); shot("background"); tap("Gradient"); tap("Gradient 1"); shot("background-fade"); tap("Your own"); shot("background-own"); tap("Done");
        tap("Resize"); shot("resize"); tap("Story, 1080 × 1920"); settle(500); shot("resized");
    }

    @Test @Config(qualifiers = "w393dp-h852dp-night-xxhdpi") public void night() {
        until("home", () -> has("New Square post")); shot("night-home"); tap("Slow Sunday template"); until("the editor", () -> has("Elements")); settle(300); shot("night-editor");
        tapPage(540, 140); shot("night-text"); tap("Style"); shot("night-style");
    }

    /** Every template on one big picture. */
    @Test public void looksheet() throws Exception {
        org.json.JSONArray all = new org.json.JSONArray(new String(Art.bytes("templates.json"), "UTF-8"));
        int across = 5, side = 440;
        Bitmap b = Bitmap.createBitmap(across * side, (all.length() + across - 1) / across * 600, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b); c.drawColor(0xff888888);
        for (int i = 0; i < all.length(); i++) {
            Bitmap t = Store.preview(Art.json("templates/" + all.getJSONObject(i).getString("id") + ".json"), 0, 580);
            float k = Math.min(420f / t.getWidth(), 580f / t.getHeight());
            Matrix m = new Matrix(); m.setScale(k, k); m.postTranslate(i % across * side + 10, i / across * 600 + 10);
            c.drawBitmap(t, m, new Paint(Paint.FILTER_BITMAP_FLAG));
        }
        shots.mkdirs();
        try (OutputStream out = new FileOutputStream(new File(shots, "looksheet.png"))) { b.compress(Bitmap.CompressFormat.PNG, 100, out); }
    }

    @Test public void looks() {
        until("home", () -> has("New Square post"));
        settle(1200);
        shot("home");
        tap("Create a design"); shot("sizes");
        tap("Close"); tap("Templates"); settle(1500); shot("templates");
        tap("Home"); tap("New Square post");
        until("the editor", () -> has("Elements"));
        shot("editor");
        tap("Elements"); shot("elements"); tap("heart"); shot("shape");
        tap("Color"); shot("color"); tap("Done"); tap("Done with this layer");
        tap("Text"); shot("text"); tap("Groovy style"); shot("write"); tap("Done"); shot("words");
        tap("Font"); shot("font"); tap("Done"); tap("Effects"); shot("effects"); tap("Done");
        tap("Layers"); shot("layers"); tap("Done");
        tap("Save or share"); shot("export");
    }
}

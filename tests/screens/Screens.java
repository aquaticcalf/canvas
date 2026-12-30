package dev.bloodnative.tour;

import android.app.Activity;
import android.graphics.*;
import android.os.Looper;
import android.text.Layout;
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
@Config(sdk = 35, shadows = {Disk.class, Bars.class}, qualifiers = "w393dp-h852dp-xxhdpi")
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
        // Robolectric looks up the buffer classes once, and only finds them from this thread.
        Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888).copyPixelsToBuffer(java.nio.ByteBuffer.allocate(4)); java.nio.ByteBuffer one = java.nio.ByteBuffer.allocateDirect(4); Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888).copyPixelsFromBuffer(one);
        Disk.allowed = false; Disk.shared = card.getRoot();
        if (Boolean.getBoolean("loud")) org.robolectric.shadows.ShadowLog.stream = System.out;
        controller = Robolectric.buildActivity(MainActivity.class).setup();
        app = controller.get();
        controller.windowFocusChanged(true);
        root = (ViewGroup) app.getWindow().getDecorView();
        bars(24, 24);
        home = new File(app.getFilesDir(), ".aquaticcalf/canvas");
        settle();
    }

    /** The status bar and the gesture bar of a real phone. */
    void bars(int top, int bottom) {
        float d = app.getResources().getDisplayMetrics().density;
        WindowInsets in = new WindowInsets.Builder().setInsets(WindowInsets.Type.statusBars(), Insets.of(0, Math.round(top * d), 0, 0)).setInsets(WindowInsets.Type.navigationBars(), Insets.of(0, 0, 0, Math.round(bottom * d))).build();
        Bars.now = in; root.dispatchApplyWindowInsets(in);
    }

    // ---- what must always hold on a screen

    static String called(View v) { return v.getContentDescription() != null ? v.getContentDescription().toString() : v instanceof TextView ? ((TextView) v).getText().toString() : v.getClass().getSimpleName(); }
    static Rect box(View v) { int[] at = new int[2]; v.getLocationInWindow(at); return new Rect(at[0], at[1], at[0] + v.getWidth(), at[1] + v.getHeight()); }
    static boolean scroller(View v) { return v instanceof ScrollView || v instanceof HorizontalScrollView; }

    /** Text that is cut off, things past the edge of the screen, and scrolls that cannot reach their own end. */
    void audit(String where, View v, Rect room, boolean slides, List<String> wrong) {
        if (v.getVisibility() != View.VISIBLE || v.getWidth() == 0 || v.getHeight() == 0) return;
        Rect at = box(v);
        if (v instanceof TextView && !(v instanceof EditText)) {
            TextView t = (TextView) v; Layout l = t.getLayout();
            if (l != null && t.length() > 0) {
                if (l.getHeight() > t.getHeight() + 3) wrong.add(where + ": \"" + t.getText() + "\" is cut off");
                if (l.getLineCount() > 0 && l.getEllipsisCount(l.getLineCount() - 1) > 0) wrong.add(where + ": \"" + t.getText() + "\" does not fit");
            }
        }
        if (!slides && v.getBackground() == null && !(v instanceof Stage) && v.getContentDescription() != null && (at.left < room.left - 2 || at.right > room.right + 2 || at.bottom > room.bottom + 2)) wrong.add(where + ": " + called(v) + " leaves the screen " + at + " in " + room);
        if (scroller(v)) {
            View in = ((ViewGroup) v).getChildAt(0);
            if (in != null) { ViewGroup.LayoutParams p = in.getLayoutParams(); if (Math.abs(in.getHeight() - p.height) > 2 || Math.abs(in.getWidth() - p.width) > 2) wrong.add(where + ": scroll content is " + in.getWidth() + "x" + in.getHeight() + " and should be " + p.width + "x" + p.height); }
            slides = true;
        }
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) audit(where, ((ViewGroup) v).getChildAt(i), room, slides, wrong);
    }

    void scrollers(View v, List<ViewGroup> out) {
        if (v.getVisibility() != View.VISIBLE) return;
        if (scroller(v) && v.getWidth() > 0) out.add((ViewGroup) v);
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) scrollers(((ViewGroup) v).getChildAt(i), out);
    }

    /** Drags every scroll with a finger and checks that nothing outside of it changes, and that its end can be reached. */
    void slide(String where, List<String> wrong) {
        for (int i = 0; i < 12 && !still(); i++) settle(300);
        if (shotsOn) shot(where.replace(' ', '-'));
        audit(where, root, new Rect(0, 0, root.getWidth(), root.getHeight()), false, wrong);
        List<ViewGroup> all = new ArrayList<>(); scrollers(root, all);
        int n = 0;
        for (ViewGroup v : all) {
            n++;
            boolean across = v instanceof HorizontalScrollView; View in = v.getChildAt(0);
            int most = in == null ? 0 : across ? in.getWidth() - v.getWidth() : in.getHeight() - v.getHeight();
            Rect at = box(v), seen = new Rect();
            if (most < 8 || !v.getGlobalVisibleRect(seen) || seen.height() < 60 || !v.isAttachedToWindow()) continue;
            Bitmap before = picture();
            v.scrollBy(across ? most / 2 : 0, across ? 0 : most / 2); settle(260);
            Bitmap after = picture();
            int hit = outside(before, after, at);
            // A page that plays once, as new captions do, changes the screen too. What really leaks does it again once that is over.
            if (hit > 40) { save("before-" + where.replace(' ', '-') + "-" + n, before); v.scrollBy(across ? -most / 2 : 0, across ? 0 : -most / 2); settle(4000); before = picture(); v.scrollBy(across ? most / 2 : 0, across ? 0 : most / 2); settle(260); after = picture(); hit = outside(before, after, at); }
            if (hit > 40) { wrong.add(where + ": scroll " + n + " paints outside of itself, " + hit + " spots"); save("broken-" + where.replace(' ', '-') + "-" + n, after); }
            v.scrollTo(across ? 1 << 20 : 0, across ? 0 : 1 << 20); settle(500);
            v.scrollTo(across ? 1 << 20 : 0, across ? 0 : 1 << 20); settle(300);
            audit(where + " at the end", root, new Rect(0, 0, root.getWidth(), root.getHeight()), false, wrong);
            if (!across && shotsOn) shot(where.replace(' ', '-') + "-end");
            v.scrollTo(0, 0); settle(200);
        }
    }
    /** Whether every picture has arrived. */
    boolean still() { Bitmap a = picture(); settle(200); return outside(a, picture(), new Rect()) == 0; }
    boolean shotsOn = true;
    Bitmap picture() { Bitmap b = Bitmap.createBitmap(root.getWidth(), root.getHeight(), Bitmap.Config.ARGB_8888); root.draw(new Canvas(b)); settle(260); root.draw(new Canvas(b)); return b; }
    static int outside(Bitmap a, Bitmap b, Rect in) {
        int n = 0; for (int y = 0; y < a.getHeight(); y += 6) for (int x = 0; x < a.getWidth(); x += 6) if (!(x >= in.left - 3 && x < in.right + 3 && y >= in.top - 3 && y < in.bottom + 3)) {
            int p = a.getPixel(x, y), q = b.getPixel(x, y); if (Math.abs((p >> 16 & 255) - (q >> 16 & 255)) + Math.abs((p >> 8 & 255) - (q >> 8 & 255)) + Math.abs((p & 255) - (q & 255)) > 60) n++; }
        return n;
    }
    void save(String name, Bitmap b) { shots.mkdirs(); try (OutputStream out = new FileOutputStream(new File(shots, name + ".png"))) { b.compress(Bitmap.CompressFormat.PNG, 100, out); } catch (IOException e) { throw new UncheckedIOException(e); } }
    static void none(List<String> wrong) { if (!wrong.isEmpty()) throw new AssertionError(wrong.size() + " wrong\n" + String.join("\n", new LinkedHashSet<>(wrong))); }

    /** The pages outside of the editor. */
    void outsidePages(String size) {
        List<String> wrong = new ArrayList<>();
        until("home", () -> has("New Square post")); settle(500);
        slide(size + " home", wrong); tap("Create a design"); slide(size + " sizes", wrong); tap("Close");
        tap("Templates"); slide(size + " templates", wrong); tap("Designs"); slide(size + " designs", wrong);
        tap("Uploads"); slide(size + " uploads", wrong); tap("New folder"); slide(size + " name", wrong); tap("Cancel"); tap("Back to your designs");
        tap("Brand"); slide(size + " brand", wrong); tap("Add a color"); slide(size + " mix", wrong); tap("Save"); Assert.assertTrue(has("Change #0B4DDB")); tap("Back to your designs");
        tap("Search"); slide(size + " search", wrong); tap("Home"); tap("Settings"); slide(size + " settings", wrong); tap("Back to Home");
        none(wrong);
    }
    /** Every panel, for each kind of layer. */
    void panels(String size, String kind, String... names) {
        List<String> wrong = new ArrayList<>();
        begin();
        if (kind.equals("text")) { tap("Text"); tap("Add a big title"); settle(300); if (has("Done")) tap("Done"); }
        if (kind.equals("photo")) add(photo("chelsea.png"));
        if (kind.equals("shape")) { tap("Elements"); tap("circle"); settle(300); }
        slide(size + " " + kind, wrong);
        for (String n : names) { tap(n); settle(300); slide(size + " " + n, wrong); tap("Done"); settle(200); }
        none(wrong);
    }
    static final String[] PAGE = {"Elements", "Text", "Uploads", "Draw", "Timeline", "Music", "Background", "Pages", "Resize", "Layers"}, TEXT = {"Font", "Color", "Style", "Effects", "Shadow", "Opacity", "Position"},
        PHOTO = {"Filters", "Adjust", "Crop", "Edges", "Magic eraser", "Brush", "Animate", "Shadow", "Opacity", "Position", "More"}, SHAPE = {"Color", "Border", "Shadow", "Opacity", "Position", "Save or share"};
    @Test public void bigOutside() { outsidePages("big"); }
    @Test public void bigPage() { panels("big", "empty", PAGE); }
    @Test public void bigText() { panels("big", "text", TEXT); }
    @Test public void bigPhoto() { panels("big", "photo", PHOTO); }
    @Test public void bigShape() { panels("big", "shape", SHAPE); }
    /** A page is where it was left when you come back to it, and a tap on something that scrolls still counts. */
    @Test @Config(qualifiers = SMALL) public void comesBack() {
        until("home", () -> has("New Square post"));
        ViewGroup v = first(ScrollView.class); v.scrollTo(0, 200); settle(300); int at = v.getScrollY();
        if (at < 100) throw new AssertionError("Home didn't scroll");
        tap("Templates"); tap("Home"); settle(300);
        if (Math.abs(first(ScrollView.class).getScrollY() - at) > 3) throw new AssertionError("Home came back at " + first(ScrollView.class).getScrollY() + ", not " + at);
        first(ScrollView.class).scrollTo(0, 1 << 20); settle(300);
        tap("Slow Sunday template"); until("the editor", () -> has("Elements"));
    }
    /** Draws the page the way a phone's screen does, from recordings, rather than straight into a picture. */
    Bitmap likeAPhone(View s) {
        int w = s.getWidth(), h = s.getHeight();
        android.graphics.RenderNode screen = new android.graphics.RenderNode("screen"); screen.setPosition(0, 0, w, h);
        s.draw(screen.beginRecording()); screen.endRecording();
        try (android.media.ImageReader reader = android.media.ImageReader.newInstance(w, h, android.graphics.PixelFormat.RGBA_8888, 1)) {
            android.graphics.HardwareRenderer r = new android.graphics.HardwareRenderer();
            r.setSurface(reader.getSurface()); r.setContentRoot(screen); r.createRenderRequest().setWaitForPresent(true).syncAndDraw();
            android.media.Image image = reader.acquireNextImage(); android.media.Image.Plane plane = image.getPlanes()[0];
            Bitmap wide = Bitmap.createBitmap(plane.getRowStride() / 4, h, Bitmap.Config.ARGB_8888); wide.copyPixelsFromBuffer(plane.getBuffer());
            image.close(); r.destroy();
            return Bitmap.createBitmap(wide, 0, 0, w, h);
        }
    }
    /** Every row of text and every kind of layer looks the same on a phone's screen as in a saved picture. */
    @Test public void phone() throws Exception {
        begin(); Stage s = Stage.live; List<String> wrong = new ArrayList<>();
        String[] looks = {"", "\"effect\":\"neon\",", "\"effect\":\"marker\",", "\"rot\":30,", "\"opacity\":0.5,", "\"curve\":0.4,", "\"shadow\":true,"};
        String[] texts = {"One row", "Two\\nrows", "Now\\nthere are\\nfour whole\\nrows"};
        for (String look : looks) for (String text : texts) {
            s.show(new org.json.JSONObject("{\"id\":1,\"color\":4294967295,\"layers\":[{\"id\":5,\"kind\":\"text\"," + look + "\"text\":\"" + text + "\",\"x\":540,\"y\":540,\"w\":800,\"h\":300,\"size\":120,\"font\":\"gabarito\",\"color\":4278917920}]}"), 1080, 1080, true);
            settle(100);
            Bitmap plain = Bitmap.createBitmap(s.getWidth(), s.getHeight(), Bitmap.Config.ARGB_8888); s.draw(new Canvas(plain));
            Bitmap phone = likeAPhone(s); long off = 0, ink = 0; int[] a = new int[plain.getWidth()], b = new int[a.length];
            for (int y = 0; y < plain.getHeight(); y += 2) {
                plain.getPixels(a, 0, a.length, 0, y, a.length, 1); phone.getPixels(b, 0, b.length, 0, y, b.length, 1);
                for (int x = 0; x < a.length; x += 2) { int g = a[x] >> 8 & 255, k = b[x] >> 8 & 255; if (g < 200) ink++; if (Math.abs(g - k) > 60) off++; }
            }
            if (ink < 200 || off > ink / 12) { wrong.add(look + text + ": " + off + " of " + ink); if (wrong.size() == 1) try (FileOutputStream out = new FileOutputStream(System.getProperty("shots", "/tmp") + "/phone-wrong.png")) { phone.compress(Bitmap.CompressFormat.PNG, 100, out); } }
        }
        none(wrong);
    }
    /** The glass is drawn by the graphics chip on a phone. What is behind it has to shine through, blurred, and stay in step with a scroll. */
    @Test public void glass() {
        until("home", () -> has("New Square post")); tap("Templates"); settle(1500); first(ScrollView.class).scrollTo(0, 700); for (int i = 0; i < 20 && !still(); i++) settle(300);
        Bitmap one = likeAPhone(root); save("glass", one); first(ScrollView.class).scrollTo(0, 1100); for (int i = 0; i < 20 && !still(); i++) settle(300); Bitmap two = likeAPhone(root); save("glass-later", two);
        Rect bar = box(find(root, "Home")); int hue = 0, moved = 0; float[] hsv = new float[3];
        for (int x = bar.left; x < bar.right; x += 4) { int y = bar.top + 12, p = one.getPixel(x, y), q = two.getPixel(x, y); Color.colorToHSV(p, hsv); if (hsv[1] > .03f) hue++; if (Math.abs((p & 255) - (q & 255)) > 4) moved++; }
        Assert.assertTrue("Nothing shines through: " + hue, hue > 5); Assert.assertTrue("It stands still", moved > 5);
    }
    /** Tools roll by inside of a pill. Nothing of them may show past its round ends, and they fade before they get there. */
    void pills(String size) {
        List<String> wrong = new ArrayList<>(); begin(); round(size + " page", wrong); add(photo("chelsea.png")); settle(400); round(size + " photo", wrong); tap("Position"); settle(600); round(size + " position", wrong); none(wrong);
    }
    void round(String where, List<String> wrong) {
        List<ViewGroup> all = new ArrayList<>(); scrollers(root, all); int seen = 0;
        for (ViewGroup v : all) {
            View pill = (View) v.getParent(); if (!(v instanceof HorizontalScrollView) || !pill.getClipToOutline()) continue; seen++;
            Rect at = box(pill); int r = at.height() / 2, most = v.getChildAt(0).getWidth() - v.getWidth(); Bitmap first = null;
            for (int k = 0; k <= 6; k++) {
                v.scrollTo(most * k / 6, 0); settle(200); Bitmap now = likeAPhone(root); if (first == null) { first = now; continue; } if (k == 3) save("pill-" + where.replace(' ', '-'), now);
                int out = 0; for (int y = at.top; y < at.bottom; y++) for (int x = 0; x < r; x++) for (int px : new int[]{at.left + x, at.right - 1 - x}) {
                    double dx = r - x, dy = y - at.exactCenterY(); if (Math.hypot(dx, dy) < r - 3) continue;
                    if (Math.abs(Color.green(first.getPixel(px, y)) - Color.green(now.getPixel(px, y))) > 24) out++; }
                if (out > 0) wrong.add(where + ": " + out + " spots outside of the pill");
            }
        }
        if (seen == 0) wrong.add(where + ": no pill");
    }
    /** Takes a color from the screen, here from the blue button that shares, for the page. Back takes none. */
    void dropper(String size) {
        begin(); tap("Background"); tap("Pick a color from the screen"); until("the dropper", () -> Dropper.live != null); settle(200); shot(size + "-dropper");
        root.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK)); root.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK)); settle(300);
        if (Dropper.live != null || !has("Pick a color from the screen")) throw new AssertionError("Back didn't close only the dropper");
        tap("Pick a color from the screen"); until("the dropper", () -> Dropper.live != null); settle(200);
        float[] at = middle("Save or share"); at[0] -= 13 * root.getResources().getDisplayMetrics().density; int want = Dropper.live.at(at[0], at[1]); if (Color.blue(want) < 150 || Color.red(want) > 60) throw new AssertionError("Not on the blue button: " + Integer.toHexString(want));
        touch(MotionEvent.ACTION_DOWN, 300, 900); settle(40); touch(MotionEvent.ACTION_MOVE, at[0], at[1]); settle(40); shot(size + "-dropper-on"); touch(MotionEvent.ACTION_UP, at[0], at[1]); settle(500);
        if (Dropper.live != null) throw new AssertionError("The dropper is still there"); shot(size + "-dropper-done");
        if (((int) Store.doc.optJSONArray("pages").optJSONObject(0).optLong("color") | 0xff000000) != want) throw new AssertionError("The page isn't " + Integer.toHexString(want));
    }
    @Test public void bigDropper() { dropper("big"); }
    @Test @Config(qualifiers = SMALL, fontScale = 1.3f) public void hugeDropper() { dropper("huge"); }
    @Test public void bigPills() { pills("big"); }
    @Test @Config(qualifiers = SMALL, fontScale = 1.3f) public void hugePills() { pills("huge"); }
    /** Out of sight, Android throws away what was recorded for the screen. The page must be drawn again, not left white. */
    @Test public void recents() {
        begin(); add(photo("chelsea.png")); settle(400);
        Stage s = Stage.live; List<Object> kept = new ArrayList<>();
        android.graphics.RenderNode screen = new android.graphics.RenderNode("screen"); screen.setPosition(0, 0, s.getWidth(), s.getHeight());
        for (int pass = 0; pass < 3; pass++) {
            s.draw(screen.beginRecording()); screen.endRecording();
            kept.clear(); kept.add(s.back); for (Doc.Layer l : s.doc.layers) kept.add(l.node);
            Assert.assertEquals(2, kept.size());
            for (Object n : kept) Assert.assertTrue("Nothing was drawn, time " + pass, ((android.graphics.RenderNode) n).hasDisplayList());
            controller.pause().stop();
            for (Object n : kept) ((android.graphics.RenderNode) n).discardDisplayList();
            controller.restart().start().resume(); controller.windowFocusChanged(true); settle(300);
            Assert.assertSame("The page was replaced", s, Stage.live); Assert.assertTrue(has("Back to your designs"));
        }
    }
    /** Closes the popup that asks for file access, which comes up on the first way home. */
    void later() { settle(500); if (has("Not now")) { tap("Not now"); settle(300); } }
    /** The popup comes once, after the first design, and Settings has the same question. */
    void offer(String size) {
        List<String> wrong = new ArrayList<>();
        begin(); Assert.assertFalse(has("Not now")); tap("Back to your designs"); until("the popup", () -> has("Not now")); settle(500);
        slide(size + " offer", wrong); tap("Not now"); settle(300); shot(size + "-home-after");
        tap("New Square post"); until("the editor", () -> has("Elements")); tap("Back to your designs"); settle(700); Assert.assertFalse("It asked again", has("Not now"));
        tap("Settings"); slide(size + " settings", wrong); tap("Turn on file access");
        android.content.Intent went = Shadows.shadowOf(controller.get()).getNextStartedActivity();
        Assert.assertEquals("android.settings.MANAGE_APP_ALL_FILES_ACCESS_PERMISSION", went.getAction());
        none(wrong);
    }
    @Test public void bigOffer() { offer("big"); }
    @Test @Config(qualifiers = SMALL, fontScale = 1.3f) public void hugeOffer() { offer("huge"); }
    @Test @Config(qualifiers = "w393dp-h852dp-night-xxhdpi") public void nightOffer() { offer("night"); }
    /** Two designs of one name are thrown away. One comes back, one goes for good, and an old one leaves by itself. */
    void trash(String size) throws Exception {
        List<String> wrong = new ArrayList<>(); File bin = new File(home, ".trash");
        for (int i = 0; i < 2; i++) {
            until("home", () -> has("New Square post")); begin(); tap("Text"); tap("Add a big title"); settle(300); if (has("Done")) tap("Done");
            tap("Back to your designs"); later(); until("the card", () -> has("Square post, design")); tap("Designs");
            tap("More for Square post"); shot(size + "-menu"); tap("Move to trash"); until("the card to go", () -> !has("Square post, design")); tap("Home");
        }
        Assert.assertTrue(new File(bin, "square-post/design.json").exists() && new File(bin, "square-post-2/design.json").exists());
        File old = new File(bin, "old"); old.mkdirs();
        Files.write(new File(old, "design.json").toPath(), "{\"name\":\"Old\",\"pages\":[]}".getBytes()); Files.write(new File(old, ".trashed").toPath(), String.valueOf(System.currentTimeMillis() - 31 * 86400000L).getBytes());
        tap("Designs");
        tap("Trash"); until("the trash", () -> has("Square post, 30 days left")); Assert.assertFalse("The old one stayed", old.exists());
        slide(size + " trash", wrong);
        tap("Square post, 30 days left"); slide(size + " bin", wrong); tap("Restore"); until("it to be back", () -> new File(home, "square-post/design.json").exists() || new File(home, "square-post-2/design.json").exists());
        settle(400); tap("Empty trash"); slide(size + " sure", wrong); tap("Cancel");
        Assert.assertEquals(1, bin.list().length);
        tap("Empty trash"); tap("Delete"); until("the trash to be empty", () -> bin.list().length == 0); settle(500); shot(size + "-empty");
        tap("Back to your designs"); until("the restored one", () -> has("Square post, design"));
        none(wrong);
    }
    @Test public void bigTrash() throws Exception { trash("big"); }
    @Test @Config(qualifiers = SMALL, fontScale = 1.3f) public void hugeTrash() throws Exception { trash("huge"); }
    @Test @Config(qualifiers = "w393dp-h852dp-night-xxhdpi") public void nightTrash() throws Exception { trash("night"); }
    /** What is saved is a real file of the right kind and size. PDF is missing: Robolectric has no PdfDocument, so check that one on a phone. */
    @Test public void exports() throws Exception {
        org.robolectric.Robolectric.setupContentProvider(Gallery.class, "media");
        begin(); add(photo("coffee.png")); tap("Done with this layer");
        for (String kind : new String[]{"PNG", "JPG", "WebP"}) {
            tap("Save or share"); tap(kind); int before = Gallery.files.size(); tap("Save");
            until(kind, () -> Gallery.files.size() > before && Gallery.files.get(before).length() > 1000 && !has("Saving the file")); settle(600);
            File f = Gallery.files.get(before); byte[] b = Files.readAllBytes(f.toPath());
            String head = new String(b, 0, 12, java.nio.charset.StandardCharsets.ISO_8859_1);
            Assert.assertTrue(kind + " starts with " + head, kind.equals("PNG") ? head.startsWith("\u0089PNG") : kind.equals("JPG") ? head.startsWith("\u00ff\u00d8") : head.endsWith("WEBP"));
            Bitmap p = BitmapFactory.decodeFile(f.getPath());
            Assert.assertEquals(1080, p.getWidth()); Assert.assertEquals(1080, p.getHeight());
            Assert.assertTrue("The photo is missing", Color.luminance(p.getPixel(540, 700)) < .8f && Color.luminance(p.getPixel(5, 5)) > .95f);
        }
        System.out.println("saved " + Gallery.saved.keySet());
    }
    ViewGroup first(Class<?> kind) { List<ViewGroup> all = new ArrayList<>(); scrollers(root, all); for (ViewGroup g : all) if (kind.isInstance(g)) return g; throw new AssertionError("Nothing scrolls"); }
    /** The largest text a phone offers, on a small phone. */
    @Test @Config(qualifiers = SMALL, fontScale = 1.3f) public void hugeOutside() { outsidePages("huge"); }
    @Test @Config(qualifiers = SMALL, fontScale = 1.3f) public void hugePage() { panels("huge", "empty", PAGE); }
    @Test @Config(qualifiers = SMALL, fontScale = 1.3f) public void hugeText() { panels("huge", "text", TEXT); }
    @Test @Config(qualifiers = SMALL, fontScale = 1.3f) public void hugePhoto() { panels("huge", "photo", PHOTO); }
    @Test @Config(qualifiers = SMALL, fontScale = 1.3f) public void hugeShape() { panels("huge", "shape", SHAPE); }
    static final String SMALL = "w360dp-h640dp-xhdpi", WIDE = "w800dp-h1100dp-xhdpi";
    @Test @Config(qualifiers = SMALL) public void smallOutside() { outsidePages("small"); }
    @Test @Config(qualifiers = SMALL) public void smallPage() { panels("small", "empty", PAGE); }
    @Test @Config(qualifiers = SMALL) public void smallText() { panels("small", "text", TEXT); }
    @Test @Config(qualifiers = SMALL) public void smallPhoto() { panels("small", "photo", PHOTO); }
    @Test @Config(qualifiers = SMALL) public void smallShape() { panels("small", "shape", SHAPE); }
    @Test @Config(qualifiers = WIDE) public void wideOutside() { outsidePages("wide"); }
    @Test @Config(qualifiers = WIDE) public void widePage() { panels("wide", "empty", PAGE); }

    void settle() { settle(500); }

    /** Lets the screen clock run, and gives background work real time to finish. */
    void settle(int ms) {
        for (int t = 0; t < ms; t += 20) {
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(20));
            try { Thread.sleep(4); } catch (InterruptedException e) { throw new RuntimeException(e); }
        }
    }

    void until(String what, BooleanSupplier done) { until(what, 15, done); }

    /** The eraser's model alone takes ten seconds to open and run on a busy computer, so those tests wait longer. */
    void until(String what, int seconds, BooleanSupplier done) {
        long end = System.nanoTime() + seconds * 1_000_000_000L;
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
        tap("Uploads"); tap(has("Add from your phone") ? "Add from your phone" : "Choose from your phone");
        android.net.Uri uri = android.net.Uri.parse("content://photos/" + photo.getName());
        try { Shadows.shadowOf(app.getContentResolver()).registerInputStreamSupplier(uri, () -> { try { return new FileInputStream(photo); } catch (IOException e) { throw new UncheckedIOException(e); } }); } catch (RuntimeException e) { throw e; }
        org.robolectric.shadows.ShadowActivity.IntentForResult asked = Shadows.shadowOf(app).getNextStartedActivityForResult();
        Shadows.shadowOf(app).receiveResult(asked.intent, Activity.RESULT_OK, new android.content.Intent().setData(uri));
        settle(300);
        until("the photo", () -> has("Magic") && Stage.live.one() != null);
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
        tap("Lift out"); until("two layers", 60, () -> layers() == 2); settle(600); shot("lift-done");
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

    /** The view whose name starts like this. A slider tells its value after its name. */
    View like(View v, String start) {
        if (v.getContentDescription() != null && v.getContentDescription().toString().startsWith(start) && v.getWidth() > 0) return v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) { View got = like(((ViewGroup) v).getChildAt(i), start); if (got != null) return got; }
        return null;
    }
    void slideTo(String name, float part) { Rect r = box(like(root, name)); drag(r.left + 24, r.bottom - 40, r.left + r.width() * part, r.bottom - 40); }

    /** A white edge around a cutout hugs it at every width, and one around a whole photo frames it. */
    @Test public void outline() {
        begin(); tap("Background"); tap("#3F51D1"); tap("Done"); add(photo("chelsea.png"));
        tap("Edges"); slideTo("Outline", .3f); Assert.assertTrue(layer(1).outlineW > 8); settle(500); shot("outline-photo"); tap("Undo"); tap("Done");
        tap("Cut out"); until("the cutout", () -> !layer(1).mask.isEmpty()); settle(500);
        tap("Edges");
        for (float part : new float[]{.1f, .35f, 1f}) { slideTo("Sticker outline", part); settle(900); shot("outline-" + Math.round(part * 100)); }
        tap("Undo"); tap("Done"); tap("Crop"); Doc.Layer l = layer(1); dragPage(l.x + l.w / 2, l.y + l.h / 2, l.x + l.w * .2f, l.y + l.h * .2f); tap("Done cropping"); settle(900); shot("outline-crop");
    }

    /** Taps a cup away. */
    @Test public void wipe() {
        begin(); add(photo("coffee.png")); String src = layer(1).src;
        tap("Magic eraser"); until("the photo to be read", () -> Stage.live.magic.state.equals("ready")); shot("wipe-ready");
        Doc.Layer l = layer(1); tapPage(l.x - l.w / 2 + l.w * .5f, l.y - l.h / 2 + l.h * .45f);
        until("a piece", () -> Stage.live.magic.state.equals("found")); settle(300); tap("Whole"); settle(300); shot("wipe-found");
        tap("Erase"); until("the healing", 60, () -> !layer(1).src.equals(src)); settle(900); shot("wipe-done"); Assert.assertEquals(1, layers());
        until("the next thing to erase", () -> Stage.live.magic.state.equals("ready"));
    }

    /** Panels for what moves: transitions, paths, frames, green screens and doodles. */
    @Test public void moves() throws Exception { moves("moves"); }
    @Test @Config(qualifiers = SMALL, fontScale = 1.3f) public void hugeMoves() throws Exception { moves("huge-moves"); }
    void moves(String size) throws Exception {
        List<String> wrong = new ArrayList<>(); float dp = app.getResources().getDisplayMetrics().density;
        begin(); add(photo("chelsea.png"));
        tap("Edges"); tap("Photo frames"); slide(size + " frames", wrong); tap("Polaroid"); settle(500); Assert.assertEquals("polaroid", layer(1).border); shot(size + "-polaroid"); tap("Done");
        tap("Green screen"); slide(size + " key", wrong); tap("Hide one color"); until("the color", () -> layer(1).keyColor != 0); settle(500); slide(size + " key on", wrong); tap("Undo"); tap("Done");
        tap("Animate"); tap("Path"); slide(size + " path", wrong); tap("Slowly closer"); settle(2500); Assert.assertEquals(2, layer(1).keys.length); shot(size + "-path"); tap("Keeps moving"); slide(size + " sways", wrong); tap("Done"); tap("Done with this layer");
        tap("Elements"); tap("Doodles"); settle(600); slide(size + " doodles", wrong); tap("sun doodle"); settle(2200); Assert.assertEquals("draw", layer(2).enter); shot(size + "-doodle"); tap("Done with this layer");
        if (has("Pause")) tap("Pause"); tap("Add a page"); settle(300); tap("Timeline"); settle(500); slide(size + " film", wrong);
        Rect r = box(find(root, "Timeline")); double end = Player.reel().starts[1]; shot(size + "-film");
        tap(r.exactCenterX(), r.top + (24 + 26) * dp);
        slide(size + " turns", wrong); tap("Circle"); settle(2500); Assert.assertEquals("circle", Player.reel().turns[1]); shot(size + "-turn");
        none(wrong);
    }
    /** What the bigger models do with photos. Each part runs a real model. */
    @Test public void deep() throws Exception { deep("deep"); }
    @Test @Config(qualifiers = SMALL, fontScale = 1.3f) public void hugeDeep() throws Exception { deep("huge-deep"); }
    void deep(String size) throws Exception {
        List<String> wrong = new ArrayList<>(); begin(); add(photo("chelsea.png")); slide(size + " tools", wrong);
        tap("Depth"); tap("Blur the background"); until("the depth", () -> !layer(1).depth.isEmpty() && layer(1).soft > 0); settle(1500); slide(size + " blur", wrong); shot(size + "-blur");
        tap("Move in 3D"); settle(1000); Assert.assertEquals("deep", layer(1).sway); shot(size + "-3d"); settle(1600); shot(size + "-3d-later"); if (has("Done")) tap("Done");
        none(wrong);
    }
    /** Every kind of magic for photos, once each, on a real photo. */
    @Test public void spells() throws Exception { spells("spells"); }
    @Test @Config(qualifiers = SMALL, fontScale = 1.3f) public void hugeSpells() throws Exception { spells("huge-spells"); }
    void spells(String size) throws Exception {
        List<String> wrong = new ArrayList<>(); begin(); add(photo("chelsea.png")); tap("Magic"); slide(size + " magic", wrong); boolean all = size.equals("spells");
        cast("Drag the sun", "sun"); settle(1500); slide(size + " sun", wrong); shot(size + "-sun");
        Doc.Layer l = layer(1); float x = l.x - l.w / 2, y = l.y - l.h / 2; dragPage(x + l.w * .76f, y + l.h * .24f, x + l.w * .2f, y + l.h * .3f); Assert.assertEquals(.2f, layer(1).spell("sun").on[0], .03f); settle(1500); shot(size + "-sun-left"); tap("Take it off"); Assert.assertEquals(0, layer(1).spells.length);
        cast("Hide private", "hide"); settle(800); slide(size + " hide", wrong); dragPage(x + l.w * .3f, y + l.h * .3f, x + l.w * .6f, y + l.h * .55f); settle(1200); Assert.assertTrue(layer(1).spell("hide").on.length >= 5); shot(size + "-hide"); tap("Take it off");
        if (all) {
            cast("Pixel stretch", "stretch"); settle(1500); shot("spells-stretch"); tap("Take it off");
            cast("Tiny world", "tiny"); settle(1500); shot("spells-tiny"); tap("Take it off");
            cast("Color pop", "pop"); settle(1500); shot("spells-pop"); tap("Take it off");
            cast("Reshape", "reshape"); dragPage(x + l.w * .45f, y + l.h * .5f, x + l.w * .45f, y + l.h * .32f); settle(600); Assert.assertEquals(4, layer(1).spell("reshape").on.length); shot("spells-reshape"); tap("Take it off");
            cast("Living photo", "living"); dragPage(x + l.w * .15f, y + l.h * .7f, x + l.w * .5f, y + l.h * .75f); settle(900); shot("spells-living"); settle(2500); tap("Take it off");
            cast("Weather", "weather"); settle(2600); shot("spells-rain"); tap("Snow"); settle(1200); shot("spells-snow"); tap("Fog"); settle(1200); shot("spells-fog"); tap("Petals"); settle(1200); shot("spells-petals"); tap("Embers"); settle(1200); shot("spells-embers"); settle(1500); tap("Take it off");
            cast("Turn in 3D", "turn"); settle(600); shot("spells-turn"); tap("Take it off");
            cast("Shiny", "foil"); settle(600); shot("spells-foil"); tap("Take it off");
        }
        none(wrong);
    }
    /** Skies and looks need more than a cat. */
    @Test public void skies() throws Exception {
        begin(); add(photo("home.jpg")); tap("Magic"); cast("New sky", "sky"); for (String n : new String[]{"Sunset", "Blue", "Golden hour", "Candy", "Storm", "Stars", "Northern lights"}) { tap(n); settle(1500); shot("skies-" + n.split(" ")[0]); } tap("Take it off");
        cast("Living photo", "living"); tap("Take it off"); cast("Weather", "weather"); tap("Snow"); settle(2600); shot("skies-snow"); tap("Fog"); settle(2600); shot("skies-fog"); tap("Take it off");
        cast("Drag the sun", "sun"); tap("From behind"); settle(1500); shot("skies-sun"); tap("Take it off"); tap("Done"); tap("Done with this layer"); add(photo("fruits.jpg")); tap("Magic"); tap("Steal a look"); settle(800); tap("Look 1"); until("the look", () -> layer(2).spell("look") != null); settle(1500); shot("skies-look");
        tap("Copy edits"); tap("This page"); settle(1200); Assert.assertNotNull(layer(1).spell("look")); shot("skies-copy");
    }
    /** The eraser takes the shadow of a cup along. */
    @Test public void shadows() throws Exception {
        begin(); add(photo("coffee.png")); tap("Magic eraser"); until("the photo to be read", () -> Stage.live.magic.state.equals("ready")); Assert.assertTrue(has("Its shadow too")); Doc.Layer l = layer(1); String was = l.src; tapPage(l.x, l.y - l.h * .05f); until("a piece", () -> Stage.live.magic.state.equals("found")); tap("Whole"); settle(300); shot("shadows-found"); tap("Erase"); until("it to be gone", 60, () -> !layer(1).src.equals(was)); settle(800); shot("shadows-gone");
    }
    @Test public void shadows2() throws Exception {
        begin(); add(photo("ball.png")); shot("ball"); tap("Magic eraser"); until("the photo to be read", () -> Stage.live.magic.state.equals("ready")); Doc.Layer l = layer(1); String was = l.src; tapPage(l.x, l.y); until("a piece", () -> Stage.live.magic.state.equals("found")); tap("Whole"); settle(300); tap("Erase"); until("it to be gone", 60, () -> !layer(1).src.equals(was)); settle(800); shot("ball-gone");
    }
    /** Magic for things that move. A GIF does it without a phone's video chips. */
    @Test public void scenes() throws Exception {
        List<String> wrong = new ArrayList<>(); begin(); add(photo("walk.gif")); tap("Magic"); slide("scenes magic", wrong);
        cast("Ghost trails", "trail"); settle(1400); shot("scenes-ghosts"); tap("Colors"); settle(1500); shot("scenes-colors"); tap("Light trails"); settle(1500); shot("scenes-light"); tap("Take it off");
        cast("Time slice", "slice"); settle(1500); shot("scenes-slice"); settle(1200); tap("Take it off"); cast("Color pop", "pop"); settle(1500); shot("scenes-pop"); tap("Take it off");
        tap("Loop"); tap("Find the best loop"); double was = layer(1).clipTo; until("the loop", 30, () -> layer(1).clipTo != was); settle(2500); shot("scenes-loop"); tap("Undo");
        tap("Clone"); slide("scenes clone", wrong); tap("3 copies"); until("copies", 90, () -> layers() > 1); settle(2500); shot("scenes-clones"); none(wrong);
    }
    @Test public void pins() throws Exception {
        begin(); add(photo("walk.gif")); Doc.Layer v = layer(1); tap("Done with this layer"); tap("Elements"); tap("circle"); settle(300); if (has("Done")) tap("Done"); Doc.Layer c = layer(2); float x = v.x - v.w / 2 + v.w * 60 / 480f, y = v.y - v.h / 2 + v.h * 200 / 320f;
        dragPage(c.x, c.y, x, y); tap("Magic"); tap("Pin it"); tap("Pin it there"); until("the pin", 60, () -> layer(2).keys.length > 0); float[] end = layer(2).keys[layer(2).keys.length - 1]; System.out.println("PIN ends " + Arrays.toString(end) + " of " + v.w); settle(800); shot("pins"); Assert.assertTrue(end[1] - layer(2).keys[0][1] > v.w * .5f);
    }
    /** The model that makes frames puts what moves in the middle between where it was and where it goes. */
    @Test public void between() throws Exception {
        until("home", () -> has("New Square post")); int w = 256, h = 192; int[][] f = new int[2][w * h]; for (int k = 0; k < 2; k++) for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) { int cx = 90 + 40 * k; f[k][y * w + x] = Math.hypot(x - cx, y - 96) < 26 ? 0xffe04020 : 0xff000000 | (90 + (x * 7 + y * 3) % 60) * 0x10101; }
        long t = System.nanoTime(); int[] mid = Scenes.between(f[0], f[1], w, h, .5f, null); System.out.println("BETWEEN took " + (System.nanoTime() - t) / 1000000 + " ms"); int c = mid[96 * w + 110], left = mid[96 * w + 70]; Assert.assertTrue(Integer.toHexString(c), (c >> 16 & 255) > 170 && (c & 255) < 90); Assert.assertTrue(Integer.toHexString(left), (left & 255) > 60);
    }
    void cast(String name, String kind) throws Exception { tap(name); until(name, 60, () -> layer(1).spell(kind) != null); settle(300); }
    /** What is written on a photo is found and read, and what is private is told from what isn't. */
    @Test public void reads() throws Exception {
        until("home", () -> has("New Square post")); Bitmap b = Bitmap.createBitmap(900, 600, Bitmap.Config.ARGB_8888); Canvas c = new Canvas(b); c.drawColor(0xffffffff); android.graphics.Paint p = new android.graphics.Paint(1); p.setTextSize(54); p.setColor(0xff202020); c.drawText("Summer party", 60, 120, p); c.drawText("Call 555 0134 789", 60, 280, p); c.drawText("12 Garden Street", 60, 440, p);
        List<Eyes.Row> rows = Eyes.read(b); List<String> said = new ArrayList<>(); for (Eyes.Row r : rows) said.add(r.text + "=" + Eyes.secret(r.text)); System.out.println("READ " + said + " faces " + Eyes.faces(BitmapFactory.decodeFile(photo("chelsea.png").getPath())).size()); Assert.assertEquals(said.toString(), 3, rows.size()); Assert.assertFalse(Eyes.secret(rows.get(0).text)); Assert.assertTrue(Eyes.secret(rows.get(1).text)); Assert.assertTrue(Eyes.secret(rows.get(2).text));
    }
    /** The voice says it, and the ears that write captions hear the same words. */
    @Test public void speaks() throws Exception {
        until("home", () -> has("New Square post")); shots.mkdirs(); String[] all = {"Hello there. The party starts at 7:30 on the 21st, and tickets cost $25.", "Bake sale this Saturday! Bring your friends and forty five cupcakes.", "Calf Canvas is a flimsy blorptastic wuzzle for photographers."}; int voice = 0;
        for (String s : all) {
            float[] x = Speech.say(s, voice, 1); File f = new File(shots, "say-" + voice + ".wav"); Sounds.write(x, Speech.RATE, f); Sounds.Pcm p = Sounds.get(f); Assert.assertNotNull(p); Assert.assertEquals(x.length / (float) Speech.RATE, p.seconds(), .05f); StringBuilder got = new StringBuilder(); for (Ears.Word w : Ears.words(p, 0, p.seconds(), q -> { }, () -> false)) got.append(w.text).append(' ');
            System.out.println("SAID " + s + " | " + Speech.signs(s) + " | HEARD " + got); if (voice == 0) Assert.assertTrue(got.toString(), got.toString().toLowerCase().contains("party starts at")); if (voice == 1) Assert.assertTrue(got.toString(), got.toString().toLowerCase().contains("bring your friends")); voice++;
        }
    }
    @Test public void unmixes() throws Exception {
        until("home", () -> has("New Square post")); Sounds.Pcm p = Sounds.get(photo("mix.wav")), v = Sounds.get(photo("voiceonly.wav")); File[] to = new File[4]; for (int i = 0; i < 4; i++) to[i] = File.createTempFile("part", ".raw"); long t = System.nanoTime(); Parts.split(p, to); System.out.println("SPLIT took " + (System.nanoTime() - t) / 1000000 + " ms for " + p.seconds() + " s");
        byte[] raw = Files.readAllBytes(to[3].toPath()); java.nio.ShortBuffer s = java.nio.ByteBuffer.wrap(raw).order(java.nio.ByteOrder.LITTLE_ENDIAN).asShortBuffer(); double good = 0, off = 0; Assert.assertEquals(p.frames, raw.length / 4, 4800); for (int i = 0; i < Math.min(v.frames, raw.length / 4) * 2; i++) { double a = v.of.get(i), b = s.get(i); good += a * a; off += (a - b) * (a - b); } double db = 10 * Math.log10(good / off); System.out.println("SPLIT voice " + db + " dB"); Assert.assertTrue("" + db, db > 10);
    }
    @Test public void hums() throws Exception {
        until("home", () -> has("New Square post")); shots.mkdirs(); int[] tune = {48, 52, 55, 55, 60, 57, 53}; float[] x = new float[(int) (Speech.RATE * 3.6)]; double ph = 0; Random dice = new Random(3);
        for (int i = 0; i < x.length; i++) { double t = i / (double) Speech.RATE; int k = (int) (t / .5); if (k >= tune.length) break; double in = t - k * .5, key = tune[k] + .3 + .15 * Math.sin(t * 30) - Math.max(0, .06 - in) * 14; ph += 440 * Math.pow(2, (key - 69) / 12) / Speech.RATE; double loud = Math.min(1, Math.min(in * 25, (.5 - in) * 16)) * .5 + .02; x[i] = (float) (loud * (Math.sin(2 * Math.PI * ph) + .5 * Math.sin(4 * Math.PI * ph) + .2 * Math.sin(6 * Math.PI * ph)) * .5 + dice.nextGaussian() * .004); }
        File f = new File(shots, "hum.wav"); Sounds.write(x, Speech.RATE, f); Sounds.Pcm p = Sounds.get(f); List<Hum.Note> n = Hum.notes(p, 0, p.seconds()); StringBuilder s = new StringBuilder(); for (Hum.Note q : n) s.append(q.key).append('@').append(String.format("%.2f", q.from)).append(' '); System.out.println("HUM " + s); Assert.assertEquals(s.toString(), tune.length, n.size()); for (int i = 0; i < tune.length; i++) Assert.assertEquals(tune[i] - tune[0], n.get(i).key - n.get(0).key);
        for (String how : new String[]{"piano", "guitar", "bells", "strings", "flute", "bass", "game"}) Sounds.write(Hum.play(n, p.seconds(), how), Sounds.RATE, new File(shots, "hum-" + how + ".wav"));
    }
    @Test public void voices() throws Exception { voices("voices"); }
    @Test @Config(qualifiers = SMALL, fontScale = 1.3f) public void hugeVoices() throws Exception { voices("huge-voices"); }
    void voices(String size) throws Exception {
        List<String> wrong = new ArrayList<>(); File design = new File(home, "square-post/design.json"); begin(); tap("Text"); tap("Add a big title"); settle(300); if (has("Done")) tap("Done"); tap("Magic"); settle(300); tap("Read aloud"); tap("Choose a voice"); settle(600); slide(size + " speakers", wrong); shot(size + "-speakers"); tap("Luna"); tap("Read this"); until("the voice", () -> read(design).contains("\"voice\"")); settle(700); shot(size + "-read");
        slide(size + " film", wrong); tap("Auto sounds"); settle(900); shot(size + "-auto"); org.json.JSONObject d = new org.json.JSONObject(read(design)); System.out.println("VOICES " + d.getJSONArray("sounds")); none(wrong);
    }
    /** Everything the page itself can do, one after the other. */
    @Test public void wonders() throws Exception { wonders("wonders"); }
    @Test @Config(qualifiers = SMALL, fontScale = 1.3f) public void hugeWonders() throws Exception { wonders("huge-wonders"); }
    void wonders(String size) throws Exception {
        List<String> wrong = new ArrayList<>(); File design = new File(home, "square-post/design.json"); begin(); tap("Text"); tap("Add a big title"); settle(300); if (has("Done")) tap("Done"); tap("Done with this layer"); settle(300); slide(size + " bar", wrong); tap("Magic"); settle(500); slide(size + " tiles", wrong); shot(size + "-open");
        tap("Every size"); settle(300); tap("Story"); tap("Banner"); settle(300); slide(size + " sizes", wrong); shot(size + "-sizes"); tap("Make 2 designs"); until("the designs", () -> new File(home, "square-post-story/design.json").exists() && new File(home, "square-post-banner/thumb.webp").exists()); settle(500);
        tap("Magic"); tap("Remix"); settle(300); slide(size + " remix", wrong); tap("Surprise me"); settle(900); shot(size + "-remix"); tap("Fix it"); tap("Fix this page"); settle(1200); shot(size + "-fix");
        tap("Living back"); settle(300); slide(size + " back", wrong); tap("Clouds"); settle(900); shot(size + "-back"); until("the save", () -> read(design).contains("\"live\":\"clouds\"")); tap("Mockups"); settle(300); slide(size + " mock", wrong); tap("Mug"); until("the mockup", () -> read(design).contains("\"count\":2")); settle(1200); shot(size + "-mug");
        tap("My writing"); tap("Write the letters"); settle(600); slide(size + " hand", wrong); shot(size + "-hand"); tap("Done"); settle(300); none(wrong);
    }
    @Test public void bulk() throws Exception {
        List<String> wrong = new ArrayList<>(); begin(); tap("Text"); tap("Add a big title"); settle(300); if (has("Done")) tap("Done"); tap("Done with this layer"); tap("Magic"); tap("Make many"); tap("Add your list"); settle(500); slide("bulk", wrong); shot("bulk"); none(wrong);
    }
    @Test public void mocks() throws Exception {
        until("home", () -> has("New Square post")); shots.mkdirs(); String[] all = {"mug", "shirt", "billboard", "phone", "poster", "cards"}; List<File> pages = new ArrayList<>(); Bitmap sheet = Bitmap.createBitmap(1500, 1000, Bitmap.Config.ARGB_8888); Canvas c = new Canvas(sheet); android.graphics.Paint f = new android.graphics.Paint(2); String[] of = app.getAssets().list("templates"); Arrays.sort(of);
        for (int i = 0; i < 6; i++) { org.json.JSONObject d = Art.json("templates/" + of[(i * 5 + 1) % of.length]); Bitmap b = Store.preview(d, 0, 1200); c.drawBitmap(Mock.draw(b, all[i], 0xffff5a3c), null, new Rect(i % 3 * 500, i / 3 * 500, i % 3 * 500 + 500, i / 3 * 500 + 500), f); } try (OutputStream out = new FileOutputStream(new File(shots, "mocks.png"))) { sheet.compress(Bitmap.CompressFormat.PNG, 100, out); }
        String[] how = {"clouds", "lava", "waves", "bubbles", "stars", "snow", "rays", "clouds"}; int[][] tone = {{0xffff7e5f, 0xffffc145}, {0xff1b1464, 0xffe05a9b}, {0xff0f736f, 0xff9fdccb}, {0xff3f51d1, 0xff8e5bd0}, {0xff0b1720, 0xff3f51d1}, {0xff5b7ea8, 0xffdde8f5}, {0xffffc145, 0xffff7e5f}, {0xffffffff, 0}}; for (int i = 0; i < 8; i++) { c.save(); c.translate(i % 4 * 375, i / 4 * 500); c.clipRect(0, 0, 375, 500); Drift.draw(c, 375, 500, how[i], 4.3f, tone[i][0], tone[i][1]); c.restore(); } try (OutputStream out = new FileOutputStream(new File(shots, "drifts.png"))) { sheet.compress(Bitmap.CompressFormat.PNG, 100, out); }
    }
    @Test public void unpacks() throws Exception {
        until("home", () -> has("New Square post")); shots.mkdirs(); Bitmap b = Bitmap.createBitmap(1000, 1000, Bitmap.Config.ARGB_8888); Canvas c = new Canvas(b); android.graphics.Paint p = new android.graphics.Paint(3); c.drawColor(0xff123f3d); c.drawBitmap(BitmapFactory.decodeFile(photo("coffee.png").getPath()), null, new Rect(0, 420, 1000, 1000), p); p.setTypeface(Art.face("inter", 700, false)); p.setColor(0xffffc145); p.setTextSize(110); c.drawText("Coffee week", 90, 180, p); p.setTypeface(Art.face("inter", 400, false)); p.setColor(0xffffffff); p.setTextSize(48); c.drawText("Every cup half price", 95, 290, p); p.setTextSize(60); c.drawText("Open till late", 300, 900, p);
        File f = new File(shots, "flyer.png"); try (OutputStream out = new FileOutputStream(f)) { b.compress(Bitmap.CompressFormat.PNG, 100, out); } begin(); add(f); tap("Done with this layer"); tap("Magic"); tap("Free words"); shot("unpack-before"); tap("Free the words"); until("the words", 60, () -> Stage.live.doc.layers.size() > 2); settle(1500); shot("unpack-after"); System.out.println("UNPACKED " + read(new File(home, "square-post/design.json")).replaceAll("(?s).*?\"text\":\"(.*?)\"", "$1 | ")); List<String> said = new ArrayList<>(); for (Doc.Layer l : Stage.live.doc.layers) if (l.kind.equals("text")) said.add(l.text); Assert.assertTrue(said.toString(), said.contains("Coffee week"));
    }
    @Test public void handwrites() throws Exception {
        begin(); tap("Magic"); tap("My writing"); tap("Write the letters"); settle(600); Quill q = Quill.live; Assert.assertNotNull(q); android.graphics.Path out = new android.graphics.Path(); String word = "abcdefghijklmnopqrstuvwxyz"; float w = q.getWidth(), h = q.getHeight();
        // Letters from another font are traced along their edges, the way a finger would.
        android.graphics.Paint p = new android.graphics.Paint(); p.setTypeface(Art.face("caveat", 400, false)); p.setTextSize(h * .9f);
        for (int i = 0; i < word.length(); i++) { p.getTextPath(word, i, i + 1, 0, 0, out); android.graphics.PathMeasure m = new android.graphics.PathMeasure(out, true); float[] at = new float[2]; float wide = p.measureText(word, i, i + 1); do { long t = android.os.SystemClock.uptimeMillis(); int n = (int) Math.max(4, m.getLength() / 9); for (int k = 0; k <= n; k++) { m.getPosTan(m.getLength() * k / n, at, null); android.view.MotionEvent e = android.view.MotionEvent.obtain(t, t + k, k == 0 ? 0 : k == n ? 1 : 2, at[0] + w / 2 - wide / 2, at[1] + h * .736f, 0); q.dispatchTouchEvent(e); e.recycle(); } } while (m.nextContour()); if (i == 0) { settle(300); shot("hand-a"); } tap("The next letter"); }
        settle(300); tap("Make my font"); File f = new File(home, ".library/brand/fonts/My handwriting.ttf"); until("the font", f::exists); settle(500); Bitmap b = Bitmap.createBitmap(1400, 420, Bitmap.Config.ARGB_8888); Canvas c = new Canvas(b); c.drawColor(0xffffffff); p.reset(); p.setAntiAlias(true); p.setTypeface(Art.face("own/My handwriting.ttf", 400, false)); p.setTextSize(120); c.drawText("hello lovely world", 40, 160, p); c.drawText("Bake a cake quickly", 40, 330, p); Assert.assertTrue(p.hasGlyph("a")); Assert.assertTrue(p.hasGlyph("Q")); try (OutputStream o = new FileOutputStream(new File(shots, "hand-font.png"))) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }
    }
    @Test public void steps() throws Exception {
        begin(); File at = new File(home, "square-post"); for (String s : new String[]{"Add a big title", "Add a little text"}) { tap("Text"); settle(200); if (!has(s)) continue; tap(s); settle(500); if (has("Done")) tap("Done"); tap("Done with this layer"); settle(600); } tap("Magic"); tap("Remix"); for (int i = 0; i < 4; i++) { tap("Surprise me"); settle(200); Thread.sleep(600); } List<Doc> all = Steps.docs(at); System.out.println("STEPS " + all.size()); Assert.assertTrue("" + all.size(), all.size() >= 5);
        try (Clip c = Clip.open(new File(at, Steps.NAME), "made", 400)) { Assert.assertTrue(c.seek(0)); int[] first = c.px.clone(); Assert.assertTrue(c.seek(7.9)); Assert.assertFalse(Arrays.equals(first, c.px)); try (OutputStream o = new FileOutputStream(new File(shots, "steps.png"))) { Bitmap.createBitmap(c.px, c.w, c.h, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, o); } }
    }
    @Test public void sticks() throws Exception {
        begin(); add(photo("chelsea.png")); tap("Done with this layer"); tap("Text"); tap("Add a big title"); settle(300); if (has("Done")) tap("Done"); tap("Magic"); tap("Stick to it"); settle(3000); shot("sticks"); tap("Take it off"); tap("Shiny"); settle(800); shot("sticks-foil"); tap("Gold"); settle(800); shot("sticks-gold"); tap("Take it off"); tap("Turn in 3D"); settle(600); shot("sticks-turn"); tap("Spin"); settle(900); shot("sticks-spin");
    }
    @Test public void wordsBehind() throws Exception {
        begin(); add(photo("coffee.png")); tap("Words behind"); until("the words", () -> layer(2) != null && layer(3) != null); settle(1200); shot("between"); Assert.assertEquals("text", layer(2).kind);
        tap("Color"); settle(2500); List<String> wrong = new ArrayList<>(); slide("tones", wrong); shot("between-tones"); none(wrong);
    }
    @Test public void captions() throws Exception {
        // There is nothing here that unpacks a sound, so what was said is put where an unpacked one would be.
        begin(); add(photo("coffee.png")); File at = new File(home, "square-post"), design = new File(at, "design.json"); until("the save", () -> design.exists() && read(design).contains("\"image\"")); tap("Back to your designs"); until("home", () -> has("Settings")); if (has("Not now")) tap("Not now"); settle(900);
        File said = new File(at, "assets/a.ogg"); Files.write(said.toPath(), new byte[]{1, 2, 3}); byte[] wav = Files.readAllBytes(new File(".build/whisper/samples/jfk.wav").toPath()); java.nio.ByteBuffer in = java.nio.ByteBuffer.wrap(wav).order(java.nio.ByteOrder.LITTLE_ENDIAN); int n = (int) ((wav.length - 78) / 2 / 16000.0 * Sounds.RATE); java.nio.ByteBuffer pcm = java.nio.ByteBuffer.allocate(4 * n).order(java.nio.ByteOrder.LITTLE_ENDIAN);
        for (int i = 0; i < n; i++) { short v = in.getShort(78 + 2 * (int) Math.min((wav.length - 80) / 2, i * 16000L / Sounds.RATE)); pcm.putShort(v).putShort(v); }
        java.lang.reflect.Method key = Sounds.class.getDeclaredMethod("key", File.class); key.setAccessible(true);
        org.json.JSONObject d = new org.json.JSONObject(read(design)); d.put("sounds", new org.json.JSONArray("[{\"id\":1,\"kind\":\"voice\",\"src\":\"assets/a.ogg\",\"name\":\"Speech\",\"at\":0,\"from\":0,\"to\":11,\"long\":11,\"volume\":1}]")); d.getJSONArray("pages").getJSONObject(0).put("seconds", 11); Files.write(design.toPath(), d.toString().getBytes("UTF-8"));
        settle(500); tap("Square post, design"); settle(1500); shot("captions-open"); until("the editor", () -> has("Elements") || has("Timeline") || has("Replace")); settle(500); File to = new File(app.getCacheDir(), "sound/" + key.invoke(null, new File(Photos.folder, "assets/a.ogg")) + ".pcm"); to.getParentFile().mkdirs(); Files.write(to.toPath(), pcm.array());
        tap("Timeline"); settle(500); Rect r = box(find(root, "Timeline")); tap(r.left + r.width() * .7f, r.top + (24 + 52 + 8 + 18) * app.getResources().getDisplayMetrics().density); settle(400); shot("captions-sound"); tap("Captions"); until("the captions", () -> read(design).contains("\"caption\"")); settle(1200); List<String> wrong = new ArrayList<>(); slide("captions", wrong); shot("captions");
        // Every style in the middle of a word, the way the film shows it.
        String[] all = {"Pop", "Plate", "Loud", "Soft", "Note", "Build up"}; Bitmap sheet = Bitmap.createBitmap(1800, 1080, Bitmap.Config.ARGB_8888); Canvas c = new Canvas(sheet);
        for (int i = 0; i < all.length; i++) { tap(all[i]); settle(500); Painter p = new Painter(); p.wait = true; p.home = Photos.folder; p.time = 1.25f; c.save(); c.translate(i % 3 * 600, i / 3 * 540); c.clipRect(0, 0, 600, 540); c.scale(600 / 1080f, 600 / 1080f); c.translate(0, -108); p.page(c, Stage.live.doc, false); c.restore(); }
        try (OutputStream out = new FileOutputStream(new File(shots, "captions-styles.png"))) { sheet.compress(Bitmap.CompressFormat.PNG, 100, out); } Doc.Layer second = null; for (Doc.Layer l : Stage.live.doc.layers) if (l.caption && l.starts > 0 && (second == null || l.starts < second.starts)) second = l; tap(second.text); settle(600); shot("captions-fix"); Assert.assertEquals(second.id, Stage.live.one().id); none(wrong);
    }
    @Test public void boom() throws Exception {
        begin(); add(photo("coffee.png")); tap("Lift"); until("a look", () -> has("Explode it all")); settle(400); List<String> wrong = new ArrayList<>(); slide("lift", wrong); tap("Explode it all"); until("the pieces", () -> Stage.live.doc.layers.size() > 2); shot("boom"); settle(1300); shot("boom-later"); settle(3000); shot("boom-done");
        Assert.assertEquals("pop", Stage.live.doc.layers.get(1).enter); none(wrong);
    }
    @Test public void ideas() throws Exception { ideas("ideas"); }
    @Test @Config(qualifiers = SMALL, fontScale = 1.3f) public void hugeIdeas() throws Exception { ideas("huge-ideas"); }
    @Test @Config(qualifiers = "w393dp-h852dp-night-xxhdpi") public void nightIdeas() throws Exception { ideas("night-ideas"); }
    void ideas(String size) throws Exception {
        List<String> wrong = new ArrayList<>(); File in = new File(home, ".library/ideas"); in.mkdirs();
        Files.write(new File(in, "cat-cafe-reel.md").toPath(), "# Cat caf\u00e9 reel\n\nShot in the morning, soft light.\n\n## Scenes\n- 3s Walk in the door\n- 4s The cat stares at me\n* 2.5s: Coffee close up\n".getBytes("UTF-8"));
        until("home", () -> has("New Square post")); settle(200); tap("Designs"); settle(400); tap("Ideas"); until("the ideas", () -> has("Cat caf\u00e9 reel, idea")); slide(size + " list", wrong); shot(size + "-list");
        tap("Cat caf\u00e9 reel, idea"); settle(500); slide(size + " one", wrong); shot(size + "-one"); tap("Add a scene"); settle(1500); until("the file", () -> read(new File(in, "cat-cafe-reel.md")).contains("- 2.5s Coffee close up\n- 3s"));
        tap("Start the video"); until("the video", () -> new File(home, "cat-cafe-reel/design.json").exists() && has("Film this scene")); settle(800); slide(size + " story", wrong); shot(size + "-story"); Assert.assertEquals("Walk in the door", Stage.live == null ? "" : new org.json.JSONObject(read(new File(home, "cat-cafe-reel/design.json"))).getJSONArray("pages").getJSONObject(0).getString("note"));
        Shadows.shadowOf(app).grantPermissions(android.Manifest.permission.CAMERA, android.Manifest.permission.RECORD_AUDIO); tap("Film this scene"); until("the camera", () -> Lens.live != null); settle(700); 
        for (String k : new String[]{"failed", "ready", "filming", "filmed"}) { Lens.live.pretend(k); settle(500); shot(size + "-camera-" + k); if (k.equals("ready")) { slide(size + " camera", wrong); tap("What you want to say"); settle(500); shot(size + "-script"); tap("Done"); settle(300); } }
        tap("Close the camera"); settle(300); Assert.assertNull(Lens.live); none(wrong);
    }
    @Test public void sharper() throws Exception {
        begin(); File small = new File(shots, "small-cat.png"); shots.mkdirs(); Bitmap b = BitmapFactory.decodeFile(photo("chelsea.png").getPath()); try (OutputStream out = new FileOutputStream(small)) { Bitmap.createScaledBitmap(b, 225, 150, true).compress(Bitmap.CompressFormat.PNG, 100, out); }
        add(small); shot("sharp-before"); String src = layer(1).src; tap("Sharpen"); until("the sharper one", () -> !layer(1).src.equals(src)); settle(1200); shot("sharp-after"); Assert.assertEquals(900, Photos.size(new File(Photos.folder, layer(1).src))[0]);
    }
    @Test public void moods() throws Exception {
        begin(); add(photo("chelsea.png")); tap("Sticker pack"); until("the pack", () -> new File(home, "square-post-stickers/design.json").exists() || new File(home, "untitled-stickers/design.json").exists()); settle(1500); shot("moods");
        Doc d = null; Bitmap all = Bitmap.createBitmap(1600, 800, Bitmap.Config.ARGB_8888); Canvas c = new Canvas(all); c.drawColor(0xffb7c9bf); File at = new File(home, "square-post-stickers"); if (!at.exists()) at = new File(home, "untitled-stickers");
        Reel r = new Reel(Store.read(at), at); for (int i = 0; i < r.pages.size(); i++) { Painter p = new Painter(); p.wait = true; p.home = at; c.save(); c.translate(i % 4 * 400, i / 4 * 400); c.scale(400 / 512f, 400 / 512f); p.page(c, r.pages.get(i), true); c.restore(); }
        try (OutputStream out = new FileOutputStream(new File(shots, "moods-all.png"))) { all.compress(Bitmap.CompressFormat.PNG, 100, out); }
    }

    /** Every look that moves, a picture every second. */
    @Test public void looksMove() throws Exception {
        begin(); shots.mkdirs();
        for (String n : new String[]{"reel", "launch", "words", "party", "steps"}) {
            Reel r = new Reel(Art.json("templates/" + n + ".json"), home); int many = (int) (r.seconds() * 1.25), side = 200; Bitmap all = Bitmap.createBitmap(side * many, Math.round(side * r.height / r.width), Bitmap.Config.ARGB_8888); Canvas c = new Canvas(all);
            try (Reel.Frames f = new Reel.Frames(r, side, all.getHeight(), false)) { for (int i = 0; i < many; i++) { f.draw(i * .8 + .7); c.drawBitmap(f.out, i * side, 0, null); } }
            try (OutputStream out = new FileOutputStream(new File(shots, "look-" + n + ".png"))) { all.compress(Bitmap.CompressFormat.PNG, 100, out); }
        }
    }

    @Test public void folders() throws Exception {
        begin(); tap("Back to your designs"); until("home", () -> has("Settings")); settle(400); if (has("Not now")) tap("Not now");
        tap("Designs"); tap("More for Square post"); shot("menu-move"); tap("Move to a folder"); shot("move"); tap("New folder");
        ((EditText) typing(root)).setText("Moo things"); settle(200); shot("folder-name"); tap("Create"); settle(900); shot("folder-root");
        Assert.assertTrue(new File(home, "Moo things/square-post/design.json").exists());
        tap("Moo things"); settle(500); shot("folder-in"); Assert.assertTrue(has("Square post, design"));
        tap("Rename or delete this folder"); shot("folder-menu"); tap("Delete folder"); settle(900);
        Assert.assertTrue(new File(home, "square-post/design.json").exists());
    }
    static View typing(View v) { if (v instanceof EditText && v.getWidth() > 0) return v; if (v instanceof ViewGroup) for (int i = ((ViewGroup) v).getChildCount() - 1; i >= 0; i--) { View got = typing(((ViewGroup) v).getChildAt(i)); if (got != null) return got; } return null; }

    /** Music on the timeline, animations, and the panel for stickers. */
    @Test public void film() throws Exception {
        begin(); tap("Text"); tap("Add a big title"); settle(300); if (has("Done")) tap("Done");
        tap("Animate"); shot("animate"); tap("Pop"); settle(1500); tap("Timing"); shot("timing"); tap("Done"); tap("Done with this layer");
        tap("Music"); shot("music"); tap("Done"); if (has("Done")) tap("Done");
        // There is nothing here that can read a sound, so the design gets one while nobody looks. tests/device tries the real thing.
        tap("Back to your designs"); until("home", () -> has("Settings")); if (has("Not now")) tap("Not now"); settle(900);
        File f = new File(home, "square-post/design.json");
        org.json.JSONObject d = new org.json.JSONObject(read(f));
        d.put("sounds", new org.json.JSONArray("[{\"id\":1,\"kind\":\"music\",\"src\":\"assets/a.ogg\",\"name\":\"Sunny side\",\"at\":0,\"from\":0,\"to\":5,\"long\":17,\"volume\":0.7,\"fade_in\":0,\"fade_out\":1},{\"id\":2,\"kind\":\"voice\",\"src\":\"assets/b.m4a\",\"name\":\"Voice-over\",\"at\":0.6,\"from\":0,\"to\":2,\"long\":2,\"volume\":1,\"fade_in\":0,\"fade_out\":0}]"));
        Files.write(f.toPath(), d.toString().getBytes("UTF-8"));
        tap("Square post, design"); until("the editor", () -> has("Elements")); settle(500); shot("playable");
        tap("Timeline"); settle(500); shot("timeline");
        Rect r = box(find(root, "Timeline")); tap(r.left + r.width() * .6f, r.top + (24 + 52 + 8 + 18) * app.getResources().getDisplayMetrics().density); shot("timeline-sound"); r = box(find(root, "Timeline"));
        tap(r.left + r.width() * .6f, r.top + (24 + 26) * app.getResources().getDisplayMetrics().density); shot("timeline-page"); tap("Done");
        tap("Save or share"); shot("export-film"); tap("GIF"); shot("export-gif"); tap("Make WhatsApp stickers"); settle(400); shot("stickers");
        // A pack from another day is in the drop-down.
        File pack = new File(home, ".library/stickers/moo"); pack.mkdirs();
        Files.write(new File(pack, "a.webp").toPath(), Files.readAllBytes(photo("chelsea.png").toPath()));
        Files.write(new File(pack, "pack.json").toPath(), "{\"id\":\"moo\",\"name\":\"Moo moods\",\"publisher\":\"Calf Canvas\",\"version\":3,\"moving\":false,\"stickers\":[{\"file\":\"a.webp\",\"emoji\":\"X\",\"text\":\"Cat\"}]}".getBytes("UTF-8"));
        tap("Done"); tap("Save or share"); tap("Make WhatsApp stickers"); settle(500);
        tap("Pack: New pack"); settle(300); shot("sticker-packs"); tap("Moo moods, 1 of 30, still"); settle(400); shot("sticker-old"); Assert.assertTrue(has("Pack: Moo moods"));
    }

    @Test public void heal() {
        begin(); add(photo("coffee.png")); tap("Brush"); shot("brush");
        Doc.Layer l = layer(1); String src = l.src;
        dragPage(l.x + l.w * .15f, l.y + l.h * .28f, l.x + l.w * .24f, l.y + l.h * .12f); 
        until("the healing", 60, () -> !layer(1).src.equals(src)); settle(500); shot("healed");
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
        tap("Back to your designs"); later(); until("the list", () -> has("Square post, design")); until("the picture", () -> new File(at, "thumb.webp").exists()); shot("home-designs");
        tap("Designs"); tap("More for Square post"); audit("menu", root, new Rect(0, 0, root.getWidth(), root.getHeight()), false, new ArrayList<>()); shot("menu"); tap("Make a copy"); until("the copy", () -> new File(home, "square-post-copy/design.json").exists());
        Disk.allowed = true;
        controller.pause().stop(); controller.restart().start().resume(); controller.windowFocusChanged(true);
        // Coming back is told to the app by its lifecycle, and the list is read again.
        File moved = new File(Disk.shared, ".aquaticcalf/canvas/square-post/design.json");
        until("the move", moved::exists);
        tap("Home"); tap("Settings"); until("the new place", () -> has("Manage file access")); shot("settings-on"); tap("Back to Home"); tap("Designs");
        until("the old one to be gone", () -> !design.exists());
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

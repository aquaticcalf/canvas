package dev.bloodnative.tour;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.hardware.camera2.*;
import android.media.*;
import android.os.*;
import android.text.*;
import android.util.*;
import android.view.*;
import android.widget.FrameLayout;
import java.io.*;
import java.util.*;

/** The camera of the app: counts down, films, lets words roll by to read out, and shows what was filmed. */
final class Lens extends FrameLayout implements TextureView.SurfaceTextureListener {
    static Lens live;
    private final Stage.Send send; private final TextureView view; private final Reader reader; private final Handler main = new Handler(Looper.getMainLooper()); private final float dp = getResources().getDisplayMetrics().density;
    private boolean front = true; private int wait, turn, sensor, across, down;
    private CameraDevice camera; private Surface shown, taken; private MediaRecorder tape; private MediaPlayer again; private File film; private Size size;
    /** off, ready, counting, filming, filmed or failed. */
    private String state = "off"; private long began;

    Lens(Context c, Stage.Send send) {
        super(c); this.send = send; setBackgroundColor(0xff000000); File[] old = c.getCacheDir().listFiles((d, n) -> n.startsWith("film-")); if (old != null) for (File f : old) if (System.currentTimeMillis() - f.lastModified() > 3600_000) f.delete();
        view = new TextureView(c); view.setSurfaceTextureListener(this); addView(view, new LayoutParams(-1, -1)); reader = new Reader(c); addView(reader, new LayoutParams(-1, -1)); setKeepScreenOn(true);
    }
    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); live = this; }
    @Override protected void onDetachedFromWindow() { super.onDetachedFromWindow(); if (live == this) live = null; main.removeCallbacksAndMessages(null); finish(false); quiet(); shut(); }
    // Another app may use the camera meanwhile. What was filmed so far is kept.
    @Override protected void onWindowVisibilityChanged(int v) { super.onWindowVisibilityChanged(v); if (v != VISIBLE) { if (state.equals("filming")) finish(true); else if (state.equals("counting")) cancel(); shut(); if (again != null) again.pause(); } else if (state.equals("filmed")) { if (again != null) again.start(); } else if (view.isAvailable()) open(); }

    void configure(Map<String, Object> p) {
        boolean f = Stage.number(p, "front", 1) == 1; wait = Stage.number(p, "wait", 3); reader.set(Stage.text(p, "script", ""), Stage.number(p, "pace", 150));
        if (f != front) { front = f; if (view.isAvailable() && !state.equals("filming") && !state.equals("filmed")) open(); }
    }
    private void say(String now) { state = now; send.send("topLens", "what", now, "path", now.equals("filmed") && film != null ? film.getPath() : ""); }

    /** For tests, where there is no camera. */
    void pretend(String now) { say(now); if (now.equals("filming")) { began = SystemClock.uptimeMillis(); state = "off"; } }

    void act(String what) {
        switch (what) {
            case "film": if (state.equals("ready")) begin(); else if (state.equals("counting")) cancel(); else if (state.equals("filming")) finish(true); break;
            case "again": quiet(); if (film != null) film.delete(); film = null; reader.rest(); open(); break;
            case "hush": quiet(); break;
        }
    }

    // ---- the camera

    private void shut() { turn++; if (camera != null) camera.close(); camera = null; if (shown != null) shown.release(); shown = null; if (tape != null) { tape.release(); tape = null; } if (taken != null) taken.release(); taken = null; }
    private void fail(int mine, Throwable e) { if (mine != turn) return; Log.w("Canvas", "The camera does not work", e); boolean had = state.equals("filming"); if (had) { finish(true); return; } shut(); say("failed"); }

    private void open() {
        shut(); int mine = turn; state = "off"; Context c = getContext();
        if (c.checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) { say("failed"); return; }
        try {
            CameraManager all = c.getSystemService(CameraManager.class); String id = null; int want = front ? CameraCharacteristics.LENS_FACING_FRONT : CameraCharacteristics.LENS_FACING_BACK;
            for (String x : all.getCameraIdList()) { Integer side = all.getCameraCharacteristics(x).get(CameraCharacteristics.LENS_FACING); if (side != null && side == want) { id = x; break; } }
            if (id == null && all.getCameraIdList().length > 0) id = all.getCameraIdList()[0];
            if (id == null) { say("failed"); return; }
            CameraCharacteristics is = all.getCameraCharacteristics(id); size = size(is.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP).getOutputSizes(MediaRecorder.class)); sensor = is.get(CameraCharacteristics.SENSOR_ORIENTATION); mirrored = Integer.valueOf(CameraCharacteristics.LENS_FACING_FRONT).equals(is.get(CameraCharacteristics.LENS_FACING));
            SurfaceTexture t = view.getSurfaceTexture(); t.setDefaultBufferSize(size.getWidth(), size.getHeight()); shown = new Surface(t); fit();
            all.openCamera(id, new CameraDevice.StateCallback() {
                @Override public void onOpened(CameraDevice d) { if (mine != turn) { d.close(); return; } camera = d; look(mine, false, () -> say("ready")); }
                @Override public void onDisconnected(CameraDevice d) { fail(mine, null); }
                @Override public void onError(CameraDevice d, int e) { fail(mine, new IOException("camera " + e)); }
            }, main);
        } catch (CameraAccessException | RuntimeException e) { fail(mine, e); }
    }
    private boolean mirrored;
    /** Full HD when there is, or the biggest wide one below it. */
    static Size size(Size[] all) {
        Size best = null; for (Size s : all) { if (s.getWidth() > 1920 || s.getHeight() > 1088) continue; if (best == null || rank(s) > rank(best)) best = s; } return best == null ? all[0] : best;
    }
    private static double rank(Size s) { double wide = s.getWidth() / (double) s.getHeight(); return s.getWidth() * (double) s.getHeight() * (Math.abs(wide - 16 / 9.0) < .03 ? 10 : 1); }

    /** Shows what the camera sees, and hands it to the recorder too when there is one. */
    private void look(int mine, boolean film, Runnable then) {
        try {
            CaptureRequest.Builder b = camera.createCaptureRequest(film ? CameraDevice.TEMPLATE_RECORD : CameraDevice.TEMPLATE_PREVIEW); List<Surface> to = new ArrayList<>(); to.add(shown); if (film) to.add(taken); for (Surface s : to) b.addTarget(s);
            b.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO);
            camera.createCaptureSession(to, new CameraCaptureSession.StateCallback() {
                @Override public void onConfigured(CameraCaptureSession s) { if (mine != turn) return; try { s.setRepeatingRequest(b.build(), null, main); then.run(); } catch (CameraAccessException | RuntimeException e) { fail(mine, e); } }
                @Override public void onConfigureFailed(CameraCaptureSession s) { fail(mine, new IOException("session")); }
            }, main);
        } catch (CameraAccessException | RuntimeException e) { fail(mine, e); }
    }

    /** The recorder gets ready while the numbers count down, so it begins right on time. */
    private void begin() {
        int mine = turn; say("counting"); reader.rest();
        try {
            film = new File(getContext().getCacheDir(), "film-" + System.currentTimeMillis() + ".mp4"); int turned = getDisplay() == null ? 0 : getDisplay().getRotation() * 90; boolean voice = getContext().checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
            tape = new MediaRecorder(); if (voice) tape.setAudioSource(MediaRecorder.AudioSource.CAMCORDER); tape.setVideoSource(MediaRecorder.VideoSource.SURFACE); tape.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4); tape.setVideoEncoder(MediaRecorder.VideoEncoder.H264);
            tape.setVideoSize(size.getWidth(), size.getHeight()); tape.setVideoFrameRate(30); tape.setVideoEncodingBitRate((int) Math.max(4e6, size.getWidth() * size.getHeight() * 6.5)); tape.setOrientationHint(turned(sensor, turned, mirrored));
            if (voice) { tape.setAudioEncoder(MediaRecorder.AudioEncoder.AAC); tape.setAudioSamplingRate(48000); tape.setAudioEncodingBitRate(160000); tape.setAudioChannels(1); }
            tape.setOutputFile(film.getPath()); tape.setOnErrorListener((r, a, b) -> fail(mine, new IOException("recorder " + a))); tape.prepare(); taken = tape.getSurface(); long at = SystemClock.uptimeMillis() + wait * 1000L;
            look(mine, true, () -> count(mine, at));
        } catch (IOException | RuntimeException e) { fail(mine, e); }
    }
    static int turned(int sensor, int display, boolean front) { return front ? (sensor + display) % 360 : (sensor - display + 360) % 360; }
    private void count(int mine, long at) {
        if (mine != turn || !state.equals("counting")) return; long left = at - SystemClock.uptimeMillis();
        if (left > 0) { int n = (int) ((left + 999) / 1000); if (n != reader.count) { reader.count(n); performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); } main.postDelayed(() -> count(mine, at), 40); return; }
        reader.count(0); try { tape.start(); } catch (RuntimeException e) { fail(mine, e); return; }
        began = SystemClock.uptimeMillis(); performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); reader.roll(); say("filming");
    }
    private void cancel() { reader.count(0); if (film != null) film.delete(); film = null; if (getWindowVisibility() == VISIBLE) open(); else { shut(); state = "off"; } }

    private void finish(boolean keep) {
        if (!state.equals("filming")) return; state = "off"; reader.stop(); boolean good = SystemClock.uptimeMillis() - began > 400;
        try { tape.stop(); } catch (RuntimeException e) { good = false; }
        shut(); if (!keep) return;
        if (!good) { if (film != null) film.delete(); film = null; say("short"); if (getWindowVisibility() == VISIBLE) open(); return; }
        say("filmed"); reader.rest(); play();
    }

    // ---- what was filmed

    private void play() {
        quiet(); if (!view.isAvailable() || film == null) return;
        try {
            again = new MediaPlayer(); again.setDataSource(film.getPath()); shown = new Surface(view.getSurfaceTexture()); again.setSurface(shown); again.setLooping(true);
            again.setOnPreparedListener(p -> { across = p.getVideoWidth(); down = p.getVideoHeight(); fit(); p.start(); }); again.prepareAsync();
        } catch (IOException | RuntimeException e) { Log.w("Canvas", "Can't show the film", e); quiet(); }
    }
    private void quiet() { if (again != null) { again.release(); again = null; if (shown != null) shown.release(); shown = null; } }

    private void fit() {
        int w = view.getWidth(), h = view.getHeight(); if (w == 0 || h == 0) return;
        if (state.equals("filmed")) { if (across == 0) return; float k = Math.max(w / (float) across, h / (float) down); Matrix m = new Matrix(); m.setScale(across * k / w, down * k / h, w / 2f, h / 2f); view.setTransform(m); }
        else if (size != null) view.setTransform(CameraView.preview(w, h, size.getWidth(), size.getHeight(), sensor, getDisplay() == null ? 0 : getDisplay().getRotation()));
    }
    @Override public void onSurfaceTextureAvailable(SurfaceTexture t, int w, int h) { if (state.equals("filmed")) play(); else open(); }
    @Override public void onSurfaceTextureSizeChanged(SurfaceTexture t, int w, int h) { fit(); }
    @Override public boolean onSurfaceTextureDestroyed(SurfaceTexture t) { if (state.equals("filming")) finish(true); quiet(); shut(); return true; }
    @Override public void onSurfaceTextureUpdated(SurfaceTexture t) { }

    /** Words that roll by close to the camera, so the eyes stay on it. Drag to go back or ahead. Also the big numbers of the timer. */
    private final class Reader extends View {
        private final TextPaint ink = new TextPaint(Paint.ANTI_ALIAS_FLAG); private final Paint shade = new Paint(); private StaticLayout words; private String text = ""; private int pace = 150, count; private float at, held; private long last; private boolean rolls;
        Reader(Context c) { super(c); ink.setColor(0xffffffff); ink.setTextSize(27 * dp); ink.setTypeface(Art.face("figtree", 700, false)); }
        void set(String t, int p) { pace = p; if (t.equals(text)) return; text = t; words = null; at = 0; setContentDescription(t.isEmpty() ? null : "Words to read: " + t); setImportantForAccessibility(t.isEmpty() ? IMPORTANT_FOR_ACCESSIBILITY_NO : IMPORTANT_FOR_ACCESSIBILITY_YES); invalidate(); }
        void count(int n) { count = n; invalidate(); if (n > 0) announceForAccessibility(String.valueOf(n)); }
        void roll() { rolls = true; last = SystemClock.uptimeMillis(); invalidate(); }
        void stop() { rolls = false; }
        void rest() { rolls = false; at = 0; count = 0; invalidate(); }
        private float tall() { return Math.min(getHeight() * .36f, 270 * dp); }
        private float head() { WindowInsets i = getRootWindowInsets(); return (i == null ? 0 : i.getSystemWindowInsetTop()) + 60 * dp; }
        @Override public boolean onTouchEvent(MotionEvent e) {
            if (words == null || state.equals("filmed")) return false; if (e.getAction() == MotionEvent.ACTION_DOWN) { if (e.getY() > head() + tall()) return false; held = e.getY(); return true; }
            if (e.getAction() == MotionEvent.ACTION_MOVE) { at = Math.max(0, Math.min(words.getHeight(), at + held - e.getY())); held = e.getY(); invalidate(); } return true;
        }
        @Override protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight(); if (w == 0) return;
            if (!text.isEmpty() && !state.equals("filmed")) {
                int wide = (int) Math.min(w - 40 * dp, 560 * dp); if (words == null || words.getWidth() != wide) words = StaticLayout.Builder.obtain(text, 0, text.length(), ink, wide).setLineSpacing(0, 1.22f).setAlignment(Layout.Alignment.ALIGN_CENTER).build();
                float y = head(), t = tall(); shade.setShader(new LinearGradient(0, 0, 0, y + t, new int[]{0xc0000000, 0xa0000000, 0}, new float[]{0, .8f, 1}, Shader.TileMode.CLAMP)); c.drawRect(0, 0, w, y + t, shade); shade.setShader(null);
                c.save(); c.clipRect(0, y, w, y + t * .92f); c.translate((w - wide) / 2f, y + 14 * dp - at); words.draw(c); c.restore();
                if (rolls) { long now = SystemClock.uptimeMillis(); int n = Math.max(1, text.trim().split("\\s+").length); float speed = words.getHeight() * pace / 60000f / n; if (now - began > 900) at = Math.min(words.getHeight(), at + (now - last) * speed); last = now; postInvalidateOnAnimation(); }
            }
            if (count > 0) { float s = ink.getTextSize(); ink.setTextSize(150 * dp); ink.setTextAlign(Paint.Align.CENTER); ink.setShadowLayer(24 * dp, 0, 4 * dp, 0x80000000); c.drawText(String.valueOf(count), w / 2f, h / 2f + 52 * dp, ink); ink.clearShadowLayer(); ink.setTextAlign(Paint.Align.LEFT); ink.setTextSize(s); }
        }
    }
}

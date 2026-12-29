package dev.bloodnative.tour;

import android.media.*;
import java.io.*;
import java.nio.ByteBuffer;
import java.util.*;

/** Turns a design into an MP4 or a GIF. */
final class Film {
    interface Progress { void at(double part); }
    static final class Stopped extends IOException { Stopped() { super("stopped"); } }
    static volatile boolean stop;

    /** Every encoder asks for its own steps. One that wants multiples of 16 says no to 1080. */
    private static int fit(double v, int step) { step = Math.max(2, step); return Math.max(step * (int) Math.ceil(16.0 / step), (int) Math.round(v / step) * step); }

    /** The phone's own choice comes first, then every other one it has, with the ones that use no special chip last. */
    static List<MediaCodecInfo> encoders(String mime) {
        List<MediaCodecInfo> all = new ArrayList<>(); String first = "";
        try { MediaCodec c = MediaCodec.createEncoderByType(mime); first = c.getName(); c.release(); } catch (IOException | RuntimeException e) { /* The list may still know one. */ }
        for (MediaCodecInfo i : new MediaCodecList(MediaCodecList.REGULAR_CODECS).getCodecInfos()) if (i.isEncoder() && !i.isAlias()) for (String m : i.getSupportedTypes()) if (m.equalsIgnoreCase(mime)) all.add(i);
        String best = first; all.sort(Comparator.comparingInt(i -> i.getName().equals(best) ? 0 : i.isSoftwareOnly() ? 2 : 1));
        return all;
    }

    /** `lines` is how long the shorter side gets. Phones differ a lot in what their encoders accept, so there is always a next way to try.
     *  False when the film had to be made without its sound. */
    static boolean mp4(Reel reel, File to, int lines, int fps, Progress p) throws IOException {
        stop = false;
        List<Sounds.Track> tracks = reel.tracks(true);
        double seconds = reel.seconds(); StringBuilder why = new StringBuilder();
        // The sound is small, so it is packed first and laid between the pictures.
        Sounds.Packed sound = null;
        for (int bits : new int[]{160000, 128000, 64000}) {
            if (tracks.isEmpty() || sound != null) break;
            try { sound = Sounds.pack(tracks, 0, seconds, MediaFormat.MIMETYPE_AUDIO_AAC, 2, bits); if (sound.format == null || sound.parts.isEmpty()) sound = null; }
            catch (IOException | RuntimeException e) { android.util.Log.w("Canvas", "No sound at " + bits, e); why.append("sound: ").append(reason(e)).append("; "); }
        }
        List<MediaCodecInfo> all = encoders(MediaFormat.MIMETYPE_VIDEO_AVC);
        if (all.isEmpty()) throw new IOException("no video encoder");
        boolean tried = false;
        for (int size : new int[]{lines, 720, 480}) {
            if (size > lines || size == lines && tried) continue;
            tried = true;
            for (MediaCodecInfo one : all) for (boolean chip : new boolean[]{true, false}) {
                try { make(one, chip, reel, to, size, fps, seconds, sound, p); return tracks.isEmpty() || sound != null; }
                catch (Stopped e) { throw e; }
                catch (IOException | RuntimeException e) {
                    android.util.Log.w("Canvas", "Not with " + one.getName() + (chip ? " by chip " : " by hand ") + size, e);
                    if (why.length() < 260) why.append(one.getName()).append(chip ? " G" : " B").append(size).append(": ").append(reason(e)).append("; ");
                }
            }
        }
        throw new IOException(why.toString());
    }
    static String reason(Throwable e) {
        while (e.getCause() != null) e = e.getCause();
        String s = e instanceof MediaCodec.CodecException ? ((MediaCodec.CodecException) e).getDiagnosticInfo() : e.getMessage();
        return s == null ? e.getClass().getSimpleName() : s;
    }

    /** One try with one encoder, fed by the graphics chip or byte by byte. */
    static void make(MediaCodecInfo of, boolean chip, Reel reel, File to, int lines, int fps, double seconds, Sounds.Packed sound, Progress p) throws IOException {
        String mime = MediaFormat.MIMETYPE_VIDEO_AVC;
        MediaCodecInfo.CodecCapabilities caps = of.getCapabilitiesForType(mime); MediaCodecInfo.VideoCapabilities can = caps.getVideoCapabilities();
        int format = chip ? MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface : MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible; boolean knows = false;
        for (int c : caps.colorFormats) knows |= c == format;
        if (!knows) throw new IOException("no such input");
        double k = Math.min(lines / (double) Math.min(reel.width, reel.height), 3840 / (double) Math.max(reel.width, reel.height));
        int sx = can.getWidthAlignment(), sy = can.getHeightAlignment(), w = fit(reel.width * k, sx), h = fit(reel.height * k, sy);
        for (int i = 0; i < 12 && !can.isSizeSupported(w, h); i++) { k *= .9; w = fit(reel.width * k, sx); h = fit(reel.height * k, sy); }
        if (!can.isSizeSupported(w, h)) throw new IOException("no size, steps " + sx + "x" + sy + ", " + can.getSupportedWidths() + " by " + can.getSupportedHeights());
        MediaFormat m = MediaFormat.createVideoFormat(mime, w, h);
        m.setInteger(MediaFormat.KEY_COLOR_FORMAT, format);
        m.setInteger(MediaFormat.KEY_BIT_RATE, can.getBitrateRange().clamp((int) Math.min(24_000_000L, Math.max(1_000_000L, (long) w * h * fps / 7))));
        m.setInteger(MediaFormat.KEY_FRAME_RATE, fps); m.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1);
        MediaFormat plain = new MediaFormat(m);
        m.setInteger(MediaFormat.KEY_COLOR_STANDARD, MediaFormat.COLOR_STANDARD_BT709); m.setInteger(MediaFormat.KEY_COLOR_RANGE, MediaFormat.COLOR_RANGE_LIMITED); m.setInteger(MediaFormat.KEY_COLOR_TRANSFER, MediaFormat.COLOR_TRANSFER_SDR_VIDEO);
        MediaCodec codec = MediaCodec.createByCodecName(of.getName());
        MediaMuxer mux = null; Reel.Frames frames = null; Easel easel = null; android.view.Surface face = null; boolean begun = false;
        try {
            try { codec.configure(m, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE); }
            catch (IllegalStateException | IllegalArgumentException e) { codec.release(); codec = MediaCodec.createByCodecName(of.getName()); codec.configure(plain, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE); }
            if (chip) face = codec.createInputSurface();
            codec.start();
            if (chip) easel = new Easel(face, w, h);
            mux = new MediaMuxer(to.getPath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            frames = new Reel.Frames(reel, w, h, false);
            int count = Math.max(1, (int) Math.round(seconds * fps)), at = 0, picture = -1, heard = -1, next = 0, laid = 0;
            boolean fed = false, over = false; MediaCodec.BufferInfo info = new MediaCodec.BufferInfo(), one = new MediaCodec.BufferInfo();
            long last = System.nanoTime(), then = -1;
            while (!over) {
                if (stop) throw new Stopped();
                int i = codec.dequeueOutputBuffer(info, fed ? 5000 : 0);
                if (i == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED && !begun) {
                    picture = mux.addTrack(codec.getOutputFormat());
                    if (sound != null) heard = mux.addTrack(sound.format);
                    mux.start(); begun = true; continue;
                }
                if (i >= 0) {
                    last = System.nanoTime();
                    if (info.size > 0 && (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                        if (!begun) throw new IOException("a picture before its format");
                        // Two pictures at one moment would end the whole film.
                        info.presentationTimeUs = Math.max(info.presentationTimeUs, then + 1); then = info.presentationTimeUs;
                        next = lay(mux, heard, sound, next, then, one);
                        ByteBuffer b = codec.getOutputBuffer(i); b.position(info.offset).limit(info.offset + info.size);
                        mux.writeSampleData(picture, b, info); laid++;
                    }
                    over = (info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
                    codec.releaseOutputBuffer(i, false);
                    continue;
                }
                if (!fed) {
                    int j = chip ? 0 : codec.dequeueInputBuffer(2000);
                    if (j >= 0) {
                        if (at == count) { if (chip) codec.signalEndOfInputStream(); else codec.queueInputBuffer(j, 0, 0, at * 1_000_000L / fps, MediaCodec.BUFFER_FLAG_END_OF_STREAM); fed = true; }
                        else {
                            frames.draw(at / (double) fps);
                            if (chip) easel.show(frames.out, at * 1_000_000_000L / fps);
                            else { write(codec, j, frames.pixels(), w, h); codec.queueInputBuffer(j, 0, Math.min(w * h * 3 / 2, codec.getInputBuffer(j).capacity()), at * 1_000_000L / fps, 0); }
                            if (++at % 5 == 0) p.at(at / (double) count);
                        }
                        last = System.nanoTime();
                    }
                }
                if (System.nanoTime() - last > 15_000_000_000L) throw new IOException("stuck after " + laid + " of " + count);
            }
            // An encoder may leave out a picture now and then, but a film with holes isn't a film.
            if (laid < count * 9 / 10) throw new IOException("only " + laid + " of " + count);
            lay(mux, heard, sound, next, Long.MAX_VALUE, one);
            begun = false; mux.stop();
        } finally {
            if (frames != null) frames.close();
            if (easel != null) easel.close();
            codec.release();
            if (face != null) face.release();
            if (mux != null) { if (begun) try { mux.stop(); } catch (IllegalStateException e) { /* Not enough was written. */ } mux.release(); }
        }
    }

    private static int lay(MediaMuxer mux, int track, Sounds.Packed s, int next, long until, MediaCodec.BufferInfo one) {
        if (track < 0) return next;
        while (next < s.parts.size() && s.times.get(next) <= until) { byte[] b = s.parts.get(next); one.set(0, b.length, s.times.get(next), MediaCodec.BUFFER_FLAG_KEY_FRAME); mux.writeSampleData(track, ByteBuffer.wrap(b), one); next++; }
        return next;
    }

    private static void write(MediaCodec codec, int i, int[] px, int w, int h) throws IOException {
        Image m = codec.getInputImage(i);
        if (m == null) throw new IOException("This phone can't write video this way");
        Image.Plane[] p = m.getPlanes();
        int[] n = {w, h, p[0].getRowStride(), p[0].getPixelStride(), p[1].getRowStride(), p[1].getPixelStride()};
        ByteBuffer y = p[0].getBuffer(), u = p[1].getBuffer(), v = p[2].getBuffer();
        Fx.rows(h / 2, (a, b) -> Pixels.must(Pixels.planes(px, y, u, v, n, 2 * a, 2 * b)));
    }

    /** `side` is the shorter one. GIFs know hundredths of a second only, so 12.5 pictures a second it is. */
    static void gif(Reel reel, File to, int side, boolean clear, Progress p) throws IOException {
        stop = false;
        double k = Math.min(1, Math.min(side / (double) Math.min(reel.width, reel.height), side * 1.8 / Math.max(reel.width, reel.height))); int w = Math.max(1, (int) Math.round(reel.width * k)), h = Math.max(1, (int) Math.round(reel.height * k));
        int count = Math.max(1, (int) Math.round(reel.seconds() * 12.5));
        try (Gif.Writer out = new Gif.Writer(new BufferedOutputStream(new FileOutputStream(to)), w, h); Reel.Frames frames = new Reel.Frames(reel, w, h, clear)) {
            int[] before = null; int wait = 0;
            for (int i = 0; i < count; i++) {
                if (stop) throw new Stopped();
                frames.draw(i / 12.5);
                int[] now = frames.pixels();
                // A picture that stays the same simply stays longer.
                if (before != null && Arrays.equals(before, now) && wait < 6000) { wait += 8; continue; }
                if (before != null) out.frame(before, wait);
                before = now.clone(); wait = 8;
                if (i % 4 == 0) p.at(i / (double) count);
            }
            out.frame(before, wait);
        }
    }
}

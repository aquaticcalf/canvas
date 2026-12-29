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

    private static int even(double v) { return Math.max(16, (int) Math.round(v / 2) * 2); }

    /** `lines` is how long the shorter side gets. */
    static void mp4(Reel reel, File to, int lines, int fps, Progress p) throws IOException {
        stop = false;
        List<Sounds.Track> tracks = reel.tracks(true);
        double seconds = reel.seconds();
        // The sound is small, so it is packed first and laid between the pictures.
        Sounds.Packed sound = tracks.isEmpty() ? null : Sounds.pack(tracks, 0, seconds, MediaFormat.MIMETYPE_AUDIO_AAC, 2, 160000);
        String mime = MediaFormat.MIMETYPE_VIDEO_AVC;
        MediaCodec codec = MediaCodec.createEncoderByType(mime);
        MediaMuxer mux = null; Reel.Frames frames = null; boolean begun = false;
        try {
            MediaCodecInfo.VideoCapabilities can = codec.getCodecInfo().getCapabilitiesForType(mime).getVideoCapabilities();
            double k = Math.min(lines / (double) Math.min(reel.width, reel.height), 3840 / (double) Math.max(reel.width, reel.height));
            int w = even(reel.width * k), h = even(reel.height * k);
            for (int i = 0; i < 12 && !can.isSizeSupported(w, h); i++) { k *= .85; w = even(reel.width * k); h = even(reel.height * k); }
            if (!can.isSizeSupported(w, h)) throw new IOException("size");
            MediaFormat m = MediaFormat.createVideoFormat(mime, w, h);
            m.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible);
            m.setInteger(MediaFormat.KEY_BIT_RATE, can.getBitrateRange().clamp((int) Math.min(24_000_000L, Math.max(1_000_000L, (long) w * h * fps / 7))));
            m.setInteger(MediaFormat.KEY_FRAME_RATE, fps); m.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1);
            m.setInteger(MediaFormat.KEY_COLOR_STANDARD, MediaFormat.COLOR_STANDARD_BT709); m.setInteger(MediaFormat.KEY_COLOR_RANGE, MediaFormat.COLOR_RANGE_LIMITED); m.setInteger(MediaFormat.KEY_COLOR_TRANSFER, MediaFormat.COLOR_TRANSFER_SDR_VIDEO);
            codec.configure(m, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            codec.start();
            mux = new MediaMuxer(to.getPath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            frames = new Reel.Frames(reel, w, h, false);
            int count = Math.max(1, (int) Math.round(seconds * fps)), at = 0, picture = -1, heard = -1, next = 0;
            boolean fed = false, over = false; MediaCodec.BufferInfo info = new MediaCodec.BufferInfo(), one = new MediaCodec.BufferInfo();
            long until = System.nanoTime() + 30_000_000_000L;
            while (!over) {
                if (stop) throw new Stopped();
                if (!fed) {
                    int i = codec.dequeueInputBuffer(0);
                    if (i >= 0) {
                        if (at == count) { codec.queueInputBuffer(i, 0, 0, at * 1_000_000L / fps, MediaCodec.BUFFER_FLAG_END_OF_STREAM); fed = true; }
                        else {
                            frames.draw(at / (double) fps);
                            write(codec, i, frames.pixels(), w, h);
                            codec.queueInputBuffer(i, 0, w * h * 3 / 2, at * 1_000_000L / fps, 0);
                            if (++at % 5 == 0) p.at(at / (double) count);
                        }
                    }
                }
                int i = codec.dequeueOutputBuffer(info, fed ? 5000 : 500);
                if (i == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    picture = mux.addTrack(codec.getOutputFormat());
                    if (sound != null && sound.format != null) heard = mux.addTrack(sound.format);
                    mux.start(); begun = true;
                } else if (i >= 0) {
                    until = System.nanoTime() + 30_000_000_000L;
                    if (info.size > 0 && (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                        next = lay(mux, heard, sound, next, info.presentationTimeUs, one);
                        ByteBuffer b = codec.getOutputBuffer(i); b.position(info.offset).limit(info.offset + info.size);
                        mux.writeSampleData(picture, b, info);
                    }
                    codec.releaseOutputBuffer(i, false);
                    over = (info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
                }
                if (System.nanoTime() > until) throw new IOException("The encoder stopped");
            }
            lay(mux, heard, sound, next, Long.MAX_VALUE, one);
            mux.stop(); begun = false;
        } catch (IllegalStateException | IllegalArgumentException e) { throw new IOException(e); }
        finally {
            if (frames != null) frames.close();
            codec.release();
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

    /** GIFs know hundredths of a second only, so 12.5 pictures a second it is. */
    static void gif(Reel reel, File to, int side, boolean clear, Progress p) throws IOException {
        stop = false;
        double k = Math.min(1, side / (double) Math.max(reel.width, reel.height)); int w = Math.max(1, (int) Math.round(reel.width * k)), h = Math.max(1, (int) Math.round(reel.height * k));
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

package dev.bloodnative.tour;

import android.graphics.*;
import android.media.*;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.file.Files;

/** A moving picture, read one frame at a time. Used by one thread only. */
abstract class Clip implements Closeable {
    /** The size of a frame, upright. */
    int w, h;
    float seconds;
    /** The frame shown now, w times h. The same array is filled again for the next one. */
    int[] px;
    /** Makes px hold the frame for this moment. True when it is another frame than before. */
    abstract boolean seek(double t) throws IOException;
    @Override public void close() {}

    static Clip open(File f, String kind, int side) throws IOException { if (kind.startsWith("between:")) return new Scenes.Between(f, kind.substring(8)); if (kind.equals("made")) return new Steps.Making(f, side); return kind.equals("gif") ? new Moving(f) : new Film(f, side); }

    /** One frame as a picture, for when nothing plays. */
    static Bitmap still(File f, String kind, double t, int side) throws IOException {
        try (Clip c = open(f, kind, side)) {
            c.seek(t);
            if (c.px == null) throw new IOException("No frame in " + f);
            Bitmap b = Gif.bitmap(c.px, c.w, c.h);
            float k = Math.min(1, side / (float) Math.max(c.w, c.h));
            return k < 1 ? Bitmap.createScaledBitmap(b, Math.max(1, Math.round(c.w * k)), Math.max(1, Math.round(c.h * k)), true) : b;
        }
    }

    private static final class Moving extends Clip {
        private final Gif gif; private int shown = -1;
        Moving(File f) throws IOException { gif = new Gif(Files.readAllBytes(f.toPath())); w = gif.w; h = gif.h; seconds = gif.seconds(); }
        @Override boolean seek(double t) { int i = gif.index((float) t); if (i == shown) return false; px = gif.frame(i); shown = i; return true; }
    }

    static final class Film extends Clip {
        private final MediaExtractor in = new MediaExtractor();
        private MediaCodec codec;
        private final MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        private int turn, held = -1;
        private long heldAt, shown = Long.MIN_VALUE;
        private boolean fed, over;
        private int srcW, srcH;
        private MediaFormat out;

        Film(File f, int side) throws IOException {
            try {
                in.setDataSource(f.getPath());
                MediaFormat m = null;
                for (int i = 0; i < in.getTrackCount(); i++) { MediaFormat one = in.getTrackFormat(i); if (one.getString(MediaFormat.KEY_MIME).startsWith("video/")) { m = one; in.selectTrack(i); break; } }
                if (m == null) throw new IOException("No picture in " + f);
                turn = m.containsKey(MediaFormat.KEY_ROTATION) ? (m.getInteger(MediaFormat.KEY_ROTATION) % 360 + 360) % 360 : 0;
                srcW = m.getInteger(MediaFormat.KEY_WIDTH); srcH = m.getInteger(MediaFormat.KEY_HEIGHT);
                seconds = m.containsKey(MediaFormat.KEY_DURATION) ? m.getLong(MediaFormat.KEY_DURATION) / 1e6f : 0;
                float k = Math.min(1, side / (float) Math.max(srcW, srcH));
                int a = Math.max(1, Math.round(srcW * k)), b = Math.max(1, Math.round(srcH * k));
                boolean aside = turn == 90 || turn == 270;
                w = aside ? b : a; h = aside ? a : b;
                m.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible);
                // Newer phones can turn HDR into ordinary colours by themselves.
                if (android.os.Build.VERSION.SDK_INT >= 31) m.setInteger("color-transfer-request", MediaFormat.COLOR_TRANSFER_SDR_VIDEO);
                m.setInteger(MediaFormat.KEY_ROTATION, 0);
                codec = MediaCodec.createDecoderByType(m.getString(MediaFormat.KEY_MIME));
                codec.configure(m, null, null, 0);
                codec.start();
            } catch (IOException | RuntimeException e) { close(); throw e instanceof IOException ? (IOException) e : new IOException("Can't play " + f, e); }
        }

        @Override boolean seek(double t) throws IOException {
            long want = Math.max(0, (long) (t * 1e6)) + 500;
            try {
                // Going back, or far ahead, starts again from the nearest whole frame.
                boolean ahead = shown != Long.MIN_VALUE && want >= shown;
                if (ahead && want - shown > 1_200_000) {
                    in.seekTo(want, MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
                    restart();
                }
                else if (!ahead && shown != Long.MIN_VALUE) { in.seekTo(want, MediaExtractor.SEEK_TO_PREVIOUS_SYNC); restart(); }
                else if (shown == Long.MIN_VALUE && want > 200_000) in.seekTo(want, MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
                int best = -1; long bestAt = 0;
                while (true) {
                    if (held < 0 && !pull()) break;
                    boolean first = best < 0 && (shown == Long.MIN_VALUE || px == null);
                    if (heldAt > want && !first) break;
                    if (best >= 0) codec.releaseOutputBuffer(best, false);
                    best = held; bestAt = heldAt; held = -1;
                    if (bestAt > want) break;
                }
                if (best < 0) return false;
                try { read(best); } finally { codec.releaseOutputBuffer(best, false); }
                shown = bestAt;
                return true;
            } catch (IllegalStateException e) { throw new IOException("The video stopped", e); }
        }

        private void restart() { codec.flush(); held = -1; fed = over = false; shown = Long.MIN_VALUE; }

        /** Holds the next frame. False at the end of the film. */
        private boolean pull() throws IOException {
            long until = System.nanoTime() + 4_000_000_000L;
            while (!over) {
                if (!fed) {
                    int i = codec.dequeueInputBuffer(0);
                    if (i >= 0) {
                        int n = in.readSampleData(codec.getInputBuffer(i), 0);
                        if (n < 0) { codec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); fed = true; }
                        else { codec.queueInputBuffer(i, 0, n, in.getSampleTime(), 0); in.advance(); }
                    }
                }
                int i = codec.dequeueOutputBuffer(info, 4000);
                if (i == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) out = codec.getOutputFormat();
                if (i >= 0) {
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) over = true;
                    if (info.size > 0) { held = i; heldAt = info.presentationTimeUs; return true; }
                    codec.releaseOutputBuffer(i, false);
                }
                if (System.nanoTime() > until) throw new IOException("The video takes too long");
            }
            return false;
        }

        private void read(int i) throws IOException {
            Image m = codec.getOutputImage(i);
            if (m == null) throw new IOException("This phone can't read the video's frames");
            if (px == null) px = new int[w * h];
            Rect r = m.getCropRect(); Image.Plane[] p = m.getPlanes();
            MediaFormat f = out == null ? codec.getOutputFormat() : out;
            int kind = f.containsKey(MediaFormat.KEY_COLOR_STANDARD) ? f.getInteger(MediaFormat.KEY_COLOR_STANDARD) : 0;
            if (kind == 0) kind = Math.min(srcW, srcH) >= 700 ? 1 : 2;
            boolean full = f.containsKey(MediaFormat.KEY_COLOR_RANGE) && f.getInteger(MediaFormat.KEY_COLOR_RANGE) == MediaFormat.COLOR_RANGE_FULL;
            boolean deep = m.getFormat() == 54; // ten bits a colour, of which the upper eight are enough
            int[] n = {r.width(), r.height(), p[0].getRowStride(), p[0].getPixelStride(), p[1].getRowStride(), p[1].getPixelStride(), w, h, turn, kind, full ? 1 : 0, deep ? 1 : 0, r.left, r.top};
            ByteBuffer y = p[0].getBuffer(), u = p[1].getBuffer(), v = p[2].getBuffer();
            Fx.rows(h, (a, b) -> Pixels.must(Pixels.frame(y, u, v, px, n, a, b)));
            m.close();
        }

        @Override public void close() {
            if (codec != null) { try { codec.stop(); } catch (IllegalStateException e) { /* It had stopped already. */ } codec.release(); codec = null; }
            in.release();
        }
    }

    /** What a file is: width and height upright, seconds, and whether it has sound. Null when it isn't a video. */
    static float[] facts(File f) {
        MediaExtractor in = new MediaExtractor();
        try {
            in.setDataSource(f.getPath());
            float[] out = {0, 0, 0, 0};
            for (int i = 0; i < in.getTrackCount(); i++) {
                MediaFormat m = in.getTrackFormat(i); String mime = m.getString(MediaFormat.KEY_MIME);
                float s = m.containsKey(MediaFormat.KEY_DURATION) ? m.getLong(MediaFormat.KEY_DURATION) / 1e6f : 0;
                if (mime.startsWith("video/") && out[0] == 0) {
                    int turn = m.containsKey(MediaFormat.KEY_ROTATION) ? m.getInteger(MediaFormat.KEY_ROTATION) : 0; boolean aside = turn % 180 != 0;
                    int a = m.getInteger(MediaFormat.KEY_WIDTH), b = m.getInteger(MediaFormat.KEY_HEIGHT);
                    out[0] = aside ? b : a; out[1] = aside ? a : b; out[2] = Math.max(out[2], s);
                } else if (mime.startsWith("audio/")) { out[3] = 1; if (out[0] == 0) out[2] = Math.max(out[2], s); }
            }
            return out[0] > 0 || out[3] > 0 ? out : null;
        } catch (IOException | RuntimeException e) { return null; }
        finally { in.release(); }
    }
}

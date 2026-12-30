package dev.bloodnative.tour;

import android.media.*;
import java.io.*;
import java.nio.*;
import java.nio.channels.FileChannel;
import java.util.*;
import org.json.*;

/** Everything that can be heard. Sounds are unpacked once into plain samples, 48000 a second, left and right, so any moment can be reached at once. */
final class Sounds {
    static final int RATE = 48000;
    private static File room;
    static void open(android.content.Context c) { room = new File(c.getCacheDir(), "sound"); }

    /** A sound without its packing. */
    static final class Pcm {
        final ShortBuffer of; final int frames;
        /** The loudest sample of every hundredth of a second, for drawing. */
        final byte[] peaks;
        Pcm(ShortBuffer of) {
            this.of = of; frames = of.limit() / 2;
            peaks = new byte[frames / (RATE / 100) + 1];
            int step = RATE / 100;
            for (int i = 0; i < peaks.length; i++) { int most = 0; for (int j = i * step; j < Math.min(frames, (i + 1) * step); j += 8) most = Math.max(most, Math.abs((int) of.get(2 * j))); peaks[i] = (byte) Math.min(127, most >> 8); }
        }
        float seconds() { return frames / (float) RATE; }
    }

    private static final Map<String, Pcm> ready = new LinkedHashMap<>(8, .75f, true);
    private static final Set<String> silent = new HashSet<>();
    private static final Set<String> busy = new HashSet<>();

    private static String key(File f) { return Integer.toHexString(f.getPath().hashCode()) + "-" + Long.toString(f.length(), 36) + "-" + Long.toString(f.lastModified(), 36); }

    /** The sound if it was unpacked before. Never waits. */
    static Pcm peek(File f) { synchronized (ready) { return ready.get(key(f)); } }

    /** Unpacks in the background and calls done on the UI thread. */
    static void prepare(File f, Runnable done) {
        String k = key(f);
        synchronized (ready) { if (ready.containsKey(k) || silent.contains(k) || !busy.add(k)) return; }
        Photos.run(() -> { get(f); synchronized (ready) { busy.remove(k); } if (done != null) new android.os.Handler(android.os.Looper.getMainLooper()).post(done); });
    }

    /** The sound as another voice. Without one it is the sound itself. */
    static Pcm peek(File f, String voice) { if (voice.isEmpty()) return peek(f); synchronized (ready) { return ready.get(key(f) + voice); } }
    static void prepare(File f, String voice, Runnable done) {
        if (voice.isEmpty()) { prepare(f, done); return; }
        String k = key(f) + voice;
        synchronized (ready) { if (ready.containsKey(k) || silent.contains(k) || !busy.add(k)) return; }
        Photos.run(() -> { get(f, voice); synchronized (ready) { busy.remove(k); } if (done != null) new android.os.Handler(android.os.Looper.getMainLooper()).post(done); });
    }
    static Pcm get(File f, String voice) {
        Pcm plain = get(f); if (voice.isEmpty() || plain == null) return plain;
        String k = key(f) + voice;
        synchronized (ready) { Pcm p = ready.get(k); if (p != null) return p; }
        try {
            File at = new File(room, k + ".pcm");
            if (!at.exists()) { room.mkdirs(); File next = new File(room, k + "." + Thread.currentThread().getId()); try { if (voice.equals("clean")) Brain.wait(() -> { Clean.voice(plain, Brain.model("clean"), next); return 0; }); else Beat.voice(plain, voice, next); if (!next.renameTo(at)) throw new IOException("Could not keep " + at); } finally { next.delete(); } }
            Pcm made; try (FileChannel c = new RandomAccessFile(at, "r").getChannel()) { made = new Pcm(c.map(FileChannel.MapMode.READ_ONLY, 0, at.length()).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()); }
            synchronized (ready) { ready.put(k, made); } return made;
        } catch (IOException | RuntimeException e) { android.util.Log.w("Canvas", "No other voice for " + f, e); return plain; }
    }

    /** The samples of a sound file or of a video. Null when there is nothing to hear. */
    static Pcm get(File f) {
        String k = key(f);
        synchronized (ready) { Pcm p = ready.get(k); if (p != null || silent.contains(k)) return p; }
        Pcm made = null;
        try {
            File at = new File(room, k + ".pcm");
            if (!at.exists()) { room.mkdirs(); tidy(); File next = new File(room, k + "." + Thread.currentThread().getId()); try { unpack(f, next); if (!next.renameTo(at)) throw new IOException("Could not keep " + at); } finally { next.delete(); } }
            else at.setLastModified(System.currentTimeMillis());
            if (at.length() >= 4) try (FileChannel c = new RandomAccessFile(at, "r").getChannel()) { made = new Pcm(c.map(FileChannel.MapMode.READ_ONLY, 0, at.length()).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()); }
        } catch (IOException | RuntimeException e) { android.util.Log.w("Canvas", "No sound in " + f, e); }
        synchronized (ready) {
            if (made == null) silent.add(k); else ready.put(k, made);
            Iterator<String> old = ready.keySet().iterator();
            while (ready.size() > 24) { old.next(); old.remove(); }
        }
        return made;
    }

    /** Unpacked songs are big, so the ones not used for longest go first. */
    private static void tidy() {
        File[] all = room.listFiles(); if (all == null) return;
        Arrays.sort(all, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
        long sum = 0; for (File f : all) { sum += f.length(); if (sum > 400L << 20) f.delete(); }
    }

    private static void unpack(File f, File to) throws IOException {
        if (f.getName().endsWith(".wav") && wave(f, to)) return;
        MediaExtractor in = new MediaExtractor(); MediaCodec codec = null;
        try (Samples out = new Samples(new BufferedOutputStream(new FileOutputStream(to), 1 << 16))) {
            in.setDataSource(f.getPath());
            MediaFormat m = null;
            for (int i = 0; i < in.getTrackCount(); i++) { MediaFormat one = in.getTrackFormat(i); if (one.getString(MediaFormat.KEY_MIME).startsWith("audio/")) { m = one; in.selectTrack(i); break; } }
            if (m == null) return;
            codec = MediaCodec.createDecoderByType(m.getString(MediaFormat.KEY_MIME));
            codec.configure(m, null, null, 0); codec.start();
            out.format(m);
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            boolean fed = false; long until = System.nanoTime() + 20_000_000_000L; boolean first = true;
            while (true) {
                if (!fed) {
                    int i = codec.dequeueInputBuffer(2000);
                    if (i >= 0) {
                        int n = in.readSampleData(codec.getInputBuffer(i), 0);
                        if (n < 0) { codec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); fed = true; }
                        else { codec.queueInputBuffer(i, 0, n, in.getSampleTime(), 0); in.advance(); }
                    }
                }
                int i = codec.dequeueOutputBuffer(info, 2000);
                if (i == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) out.format(codec.getOutputFormat());
                if (i >= 0) {
                    until = System.nanoTime() + 20_000_000_000L;
                    // A video's sound can start a little after its picture.
                    if (first && info.size > 0) { first = false; out.quiet(info.presentationTimeUs); }
                    ByteBuffer b = codec.getOutputBuffer(i); b.position(info.offset).limit(info.offset + info.size);
                    out.add(b.order(ByteOrder.nativeOrder()));
                    codec.releaseOutputBuffer(i, false);
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break;
                }
                if (System.nanoTime() > until) throw new IOException("The sound takes too long");
            }
        } catch (IllegalStateException | IllegalArgumentException e) { throw new IOException(e); }
        finally { if (codec != null) codec.release(); in.release(); }
    }

    /** Plain samples need no decoder. False for the kinds of WAV that do. */
    private static boolean wave(File f, File to) throws IOException {
        try (RandomAccessFile in = new RandomAccessFile(f, "r"); FileChannel c = in.getChannel()) {
            ByteBuffer b = c.map(FileChannel.MapMode.READ_ONLY, 0, Math.min(Integer.MAX_VALUE, c.size())).order(ByteOrder.LITTLE_ENDIAN); if (b.limit() < 44 || b.getInt(0) != 0x46464952 || b.getInt(8) != 0x45564157) return false; int at = 12, many = 0, rate = 0;
            while (at + 8 <= b.limit()) {
                int id = b.getInt(at), n = b.getInt(at + 4); at += 8; if (id == 0x20746d66) { if (b.getShort(at) != 1 || b.getShort(at + 14) != 16) return false; many = b.getShort(at + 2); rate = b.getInt(at + 4); }
                else if (id == 0x61746164) { if (many < 1 || rate < 4000) return false; if (n < 0 || at + n > b.limit()) n = b.limit() - at; b.position(at).limit(at + n - n % (2 * many)); try (Samples out = new Samples(new BufferedOutputStream(new FileOutputStream(to), 1 << 16))) { out.rate = rate; out.many = many; out.add(b); } return true; } if (n < 0) return false; at += n + (n & 1);
            }
            return false;
        }
    }
    /** One channel as a WAV file. */
    static void write(float[] x, int rate, File to) throws IOException {
        ByteBuffer b = ByteBuffer.allocate(44 + 2 * x.length).order(ByteOrder.LITTLE_ENDIAN); b.putInt(0x46464952).putInt(36 + 2 * x.length).putInt(0x45564157).putInt(0x20746d66).putInt(16).putShort((short) 1).putShort((short) 1).putInt(rate).putInt(2 * rate).putShort((short) 2).putShort((short) 16).putInt(0x61746164).putInt(2 * x.length); for (float v : x) b.putShort(clip(v * 32767)); java.nio.file.Files.write(to.toPath(), b.array());
    }
    /** Raw samples, left and right, packed small. When the phone can't pack, they stay as big as they are. */
    static File keep(File raw, File home, String name) throws IOException {
        File to = new File(home, Magic.name(name, ".m4a")); Pcm p; try (FileChannel c = new RandomAccessFile(raw, "r").getChannel()) { p = new Pcm(c.map(FileChannel.MapMode.READ_ONLY, 0, raw.length() / 4 * 4).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()); }
        try {
            Track t = new Track(); t.pcm = p; t.to = t.end = p.seconds(); Packed s = pack(Collections.singletonList(t), 0, t.to, MediaFormat.MIMETYPE_AUDIO_AAC, 2, 160000); if (s.format == null || s.parts.isEmpty()) throw new IOException("nothing packed"); MediaMuxer m = new MediaMuxer(to.getPath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            try { int k = m.addTrack(s.format); m.start(); MediaCodec.BufferInfo one = new MediaCodec.BufferInfo(); for (int i = 0; i < s.parts.size(); i++) { byte[] b = s.parts.get(i); one.set(0, b.length, s.times.get(i), MediaCodec.BUFFER_FLAG_KEY_FRAME); m.writeSampleData(k, ByteBuffer.wrap(b), one); } m.stop(); } finally { m.release(); } return to;
        } catch (IOException | RuntimeException e) {
            android.util.Log.w("Canvas", "Kept as it is", e); to.delete(); File wav = new File(home, Magic.name(name, ".wav")); int n = (int) raw.length(); ByteBuffer b = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN); b.putInt(0x46464952).putInt(36 + n).putInt(0x45564157).putInt(0x20746d66).putInt(16).putShort((short) 1).putShort((short) 2).putInt(RATE).putInt(4 * RATE).putShort((short) 4).putShort((short) 16).putInt(0x61746164).putInt(n); try (OutputStream o = new BufferedOutputStream(new FileOutputStream(wav)); InputStream i = new FileInputStream(raw)) { o.write(b.array()); byte[] q = new byte[1 << 16]; for (int k; (k = i.read(q)) > 0; ) o.write(q, 0, k); } return wav;
        }
    }

    /** Turns whatever a decoder gives into 48000 samples a second, left and right. */
    static final class Samples implements Closeable {
        private final OutputStream out; private int rate = RATE, many = 2; private boolean real;
        private double at = 0; private final float[] l = new float[4], r = new float[4]; private boolean begun;
        private final byte[] b = new byte[8192]; private int n;
        Samples(OutputStream out) { this.out = out; }
        void format(MediaFormat m) {
            if (m.containsKey(MediaFormat.KEY_SAMPLE_RATE)) rate = m.getInteger(MediaFormat.KEY_SAMPLE_RATE);
            if (m.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) many = Math.max(1, m.getInteger(MediaFormat.KEY_CHANNEL_COUNT));
            real = m.containsKey(MediaFormat.KEY_PCM_ENCODING) && m.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT;
        }
        void quiet(long us) throws IOException { for (long i = Math.min(us, 10_000_000) * RATE / 1_000_000; i > 0; i--) write(0, 0); }
        void add(ByteBuffer in) throws IOException {
            int size = real ? 4 : 2;
            while (in.remaining() >= size * many) {
                int p = in.position(); float a = read(in, p), c = many > 1 ? read(in, p + size) : a;
                // The middle of surround sound is where people talk.
                if (many >= 6) { float mid = read(in, p + 2 * size) * .7f; a = a * .7f + mid; c = c * .7f + mid; }
                in.position(p + size * many);
                push(a, c);
            }
        }
        private float read(ByteBuffer in, int p) { return real ? in.getFloat(p) * 32767 : in.getShort(p); }
        private void push(float a, float c) throws IOException {
            if (rate == RATE) { write(a, c); return; }
            if (!begun) { begun = true; Arrays.fill(l, a); Arrays.fill(r, c); }
            System.arraycopy(l, 1, l, 0, 3); System.arraycopy(r, 1, r, 0, 3); l[3] = a; r[3] = c;
            double step = rate / (double) RATE;
            while (at < 1) { write(curve(l, (float) at), curve(r, (float) at)); at += step; }
            at -= 1;
        }
        private static float curve(float[] p, float t) { return p[1] + .5f * t * (p[2] - p[0] + t * (2 * p[0] - 5 * p[1] + 4 * p[2] - p[3] + t * (3 * (p[1] - p[2]) + p[3] - p[0]))); }
        private void write(float a, float c) throws IOException {
            int x = Math.round(Math.max(-32768, Math.min(32767, a))), y = Math.round(Math.max(-32768, Math.min(32767, c)));
            b[n++] = (byte) x; b[n++] = (byte) (x >> 8); b[n++] = (byte) y; b[n++] = (byte) (y >> 8);
            if (n == b.length) { out.write(b); n = 0; }
        }
        @Override public void close() throws IOException { out.write(b, 0, n); n = 0; out.close(); }
    }

    // ---- mixing

    /** One sound on the timeline. All times are in seconds. */
    static final class Track {
        Pcm pcm; double at, end, from, to, speed = 1, fadeIn, fadeOut; float volume = 1; boolean again, talk, duck; float[] ramp, gain;
    }

    /** Music that was asked to gets out of the way while someone talks. */
    static void duck(List<Track> all, double seconds) {
        boolean any = false; for (Track t : all) any |= t.duck; if (!any) return;
        int n = (int) (seconds * 100) + 2; float[] gain = new float[n]; Arrays.fill(gain, 1);
        for (Track t : all) if (t.talk && t.pcm != null && !t.duck) {
            double length = Math.max(.02, t.to - t.from);
            for (int i = Math.max(0, (int) (t.at * 100)); i < Math.min(n, t.end * 100); i++) { double p = (i / 100.0 - t.at) * t.speed; if (p >= length) { if (!t.again) break; p %= length; } if (t.ramp != null) p = Beat.along(t.ramp, p / length) * length; int k = (int) ((t.from + p) * 100); if (k < t.pcm.peaks.length && t.pcm.peaks[k] * t.volume > 6) for (int j = Math.max(0, i - 12); j < Math.min(n, i + 35); j++) gain[j] = .22f; }
        }
        // It goes down quickly and comes back slowly.
        for (int i = 1; i < n; i++) gain[i] = Math.min(gain[i], gain[i - 1] + .012f); for (int i = n - 2; i >= 0; i--) gain[i] = Math.min(gain[i], gain[i + 1] + .05f);
        for (Track t : all) if (t.duck) t.gain = gain;
    }

    /** Adds everything that sounds from sample `start` on into `out`, left and right. */
    static void mix(List<Track> tracks, long start, float[] out, int frames) {
        Arrays.fill(out, 0, 2 * frames, 0);
        for (Track t : tracks) {
            if (t.pcm == null || t.volume <= 0) continue;
            long a = Math.max(start, Math.round(t.at * RATE)), b = Math.min(start + frames, Math.round(t.end * RATE));
            double length = Math.max(.02, t.to - t.from) * RATE, first = t.from * RATE; ShortBuffer s = t.pcm.of; int last = t.pcm.frames - 1;
            for (long i = a; i < b; i++) {
                double since = i / (double) RATE - t.at, p = (i - t.at * RATE) * t.speed;
                if (p < 0) p = 0;
                if (p >= length) { if (!t.again) break; p %= length; }
                if (t.ramp != null) p = Beat.along(t.ramp, p / length) * length;
                p += first;
                int k = (int) p; if (k >= last) continue;
                float v = t.volume;
                if (t.gain != null) { double g = i / (double) (RATE / 100); int j = (int) g; if (j + 1 < t.gain.length) v *= t.gain[j] + (t.gain[j + 1] - t.gain[j]) * (float) (g - j); }
                if (t.fadeIn > 0 && since < t.fadeIn) v *= since / t.fadeIn;
                double left = t.end - t.at - since; if (t.fadeOut > 0 && left < t.fadeOut) v *= left / t.fadeOut;
                int o = (int) (i - start) * 2; float f = (float) (p - k);
                if (f < 1e-4f) { out[o] += s.get(2 * k) * v; out[o + 1] += s.get(2 * k + 1) * v; }
                else { out[o] += (s.get(2 * k) * (1 - f) + s.get(2 * k + 2) * f) * v; out[o + 1] += (s.get(2 * k + 1) * (1 - f) + s.get(2 * k + 3) * f) * v; }
            }
        }
        // Loud moments bend softly where they would otherwise crackle.
        for (int i = 0; i < 2 * frames; i++) { float v = out[i], m = Math.abs(v); if (m > 26000) out[i] = Math.signum(v) * (26000 + 6700 * (float) Math.tanh((m - 26000) / 6700)); }
    }

    // ---- packing

    static final class Packed { MediaFormat format; final List<byte[]> parts = new ArrayList<>(); final List<Long> times = new ArrayList<>(); }

    /** Packs the mix from `from` to `to` seconds, as AAC for videos or as Opus for stickers. */
    static Packed pack(List<Track> tracks, double from, double to, String mime, int channels, int bits) throws IOException {
        MediaCodec codec = MediaCodec.createEncoderByType(mime);
        try {
            MediaFormat m = MediaFormat.createAudioFormat(mime, RATE, channels);
            m.setInteger(MediaFormat.KEY_BIT_RATE, bits); m.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384);
            if (mime.equals(MediaFormat.MIMETYPE_AUDIO_AAC)) m.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC);
            codec.configure(m, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE); codec.start();
            Packed out = new Packed(); MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            long start = Math.round(from * RATE), total = Math.round((to - from) * RATE), done = 0; float[] mixed = new float[2 * 960]; boolean fed = false;
            long until = System.nanoTime() + 20_000_000_000L;
            while (true) {
                if (!fed) {
                    int i = codec.dequeueInputBuffer(2000);
                    if (i >= 0) {
                        // Phones differ in how much they take at once.
                        ShortBuffer b = codec.getInputBuffer(i).order(ByteOrder.nativeOrder()).asShortBuffer();
                        int n = (int) Math.min(Math.min(960, b.capacity() / channels), total - done);
                        if (n <= 0) { codec.queueInputBuffer(i, 0, 0, done * 1_000_000 / RATE, MediaCodec.BUFFER_FLAG_END_OF_STREAM); fed = true; }
                        else {
                            mix(tracks, start + done, mixed, n);
                            for (int j = 0; j < n; j++) { if (channels == 1) b.put(clip((mixed[2 * j] + mixed[2 * j + 1]) / 2)); else { b.put(clip(mixed[2 * j])); b.put(clip(mixed[2 * j + 1])); } }
                            codec.queueInputBuffer(i, 0, 2 * n * channels, done * 1_000_000 / RATE, 0); done += n;
                        }
                    }
                }
                int i = codec.dequeueOutputBuffer(info, 2000);
                if (i == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) out.format = codec.getOutputFormat();
                if (i >= 0) {
                    until = System.nanoTime() + 20_000_000_000L;
                    if (info.size > 0 && (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) { byte[] b = new byte[info.size]; ByteBuffer o = codec.getOutputBuffer(i); o.position(info.offset); o.get(b); out.parts.add(b); out.times.add(out.times.isEmpty() ? Math.max(0, info.presentationTimeUs) : Math.max(info.presentationTimeUs, out.times.get(out.times.size() - 1) + 1)); }
                    codec.releaseOutputBuffer(i, false);
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) return out;
                }
                if (System.nanoTime() > until) throw new IOException("Packing the sound takes too long");
            }
        } catch (RuntimeException e) { throw new IOException(e); }
        finally { codec.release(); }
    }
    private static short clip(float v) { return (short) Math.max(-32768, Math.min(32767, Math.round(v))); }

    // ---- Ogg, the box Opus comes in

    /** How many samples a packet of Opus holds. The first byte says it. */
    static int length(byte[] p) {
        int c = p[0] >> 3 & 31, one = c < 12 ? new int[]{480, 960, 1920, 2880}[c & 3] : c < 16 ? 480 << (c & 1) : 120 << (c & 3), n = p[0] & 3;
        return one * (n == 0 ? 1 : n < 3 ? 2 : p[1] & 63);
    }

    /** One after the other without a gap, as WhatsApp asks for. */
    static void ogg(List<byte[]> packets, int channels, int skip, long total, OutputStream out) throws IOException {
        int serial = 0x43616c66; int[] page = {0};
        byte[] head = {'O', 'p', 'u', 's', 'H', 'e', 'a', 'd', 1, (byte) channels, (byte) skip, (byte) (skip >> 8), (byte) 0x80, (byte) 0xbb, 0, 0, 0, 0, 0};
        page(out, Collections.singletonList(head), 0, 2, serial, page);
        ByteArrayOutputStream tags = new ByteArrayOutputStream(); tags.write("OpusTags".getBytes("US-ASCII")); byte[] who = "Calf Canvas".getBytes("US-ASCII"); tags.write(new byte[]{(byte) who.length, 0, 0, 0}); tags.write(who); tags.write(new byte[4]);
        page(out, Collections.singletonList(tags.toByteArray()), 0, 0, serial, page);
        long at = 0; List<byte[]> now = new ArrayList<>(); int laces = 0;
        for (int i = 0; i < packets.size(); i++) {
            byte[] p = packets.get(i); at += length(p); now.add(p); laces += p.length / 255 + 1;
            boolean last = i == packets.size() - 1 || at >= total + skip;
            if (last || laces > 200 || now.size() >= 25) { page(out, now, last ? Math.min(at, total + skip) : at, last ? 4 : 0, serial, page); now.clear(); laces = 0; }
            if (last) return;
        }
    }
    private static final int[] CRC = new int[256];
    static { for (int i = 0; i < 256; i++) { int r = i << 24; for (int k = 0; k < 8; k++) r = r << 1 ^ (r < 0 ? 0x04c11db7 : 0); CRC[i] = r; } }
    private static void page(OutputStream out, List<byte[]> packets, long at, int flags, int serial, int[] number) throws IOException {
        ByteArrayOutputStream laces = new ByteArrayOutputStream(), body = new ByteArrayOutputStream();
        for (byte[] p : packets) { int n = p.length; while (n >= 255) { laces.write(255); n -= 255; } laces.write(n); body.write(p); }
        ByteBuffer b = ByteBuffer.allocate(27 + laces.size() + body.size()).order(ByteOrder.LITTLE_ENDIAN);
        b.put("OggS".getBytes("US-ASCII")).put((byte) 0).put((byte) flags).putLong(at).putInt(serial).putInt(number[0]++).putInt(0).put((byte) laces.size()).put(laces.toByteArray()).put(body.toByteArray());
        int crc = 0; for (byte x : b.array()) crc = crc << 8 ^ CRC[(crc >>> 24 ^ x) & 255];
        b.putInt(22, crc); out.write(b.array());
    }

    // ---- your voice

    private static MediaRecorder mic; private static File into; private static long since;
    static boolean recording() { return mic != null; }
    static float recorded() { return mic == null ? 0 : (android.os.SystemClock.elapsedRealtime() - since) / 1000f; }
    static float loud() { try { return mic == null ? 0 : mic.getMaxAmplitude() / 32767f; } catch (RuntimeException e) { return 0; } }

    @SuppressWarnings("deprecation")
    static void record(File to) throws IOException {
        drop();
        to.getParentFile().mkdirs();
        MediaRecorder m = new MediaRecorder();
        try {
            m.setAudioSource(MediaRecorder.AudioSource.MIC); m.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4); m.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
            m.setAudioSamplingRate(RATE); m.setAudioChannels(1); m.setAudioEncodingBitRate(128000); m.setOutputFile(to.getPath());
            m.prepare(); m.start();
        } catch (IOException | RuntimeException e) { m.release(); to.delete(); throw new IOException("The microphone is busy", e); }
        mic = m; into = to; since = android.os.SystemClock.elapsedRealtime();
    }
    /** Ends the recording. Null when there was too little of it. */
    static File recordEnd() {
        if (mic == null) return null;
        MediaRecorder m = mic; File f = into; mic = null; into = null;
        try { m.stop(); return f; } catch (RuntimeException e) { f.delete(); return null; } finally { m.release(); }
    }
    static void drop() { File f = recordEnd(); if (f != null) f.delete(); }

    /** The sounds of a design as tracks. Clips bring their own sound, see Reel. */
    static List<Track> tracks(JSONArray list, File home, boolean wait) {
        List<Track> out = new ArrayList<>();
        for (int i = 0; list != null && i < list.length(); i++) {
            JSONObject o = list.optJSONObject(i); if (o == null) continue;
            File f = new File(home, o.optString("src")); String voice = o.optString("voice"); Pcm p = wait ? get(f, voice) : peek(f, voice);
            if (p == null) { if (!wait) prepare(f, voice, null); continue; }
            Track t = new Track(); t.pcm = p; t.talk = o.optString("kind").equals("voice"); t.duck = o.optBoolean("duck"); t.at = o.optDouble("at"); t.from = o.optDouble("from"); t.to = o.optDouble("to"); t.volume = (float) o.optDouble("volume", 1); t.fadeIn = o.optDouble("fade_in"); t.fadeOut = o.optDouble("fade_out");
            t.end = t.at + t.to - t.from;
            out.add(t);
        }
        return out;
    }
}

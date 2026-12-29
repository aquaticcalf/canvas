package dev.bloodnative.tour;

import ai.onnxruntime.*;
import java.io.*;
import java.nio.*;
import java.util.*;

/** Follows something through a video with EdgeTAM. It looks at a frame, remembers what it saw, and finds the same thing in the next one. */
final class Follow {
    private static final int SEE = 1024, CELLS = 64, N = CELLS * CELLS, DEEP = 256, MEM = 64, BLOCK = 512, KEEP = 6, HINTS = 15;
    static final int SIDE = 256;
    private final OrtEnvironment env = OrtEnvironment.getEnvironment();
    private final OrtSession eyes, hand, recall, store;
    /** How long ago a memory is, and what stands for having none. */
    private final float[] ago = new float[7 * MEM], none = new float[DEEP];
    private static final class Seen { float[] what = new float[BLOCK * MEM], where = new float[BLOCK * MEM], hint = new float[DEEP]; }
    private Seen first; private final Deque<Seen> lately = new ArrayDeque<>(), hints = new ArrayDeque<>();
    /** How well it was found, below zero when it is hidden. */
    float sure;

    Follow(OrtSession eyes, OrtSession hand, OrtSession recall, OrtSession store, ByteBuffer facts) { this.eyes = eyes; this.hand = hand; this.recall = recall; this.store = store; FloatBuffer f = facts.order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer(); f.get(ago); f.get(none); }

    private OnnxTensor tensor(float[] v, long... shape) throws OrtException { FloatBuffer b = Brain.floats(v.length); b.put(v).rewind(); return OnnxTensor.createTensor(env, b, shape); }
    private static float[] floats(OrtSession.Result r, String name) throws OrtException { FloatBuffer b = ((OnnxTensor) r.get(name).get()).getFloatBuffer(); float[] v = new float[b.remaining()]; b.get(v); return v; }

    /** Finds it in the next frame. Points are only needed for the first: x, y from 0 to 1, and whether it is part of it. Gives 256 by 256 values, above zero where it is. */
    float[] next(int[] px, int w, int h, List<float[]> points) throws OrtException {
        FloatBuffer in = Brain.floats(3 * SEE * SEE); float[] mean = {.485f, .456f, .406f}, dev = {.229f, .224f, .225f}, plane = new float[SEE * SEE]; float kx = w / (float) SEE, ky = h / (float) SEE;
        for (int q = 0; q < 3; q++) {
            int s = 16 - 8 * q; float m = mean[q], d = dev[q];
            Fx.rows(SEE, (a, b) -> { for (int y = a; y < b; y++) { float fy = Math.max(0, Math.min(h - 1, (y + .5f) * ky - .5f)); int y0 = (int) fy, y1 = Math.min(h - 1, y0 + 1); fy -= y0;
                for (int x = 0; x < SEE; x++) { float fx = Math.max(0, Math.min(w - 1, (x + .5f) * kx - .5f)); int x0 = (int) fx, x1 = Math.min(w - 1, x0 + 1); fx -= x0; float t = (px[y0 * w + x0] >> s & 255) * (1 - fx) + (px[y0 * w + x1] >> s & 255) * fx, u = (px[y1 * w + x0] >> s & 255) * (1 - fx) + (px[y1 * w + x1] >> s & 255) * fx; plane[y * SEE + x] = ((t + (u - t) * fy) / 255 - m) / d; } } });
            in.put(plane);
        }
        in.rewind();
        try (OnnxTensor picture = OnnxTensor.createTensor(env, in, new long[]{1, 3, SEE, SEE}); OrtSession.Result seen = eyes.run(Collections.singletonMap("pixel_values", picture))) {
            OnnxTensor fine = (OnnxTensor) seen.get("feats0").get(), middle = (OnnxTensor) seen.get("feats1").get(), top = (OnnxTensor) seen.get("feats2").get(); float[] now = floats(seen, "feats2"), with;
            boolean begins = first == null;
            if (begins) { with = now.clone(); for (int c = 0; c < DEEP; c++) for (int i = 0; i < N; i++) with[c * N + i] += none[c]; }
            else with = remember(turned(now), turned(floats(seen, "pos2")));
            int n = begins ? points.size() : 1; float[] at = new float[2 * n]; IntBuffer kind = ByteBuffer.allocateDirect(4 * n).order(ByteOrder.nativeOrder()).asIntBuffer();
            for (int i = 0; i < n; i++) { if (begins) { at[2 * i] = points.get(i)[0] * SEE; at[2 * i + 1] = points.get(i)[1] * SEE; } kind.put(begins ? points.get(i)[2] > 0 ? 1 : 0 : -1); }
            kind.rewind(); Map<String, OnnxTensor> feed = new HashMap<>();
            try (OnnxTensor f = tensor(with, 1, DEEP, CELLS, CELLS); OnnxTensor p = tensor(at, 1, 1, n, 2); OnnxTensor k = OnnxTensor.createTensor(env, kind, new long[]{1, 1, n})) {
                feed.put("feats0", fine); feed.put("feats1", middle); feed.put("feats2", f); feed.put("input_points", p); feed.put("input_labels", k);
                try (OrtSession.Result r = hand.run(feed)) {
                    float[] masks = floats(r, "pred_masks"), scores = floats(r, "iou_scores"), hint = floats(r, "object_pointer"); sure = floats(r, "object_score_logits")[0];
                    int best = 0; for (int i = 1; i < scores.length; i++) if (scores[i] > scores[best]) best = i;
                    int many = masks.length / (SIDE * SIDE); if (many == 1) best = 0; float[] mask = Arrays.copyOfRange(masks, best * SIDE * SIDE, (best + 1) * SIDE * SIDE); if (hint.length > DEEP) hint = Arrays.copyOfRange(hint, best * DEEP, (best + 1) * DEEP);
                    if (sure <= 0) Arrays.fill(mask, -1024);
                    keep(top, mask, hint, begins); return mask;
                }
            }
        }
    }

    /** Rows of places instead of rows of kinds. */
    private static float[] turned(float[] v) { float[] o = new float[v.length]; Fx.rows(N, (a, b) -> { for (int i = a; i < b; i++) for (int c = 0; c < DEEP; c++) o[i * DEEP + c] = v[c * N + i]; }); return o; }

    private float[] remember(float[] now, float[] where) throws OrtException {
        int n = 1 + lately.size(), m = 1 + hints.size(); float[] what = new float[n * BLOCK * MEM], place = new float[what.length], hint = new float[m * DEEP]; int i = 0;
        List<Seen> all = new ArrayList<>(); all.add(first); all.addAll(lately);
        for (Seen s : all) {
            // The first frame is the one that counts as longest ago.
            int back = i == 0 ? 6 : lately.size() - i; System.arraycopy(s.what, 0, what, i * BLOCK * MEM, BLOCK * MEM); for (int k = 0; k < BLOCK * MEM; k++) place[i * BLOCK * MEM + k] = s.where[k] + ago[back * MEM + k % MEM]; i++;
        }
        System.arraycopy(first.hint, 0, hint, 0, DEEP); i = 1; for (Iterator<Seen> k = hints.descendingIterator(); k.hasNext(); ) System.arraycopy(k.next().hint, 0, hint, i++ * DEEP, DEEP);
        Map<String, OnnxTensor> feed = new HashMap<>();
        try (OnnxTensor a = tensor(now, N, 1, DEEP); OnnxTensor b = tensor(where, N, 1, DEEP); OnnxTensor c = tensor(what, n * BLOCK, 1, MEM); OnnxTensor d = tensor(place, n * BLOCK, 1, MEM); OnnxTensor e = tensor(hint, m * 4, 1, MEM); OnnxTensor f = tensor(new float[hint.length], m * 4, 1, MEM)) {
            feed.put("current_vision_features", a); feed.put("current_vision_position_embeddings", b); feed.put("spatial_memory", c); feed.put("spatial_memory_position_embeddings", d); feed.put("pointer_memory", e); feed.put("pointer_memory_position_embeddings", f);
            try (OrtSession.Result r = recall.run(feed)) { float[] v = floats(r, "conditioned_features"), o = new float[v.length]; for (int p = 0; p < N; p++) for (int q = 0; q < DEEP; q++) o[q * N + p] = v[p * DEEP + q]; return o; }
        }
    }

    private void keep(OnnxTensor top, float[] mask, float[] hint, boolean begins) throws OrtException {
        FloatBuffer big = Brain.floats(SEE * SEE); big.put(Brain.scale(mask, SIDE, SIDE, SEE, SEE)).rewind(); Map<String, OnnxTensor> feed = new HashMap<>();
        try (OnnxTensor m = OnnxTensor.createTensor(env, big, new long[]{1, 1, SEE, SEE}); OnnxTensor p = OnnxTensor.createTensor(env, new boolean[]{begins})) {
            feed.put("vision_features", top); feed.put("pred_masks_high_res", m); feed.put("is_mask_from_pts", p);
            try (OrtSession.Result r = store.run(feed)) {
                Seen s = new Seen(); s.what = floats(r, "memory_tokens"); s.where = floats(r, "memory_pos_enc"); s.hint = hint;
                if (begins) { first = s; return; }
                lately.addLast(s); if (lately.size() > KEEP) lately.removeFirst(); hints.addLast(s); if (hints.size() > HINTS) hints.removeFirst();
            }
        }
    }
}

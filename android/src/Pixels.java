package dev.bloodnative.tour;

/** The photo loops written in Blood, see android/pixels.blood. False means the sizes did not fit and nothing was done. */
final class Pixels {
    static native boolean tone(int[] px, float[] curve, float[] n, int w, int h, int from, int to);
    static native boolean blurRows(int[] src, int[] dst, int w, int r, int from, int to);
    static native boolean blurColumns(int[] src, int[] dst, int[] sums, int w, int h, int r, int from, int to);
    static native boolean search(float[] c, float[] heavy, boolean[] good, int[] todo, int[] found, float[] costs, int w, int h, int round, int from, int to);
    static native boolean vote(float[] c, float[] next, boolean[] hole, int[] todo, int[] found, float[] trust, int w, int h, int from, int to);
    static native boolean frame(java.nio.ByteBuffer y, java.nio.ByteBuffer u, java.nio.ByteBuffer v, int[] px, int[] n, int from, int to);
    static native boolean planes(int[] px, java.nio.ByteBuffer y, java.nio.ByteBuffer u, java.nio.ByteBuffer v, int[] n, int from, int to);
    static native boolean key(int[] px, float[] n, int from, int to);
    static void must(boolean done) { if (!done) throw new IllegalStateException("The pixels did not fit"); }
}

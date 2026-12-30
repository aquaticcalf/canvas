package dev.bloodnative.tour;

import android.graphics.Bitmap;
import android.opengl.*;
import android.view.Surface;
import java.io.*;
import java.nio.*;

/** Hands pictures to a video encoder through the graphics chip, the way camera apps do. Used by one thread only. */
final class Easel implements Closeable {
    private EGLDisplay screen = EGL14.EGL_NO_DISPLAY; private EGLContext context = EGL14.EGL_NO_CONTEXT; private EGLSurface face = EGL14.EGL_NO_SURFACE;
    private final int[] of = new int[1]; private int program; private boolean begun; private final int w, h;

    Easel(Surface to, int w, int h) throws IOException {
        this.w = w; this.h = h;
        try {
            screen = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
            if (screen == EGL14.EGL_NO_DISPLAY || !EGL14.eglInitialize(screen, new int[1], 0, new int[1], 0)) throw new IOException("no display");
            EGLConfig[] found = new EGLConfig[1]; int[] n = new int[1], want = {EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT, EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT, EGLExt.EGL_RECORDABLE_ANDROID, 1, EGL14.EGL_NONE};
            if (!EGL14.eglChooseConfig(screen, want, 0, found, 0, 1, n, 0) || n[0] < 1) throw new IOException("no colours");
            context = EGL14.eglCreateContext(screen, found[0], EGL14.EGL_NO_CONTEXT, new int[]{EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE}, 0);
            face = EGL14.eglCreateWindowSurface(screen, found[0], to, new int[]{EGL14.EGL_NONE}, 0);
            check("surface");
            if (!EGL14.eglMakeCurrent(screen, face, face, context)) throw new IOException("not current");
            program = GLES20.glCreateProgram();
            shader(GLES20.GL_VERTEX_SHADER, "attribute vec2 p; varying vec2 t; void main() { t = vec2(p.x, 1.0 - p.y); gl_Position = vec4(p * 2.0 - 1.0, 0.0, 1.0); }");
            shader(GLES20.GL_FRAGMENT_SHADER, "precision highp float; varying vec2 t; uniform sampler2D s; void main() { gl_FragColor = vec4(texture2D(s, t).rgb, 1.0); }");
            GLES20.glLinkProgram(program); GLES20.glUseProgram(program);
            GLES20.glGenTextures(1, of, 0); GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, of[0]);
            for (int[] k : new int[][]{{GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_NEAREST}, {GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_NEAREST}, {GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE}, {GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE}}) GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, k[0], k[1]);
            FloatBuffer corners = ByteBuffer.allocateDirect(32).order(ByteOrder.nativeOrder()).asFloatBuffer(); corners.put(new float[]{0, 0, 1, 0, 0, 1, 1, 1}).position(0);
            int p = GLES20.glGetAttribLocation(program, "p");
            GLES20.glVertexAttribPointer(p, 2, GLES20.GL_FLOAT, false, 0, corners); GLES20.glEnableVertexAttribArray(p);
            GLES20.glViewport(0, 0, w, h); GLES20.glDisable(GLES20.GL_BLEND);
            check("program");
        } catch (IOException | RuntimeException e) { close(); throw e; }
    }
    private void shader(int kind, String code) throws IOException {
        int s = GLES20.glCreateShader(kind); GLES20.glShaderSource(s, code); GLES20.glCompileShader(s);
        int[] ok = new int[1]; GLES20.glGetShaderiv(s, GLES20.GL_COMPILE_STATUS, ok, 0);
        if (ok[0] == 0) throw new IOException("shader " + GLES20.glGetShaderInfoLog(s));
        GLES20.glAttachShader(program, s); GLES20.glDeleteShader(s);
    }
    private static void check(String at) throws IOException {
        int e = EGL14.eglGetError(), g = GLES20.glGetError();
        if (e != EGL14.EGL_SUCCESS || g != GLES20.GL_NO_ERROR) throw new IOException(at + " " + Integer.toHexString(e) + " " + Integer.toHexString(g));
    }

    /** The bitmap becomes the frame for this moment. */
    void show(Bitmap b, long nanos) throws IOException {
        if (!begun) { GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, b, 0); begun = true; } else GLUtils.texSubImage2D(GLES20.GL_TEXTURE_2D, 0, 0, 0, b);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
        EGLExt.eglPresentationTimeANDROID(screen, face, nanos);
        if (!EGL14.eglSwapBuffers(screen, face)) throw new IOException("swap " + Integer.toHexString(EGL14.eglGetError()));
        check("draw");
    }

    @Override public void close() {
        if (screen == EGL14.EGL_NO_DISPLAY) return;
        EGL14.eglMakeCurrent(screen, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT);
        if (face != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(screen, face);
        if (context != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(screen, context);
        // The app's own drawing uses the same display, so it isn't shut down here.
        EGL14.eglReleaseThread(); screen = EGL14.EGL_NO_DISPLAY;
    }
}

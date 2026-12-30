// Writes down what is said, with tinyasr. Only Ears.java calls this.
#define _GNU_SOURCE
#include <jni.h>
#include <sched.h>
#include <stdatomic.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include "tinyasr.h"

static atomic_int stop, part;

JNIEXPORT jlong JNICALL Java_dev_bloodnative_tour_Ears_open(JNIEnv *env, jclass k, jobject model, jobject speaking) {
    (void) k;
    void *a = (*env)->GetDirectBufferAddress(env, model), *b = (*env)->GetDirectBufferAddress(env, speaking);
    if (!a || !b) return 0;
    char why[256];
    return (jlong) (intptr_t) tinyasr_load(a, (size_t) (*env)->GetDirectBufferCapacity(env, model), b, (size_t) (*env)->GetDirectBufferCapacity(env, speaking), why, sizeof why);
}

JNIEXPORT void JNICALL Java_dev_bloodnative_tour_Ears_close(JNIEnv *env, jclass k, jlong at) { (void) env; (void) k; tinyasr_free((tinyasr_models *) (intptr_t) at); }
JNIEXPORT jint JNICALL Java_dev_bloodnative_tour_Ears_part(JNIEnv *env, jclass k) { (void) env; (void) k; return atomic_load(&part); }
JNIEXPORT void JNICALL Java_dev_bloodnative_tour_Ears_stop(JNIEnv *env, jclass k) { (void) env; (void) k; atomic_store(&stop, 1); }

/// The steps wait for the slowest thread, so only the fast cores of a phone take part. Says how many there are, or 0 if it can't tell.
static int fast(cpu_set_t *set) {
    int cap[64], n = 0, max = 0, big = 0;
    for (; n < 64; n++) {
        char path[64];
        snprintf(path, sizeof path, "/sys/devices/system/cpu/cpu%d/cpu_capacity", n);
        FILE *f = fopen(path, "r");
        if (!f) break;
        if (fscanf(f, "%d", &cap[n]) != 1) cap[n] = 0;
        fclose(f);
        if (cap[n] > max) max = cap[n];
    }
    CPU_ZERO(set);
    for (int i = 0; i < n; i++) if (max > 0 && cap[i] * 10 >= max * 9) { CPU_SET(i, set); big++; }
    return big;
}

/// The words as a JSON list of {"text", "start", "end"}, in seconds. Nothing if it was stopped.
JNIEXPORT jbyteArray JNICALL Java_dev_bloodnative_tour_Ears_hear(JNIEnv *env, jclass k, jlong at, jfloatArray sound, jint threads) {
    (void) k;
    tinyasr_models *m = (tinyasr_models *) (intptr_t) at;
    atomic_store(&stop, 0);
    atomic_store(&part, 0);
    size_t n = (size_t) (*env)->GetArrayLength(env, sound), room = 4096, used = 0, fed = 0;
    float *pcm = (*env)->GetFloatArrayElements(env, sound, NULL);
    char *out = malloc(room), why[256];
    // This thread does other work later, so it gets its cores back.
    cpu_set_t before, big;
    int kept = sched_getaffinity(0, sizeof before, &before) == 0, count = kept ? fast(&big) : 0;
    if (count > 0 && sched_setaffinity(0, sizeof big, &big) != 0) count = 0;
    tinyasr_set_threads(m, (uint32_t) (count > 0 ? (count < 4 ? count : 4) : threads));
    tinyasr_file *f = tinyasr_file_new(m, "en", 0, why, sizeof why);
    int ok = pcm && out && f;
    for (int done = 0; ok && !done;) {
        size_t some = n - fed < 160000 ? n - fed : 160000;
        if (some) { tinyasr_file_push(f, pcm + fed, some); fed += some; }
        if (fed == n) { tinyasr_file_finish(f); done = 1; }
        for (const char *s; (s = tinyasr_file_next(f));) {
            if (atomic_load(&stop)) { ok = 0; break; }
            atomic_store(&part, (int) (100 * tinyasr_file_position(f) / (n / 16000.0f)));
            // Each piece is a list of its own.
            size_t len = strlen(s);
            if (len <= 2) continue;
            if (used + len + 2 > room) {
                char *more = realloc(out, room = (room + len) * 2);
                if (!more) { ok = 0; break; }
                out = more;
            }
            out[used] = used ? ',' : '[';
            memcpy(out + used + 1, s + 1, len - 2);
            used += len - 1;
        }
        if (atomic_load(&stop)) ok = 0;
    }
    tinyasr_file_free(f);
    if (count > 0) sched_setaffinity(0, sizeof before, &before);
    if (pcm) (*env)->ReleaseFloatArrayElements(env, sound, pcm, JNI_ABORT);
    jbyteArray made = NULL;
    if (ok) {
        if (!used) out[used++] = '[';
        out[used++] = ']';
        made = (*env)->NewByteArray(env, (jsize) used);
        if (made) (*env)->SetByteArrayRegion(env, made, 0, (jsize) used, (const jbyte *) out);
    }
    free(out);
    return made;
}

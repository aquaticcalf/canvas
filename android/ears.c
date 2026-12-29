// Writes down what is said, with whisper.cpp. Only Ears.java calls this.
#include <jni.h>
#include <stdatomic.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include "whisper.h"

static atomic_int stop, part;
static void hush(enum ggml_log_level level, const char *text, void *user) { (void) level; (void) text; (void) user; }
static bool halt(void *user) { (void) user; return atomic_load(&stop); }
static void told(struct whisper_context *c, struct whisper_state *s, int p, void *user) { (void) c; (void) s; (void) user; atomic_store(&part, p); }

JNIEXPORT jlong JNICALL Java_dev_bloodnative_tour_Ears_open(JNIEnv *env, jclass k, jobject model) {
    (void) k;
    whisper_log_set(hush, NULL);
    void *at = (*env)->GetDirectBufferAddress(env, model);
    if (!at) return 0;
    struct whisper_context_params p = whisper_context_default_params();
    p.use_gpu = p.flash_attn = false;
    p.dtw_token_timestamps = true;
    p.dtw_aheads_preset = WHISPER_AHEADS_TINY_EN;
    return (jlong) (intptr_t) whisper_init_from_buffer_with_params(at, (size_t) (*env)->GetDirectBufferCapacity(env, model), p);
}

JNIEXPORT void JNICALL Java_dev_bloodnative_tour_Ears_close(JNIEnv *env, jclass k, jlong c) { (void) env; (void) k; whisper_free((struct whisper_context *) (intptr_t) c); }
JNIEXPORT jint JNICALL Java_dev_bloodnative_tour_Ears_part(JNIEnv *env, jclass k) { (void) env; (void) k; return atomic_load(&part); }
JNIEXPORT void JNICALL Java_dev_bloodnative_tour_Ears_stop(JNIEnv *env, jclass k) { (void) env; (void) k; atomic_store(&stop, 1); }

/// One line for every piece of a word: when it starts and ends in hundredths of a second, how sure, and the letters. The letters of one word may come in many pieces.
JNIEXPORT jbyteArray JNICALL Java_dev_bloodnative_tour_Ears_hear(JNIEnv *env, jclass k, jlong at, jfloatArray sound, jint threads) {
    (void) k;
    struct whisper_context *c = (struct whisper_context *) (intptr_t) at;
    atomic_store(&stop, 0);
    atomic_store(&part, 0);
    struct whisper_full_params p = whisper_full_default_params(WHISPER_SAMPLING_GREEDY);
    p.n_threads = threads;
    p.language = "en";
    p.print_progress = p.print_realtime = p.print_timestamps = p.print_special = false;
    p.token_timestamps = true;
    p.suppress_nst = true;
    p.no_context = true;
    p.abort_callback = halt;
    p.progress_callback = told;
    jsize n = (*env)->GetArrayLength(env, sound);
    float *pcm = (*env)->GetFloatArrayElements(env, sound, NULL);
    if (!pcm) return NULL;
    int bad = whisper_full(c, p, pcm, n);
    (*env)->ReleaseFloatArrayElements(env, sound, pcm, JNI_ABORT);
    if (bad) return NULL;
    size_t room = 4096, used = 0;
    char *out = malloc(room);
    if (!out) return NULL;
    whisper_token end = whisper_token_eot(c);
    for (int i = 0; i < whisper_full_n_segments(c); i++) for (int j = 0; j < whisper_full_n_tokens(c, i); j++) {
        whisper_token_data t = whisper_full_get_token_data(c, i, j);
        if (t.id >= end) continue;
        const char *text = whisper_full_get_token_text(c, i, j);
        size_t need = strlen(text) + 96;
        if (used + need > room) {
            room = (room + need) * 2;
            char *more = realloc(out, room);
            if (!more) { free(out); return NULL; }
            out = more;
        }
        used += (size_t) snprintf(out + used, room - used, "%lld %lld %lld %.3f|%s\n", (long long) t.t_dtw, (long long) t.t0, (long long) t.t1, t.p, text);
    }
    jbyteArray made = (*env)->NewByteArray(env, (jsize) used);
    if (made) (*env)->SetByteArrayRegion(env, made, 0, (jsize) used, (const jbyte *) out);
    free(out);
    return made;
}

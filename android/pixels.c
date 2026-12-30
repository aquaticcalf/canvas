// Hands Java's arrays to pixels.blood as they are, without a copy.
#include <jni.h>
#include <stdint.h>

extern uint32_t bn_tone(uint32_t *px, size_t count, const float *curve, size_t curves, const float *n, size_t numbers, uint32_t w, uint32_t h, uint32_t from, uint32_t to);
extern uint32_t bn_blur_rows(const uint32_t *src, size_t count, uint32_t *dst, size_t room, uint32_t w, uint32_t r, uint32_t from, uint32_t to);
extern uint32_t bn_blur_columns(const uint32_t *src, size_t count, uint32_t *dst, size_t room, uint32_t *sums, size_t size, uint32_t w, uint32_t h, uint32_t r, uint32_t from, uint32_t to);
extern uint32_t bn_heal_search(const float *c, size_t cs, const float *heavy, size_t hs, const uint8_t *good, size_t gs, const int32_t *todo, size_t ts, int32_t *found, size_t fs, float *costs, size_t os, int32_t w, int32_t h, int32_t round, uint32_t from, uint32_t to);
extern uint32_t bn_heal_vote(const float *c, size_t cs, float *next, size_t ns, const uint8_t *hole, size_t hs, const int32_t *todo, size_t ts, const int32_t *found, size_t fs, const float *trust, size_t rs, int32_t w, int32_t h, uint32_t from, uint32_t to);
extern uint32_t bn_frame(const uint8_t *y, size_t ys, const uint8_t *u, size_t us, const uint8_t *v, size_t vs, uint32_t *px, size_t count, const int32_t *n, size_t numbers, uint32_t from, uint32_t to);
extern uint32_t bn_planes(const uint32_t *px, size_t count, uint8_t *y, size_t ys, uint8_t *u, size_t us, uint8_t *v, size_t vs, const int32_t *n, size_t numbers, uint32_t from, uint32_t to);
extern uint32_t bn_key(uint32_t *px, size_t count, const float *n, size_t numbers, uint32_t from, uint32_t to);

#define NAME(n) Java_dev_bloodnative_tour_Pixels_##n
#define SIZE(a) ((size_t)(*env)->GetArrayLength(env, a))
#define GET(a) (*env)->GetPrimitiveArrayCritical(env, a, NULL)
#define KEEP(a, p) if (p) (*env)->ReleasePrimitiveArrayCritical(env, a, p, 0)
#define DROP(a, p) if (p) (*env)->ReleasePrimitiveArrayCritical(env, a, p, JNI_ABORT)

JNIEXPORT jboolean JNICALL NAME(tone)(JNIEnv *env, jclass cls, jintArray px, jfloatArray curve, jfloatArray n, jint w, jint h, jint from, jint to) {
    size_t a = SIZE(px), b = SIZE(curve), c = SIZE(n);
    void *p = GET(px), *q = GET(curve), *r = GET(n);
    uint32_t ok = p && q && r ? bn_tone(p, a, q, b, r, c, w, h, from, to) : 0;
    DROP(n, r); DROP(curve, q); KEEP(px, p);
    return ok != 0;
}

JNIEXPORT jboolean JNICALL NAME(blurRows)(JNIEnv *env, jclass cls, jintArray src, jintArray dst, jint w, jint r, jint from, jint to) {
    size_t a = SIZE(src), b = SIZE(dst);
    void *p = GET(src), *q = GET(dst);
    uint32_t ok = p && q ? bn_blur_rows(p, a, q, b, w, r, from, to) : 0;
    KEEP(dst, q); DROP(src, p);
    return ok != 0;
}

JNIEXPORT jboolean JNICALL NAME(blurColumns)(JNIEnv *env, jclass cls, jintArray src, jintArray dst, jintArray sums, jint w, jint h, jint r, jint from, jint to) {
    size_t a = SIZE(src), b = SIZE(dst), c = SIZE(sums);
    void *p = GET(src), *q = GET(dst), *s = GET(sums);
    uint32_t ok = p && q && s ? bn_blur_columns(p, a, q, b, s, c, w, h, r, from, to) : 0;
    DROP(sums, s); KEEP(dst, q); DROP(src, p);
    return ok != 0;
}

JNIEXPORT jboolean JNICALL NAME(search)(JNIEnv *env, jclass cls, jfloatArray c, jfloatArray heavy, jbooleanArray good, jintArray todo, jintArray found, jfloatArray costs, jint w, jint h, jint round, jint from, jint to) {
    size_t s1 = SIZE(c), s2 = SIZE(heavy), s3 = SIZE(good), s4 = SIZE(todo), s5 = SIZE(found), s6 = SIZE(costs);
    void *p1 = GET(c), *p2 = GET(heavy), *p3 = GET(good), *p4 = GET(todo), *p5 = GET(found), *p6 = GET(costs);
    uint32_t ok = p1 && p2 && p3 && p4 && p5 && p6 ? bn_heal_search(p1, s1, p2, s2, p3, s3, p4, s4, p5, s5, p6, s6, w, h, round, from, to) : 0;
    KEEP(costs, p6); KEEP(found, p5); DROP(todo, p4); DROP(good, p3); DROP(heavy, p2); DROP(c, p1);
    return ok != 0;
}

JNIEXPORT jboolean JNICALL NAME(vote)(JNIEnv *env, jclass cls, jfloatArray c, jfloatArray next, jbooleanArray hole, jintArray todo, jintArray found, jfloatArray trust, jint w, jint h, jint from, jint to) {
    size_t s1 = SIZE(c), s2 = SIZE(next), s3 = SIZE(hole), s4 = SIZE(todo), s5 = SIZE(found), s6 = SIZE(trust);
    void *p1 = GET(c), *p2 = GET(next), *p3 = GET(hole), *p4 = GET(todo), *p5 = GET(found), *p6 = GET(trust);
    uint32_t ok = p1 && p2 && p3 && p4 && p5 && p6 ? bn_heal_vote(p1, s1, p2, s2, p3, s3, p4, s4, p5, s5, p6, s6, w, h, from, to) : 0;
    DROP(trust, p6); DROP(found, p5); DROP(todo, p4); DROP(hole, p3); KEEP(next, p2); DROP(c, p1);
    return ok != 0;
}

#define AT(b) (*env)->GetDirectBufferAddress(env, b)
#define ROOM(b) ((size_t)(*env)->GetDirectBufferCapacity(env, b))

JNIEXPORT jboolean JNICALL NAME(frame)(JNIEnv *env, jclass cls, jobject y, jobject u, jobject v, jintArray px, jintArray n, jint from, jint to) {
    void *a = AT(y), *b = AT(u), *c = AT(v);
    size_t sa = ROOM(y), sb = ROOM(u), sc = ROOM(v), sp = SIZE(px), sn = SIZE(n);
    if (!a || !b || !c) return 0;
    void *p = GET(px), *q = GET(n);
    uint32_t ok = p && q ? bn_frame(a, sa, b, sb, c, sc, p, sp, q, sn, from, to) : 0;
    DROP(n, q); KEEP(px, p);
    return ok != 0;
}

JNIEXPORT jboolean JNICALL NAME(planes)(JNIEnv *env, jclass cls, jintArray px, jobject y, jobject u, jobject v, jintArray n, jint from, jint to) {
    void *a = AT(y), *b = AT(u), *c = AT(v);
    size_t sa = ROOM(y), sb = ROOM(u), sc = ROOM(v), sp = SIZE(px), sn = SIZE(n);
    if (!a || !b || !c) return 0;
    void *p = GET(px), *q = GET(n);
    uint32_t ok = p && q ? bn_planes(p, sp, a, sa, b, sb, c, sc, q, sn, from, to) : 0;
    DROP(n, q); DROP(px, p);
    return ok != 0;
}

JNIEXPORT jboolean JNICALL NAME(key)(JNIEnv *env, jclass cls, jintArray px, jfloatArray n, jint from, jint to) {
    size_t a = SIZE(px), b = SIZE(n);
    void *p = GET(px), *q = GET(n);
    uint32_t ok = p && q ? bn_key(p, a, q, b, from, to) : 0;
    DROP(n, q); KEEP(px, p);
    return ok != 0;
}

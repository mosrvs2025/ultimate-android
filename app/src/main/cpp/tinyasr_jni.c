// JNI bridge to TinyASR (https://github.com/dkaraush/tinyasr), speech to text on the phone. Kotlin calls it from one
// thread at a time and frees what it loads.
#include <jni.h>
#include <stdlib.h>
#include <string.h>
#include "tinyasr.h"

#define FN(name) Java_app_ultimate_speech_TinyAsrNative_##name

JNIEXPORT jlong JNICALL FN(load)(JNIEnv* env, jclass c, jbyteArray asr, jbyteArray vad, jint threads) {
    char err[256] = {0};
    jsize na = (*env)->GetArrayLength(env, asr), nv = (*env)->GetArrayLength(env, vad);
    jbyte* a = (*env)->GetByteArrayElements(env, asr, NULL);
    jbyte* v = (*env)->GetByteArrayElements(env, vad, NULL);
    tinyasr_models* m = NULL;
    if (a && v) m = tinyasr_load((const uint8_t*) a, (size_t) na, (const uint8_t*) v, (size_t) nv, err, sizeof err);
    if (a) (*env)->ReleaseByteArrayElements(env, asr, a, JNI_ABORT);
    if (v) (*env)->ReleaseByteArrayElements(env, vad, v, JNI_ABORT);
    if (m) tinyasr_set_threads(m, (uint32_t) threads);
    return (jlong) (intptr_t) m;
}

// A growing string for the pieces of one recording.
typedef struct { char* s; size_t n, cap; } Out;
static void add(Out* o, const char* p) {
    size_t len = strlen(p);
    if (o->n + len + 1 > o->cap) { size_t cap = (o->n + len + 1) * 2; char* s = realloc(o->s, cap); if (!s) return; o->s = s; o->cap = cap; }
    memcpy(o->s + o->n, p, len); o->n += len; o->s[o->n] = 0;
}

// The pieces as JSON arrays one after another, as UTF-8 bytes (NewStringUTF can't take every character), or null.
JNIEXPORT jbyteArray JNICALL FN(words)(JNIEnv* env, jclass c, jlong models, jstring lang, jfloatArray pcm) {
    const tinyasr_models* m = (const tinyasr_models*) (intptr_t) models;
    const char* l = (*env)->GetStringUTFChars(env, lang, NULL);
    char err[256] = {0};
    tinyasr_file* f = m && l ? tinyasr_file_new(m, l, 4, err, sizeof err) : NULL;
    if (l) (*env)->ReleaseStringUTFChars(env, lang, l);
    if (!f) return NULL;
    jsize n = (*env)->GetArrayLength(env, pcm);
    jfloat* x = (*env)->GetFloatArrayElements(env, pcm, NULL);
    Out out = {0};
    if (x) {
        const char* r;
        tinyasr_file_push(f, x, (size_t) n);
        while ((r = tinyasr_file_next(f))) add(&out, r);
        tinyasr_file_finish(f);
        while ((r = tinyasr_file_next(f))) add(&out, r);
        (*env)->ReleaseFloatArrayElements(env, pcm, x, JNI_ABORT);
    }
    tinyasr_file_free(f);
    jbyteArray bytes = (*env)->NewByteArray(env, (jsize) out.n);
    if (bytes && out.n) (*env)->SetByteArrayRegion(env, bytes, 0, (jsize) out.n, (const jbyte*) out.s);
    free(out.s);
    return bytes;
}

JNIEXPORT void JNICALL FN(free)(JNIEnv* env, jclass c, jlong models) {
    if (models) tinyasr_free((tinyasr_models*) (intptr_t) models);
}

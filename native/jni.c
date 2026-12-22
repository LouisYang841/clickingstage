// SPDX-License-Identifier: GPL-3.0-or-later
#include <jni.h>
#include <stdint.h>
#include <stdbool.h>
#include <stddef.h>
extern int load_pet(void*, const char*, int);
typedef struct {
    JNIEnv* e;
    jobject receiver;
    jmethodID fn;
} Sink;
void deliver(Sink* s, int i, const unsigned char* buf, int len) {
    JNIEnv* e = s->e;
    if ((*e)->ExceptionCheck(e)) return;
    jbyteArray arr = (*e)->NewByteArray(e, len);
    if (!arr) return;
    (*e)->SetByteArrayRegion(e, arr, 0, len, (const jbyte*)buf);
    (*e)->CallVoidMethod(e, s->receiver, s->fn, (jint)i, arr);
    (*e)->DeleteLocalRef(e, arr);
}
JNIEXPORT jint JNICALL Java_local_whalelab_Motion_load(JNIEnv* e, jclass cls, jstring path,
                                                       jint choice, jobject receiver) {
    Sink s = {e, receiver,
              (*e)->GetMethodID(e, (*e)->GetObjectClass(e, receiver), "accept", "(I[B)V")};
    if (!s.fn) return -7;
    const char* p = (*e)->GetStringUTFChars(e, path, NULL);
    if (!p) return -8;
    jint r = load_pet(&s, p, choice);
    (*e)->ReleaseStringUTFChars(e, path, p);
    return r;
}
#include <dlfcn.h>
#include <pthread.h>
static void *gles, *egl;
static void* (*lookup)(const char*);
static pthread_once_t once = PTHREAD_ONCE_INIT;
static void libraries(void) {
    gles = dlopen("libGLESv3.so", RTLD_NOW);
    egl = dlopen("libEGL.so", RTLD_NOW);
    if (egl) lookup = dlsym(egl, "eglGetProcAddress");
}
void* glproc(const char* n) {
    pthread_once(&once, libraries);
    void* sym = gles ? dlsym(gles, n) : NULL;
    return sym ? sym : (lookup ? lookup(n) : NULL);
}
extern int scene_init(int, unsigned);
extern int scene_draw(int, int, int);
extern void scene_event(void*, int, float, float);
JNIEXPORT jint JNICALL Java_local_whalelab_Motion_init(JNIEnv* e, jclass c, jint n, jint mask) {
    return scene_init(n, mask);
}
JNIEXPORT jboolean JNICALL Java_local_whalelab_Motion_draw(JNIEnv* e, jclass c, jint n, jint dx,
                                                       jint dy) {
    return scene_draw(n, dx, dy) != 0;
}
JNIEXPORT void JNICALL Java_local_whalelab_Motion_event(JNIEnv* e, jclass c, jobject v, jint code,
                                                        jfloat x, jfloat y) {
    Sink s = {e, v, (*e)->GetMethodID(e, (*e)->GetObjectClass(e, v), "accept", "(I[B)V")};
    if (s.fn) scene_event(&s, code, x, y);
}

#ifdef STAGE_VERIFY
extern int verify(void);
JNIEXPORT jint JNICALL Java_local_whalelab_Test_verify(JNIEnv* env, jclass cls) {
    return verify();
}
#endif

extern int remove_pet(const char*, const unsigned char*, size_t);
JNIEXPORT jint JNICALL Java_local_whalelab_Motion_remove(JNIEnv* e, jclass cls, jstring path,
                                                         jbyteArray id) {
    jsize n = (*e)->GetArrayLength(e, id);
    if (n <= 0 || n > 255) return -7;
    unsigned char name[255];
    (*e)->GetByteArrayRegion(e, id, 0, n, (jbyte*)name);
    if ((*e)->ExceptionCheck(e)) return -7;
    const char* p = (*e)->GetStringUTFChars(e, path, NULL);
    if (!p) return -8;
    int result = remove_pet(p, name, (size_t)n);
    (*e)->ReleaseStringUTFChars(e, path, p);
    return result;
}

extern size_t take_detail(unsigned char*, size_t);
JNIEXPORT jbyteArray JNICALL Java_local_whalelab_Motion_takeDetail(JNIEnv* e, jclass cls) {
    unsigned char message[8000];
    size_t n = take_detail(message, sizeof(message));
    if (!n) return NULL;
    jbyteArray bytes = (*e)->NewByteArray(e, (jsize)n);
    if (bytes) (*e)->SetByteArrayRegion(e, bytes, 0, (jsize)n, (jbyte*)message);
    return bytes;
}

extern int analyze_music(const unsigned char*, size_t, unsigned, uint64_t, int, int, int, float*);
extern void scene_beat(float, float, float, int, float, float, int);
JNIEXPORT jint JNICALL Java_local_whalelab_Motion_analyze(JNIEnv* e, jclass c, jbyteArray wave,
    jint rate, jlong tick, jint sense, jint suppression, jint offset, jfloatArray result) {
    int n = (*e)->GetArrayLength(e, wave);
    if (n < 128 || n > 4096 || (n & (n - 1)) || rate < 8000 || rate > 384000 ||
        (*e)->GetArrayLength(e, result) < 2) return -2;
    unsigned char samples[4096];
    (*e)->GetByteArrayRegion(e, wave, 0, n, (jbyte*)samples);
    if ((*e)->ExceptionCheck(e)) return -2;
    float beat[4] = {0};
    int bpm = analyze_music(samples, n, rate, tick, sense, suppression, offset, beat);
    (*e)->SetFloatArrayRegion(e, result, 0, (*e)->GetArrayLength(e, result) >= 4 ? 4 : (*e)->GetArrayLength(e, result), beat);
    return bpm;
}
JNIEXPORT void JNICALL Java_local_whalelab_Motion_beat(JNIEnv* e, jclass c, jfloat strength,
    jfloat interval, jfloat amplitude, jint bpm, jfloat rms, jfloat downbeat, jboolean filtered) {
    scene_beat(strength, interval, amplitude, bpm, rms, downbeat, filtered);
}

extern int analyze_neural(const int16_t*, int, int, int, int, float*);
JNIEXPORT jint JNICALL Java_local_whalelab_Motion_neural(JNIEnv* e, jclass c,
    jshortArray pcm, jint model, jint filter, jint sense, jint offset, jfloatArray result) {
    if ((*e)->GetArrayLength(e, pcm) != 960 || (*e)->GetArrayLength(e, result) < 5)
        return -2;
    jshort samples[960];
    jfloat values[7] = {0};
    (*e)->GetShortArrayRegion(e, pcm, 0, 960, samples);
    if ((*e)->ExceptionCheck(e)) return -2;
    int status = analyze_neural(samples, model, filter, sense, offset, values);
    (*e)->SetFloatArrayRegion(e, result, 0, (*e)->GetArrayLength(e, result) >= 7 ? 7 : (*e)->GetArrayLength(e, result), values);
    return status;
}
extern void set_dynamics(int, int, int);
JNIEXPORT void JNICALL Java_local_whalelab_Motion_setDynamics(JNIEnv* e, jclass c,
    jint duration, jint search, jint bass) {
    set_dynamics(duration, search, bass);
}

extern void reset_analyzer(void);
JNIEXPORT void JNICALL Java_local_whalelab_Motion_resetAnalyzer(JNIEnv* e, jclass c) {
    reset_analyzer();
}

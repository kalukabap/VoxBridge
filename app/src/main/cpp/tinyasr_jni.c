#include <jni.h>
#include <android/log.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/stat.h>

#include "include/tinyasr.h"
#include "include/tinylid.h"

#define LOG_TAG "TinyAsrJni"
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

static int read_entire_file(const char *path, uint8_t **out_buf, size_t *out_len) {
    if (!path || !out_buf || !out_len) return -1;
    FILE *fp = fopen(path, "rb");
    if (!fp) return -1;
    struct stat st;
    if (fstat(fileno(fp), &st) != 0 || st.st_size <= 0) {
        fclose(fp);
        return -1;
    }
    size_t size = (size_t)st.st_size;
    uint8_t *buf = (uint8_t *)malloc(size);
    if (!buf) {
        fclose(fp);
        return -1;
    }
    size_t read_bytes = fread(buf, 1, size, fp);
    fclose(fp);
    if (read_bytes != size) {
        free(buf);
        return -1;
    }
    *out_buf = buf;
    *out_len = size;
    return 0;
}

typedef struct {
    tinyasr_models *models;
    uint8_t *asr_buf;
    uint8_t *vad_buf;
    uint8_t *par_buf;
    size_t par_len;
} jni_model_bundle;

typedef struct {
    tinylid_model *lid;
    uint8_t *lid_buf;
} jni_lid_bundle;

JNIEXPORT jint JNICALL
Java_com_example_engine_tinyasr_TinyAsrNativeBridge_nativeGetVersion(
    JNIEnv *env, jobject thiz) {
    (void)env;
    (void)thiz;
    return (jint)tinyasr_version();
}

JNIEXPORT jlong JNICALL
Java_com_example_engine_tinyasr_TinyAsrNativeBridge_nativeLoadModels(
    JNIEnv *env, jobject thiz, jstring asr_path_j, jstring vad_path_j, jstring par_path_j) {
    (void)thiz;
    const char *asr_path = (*env)->GetStringUTFChars(env, asr_path_j, NULL);
    const char *vad_path = (*env)->GetStringUTFChars(env, vad_path_j, NULL);
    const char *par_path = par_path_j ? (*env)->GetStringUTFChars(env, par_path_j, NULL) : NULL;

    uint8_t *asr_buf = NULL, *vad_buf = NULL, *par_buf = NULL;
    size_t asr_len = 0, vad_len = 0, par_len = 0;

    if (read_entire_file(asr_path, &asr_buf, &asr_len) != 0 ||
        read_entire_file(vad_path, &vad_buf, &vad_len) != 0) {
        free(asr_buf);
        free(vad_buf);
        (*env)->ReleaseStringUTFChars(env, asr_path_j, asr_path);
        (*env)->ReleaseStringUTFChars(env, vad_path_j, vad_path);
        if (par_path) (*env)->ReleaseStringUTFChars(env, par_path_j, par_path);
        LOGE("Failed reading ASR or VAD file");
        return 0L;
    }
    if (par_path && strlen(par_path) > 0) {
        read_entire_file(par_path, &par_buf, &par_len);
    }

    char err[512] = {0};
    tinyasr_models *models = tinyasr_load(asr_buf, asr_len, vad_buf, vad_len, err, sizeof(err));

    (*env)->ReleaseStringUTFChars(env, asr_path_j, asr_path);
    (*env)->ReleaseStringUTFChars(env, vad_path_j, vad_path);
    if (par_path) (*env)->ReleaseStringUTFChars(env, par_path_j, par_path);

    if (!models) {
        LOGE("tinyasr_load failed: %s", err);
        free(asr_buf);
        free(vad_buf);
        free(par_buf);
        return 0L;
    }

    jni_model_bundle *bundle = (jni_model_bundle *)calloc(1, sizeof(jni_model_bundle));
    if (!bundle) {
        tinyasr_free(models);
        free(asr_buf);
        free(vad_buf);
        free(par_buf);
        return 0L;
    }
    bundle->models = models;
    bundle->asr_buf = asr_buf;
    bundle->vad_buf = vad_buf;
    bundle->par_buf = par_buf;
    bundle->par_len = par_len;
    return (jlong)(intptr_t)bundle;
}

JNIEXPORT void JNICALL
Java_com_example_engine_tinyasr_TinyAsrNativeBridge_nativeFreeModels(
    JNIEnv *env, jobject thiz, jlong handle) {
    (void)env;
    (void)thiz;
    jni_model_bundle *bundle = (jni_model_bundle *)(intptr_t)handle;
    if (!bundle) return;
    if (bundle->models) tinyasr_free(bundle->models);
    free(bundle->asr_buf);
    free(bundle->vad_buf);
    free(bundle->par_buf);
    free(bundle);
}

JNIEXPORT jlong JNICALL
Java_com_example_engine_tinyasr_TinyAsrNativeBridge_nativeLoadLid(
    JNIEnv *env, jobject thiz, jstring lid_path_j) {
    (void)thiz;
    const char *lid_path = (*env)->GetStringUTFChars(env, lid_path_j, NULL);
    uint8_t *lid_buf = NULL;
    size_t lid_len = 0;
    if (read_entire_file(lid_path, &lid_buf, &lid_len) != 0) {
        (*env)->ReleaseStringUTFChars(env, lid_path_j, lid_path);
        return 0L;
    }
    (*env)->ReleaseStringUTFChars(env, lid_path_j, lid_path);

    char err[512] = {0};
    tinylid_model *lid = tinylid_load(lid_buf, lid_len, err, sizeof(err));
    if (!lid) {
        LOGE("tinylid_load failed: %s", err);
        free(lid_buf);
        return 0L;
    }

    jni_lid_bundle *bundle = (jni_lid_bundle *)calloc(1, sizeof(jni_lid_bundle));
    if (!bundle) {
        tinylid_free(lid);
        free(lid_buf);
        return 0L;
    }
    bundle->lid = lid;
    bundle->lid_buf = lid_buf;
    return (jlong)(intptr_t)bundle;
}

JNIEXPORT void JNICALL
Java_com_example_engine_tinyasr_TinyAsrNativeBridge_nativeFreeLid(
    JNIEnv *env, jobject thiz, jlong handle) {
    (void)env;
    (void)thiz;
    jni_lid_bundle *bundle = (jni_lid_bundle *)(intptr_t)handle;
    if (!bundle) return;
    if (bundle->lid) tinylid_free(bundle->lid);
    free(bundle->lid_buf);
    free(bundle);
}

JNIEXPORT jstring JNICALL
Java_com_example_engine_tinyasr_TinyAsrNativeBridge_nativeDetectLanguage(
    JNIEnv *env, jobject thiz, jlong lid_handle, jfloatArray pcm_j, jstring candidates_csv_j) {
    (void)thiz;
    jni_lid_bundle *bundle = (jni_lid_bundle *)(intptr_t)lid_handle;
    if (!bundle || !bundle->lid || !pcm_j || !candidates_csv_j) return NULL;

    jsize len = (*env)->GetArrayLength(env, pcm_j);
    jfloat *pcm = (*env)->GetFloatArrayElements(env, pcm_j, NULL);
    const char *candidates = (*env)->GetStringUTFChars(env, candidates_csv_j, NULL);

    char lang[32] = {0};
    float conf = 0.0f;
    int rc = tinylid_detect(bundle->lid, pcm, (size_t)len, candidates, lang, sizeof(lang), &conf);

    (*env)->ReleaseFloatArrayElements(env, pcm_j, pcm, JNI_ABORT);
    (*env)->ReleaseStringUTFChars(env, candidates_csv_j, candidates);

    if (rc != 1) return NULL;
    char json[96];
    snprintf(json, sizeof(json), "{\"lang\":\"%s\",\"confidence\":%.4f}", lang, conf);
    return (*env)->NewStringUTF(env, json);
}

JNIEXPORT jlong JNICALL
Java_com_example_engine_tinyasr_TinyAsrNativeBridge_nativeCreateSession(
    JNIEnv *env, jobject thiz, jlong model_handle, jstring lang_j, jint threads) {
    (void)thiz;
    jni_model_bundle *bundle = (jni_model_bundle *)(intptr_t)model_handle;
    if (!bundle || !bundle->models || !lang_j) return 0L;

    const char *lang = (*env)->GetStringUTFChars(env, lang_j, NULL);
    char err[512] = {0};
    tinyasr_session *session = tinyasr_session_new(
        bundle->models, lang, bundle->par_buf, bundle->par_len, (int)threads, err, sizeof(err));
    (*env)->ReleaseStringUTFChars(env, lang_j, lang);
    if (!session) {
        LOGE("tinyasr_session_new failed: %s", err);
        return 0L;
    }
    return (jlong)(intptr_t)session;
}

JNIEXPORT jstring JNICALL
Java_com_example_engine_tinyasr_TinyAsrNativeBridge_nativePushSessionPcm(
    JNIEnv *env, jobject thiz, jlong session_handle, jfloatArray pcm_j) {
    (void)thiz;
    tinyasr_session *session = (tinyasr_session *)(intptr_t)session_handle;
    if (!session || !pcm_j) return NULL;
    jsize len = (*env)->GetArrayLength(env, pcm_j);
    jfloat *pcm = (*env)->GetFloatArrayElements(env, pcm_j, NULL);
    const char *res = tinyasr_session_push(session, pcm, (size_t)len);
    (*env)->ReleaseFloatArrayElements(env, pcm_j, pcm, JNI_ABORT);
    return res ? (*env)->NewStringUTF(env, res) : NULL;
}

JNIEXPORT jstring JNICALL
Java_com_example_engine_tinyasr_TinyAsrNativeBridge_nativeFinishSession(
    JNIEnv *env, jobject thiz, jlong session_handle) {
    (void)thiz;
    tinyasr_session *session = (tinyasr_session *)(intptr_t)session_handle;
    if (!session) return NULL;
    const char *res = tinyasr_session_finish(session);
    return res ? (*env)->NewStringUTF(env, res) : NULL;
}

JNIEXPORT void JNICALL
Java_com_example_engine_tinyasr_TinyAsrNativeBridge_nativeFreeSession(
    JNIEnv *env, jobject thiz, jlong session_handle) {
    (void)env;
    (void)thiz;
    tinyasr_session *session = (tinyasr_session *)(intptr_t)session_handle;
    if (session) tinyasr_session_free(session);
}

JNIEXPORT jlong JNICALL
Java_com_example_engine_tinyasr_TinyAsrNativeBridge_nativeCreateFileSession(
    JNIEnv *env, jobject thiz, jlong model_handle, jstring lang_j, jint threads) {
    (void)thiz;
    jni_model_bundle *bundle = (jni_model_bundle *)(intptr_t)model_handle;
    if (!bundle || !bundle->models || !lang_j) return 0L;
    const char *lang = (*env)->GetStringUTFChars(env, lang_j, NULL);
    char err[512] = {0};
    tinyasr_file *file_session = tinyasr_file_new(bundle->models, lang, (int)threads, err, sizeof(err));
    (*env)->ReleaseStringUTFChars(env, lang_j, lang);
    if (!file_session) {
        LOGE("tinyasr_file_new failed: %s", err);
        return 0L;
    }
    return (jlong)(intptr_t)file_session;
}

JNIEXPORT jint JNICALL
Java_com_example_engine_tinyasr_TinyAsrNativeBridge_nativePushFilePcm(
    JNIEnv *env, jobject thiz, jlong file_handle, jfloatArray pcm_j) {
    (void)thiz;
    tinyasr_file *file_session = (tinyasr_file *)(intptr_t)file_handle;
    if (!file_session || !pcm_j) return -1;
    jsize len = (*env)->GetArrayLength(env, pcm_j);
    jfloat *pcm = (*env)->GetFloatArrayElements(env, pcm_j, NULL);
    int rc = tinyasr_file_push(file_session, pcm, (size_t)len);
    (*env)->ReleaseFloatArrayElements(env, pcm_j, pcm, JNI_ABORT);
    return (jint)rc;
}

JNIEXPORT jstring JNICALL
Java_com_example_engine_tinyasr_TinyAsrNativeBridge_nativeNextFileSegment(
    JNIEnv *env, jobject thiz, jlong file_handle) {
    (void)thiz;
    tinyasr_file *file_session = (tinyasr_file *)(intptr_t)file_handle;
    if (!file_session) return NULL;
    const char *res = tinyasr_file_next(file_session);
    return res ? (*env)->NewStringUTF(env, res) : NULL;
}

JNIEXPORT jstring JNICALL
Java_com_example_engine_tinyasr_TinyAsrNativeBridge_nativeFinishFileSession(
    JNIEnv *env, jobject thiz, jlong file_handle) {
    (void)thiz;
    tinyasr_file *file_session = (tinyasr_file *)(intptr_t)file_handle;
    if (!file_session) return NULL;
    const char *res = tinyasr_file_finish(file_session);
    return res ? (*env)->NewStringUTF(env, res) : NULL;
}

JNIEXPORT void JNICALL
Java_com_example_engine_tinyasr_TinyAsrNativeBridge_nativeFreeFileSession(
    JNIEnv *env, jobject thiz, jlong file_handle) {
    (void)env;
    (void)thiz;
    tinyasr_file *file_session = (tinyasr_file *)(intptr_t)file_handle;
    if (file_session) tinyasr_file_free(file_session);
}

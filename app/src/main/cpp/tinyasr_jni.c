#define _GNU_SOURCE
#include <jni.h>
#include <sched.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <android/log.h>
#include "tinyasr.h"
#include "tinylid.h"

#define LOG_TAG "TinyAsrJni"
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)

static __thread char tls_last_error[512] = {0};

static void set_last_error(const char *msg) {
    if (msg && msg[0] != '\0') {
        snprintf(tls_last_error, sizeof(tls_last_error), "%s", msg);
    } else {
        tls_last_error[0] = '\0';
    }
}

static uint8_t *read_entire_file(const char *path, size_t *out_len) {
    if (!path || !out_len) return NULL;
    FILE *f = fopen(path, "rb");
    if (!f) {
        set_last_error("Failed to open model file");
        return NULL;
    }
    if (fseek(f, 0, SEEK_END) != 0) {
        fclose(f);
        set_last_error("Failed to seek model file");
        return NULL;
    }
    long size = ftell(f);
    if (size <= 0) {
        fclose(f);
        set_last_error("Model file is empty");
        return NULL;
    }
    rewind(f);
    uint8_t *buf = (uint8_t *)malloc((size_t)size);
    if (!buf) {
        fclose(f);
        set_last_error("Out of memory reading model file");
        return NULL;
    }
    size_t read_bytes = fread(buf, 1, (size_t)size, f);
    fclose(f);
    if (read_bytes != (size_t)size) {
        free(buf);
        set_last_error("Incomplete read from model file");
        return NULL;
    }
    *out_len = read_bytes;
    return buf;
}

static int pin_to_big_cores(void) {
    int cap[CPU_SETSIZE];
    int n = 0;
    int max = 0;
    int big = 0;
    for (; n < CPU_SETSIZE; n++) {
        char path[96];
        snprintf(path, sizeof(path), "/sys/devices/system/cpu/cpu%d/cpu_capacity", n);
        FILE *f = fopen(path, "r");
        if (!f) break;
        if (fscanf(f, "%d", &cap[n]) != 1) cap[n] = 0;
        fclose(f);
        if (cap[n] > max) max = cap[n];
    }
    if (max <= 0) return 0;
    cpu_set_t set;
    CPU_ZERO(&set);
    for (int i = 0; i < n; i++) {
        if (cap[i] * 10 >= max * 9) {
            CPU_SET(i, &set);
            big++;
        }
    }
    if (big > 0) {
        sched_setaffinity(0, sizeof(set), &set);
    }
    return big;
}

JNIEXPORT jint JNICALL
Java_com_example_engine_tinyasr_TinyAsrNativeBridge_nativeVersion(JNIEnv *env, jobject thiz) {
    (void)env;
    (void)thiz;
    return (jint)tinyasr_version();
}

JNIEXPORT jstring JNICALL
Java_com_example_engine_tinyasr_TinyAsrNativeBridge_nativeGetLastError(JNIEnv *env, jobject thiz) {
    (void)thiz;
    return (*env)->NewStringUTF(env, tls_last_error);
}

JNIEXPORT jlong JNICALL
Java_com_example_engine_tinyasr_TinyAsrNativeBridge_nativeLoadModels(
        JNIEnv *env,
        jobject thiz,
        jstring asrPath,
        jstring vadPath,
        jstring paraPath,
        jint threads) {
    (void)thiz;
    set_last_error("");
    if (!asrPath || !vadPath) {
        set_last_error("ASR path and Silero VAD path are required");
        return 0L;
    }

    const char *asr_c = (*env)->GetStringUTFChars(env, asrPath, NULL);
    const char *vad_c = (*env)->GetStringUTFChars(env, vadPath, NULL);
    const char *para_c = paraPath ? (*env)->GetStringUTFChars(env, paraPath, NULL) : NULL;

    char err[512] = {0};
    tinyasr_models *models = tinyasr_load_file(asr_c, vad_c, err, sizeof(err));

    (*env)->ReleaseStringUTFChars(env, asrPath, asr_c);
    (*env)->ReleaseStringUTFChars(env, vadPath, vad_c);

    if (!models) {
        if (para_c) (*env)->ReleaseStringUTFChars(env, paraPath, para_c);
        set_last_error(err[0] ? err : "tinyasr_load_file failed");
        LOGE("tinyasr_load_file failed: %s", tls_last_error);
        return 0L;
    }

    if (para_c && para_c[0] != '\0') {
        char para_err[512] = {0};
        int ok = tinyasr_set_para_file(models, para_c, para_err, sizeof(para_err));
        if (!ok) {
            LOGE("tinyasr_set_para_file warning: %s", para_err[0] ? para_err : "failed");
        }
    }
    if (para_c) (*env)->ReleaseStringUTFChars(env, paraPath, para_c);

    int big = pin_to_big_cores();
    uint32_t chosen_threads = threads > 0 ? (uint32_t)threads : (uint32_t)(big > 0 ? big : 2);
    tinyasr_set_threads(models, chosen_threads);
    LOGI("Loaded tinyasr models (version=%u, langs=%u, threads=%u)",
         tinyasr_version(), tinyasr_lang_count(models), chosen_threads);
    return (jlong)(intptr_t)models;
}

JNIEXPORT void JNICALL
Java_com_example_engine_tinyasr_TinyAsrNativeBridge_nativeFreeModels(
        JNIEnv *env,
        jobject thiz,
        jlong modelsHandle) {
    (void)env;
    (void)thiz;
    if (modelsHandle != 0L) {
        tinyasr_free((tinyasr_models *)(intptr_t)modelsHandle);
    }
}

JNIEXPORT jobjectArray JNICALL
Java_com_example_engine_tinyasr_TinyAsrNativeBridge_nativeModelLanguages(
        JNIEnv *env,
        jobject thiz,
        jlong modelsHandle) {
    (void)thiz;
    jclass strClass = (*env)->FindClass(env, "java/lang/String");
    if (modelsHandle == 0L) {
        return (*env)->NewObjectArray(env, 0, strClass, NULL);
    }
    const tinyasr_models *models = (const tinyasr_models *)(intptr_t)modelsHandle;
    uint32_t count = tinyasr_lang_count(models);
    jobjectArray out = (*env)->NewObjectArray(env, (jsize)count, strClass, NULL);
    for (uint32_t i = 0; i < count; i++) {
        const char *lang = tinyasr_lang(models, i);
        jstring jlang = (*env)->NewStringUTF(env, lang ? lang : "");
        (*env)->SetObjectArrayElement(env, out, (jsize)i, jlang);
        (*env)->DeleteLocalRef(env, jlang);
    }
    return out;
}

JNIEXPORT jlong JNICALL
Java_com_example_engine_tinyasr_TinyAsrNativeBridge_nativeSessionNew(
        JNIEnv *env,
        jobject thiz,
        jlong modelsHandle,
        jstring lang,
        jint beam,
        jint lowCpu) {
    (void)thiz;
    set_last_error("");
    if (modelsHandle == 0L || !lang) {
        set_last_error("Invalid models handle or language");
        return 0L;
    }
    const tinyasr_models *models = (const tinyasr_models *)(intptr_t)modelsHandle;
    const char *lang_c = (*env)->GetStringUTFChars(env, lang, NULL);
    char err[512] = {0};
    tinyasr_session *session = tinyasr_session_new(
            models,
            lang_c,
            NULL,
            beam > 0 ? (uint32_t)beam : 0U,
            lowCpu != 0 ? 1 : 0,
            err,
            sizeof(err));
    (*env)->ReleaseStringUTFChars(env, lang, lang_c);

    if (!session) {
        set_last_error(err[0] ? err : "tinyasr_session_new failed");
        LOGE("tinyasr_session_new failed: %s", tls_last_error);
        return 0L;
    }
    return (jlong)(intptr_t)session;
}

JNIEXPORT jstring JNICALL
Java_com_example_engine_tinyasr_TinyAsrNativeBridge_nativeSessionPush(
        JNIEnv *env,
        jobject thiz,
        jlong sessionHandle,
        jfloatArray pcm) {
    (void)thiz;
    if (sessionHandle == 0L || !pcm) {
        return (*env)->NewStringUTF(env, "[]");
    }
    tinyasr_session *session = (tinyasr_session *)(intptr_t)sessionHandle;
    jsize len = (*env)->GetArrayLength(env, pcm);
    if (len <= 0) {
        return (*env)->NewStringUTF(env, "[]");
    }
    jfloat *samples = (*env)->GetFloatArrayElements(env, pcm, NULL);
    if (!samples) {
        return (*env)->NewStringUTF(env, "[]");
    }
    const char *events = tinyasr_session_push(session, (const float *)samples, (size_t)len);
    (*env)->ReleaseFloatArrayElements(env, pcm, samples, JNI_ABORT);
    return (*env)->NewStringUTF(env, events ? events : "[]");
}

JNIEXPORT jstring JNICALL
Java_com_example_engine_tinyasr_TinyAsrNativeBridge_nativeSessionFinish(
        JNIEnv *env,
        jobject thiz,
        jlong sessionHandle) {
    (void)thiz;
    if (sessionHandle == 0L) {
        return (*env)->NewStringUTF(env, "[]");
    }
    tinyasr_session *session = (tinyasr_session *)(intptr_t)sessionHandle;
    const char *events = tinyasr_session_finish(session);
    return (*env)->NewStringUTF(env, events ? events : "[]");
}

JNIEXPORT void JNICALL
Java_com_example_engine_tinyasr_TinyAsrNativeBridge_nativeSessionFree(
        JNIEnv *env,
        jobject thiz,
        jlong sessionHandle) {
    (void)env;
    (void)thiz;
    if (sessionHandle != 0L) {
        tinyasr_session_free((tinyasr_session *)(intptr_t)sessionHandle);
    }
}

JNIEXPORT jlong JNICALL
Java_com_example_engine_tinyasr_TinyAsrNativeBridge_nativeFileNew(
        JNIEnv *env,
        jobject thiz,
        jlong modelsHandle,
        jstring lang,
        jint beam) {
    (void)thiz;
    set_last_error("");
    if (modelsHandle == 0L || !lang) {
        set_last_error("Invalid models handle or language for file decoder");
        return 0L;
    }
    const tinyasr_models *models = (const tinyasr_models *)(intptr_t)modelsHandle;
    const char *lang_c = (*env)->GetStringUTFChars(env, lang, NULL);
    char err[512] = {0};
    tinyasr_file *f = tinyasr_file_new(models, lang_c, beam > 0 ? (uint32_t)beam : 0U, err, sizeof(err));
    (*env)->ReleaseStringUTFChars(env, lang, lang_c);
    if (!f) {
        set_last_error(err[0] ? err : "tinyasr_file_new failed");
        LOGE("tinyasr_file_new failed: %s", tls_last_error);
        return 0L;
    }
    return (jlong)(intptr_t)f;
}

JNIEXPORT void JNICALL
Java_com_example_engine_tinyasr_TinyAsrNativeBridge_nativeFilePush(
        JNIEnv *env,
        jobject thiz,
        jlong fileHandle,
        jfloatArray pcm) {
    (void)thiz;
    if (fileHandle == 0L || !pcm) return;
    tinyasr_file *f = (tinyasr_file *)(intptr_t)fileHandle;
    jsize len = (*env)->GetArrayLength(env, pcm);
    if (len <= 0) return;
    jfloat *samples = (*env)->GetFloatArrayElements(env, pcm, NULL);
    if (!samples) return;
    tinyasr_file_push(f, (const float *)samples, (size_t)len);
    (*env)->ReleaseFloatArrayElements(env, pcm, samples, JNI_ABORT);
}

JNIEXPORT void JNICALL
Java_com_example_engine_tinyasr_TinyAsrNativeBridge_nativeFileFinish(
        JNIEnv *env,
        jobject thiz,
        jlong fileHandle) {
    (void)env;
    (void)thiz;
    if (fileHandle != 0L) {
        tinyasr_file_finish((tinyasr_file *)(intptr_t)fileHandle);
    }
}

JNIEXPORT jstring JNICALL
Java_com_example_engine_tinyasr_TinyAsrNativeBridge_nativeFileNext(
        JNIEnv *env,
        jobject thiz,
        jlong fileHandle) {
    (void)thiz;
    if (fileHandle == 0L) return NULL;
    tinyasr_file *f = (tinyasr_file *)(intptr_t)fileHandle;
    const char *next = tinyasr_file_next(f);
    if (!next) return NULL;
    return (*env)->NewStringUTF(env, next);
}

JNIEXPORT void JNICALL
Java_com_example_engine_tinyasr_TinyAsrNativeBridge_nativeFileFree(
        JNIEnv *env,
        jobject thiz,
        jlong fileHandle) {
    (void)env;
    (void)thiz;
    if (fileHandle != 0L) {
        tinyasr_file_free((tinyasr_file *)(intptr_t)fileHandle);
    }
}

JNIEXPORT jlong JNICALL
Java_com_example_engine_tinyasr_TinyAsrNativeBridge_nativeLoadLid(
        JNIEnv *env,
        jobject thiz,
        jstring lidPath,
        jstring vadPath,
        jint threads) {
    (void)thiz;
    set_last_error("");
    if (!lidPath) {
        set_last_error("TinyLID path is required");
        return 0L;
    }
    const char *lid_c = (*env)->GetStringUTFChars(env, lidPath, NULL);
    size_t lid_len = 0;
    uint8_t *lid_buf = read_entire_file(lid_c, &lid_len);
    (*env)->ReleaseStringUTFChars(env, lidPath, lid_c);
    if (!lid_buf) {
        return 0L;
    }

    TinylidModel *lid = tinylid_load(lid_buf, lid_len);
    free(lid_buf);
    if (!lid) {
        set_last_error("tinylid_load rejected model bytes");
        return 0L;
    }

    if (vadPath) {
        const char *vad_c = (*env)->GetStringUTFChars(env, vadPath, NULL);
        if (vad_c && vad_c[0] != '\0') {
            size_t vad_len = 0;
            uint8_t *vad_buf = read_entire_file(vad_c, &vad_len);
            if (vad_buf) {
                int32_t rc = tinylid_set_vad(lid, vad_buf, vad_len);
                free(vad_buf);
                if (rc != 0) {
                    LOGE("tinylid_set_vad returned %d", rc);
                }
            }
        }
        (*env)->ReleaseStringUTFChars(env, vadPath, vad_c);
    }

    int big = pin_to_big_cores();
    uint32_t chosen_threads = threads > 0 ? (uint32_t)threads : (uint32_t)(big > 0 ? big : 2);
    tinylid_set_threads(lid, chosen_threads);
    LOGI("Loaded TinyLID model (languages=%u, threads=%u)", tinylid_num_languages(lid), chosen_threads);
    return (jlong)(intptr_t)lid;
}

JNIEXPORT void JNICALL
Java_com_example_engine_tinyasr_TinyAsrNativeBridge_nativeFreeLid(
        JNIEnv *env,
        jobject thiz,
        jlong lidHandle) {
    (void)env;
    (void)thiz;
    if (lidHandle != 0L) {
        tinylid_free((TinylidModel *)(intptr_t)lidHandle);
    }
}

JNIEXPORT jstring JNICALL
Java_com_example_engine_tinyasr_TinyAsrNativeBridge_nativeDetectLanguage(
        JNIEnv *env,
        jobject thiz,
        jlong lidHandle,
        jfloatArray pcm,
        jstring candidates) {
    (void)thiz;
    if (lidHandle == 0L || !pcm) {
        return (*env)->NewStringUTF(env, "");
    }
    const TinylidModel *lid = (const TinylidModel *)(intptr_t)lidHandle;
    jsize len = (*env)->GetArrayLength(env, pcm);
    if (len <= 0) {
        return (*env)->NewStringUTF(env, "");
    }
    jfloat *samples = (*env)->GetFloatArrayElements(env, pcm, NULL);
    if (!samples) {
        return (*env)->NewStringUTF(env, "");
    }
    const char *cand_c = candidates ? (*env)->GetStringUTFChars(env, candidates, NULL) : NULL;
    char lang_out[64] = {0};
    float prob = 0.0f;
    int32_t rc = tinylid_detect(
            lid,
            (const float *)samples,
            (size_t)len,
            cand_c,
            lang_out,
            sizeof(lang_out),
            &prob);
    if (cand_c) (*env)->ReleaseStringUTFChars(env, candidates, cand_c);
    (*env)->ReleaseFloatArrayElements(env, pcm, samples, JNI_ABORT);

    if (rc != 1 || lang_out[0] == '\0') {
        return (*env)->NewStringUTF(env, "");
    }
    char json_out[160];
    snprintf(json_out, sizeof(json_out), "{\"code\":\"%s\",\"confidence\":%.4f}", lang_out, prob);
    return (*env)->NewStringUTF(env, json_out);
}

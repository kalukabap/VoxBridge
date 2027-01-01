#ifndef TINYASR_H
#define TINYASR_H

#include <stddef.h>
#include <stdint.h>

#ifdef __cplusplus
extern "C" {
#endif

typedef struct tinyasr_models tinyasr_models;
typedef struct tinyasr_session tinyasr_session;
typedef struct tinyasr_file tinyasr_file;

int tinyasr_version(void);

tinyasr_models *tinyasr_load(
    const uint8_t *asr_bytes,
    size_t asr_len,
    const uint8_t *vad_bytes,
    size_t vad_len,
    char *err_buf,
    size_t err_cap);

tinyasr_models *tinyasr_load_file(
    const char *asr_path,
    const char *vad_path,
    char *err_buf,
    size_t err_cap);

void tinyasr_free(tinyasr_models *models);

tinyasr_session *tinyasr_session_new(
    const tinyasr_models *models,
    const char *lang,
    const uint8_t *par_bytes,
    size_t par_len,
    int threads,
    char *err_buf,
    size_t err_cap);

const char *tinyasr_session_push(
    tinyasr_session *session,
    const float *pcm,
    size_t n_samples);

const char *tinyasr_session_finish(tinyasr_session *session);

void tinyasr_session_free(tinyasr_session *session);

tinyasr_file *tinyasr_file_new(
    const tinyasr_models *models,
    const char *lang,
    uint32_t beam,
    char *err_buf,
    size_t err_cap);

void tinyasr_file_push(
    tinyasr_file *file_session,
    const float *pcm,
    size_t n_samples);

const char *tinyasr_file_next(tinyasr_file *file_session);

void tinyasr_file_finish(tinyasr_file *file_session);

float tinyasr_file_progress(const tinyasr_file *file_session);

void tinyasr_file_free(tinyasr_file *file_session);

#ifdef __cplusplus
}
#endif

#endif // TINYASR_H

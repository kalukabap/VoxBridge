#ifndef TINYLID_H
#define TINYLID_H

#include <stddef.h>
#include <stdint.h>

#ifdef __cplusplus
extern "C" {
#endif

typedef struct TinylidModel TinylidModel;

TinylidModel *tinylid_load(
    const uint8_t *bytes,
    size_t len);

void tinylid_set_vad(
    TinylidModel *model,
    const uint8_t *vad_bytes,
    size_t vad_len);

void tinylid_free(TinylidModel *model);

int tinylid_detect(
    TinylidModel *model,
    const float *pcm,
    size_t n_samples,
    const char *candidates_csv,
    char *lang_out,
    size_t lang_cap,
    float *confidence_out);

#ifdef __cplusplus
}
#endif

#endif // TINYLID_H

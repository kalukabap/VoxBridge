#ifndef TINYLID_H
#define TINYLID_H

#include <stddef.h>
#include <stdint.h>

#ifdef __cplusplus
extern "C" {
#endif

typedef struct tinylid_model tinylid_model;

tinylid_model *tinylid_load(
    const uint8_t *bytes,
    size_t len,
    char *err_buf,
    size_t err_cap);

void tinylid_free(tinylid_model *model);

int tinylid_detect(
    const tinylid_model *model,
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

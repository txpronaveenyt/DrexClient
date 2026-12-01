//
// Created by maks on 30.06.2026.
//

#include <stdbool.h>

#ifndef POJAVLAUNCHER_DREXEXEC_H
#define POJAVLAUNCHER_DREXEXEC_H


typedef struct {
    int force_gles_context;
    int override_major_version;
    int disp_width;
    int disp_height;
    float disp_hz;
} drexexec_renderspec_t;

extern drexexec_renderspec_t drexexec_renderspec;

void drexexec_frame_presented(void);
extern const char* drexexec_native_dir;
void* drexexec_acq_vulkan_handle();
void* drexexec_acq_egl_handle();
void drexexec_make_bigcore_affine();

#endif //POJAVLAUNCHER_DREXEXEC_H

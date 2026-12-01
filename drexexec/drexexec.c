//
// Created by maks on 30.06.2026.
//

#include <drexexec.h>
#include <jni.h>
#include <string.h>
#include <stdatomic.h>

static atomic_uint presented_frames;
void drexexec_frame_presented(void) {
    atomic_fetch_add_explicit(&presented_frames,1,memory_order_relaxed);
}

JNIEXPORT jlong JNICALL
Java_git_artdeell_drexexec_DrexExec_presentedFrames(JNIEnv *env, jclass clazz) {
    return atomic_load_explicit(&presented_frames,memory_order_relaxed);
}
#include <stdlib.h>
#include <driver_helper/nsbypass.h>
#include <dlfcn.h>

#include "utils.h"
#include "paths.h"

drexexec_renderspec_t drexexec_renderspec;

const char* drexexec_native_dir = NULL;
char* native_egl_path = NULL;
bool egl_use_bypass = false;

JNIEXPORT jboolean JNICALL
Java_git_artdeell_drexexec_DrexExec_prepareEgl(JNIEnv *env, jclass clazz, jstring egl_path,
                                               jboolean use_bypass, jboolean use_gles,
                                               jint gles_version) {
    save_jvm_string(env, &native_egl_path, egl_path);
    if(native_egl_path == NULL) return false;
    if(use_bypass && !get_primary_namespace()) return false;
    egl_use_bypass = use_bypass;
    void* preload_handle = drexexec_acq_egl_handle();
    if(!preload_handle) {
        printf("DrexExec: Failed to load EGL: %s\n", dlerror());
        return false;
    }
    printf("DrexExec: Loaded EGL %s (drexexec namespace: %b)\n", native_egl_path, egl_use_bypass);
    drexexec_renderspec.force_gles_context = use_gles;
    drexexec_renderspec.override_major_version = gles_version;
    return true;
}

JNIEXPORT void JNICALL
Java_git_artdeell_drexexec_DrexExec_setNativeLibraryDir(JNIEnv *env, jclass clazz, jstring dir) {
    save_jvm_string(env, (char **) &drexexec_native_dir, dir);
    return;
}

JNIEXPORT void JNICALL
Java_git_artdeell_drexexec_DrexExec_setDisplayParams(JNIEnv *env, jclass clazz, jint width,
                                                     jint height, jfloat hz) {
    // TODO: implement setDisplayParams()
    drexexec_renderspec.disp_width = width;
    drexexec_renderspec.disp_height = height;
    drexexec_renderspec.disp_hz = hz;
}

void* drexexec_acq_egl_handle() {
    int flags = RTLD_LOCAL | RTLD_NOW;
    if(egl_use_bypass) {
        struct android_namespace_t* ns = get_primary_namespace();
        if(ns == NULL) return NULL;
        return linker_ns_dlopen(ns, native_egl_path, flags);
    }
    else return dlopen(native_egl_path, flags);
}


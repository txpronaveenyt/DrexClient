#define _GNU_SOURCE
#include <jni.h>
#include "jvmti.h"
#include <string.h>
#include <stdatomic.h>
#include <stdlib.h>

#include <pthread.h>

static atomic_int loading_progress = -1;
static atomic_bool loading_visible;
static pthread_mutex_t loading_lock = PTHREAD_MUTEX_INITIALIZER;
static pthread_cond_t loading_changed = PTHREAD_COND_INITIALIZER;
static int observer;

static jboolean JNICALL publish_progress(JNIEnv *env, jclass logo, jint value) {
    int previous = atomic_exchange(&loading_progress, value);
    if ((previous < 0) != (value < 0)) {
        pthread_mutex_lock(&loading_lock);
        pthread_cond_broadcast(&loading_changed);
        pthread_mutex_unlock(&loading_lock);
    }
    return value >= 0 && atomic_load(&loading_visible);
}

JNIEXPORT jint JNICALL Java_space_drexclient_launcher_CallbackBridge_observeLoading(JNIEnv *env, jclass bridge) {
    pthread_mutex_lock(&loading_lock);
    int id = ++observer;
    atomic_store(&loading_visible, 0);
    pthread_cond_broadcast(&loading_changed);
    pthread_mutex_unlock(&loading_lock);
    return id;
}

JNIEXPORT void JNICALL Java_space_drexclient_launcher_CallbackBridge_stopLoadingObserver(JNIEnv *env, jclass bridge, jint id) {
    pthread_mutex_lock(&loading_lock);
    if (id == observer) {
        ++observer;
        atomic_store(&loading_visible, 0);
        pthread_cond_broadcast(&loading_changed);
    }
    pthread_mutex_unlock(&loading_lock);
}

JNIEXPORT jint JNICALL Java_space_drexclient_launcher_CallbackBridge_awaitLoading(JNIEnv *env, jclass bridge, jint id, jint previous) {
    pthread_mutex_lock(&loading_lock);
    int active;
    while (id == observer && (active = atomic_load(&loading_progress) >= 0) == previous)
        pthread_cond_wait(&loading_changed, &loading_lock);
    int result = id == observer ? active : -1;
    pthread_mutex_unlock(&loading_lock);
    return result;
}

JNIEXPORT jint JNICALL Java_space_drexclient_launcher_CallbackBridge_loadingProgress(JNIEnv *env, jclass bridge) {
    return atomic_load(&loading_progress);
}

JNIEXPORT void JNICALL Java_space_drexclient_launcher_CallbackBridge_loadingLayerVisible(JNIEnv *env, jclass bridge, jint id, jboolean visible) {
    pthread_mutex_lock(&loading_lock);
    if (id == observer) atomic_store(&loading_visible, visible);
    pthread_mutex_unlock(&loading_lock);
}

static atomic_uint social_signals;
static atomic_uint game_signals;
static jint JNICALL mobile_commands(JNIEnv *env,jclass cls){return atomic_exchange(&game_signals,0);}
JNIEXPORT void JNICALL Java_space_drexclient_launcher_CallbackBridge_mobileAction(JNIEnv *env,jclass cls,jint index,jboolean down){
    if(index<0||index>13)return;
    if(index==3){atomic_fetch_or(&social_signals,1u<<(down?3:4));return;}
    if(!down)return;
    if(index>=11)atomic_fetch_or(&game_signals,1u<<(index-11));
    else atomic_fetch_or(&social_signals,1u<<(index>3?index+1:index));
}
static void JNICALL social_action(JNIEnv *env,jclass cls,jint action){
    if(action>=0 && action<16)atomic_fetch_or(&social_signals,1u<<action);
}
JNIEXPORT jint JNICALL Java_space_drexclient_launcher_game_SocialHub_signals(JNIEnv *env,jclass cls){
    return atomic_exchange(&social_signals,0);
}
static atomic_uint pause_frames;
static atomic_int editor_key;
static atomic_bool engine_hud;
static atomic_llong hud_insets;

JNIEXPORT void JNICALL Java_space_drexclient_launcher_CallbackBridge_setHudInsets(JNIEnv *env, jclass cls, jlong packed) {
    atomic_store(&hud_insets, packed);
}

static jlong JNICALL get_hud_insets(JNIEnv *env, jclass cls) {
    return atomic_load(&hud_insets);
}

JNIEXPORT jint JNICALL Java_space_drexclient_launcher_CallbackBridge_editorKey(JNIEnv *env, jclass clazz) {
    return atomic_load(&editor_key);
}

JNIEXPORT jboolean JNICALL Java_space_drexclient_launcher_CallbackBridge_engineHudActive(JNIEnv *env, jclass clazz) {
    return atomic_load(&engine_hud);
}

static void JNICALL editor_binding(JNIEnv *env, jclass clazz, jint key) {
    atomic_store(&editor_key, key);
}

static void JNICALL hud_available(JNIEnv *env, jclass clazz, jboolean available) {
    atomic_store(&engine_hud, available);
}

static void JNICALL pause_frame_drawn(JNIEnv *env, jclass clazz) {
    atomic_fetch_add_explicit(&pause_frames, 1u, memory_order_relaxed);
}

JNIEXPORT jint JNICALL Java_space_drexclient_launcher_CallbackBridge_pauseFrameCount(JNIEnv *env, jclass clazz) {
    return (jint)atomic_load_explicit(&pause_frames, memory_order_relaxed);
}

static jclass menu_class;
static jmethodID transform_menu, transform_logo;
static _Atomic(char *) logo_owner;

// Each game process loads one Minecraft version. Discover its loading overlay by asset path.
static int is_logo_reader(const char *name, const unsigned char *data, jint len) {
    if (strchr(name, '/') && strncmp(name, "net/minecraft/", 14) != 0) return 0;
    char *owner = atomic_load(&logo_owner);
    if (!owner) {
        static const char path[] = "textures/gui/title/mojangstudios.png";
        if (!memmem(data, len, path, sizeof(path)-1)) return 0;
        char *copy = strdup(name);
        if (!copy) return 0;
        if (!atomic_compare_exchange_strong(&logo_owner, &owner, copy)) free(copy);
        else owner = copy;
    }
    size_t length = strlen(owner);
    return strncmp(name, owner, length) == 0 && (name[length] == '$' || name[length] == 0);
}

static int is_menu(const char *name) {
    if (!name) return 0;
    const char *simple = strrchr(name, '/');
    simple = simple ? simple + 1 : name;
    const char *names[] = {"eqg","fjn","gkg","class_355","gfi","gfk","giq","gsd","grx","fjw","gey","class_765","class_309","class_312","class_329","enm","eno","eow","fgn","fgp","fhy","class_442","class_433","TitleScreen","PauseScreen","GameMenuScreen","euw","fof","eul","fny"};
    for (unsigned i = 0; i < sizeof(names)/sizeof(names[0]); ++i)
        if (strcmp(simple,names[i]) == 0) return 1;
    return 0;
}

static void JNICALL on_menu_class(jvmtiEnv *ti, JNIEnv *env, jclass redef, jobject loader,
        const char *name, jobject domain, jint len, const unsigned char *data,
        jint *out_len, unsigned char **out) {
    if (!name) return;
    int logo = is_logo_reader(name, data, len);
    if (!logo && !is_menu(name)) return;
    if ((*env)->PushLocalFrame(env, 4) < 0) { (*env)->ExceptionClear(env); return; }
    jbyteArray input = (*env)->NewByteArray(env,len);
    jstring class_name = (*env)->NewStringUTF(env,name);
    if (input && class_name) {
        (*env)->SetByteArrayRegion(env,input,0,len,(const jbyte *)data);
        jbyteArray result = (*env)->CallStaticObjectMethod(env, menu_class, logo ? transform_logo : transform_menu, class_name,input);
        if (!(*env)->ExceptionCheck(env) && result) {
            jint size = (*env)->GetArrayLength(env,result);
            unsigned char *replacement;
            if ((*ti)->Allocate(ti,size,&replacement) == JVMTI_ERROR_NONE) {
                (*env)->GetByteArrayRegion(env,result,0,size,(jbyte *)replacement);
                *out_len = size;
                *out = replacement;
            }
        }
    }
    if ((*env)->ExceptionCheck(env)) (*env)->ExceptionClear(env);
    (*env)->PopLocalFrame(env,NULL);
}

// Called only on the embedded game VM, after startup and before Minecraft loads its screens.
int drex_install_menus(JavaVM *vm, JNIEnv *env) {
    jvmtiEnv *ti = NULL;
    if ((*vm)->GetEnv(vm,(void **)&ti,JVMTI_VERSION_1_2) != JNI_OK) return 0;
    jclass local = (*env)->FindClass(env,"space/drexclient/menu/MenuAgent");
    if (!local) { (*env)->ExceptionClear(env); return 0; }
    transform_menu = (*env)->GetStaticMethodID(env,local,"transformMenu","(Ljava/lang/String;[B)[B");
    transform_logo = (*env)->GetStaticMethodID(env,local,"transformLogo","(Ljava/lang/String;[B)[B");
    if (!transform_menu || !transform_logo) { (*env)->ExceptionClear(env); return 0; }
    menu_class = (*env)->NewGlobalRef(env,local);
    if (!menu_class) { (*env)->ExceptionClear(env); return 0; }
    jclass screen = (*env)->FindClass(env,"space/drexclient/menu/GameMenu");
    JNINativeMethod notify[] = {
        {"mobileCommands","()I",(void *)mobile_commands},
        {"socialAction","(I)V",(void *)social_action},
        {"hudInsets", "()J", (void *)get_hud_insets},
        {"pauseFrameDrawn", "()V", (void *)pause_frame_drawn},
        {"editorBinding", "(I)V", (void *)editor_binding},
        {"hudAvailable", "(Z)V", (void *)hud_available}
    };
    if (!screen || (*env)->RegisterNatives(env,screen,notify,sizeof(notify)/sizeof(notify[0])) != JNI_OK) {
        (*env)->ExceptionClear(env);
        return 0;
    }
    jclass logo = (*env)->FindClass(env,"space/drexclient/menu/LoadingLogo");
    JNINativeMethod loading = {"publishProgress", "(I)Z", (void *)publish_progress};
    if (!logo || (*env)->RegisterNatives(env,logo,&loading,1) != JNI_OK) {
        (*env)->ExceptionClear(env);
        return 0;
    }
    jvmtiEventCallbacks callbacks = {0};
    callbacks.ClassFileLoadHook = on_menu_class;
    return (*ti)->SetEventCallbacks(ti,&callbacks,sizeof(callbacks)) == JVMTI_ERROR_NONE &&
           (*ti)->SetEventNotificationMode(ti,JVMTI_ENABLE,JVMTI_EVENT_CLASS_FILE_LOAD_HOOK,NULL) == JVMTI_ERROR_NONE;
}

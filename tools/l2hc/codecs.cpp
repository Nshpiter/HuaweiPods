#include "l2hc_codec.h"
#include "port_api.h"
#include "spatial.h"
#include <jni.h>

// Read the asset set on the I/O worker, without changing the current output.
extern "C" JNIEXPORT jboolean JNICALL
Java_io_github_wxxsfxyzm_codecinjector_l2hc_L2hcNative_nativePrepareHvs(
        JNIEnv* env, jclass, jstring library, jstring assets) {
    if (!library || !assets) return JNI_FALSE;
    const char* lib = env->GetStringUTFChars(library, nullptr);
    if (!lib) return JNI_FALSE;
    const char* dir = env->GetStringUTFChars(assets, nullptr);
    const bool ready = dir && l2hc::hvs::preload(lib, dir);
    if (dir) env->ReleaseStringUTFChars(assets, dir);
    env->ReleaseStringUTFChars(library, lib);
    return ready ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_io_github_wxxsfxyzm_codecinjector_l2hc_L2hcNative_nativeHvs(
        JNIEnv*, jclass, jint room) {
    using namespace l2hc::hvs;
    if (room < -1 || room > 9) return JNI_FALSE;
    if (room >= 0 && enabled()) {
        set_room(room);
        return enabled() ? JNI_TRUE : JNI_FALSE;
    }
    hp::hvsProcessing.store(false);
    if (room == -1) {
        if (enabled()) set_enabled(false);
        return JNI_TRUE;
    }
    if (source() == 0) return JNI_FALSE;
    hp::resetBridge.store(true);
    set_mode(2);
    set_room(room);
    set_enabled(true);
    return enabled() ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jint JNICALL
Java_io_github_wxxsfxyzm_codecinjector_l2hc_L2hcNative_nativeHvsRoom(JNIEnv*, jclass) {
    return l2hc::hvs::enabled() ? l2hc::hvs::room() : -1;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_io_github_wxxsfxyzm_codecinjector_l2hc_L2hcNative_nativeSpatial(JNIEnv*, jclass, jboolean enabled) {
    hp::requested.store(enabled == JNI_TRUE);
    return (hp::processing.load() || hp::hvsProcessing.load()) ? JNI_TRUE : JNI_FALSE;
}

void port_codecs(const port::CodecPlugin* const** codecs, size_t* count) {
    static const port::CodecPlugin* const plugins[] = { l2hc::plugin() };
    *codecs = plugins;
    *count = 1;
}

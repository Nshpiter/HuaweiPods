#include "l2hc_codec.h"
#include "port_api.h"
#include "spatial.h"
#include <jni.h>

extern "C" JNIEXPORT jboolean JNICALL
Java_io_github_wxxsfxyzm_codecinjector_l2hc_L2hcNative_nativeSpatial(JNIEnv*, jclass, jboolean enabled) {
    hp::requested.store(enabled == JNI_TRUE);
    return hp::processing.load() ? JNI_TRUE : JNI_FALSE;
}

void port_codecs(const port::CodecPlugin* const** codecs, size_t* count) {
    static const port::CodecPlugin* const plugins[] = { l2hc::plugin() };
    *codecs = plugins;
    *count = 1;
}

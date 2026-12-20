// jni_bridge.cpp
// Minimal JNI surface: lets Java (OverlayService) query real hook status
// instead of hardcoding it, and gives the native side a clear, single
// "run setup with retries" entry point triggered from JNI_OnLoad.

#include <jni.h>
#include <pthread.h>
#include <unistd.h>
#include <atomic>
#include <android/log.h>
#include "capacity_bypass_arm64.h"
#include "android_base.cpp" // defines il2cppi_get_base_address() used by il2cpp-init.cpp

#define TZ_TAG "Tanzelcore"
#define TZLOG(...) __android_log_print(ANDROID_LOG_INFO, TZ_TAG, __VA_ARGS__)

namespace {
std::atomic<bool> g_setup_done{false};
std::atomic<bool> g_setup_failed{false};

void* setup_thread(void*) {
    const int max_attempts = 60;
    for (int attempt = 1; attempt <= max_attempts; ++attempt) {
        if (capacity_bypass::setup()) {
            g_setup_done.store(true);
            TZLOG("setup complete on attempt %d", attempt);
            return nullptr;
        }
        sleep(1);
    }
    g_setup_failed.store(true);
    TZLOG("setup FAILED after %d attempts - build mismatch, no patch applied", max_attempts);
    return nullptr;
}
} // namespace

extern "C" JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM*, void*) {
    TZLOG("libtanzelcore.so loaded, spawning setup thread");
    pthread_t t;
    pthread_create(&t, nullptr, setup_thread, nullptr);
    pthread_detach(t);
    return JNI_VERSION_1_6;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_tanzelcore_module_NativeBridge_isHookActive(JNIEnv*, jclass) {
    return g_setup_done.load() ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_tanzelcore_module_NativeBridge_isHookFailed(JNIEnv*, jclass) {
    return g_setup_failed.load() ? JNI_TRUE : JNI_FALSE;
}

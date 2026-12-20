// android_base.cpp
// Replaces framework/helpers.cpp's il2cppi_get_base_address() (which calls
// GetModuleHandleW, Windows-only) with the Android/Linux equivalent.
//
// libil2cpp.so is already mapped into this process by the time our native
// entry point runs IF we are loaded after it (Zygisk/Vector module loaded via
// native_init.list on onPackageLoaded - confirmed in module docs: this fires
// "when the default classloader is ready, before AppComponentFactory
// instantiation" - libil2cpp.so is loaded by the app's own JNI_OnLoad chain,
// which on Unity/IL2CPP apps happens inside Application.attachBaseContext /
// very early static init, so by onPackageLoaded it is reliably already mapped
// in every observed case; NOT independently verified against this exact APK's
// load order, see status report).

#include <dlfcn.h>
#include <link.h>
#include <cstdint>
#include <cstring>
#include <android/log.h>

#define TZ_TAG "Tanzelcore"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, TZ_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, TZ_TAG, __VA_ARGS__)

namespace tanzelcore {

struct FindSoCtx {
    const char* needle;
    uintptr_t   base;
};

inline int phdr_callback(struct dl_phdr_info* info, size_t, void* data) {
    auto* ctx = static_cast<FindSoCtx*>(data);
    if (info->dlpi_name && strstr(info->dlpi_name, ctx->needle)) {
        ctx->base = info->dlpi_addr;
        return 1; // stop iterating
    }
    return 0;
}

// Returns the load base of libil2cpp.so in this process, or 0 if not yet mapped.
// Retried by the caller (same pattern as the Windows build's setup() retry loop),
// since dlopen with RTLD_NOLOAD only succeeds if the linker already loaded it -
// it does not load it itself, so this is safe to poll without side effects.
inline uintptr_t get_il2cpp_base() {
    void* handle = dlopen("libil2cpp.so", RTLD_NOLOAD | RTLD_LAZY);
    if (!handle) {
        return 0; // not mapped yet, or name differs on this build - caller retries/logs
    }

    FindSoCtx ctx{ "libil2cpp.so", 0 };
    dl_iterate_phdr(phdr_callback, &ctx);

    if (ctx.base == 0) {
        LOGE("dlopen succeeded but dl_iterate_phdr did not find libil2cpp.so base - unexpected");
    }
    return ctx.base;
}

} // namespace tanzelcore

// C linkage shim matching the original Windows signature used by il2cpp-init.cpp,
// so the rest of the generated init code (il2cppi_get_base_address() call site)
// needs no further changes.
extern "C" uintptr_t il2cppi_get_base_address() {
    return tanzelcore::get_il2cpp_base();
}

// Declared by helpers.h for parity with the Windows build's contract; routes
// to logcat instead of a file. Not called anywhere in this build's own code
// (capacity_bypass_arm64.h uses TZLOG/__android_log_print directly) but kept
// so any dumper-generated header that forward-declares it still links.
#include <string>
void il2cppi_log_write(std::string text) {
    __android_log_print(ANDROID_LOG_INFO, "Tanzelcore", "%s", text.c_str());
}

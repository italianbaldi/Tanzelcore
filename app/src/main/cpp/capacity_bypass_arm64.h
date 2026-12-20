// capacity_bypass_arm64.h
// ARM64/Android port of the Windows x64 capacity_bypass.h written earlier.
// Same target, same ground truth (dump_1.cs, MultiplayerPersonalCapacityService),
// same API resolution strategy (by name, not by RVA, for the managed-side lookup).
// Only the machine-code patch and base-address source differ from the PC version.
//
// ABI note: IL2CPP's AArch64 calling convention for an instance method mirrors
// AAPCS64: `this` is in X0, subsequent args in X1-X7. That is what detour_ctor
// below assumes; this matches the Windows build's rcx/x64 assumption analog and
// is the standard documented IL2CPP codegen behavior, not build-specific.
//
// UNVERIFIED IN THIS BINARY: whether this build's compiler emitted the ctor as
// a leaf function short enough that patching 16 bytes does not clobber a branch
// target from elsewhere into the middle of it. Mitigated by only patching at
// the function's very first instruction (methodPointer entry), which is always
// a valid branch target boundary.

#pragma once
#include <cstdint>
#include <cstring>
#include <sys/mman.h>
#include <unistd.h>
#include <android/log.h>
#include "il2cpp-types.h"
#include "il2cpp-init.h"

#define TZ_TAG "Tanzelcore"
#define TZLOG(...) __android_log_print(ANDROID_LOG_INFO, TZ_TAG, __VA_ARGS__)

#define DO_API(r, n, p) extern r (*n) p;
#include "il2cpp-api-functions.h"
#undef DO_API

namespace capacity_bypass {

// ARM64 far-jump stub: LDR X17, #8 ; BR X17 ; <8-byte absolute target>
// 4 + 4 + 8 = 16 bytes, always safe at a function's first instruction since
// AArch64 instructions are fixed 4-byte aligned and a function entry is always
// a valid branch target.
struct Trampoline {
    uint8_t  original_bytes[16]{};
    void*    target = nullptr;
    bool     installed = false;

    static long page_size() {
        static long ps = sysconf(_SC_PAGESIZE);
        return ps;
    }

    bool protect(void* addr, size_t len, int prot) {
        uintptr_t page_start = (uintptr_t)addr & ~(page_size() - 1);
        size_t span = ((uintptr_t)addr + len) - page_start;
        return mprotect((void*)page_start, span, prot) == 0;
    }

    bool install(void* target_fn, void* detour_fn) {
        target = target_fn;
        memcpy(original_bytes, target, sizeof(original_bytes));

        if (!protect(target, sizeof(original_bytes), PROT_READ | PROT_WRITE | PROT_EXEC)) {
            TZLOG("mprotect RWX failed at %p", target);
            return false;
        }

        uint8_t patch[16];
        // LDR X17, #8  -> 0x58000051 (encodes PC-relative literal load, +8 bytes = imm19<<2 = 8 -> imm19=2)
        uint32_t ldr_x17 = 0x58000051;
        // BR X17       -> 0xD61F0220
        uint32_t br_x17  = 0xD61F0220;
        memcpy(patch + 0, &ldr_x17, 4);
        memcpy(patch + 4, &br_x17, 4);
        memcpy(patch + 8, &detour_fn, 8);
        memcpy(target, patch, sizeof(patch));

        protect(target, sizeof(original_bytes), PROT_READ | PROT_EXEC);
        __builtin___clear_cache((char*)target, (char*)target + sizeof(original_bytes));

        installed = true;
        return true;
    }

    void* make_original_caller() {
        void* mem = mmap(nullptr, page_size(), PROT_READ | PROT_WRITE | PROT_EXEC,
                          MAP_PRIVATE | MAP_ANONYMOUS, -1, 0);
        if (mem == MAP_FAILED) return nullptr;

        memcpy(mem, original_bytes, sizeof(original_bytes));
        uint8_t* p = (uint8_t*)mem + sizeof(original_bytes);
        uintptr_t back = (uintptr_t)target + sizeof(original_bytes);

        uint32_t ldr_x17 = 0x58000051;
        uint32_t br_x17  = 0xD61F0220;
        memcpy(p + 0, &ldr_x17, 4);
        memcpy(p + 4, &br_x17, 4);
        memcpy(p + 8, &back, 8);

        __builtin___clear_cache((char*)mem, (char*)mem + page_size());
        return mem;
    }
};

inline Il2CppClass*       g_service_klass = nullptr;
inline FieldInfo*         g_debug_field   = nullptr;
inline const MethodInfo*  g_ctor_method   = nullptr;
inline Trampoline         g_ctor_hook;
inline void*              g_call_original = nullptr;

typedef void (*CtorFn)(Il2CppObject* self, Il2CppObject* capacityService,
                       Il2CppObject* config, Il2CppObject* session,
                       Il2CppObject* multiplayerManager, Il2CppObject* syncStorage,
                       Il2CppObject* premiumService, Il2CppObject* windowManager,
                       Il2CppObject* multiplayerState);

inline void patch_instance(Il2CppObject* instance) {
    if (!instance || !g_debug_field) return;
    uint8_t true_val = 1;
    il2cpp_field_set_value(instance, g_debug_field, &true_val);
    TZLOG("patched IsDisabledForDebug=true on instance %p", (void*)instance);
}

inline void detour_ctor(Il2CppObject* self,
                         Il2CppObject* capacityService, Il2CppObject* config,
                         Il2CppObject* session, Il2CppObject* multiplayerManager,
                         Il2CppObject* syncStorage, Il2CppObject* premiumService,
                         Il2CppObject* windowManager, Il2CppObject* multiplayerState) {
    reinterpret_cast<CtorFn>(g_call_original)(self, capacityService, config, session,
        multiplayerManager, syncStorage, premiumService, windowManager, multiplayerState);
    patch_instance(self);
}

inline const Il2CppImage* find_assembly_csharp_image() {
    Il2CppDomain* domain = il2cpp_domain_get();
    if (!domain) { TZLOG("il2cpp_domain_get returned null"); return nullptr; }

    size_t count = 0;
    const Il2CppAssembly** assemblies = il2cpp_domain_get_assemblies(domain, &count);
    if (!assemblies) { TZLOG("il2cpp_domain_get_assemblies returned null"); return nullptr; }

    for (size_t i = 0; i < count; ++i) {
        const Il2CppImage* image = il2cpp_assembly_get_image(assemblies[i]);
        const char* name = il2cpp_image_get_name(image);
        if (name && strcmp(name, "Assembly-CSharp.dll") == 0) {
            return image;
        }
    }
    TZLOG("Assembly-CSharp.dll not found among %zu assemblies", count);
    return nullptr;
}

inline bool setup() {
    const Il2CppImage* image = find_assembly_csharp_image();
    if (!image) return false;

    g_service_klass = il2cpp_class_from_name(
        image,
        "Game.Features.Multiplayer.Core.Sync.System.Capacity.Personal",
        "MultiplayerPersonalCapacityService");
    if (!g_service_klass) {
        TZLOG("class MultiplayerPersonalCapacityService not found - build mismatch, abort");
        return false;
    }

    g_debug_field = il2cpp_class_get_field_from_name(g_service_klass, "<IsDisabledForDebug>k__BackingField");
    if (!g_debug_field) {
        TZLOG("field <IsDisabledForDebug>k__BackingField not found - build mismatch, abort");
        return false;
    }

    g_ctor_method = il2cpp_class_get_method_from_name(g_service_klass, ".ctor", 8);
    if (!g_ctor_method) {
        TZLOG(".ctor(8 args) not found on MultiplayerPersonalCapacityService - build mismatch, abort");
        return false;
    }

    void* ctor_ptr = (void*)g_ctor_method->methodPointer;
    if (!ctor_ptr) {
        TZLOG("ctor methodPointer is null");
        return false;
    }

    if (!g_ctor_hook.install(ctor_ptr, (void*)&detour_ctor)) {
        TZLOG("failed to install ctor hook");
        return false;
    }
    g_call_original = g_ctor_hook.make_original_caller();
    if (!g_call_original) {
        TZLOG("failed to allocate trampoline for original ctor");
        return false;
    }

    TZLOG("hook installed on MultiplayerPersonalCapacityService.ctor at %p", ctor_ptr);
    return true;
}

} // namespace capacity_bypass

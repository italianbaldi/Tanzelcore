// helpers.h (Android port)
// Matches the Windows cpp_project's framework/helpers.h contract exactly
// (same declarations, needed by il2cpp-init.cpp / il2cpp-appdata.h), but
// backed by android_base.cpp instead of Windows API calls. Logging goes
// through __android_log_print (logcat) instead of a file, matched by name
// in android_base.cpp's own log macros - il2cppi_log_write below is kept
// only because some dumper-generated headers forward-declare it; it is not
// otherwise used in this build (capacity_bypass_arm64.h logs via TZLOG
// directly against __android_log_print).

#pragma once

#include <cstdint>
#include <string>

#include "il2cpp-metadata-version.h"

uintptr_t il2cppi_get_base_address(); // defined in android_base.cpp
void il2cppi_log_write(std::string text); // defined in android_base.cpp

template<typename T> bool il2cppi_is_initialized(T* metadataItem) {
#if __IL2CPP_METADATA_VERSION < 270
    return *metadataItem != 0;
#else
    return !((uintptr_t) *metadataItem & 1);
#endif
}

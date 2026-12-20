package com.tanzelcore.module;

/**
 * JNI surface into libtanzelcore.so. Loading the library (System.loadLibrary)
 * is done in TanzelcoreModule.onPackageLoaded; JNI_OnLoad there starts the
 * setup thread automatically, so no explicit "start" call is needed here -
 * only status queries.
 */
final class NativeBridge {
    private NativeBridge() {}

    static native boolean isHookActive();
    static native boolean isHookFailed();
}

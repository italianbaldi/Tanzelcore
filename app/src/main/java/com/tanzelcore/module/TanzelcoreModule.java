package com.tanzelcore.module;

import android.app.Application;
import android.util.Log;

import java.lang.reflect.Method;

import io.github.libxposed.api.XposedModule;
import io.github.libxposed.api.XposedModuleInterface.ModuleLoadedParam;
import io.github.libxposed.api.XposedModuleInterface.PackageLoadedParam;

/**
 * Tanzelcore - Melon Sandbox 40.2 mod spawn capacity bypass + gothic overlay menu.
 *
 * Responsibilities:
 *   1. Confirm we are in the right process (com.studio27.MelonPlayground) - the
 *      scope.list/staticScope already restricts this; the packageName check here
 *      is a defensive second gate, not the primary mechanism.
 *   2. Load the native .so, which does the real work: resolving
 *      MultiplayerPersonalCapacityService by name via il2cpp_* API and hooking
 *      its constructor (see capacity_bypass_arm64.h). This runs on its own
 *      thread inside the native lib and does not depend on anything below.
 *   3. Hook Application.onCreate (real ART method, unlike IL2CPP classes) to get
 *      a live Context, then start the overlay UI service from it.
 *
 * IL2CPP classes are NOT real ART classes, so XposedModule.hook(Executable)
 * cannot reach MultiplayerPersonalCapacityService - that is why the capacity
 * patch lives in native code, not here. This class only loads that native code
 * and separately hooks one real ART method (Application.onCreate) to get a
 * Context for the UI layer. Two unrelated mechanisms, not one.
 */
public class TanzelcoreModule extends XposedModule {

    private static final String TAG = "Tanzelcore";
    private static final String TARGET_PACKAGE = "com.studio27.MelonPlayground";

    // XposedModule requires a public no-arg constructor (confirmed against the
    // real API 102.0.0 javadoc: `public XposedModule()`, no (XposedInterface,
    // ModuleLoadedParam) overload exists). The framework instantiates this
    // class and calls attachFramework() itself before any lifecycle callback
    // fires; getApiVersion() etc. become available starting in onModuleLoaded,
    // not in the constructor.
    public TanzelcoreModule() {
        super();
    }

    @Override
    public void onModuleLoaded(ModuleLoadedParam param) {
        Log.i(TAG, "Tanzelcore module loaded into framework, api=" + getApiVersion()
                + ", process=" + param.getProcessName());
    }

    @Override
    public void onPackageLoaded(PackageLoadedParam param) {
        if (!TARGET_PACKAGE.equals(param.getPackageName())) {
            return;
        }
        if (!param.isFirstPackage()) {
            // A process can load more than one package (e.g. a shared UID or
            // multi-package process); we only want to act on the game's own
            // package being the first/main one loaded, not some secondary
            // package sharing this process.
            return;
        }

        Log.i(TAG, "Target package loaded: " + param.getPackageName());

        try {
            System.loadLibrary("tanzelcore");
            Log.i(TAG, "libtanzelcore.so loaded; native setup() is polling for il2cpp readiness on its own thread");
        } catch (UnsatisfiedLinkError e) {
            Log.e(TAG, "Failed to load libtanzelcore.so", e);
            // Do not return: the overlay UI is independent of the capacity patch,
            // so a native-load failure shouldn't also silently kill the UI.
        }

        hookApplicationOnCreateForContext();
    }

    private void hookApplicationOnCreateForContext() {
        try {
            Method onCreate = Application.class.getDeclaredMethod("onCreate");
            hook(onCreate).intercept(chain -> {
                Object result = chain.proceed();
                if (chain.getThisObject() instanceof Application) {
                    Application app = (Application) chain.getThisObject();
                    Log.i(TAG, "Application.onCreate observed, starting overlay");
                    OverlayService.start(app);
                }
                return result;
            });
        } catch (NoSuchMethodException e) {
            Log.e(TAG, "Application.onCreate not found - cannot start overlay UI", e);
        }
    }
}

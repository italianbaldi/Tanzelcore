# Xposed - from the libxposed modern API documentation; without these the
# module entry class/callbacks can be stripped or renamed and java_init.list
# (which references TanzelcoreModule by fully-qualified name) stops matching.
-adaptresourcefilecontents META-INF/xposed/java_init.list
-keepattributes RuntimeVisibleAnnotations

-keep,allowobfuscation,allowoptimization public class * extends io.github.libxposed.api.XposedModule {
    public <init>();
}

-keep class com.tanzelcore.module.NativeBridge { *; }

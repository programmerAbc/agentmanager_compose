# AgentManager Compose — ProGuard Release Rules
-dontobfuscate
-dontwarn kotlin.**
-dontwarn kotlinx.**
-dontwarn org.jetbrains.skia.**
-dontwarn org.jetbrains.skiko.**
-dontwarn org.sqlite.**

# WinTerm JNI native methods and C callbacks
-keepclasseswithmembernames,includedescriptorclasses class * {
    native <methods>;
}
-keep class com.winterm.core.ghostty.GhosttyTerminalEngine {
    public void onNativeResponse(byte[]);
    public void onNativeTitleChanged(byte[]);
}
-keep class com.winterm.nativebridge.** { *; }

# Skiko native bindings
-keep class org.jetbrains.skia.** { *; }
-keep class org.jetbrains.skiko.** { *; }

# SQLite JDBC driver
-keep class org.sqlite.** { *; }

# kotlinx.serialization
-keepattributes *Annotation*, InnerClasses
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class * {
    public static kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.agentmanager.model.**$$serializer { *; }
-keepclassmembers class com.agentmanager.model.** {
    *** Companion;
}

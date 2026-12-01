# AgentManager Compose — ProGuard Release Rules
-dontobfuscate
-dontwarn kotlin.**
-dontwarn kotlinx.**
-dontwarn org.jetbrains.skia.**
-dontwarn org.jetbrains.skiko.**
-dontwarn org.sqlite.**
-dontwarn com.jetbrains.**
-dontwarn java.lang.invoke.MethodHandle

# JBR API (WindowDecorations / CustomTitleBar)
-keep class com.jetbrains.** { *; }

# WinTerm FFM upcall methods (looked up by name via MethodHandles.lookup().findStatic)
-keep class com.winterm.core.ghostty.GhosttyNative {
    private static void onWritePtyUpcall(...);
    private static void onTitleChangedUpcall(...);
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

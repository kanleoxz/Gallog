# ==============================================================================
# GalLog Windows Compose Desktop ProGuard Rules (Bytecode Shrinking)
# ==============================================================================

-dontobfuscate
-dontoptimize

# Main Desktop Entrypoint
-keep public class com.gallog.desktop.MainKt {
    public static void main(java.lang.String[]);
}

# Keep GalLog data models, Kotlinx Serialization generated serializers & companions
-keep class com.gallog.app.data.** { *; }
-keep class com.gallog.app.ui.viewmodel.GalLogUiState { *; }
-keep class com.gallog.app.ui.viewmodel.SortOption { *; }

-keepattributes *Annotation*, InnerClasses, EnclosingMethod, Signature, RuntimeVisibleAnnotations

-keepclassmembers class * {
    @kotlinx.serialization.Serializable *;
}

-keep,includedescriptorclasses class com.gallog.**$$serializer { *; }
-keepclassmembers class com.gallog.** {
    *** Companion;
    kotlinx.serialization.KSerializer serializer(...);
}

# Keep Enum values() / valueOf()
-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# Skiko & Compose Desktop native / AWT bridges
-keep class org.jetbrains.skiko.** { *; }
-keep class org.jetbrains.skia.** { *; }
-keep class androidx.compose.desktop.** { *; }

# Coroutines ServiceLoader & Swing dispatcher
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}
-keep class kotlinx.coroutines.swing.** { *; }

# OkHttp & Okio platform reflection
-keep class okhttp3.internal.platform.** { *; }
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# Jsoup optional W3C XML DOM bridge & compile-only JSpecify nullability annotations
-dontwarn org.jspecify.annotations.**
-dontwarn org.jsoup.helper.W3CDom*
-dontwarn javax.xml.**
-dontwarn org.w3c.dom.**
-dontwarn org.xml.sax.**

# Optional Android / Dalvik / Graal / Java9+ multi-release references
-dontwarn android.**
-dontwarn dalvik.**
-dontwarn sun.misc.Unsafe
-dontwarn java.lang.instrument.**
-dontwarn java.lang.management.**
-dontwarn javax.naming.**

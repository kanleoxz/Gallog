# Keep stack trace line numbers & Kotlin metadata for clean diagnostics
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod, SourceFile, LineNumberTable
-renamesourcefileattribute SourceFile

# Keep GalLog data models, enums, and kotlinx.serialization generated serializers intact
-keep class com.gallog.app.data.** { *; }
-keepclassmembers class * {
    @kotlinx.serialization.SerialName <fields>;
}
-keep,includedescriptorclasses class com.gallog.app.**$$serializer { *; }
-keepclassmembers class com.gallog.app.** {
    *** Companion;
}
-keepclasseswithmembers class com.gallog.app.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep enum com.gallog.app.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# Optional JVM/TLS providers referenced defensively by OkHttp / Okio / Jsoup
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-dontwarn javax.annotation.**
-dontwarn org.codehaus.mojo.animal_sniffer.**

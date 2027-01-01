# Aurefin Android R8 / ProGuard rules

# Preserve Kotlin metadata for reflection/serialization/DI stacks
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod,RuntimeVisibleAnnotations

# kotlinx.serialization
-keepclassmembers class * {
    @kotlinx.serialization.Serializable <fields>;
}
-keep,includedescriptorclasses class dev.aurefin.**$$serializer { *; }
-keepclassmembers class dev.aurefin.** {
    *** Companion;
}
-keepclasseswithmembers class dev.aurefin.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-dontwarn kotlinx.serialization.**

# Jellyfin SDK & Ktor / OkHttp
-dontwarn org.jellyfin.**
-dontwarn io.ktor.**
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.slf4j.**
-dontwarn java.awt.**
-dontwarn javax.swing.**
-dontwarn org.jetbrains.skia.**
-dontwarn com.google.errorprone.annotations.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# Coroutines
-dontwarn kotlinx.coroutines.**
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}

# SQLDelight / Coil 3 / Media3 ship their own consumer ProGuard rules; keep only warnings suppressed
# here so R8 can tree-shake and inline unused code paths.
-dontwarn app.cash.sqldelight.**
-dontwarn coil3.**
-dontwarn androidx.media3.**

# libass-android (ass-media uses reflection on MatroskaExtractor)
-keep class io.github.peerless2012.ass.** { *; }
-dontwarn io.github.peerless2012.ass.**

# Keep Android entrypoints
-keep class dev.aurefin.android.AurefinAndroidApplication { *; }
-keep class dev.aurefin.android.MainActivity { *; }

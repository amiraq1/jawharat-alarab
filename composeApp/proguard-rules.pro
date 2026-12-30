# Keep kotlinx.serialization models & Turnstile JS bridge
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt

-keepclassmembers class iq.jawharatalarab.core.platform.TurnstileJsBridge {
    @android.webkit.JavascriptInterface <methods>;
}

-keep,includedescriptorclasses class iq.jawharatalarab.data.**$$serializer { *; }
-keepclassmembers class iq.jawharatalarab.data.** {
    *** Companion;
}
-keepclasseswithmembers class iq.jawharatalarab.data.** {
    kotlinx.serialization.KSerializer serializer(...);
}

-keep class io.ktor.** { *; }
-keep class io.github.jan.supabase.** { *; }
-dontwarn io.ktor.**
-dontwarn io.github.jan.supabase.**

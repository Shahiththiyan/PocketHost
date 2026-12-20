# Keep kotlinx.serialization models for TryCloudflare API
-keepattributes *Annotation*, InnerClasses, Signature
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.pockethost.app.tunnel.**$$serializer { *; }
-keepclassmembers class com.pockethost.app.tunnel.** {
    *** Companion;
}
-keep,includedescriptorclasses class com.pockethost.app.data.**$$serializer { *; }
-keepclassmembers class com.pockethost.app.data.** {
    *** Companion;
}
-keep class com.pockethost.app.data.SavedFolder { *; }
-keep class com.pockethost.app.tunnel.QuickTunnelApiResponse { *; }
-keep class com.pockethost.app.tunnel.QuickTunnelResult { *; }
-keep class com.pockethost.app.tunnel.QuickTunnelApiError { *; }
-keep class com.pockethost.app.tunnel.CloudflaredCredentialsFile { *; }

# Keep Ktor CIO engine, routing, and coroutines service loaders
-keep class io.ktor.** { *; }
-keep class kotlinx.coroutines.** { *; }
-dontwarn io.ktor.**
-dontwarn kotlinx.atomicfu.**
-dontwarn org.slf4j.**
-dontwarn java.lang.management.**
-dontwarn javax.naming.**
-dontwarn org.bouncycastle.**
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**

# OkHttp / Okio optional platform classes
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**

# DataStore Preferences
-keep class androidx.datastore.** { *; }

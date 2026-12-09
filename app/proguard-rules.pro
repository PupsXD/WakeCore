# WakeCore R8 / ProGuard keep rules

# Keep kotlinx.serialization models & generated serializers
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.wakecore.app.domain.model.**$$serializer { *; }
-keepclassmembers class com.wakecore.app.domain.model.** {
    *** Companion;
}
-keepclasseswithmembers class com.wakecore.app.domain.model.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.wakecore.app.data.prefs.**$$serializer { *; }
-keepclassmembers class com.wakecore.app.data.prefs.** {
    *** Companion;
}
-keepclasseswithmembers class com.wakecore.app.data.prefs.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep class com.wakecore.app.domain.model.** { *; }
-keep class com.wakecore.app.data.prefs.** { *; }

# Keep Android components declared in Manifest
-keep class com.wakecore.app.WakeCoreApplication { *; }
-keep class com.wakecore.app.MainActivity { *; }
-keep class com.wakecore.app.ui.ringing.** { *; }
-keep class com.wakecore.app.service.** { *; }

# Suppress optional platform warnings from OkHttp / Conscrypt / ZXing
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

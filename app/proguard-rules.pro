# Правила ProGuard / R8 для release-збірки «Світло Житомир»
-keepattributes *Annotation*, InnerClasses, Signature
-dontnote kotlinx.serialization.AnnotationsKt

# kotlinx.serialization
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class ua.zt.svitlo.**$$serializer { *; }
-keepclassmembers class ua.zt.svitlo.** {
    *** Companion;
}
-keepclasseswithmembers class ua.zt.svitlo.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# OkHttp / Jsoup безпечні винятки попереджень
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.jsoup.**
-dontwarn javax.annotation.**

# Osler release rules (R8 full mode).

# kotlinx.serialization: generated serializers are looked up by reflection.
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.osler.app.**$$serializer { *; }
-keepclassmembers class com.osler.app.** {
    *** Companion;
}
-keepclasseswithmembers class com.osler.app.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Theme mode is stored by enum name and restored with valueOf.
-keepclassmembers enum com.osler.app.ui.theme.ThemeMode { *; }

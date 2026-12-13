# Osler release rules (R8 full mode).

# Aggressive shrinking: let R8 widen access and repackage the app's own classes, which
# unlocks inlining and removes the original package layout from the APK.
-allowaccessmodification
-repackageclasses 'com.osler.app'
-optimizationpasses 5

# Debug logging: the calls stay in the source but vanish from the release APK.
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
    public static int w(...);
    public static int e(...);
}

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

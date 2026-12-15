# Release builds are shrunk with R8.
# kotlinx.serialization and Compose ship their own rules. Keep the app's @Serializable
# classes' generated serializers, used to read saved data and shared files.
-keepattributes *Annotation*, InnerClasses
-keepclassmembers @kotlinx.serialization.Serializable class com.yarongoldshtein.** {
    *** Companion;
    *** INSTANCE;
    kotlinx.serialization.KSerializer serializer(...);
}
-keepclasseswithmembers class com.yarongoldshtein.**$$serializer { *; }
# Keep enum names: they are stored in saved data and exported files.
-keepclassmembers enum com.yarongoldshtein.** { *; }

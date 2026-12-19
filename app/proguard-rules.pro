# Release builds are shrunk with R8. These keep what is reached by reflection or from outside the code.

# Asks for hidden window APIs through reflection and Unsafe on its own classes.
-keep class org.lsposed.hiddenapibypass.** { *; }

# osmdroid and Mapsforge (offline maps) load tile sources, render themes and parsers by name.
-keep class org.osmdroid.** { *; }
-keep class org.mapsforge.** { *; }
-dontwarn org.osmdroid.**
-dontwarn org.mapsforge.**
-dontwarn org.kxml2.**
-dontwarn org.xmlpull.**
-dontwarn javax.imageio.**
-dontwarn java.awt.**

# The Claude SDK (trouble code explanations) ships its own keep rules; these are optional parts of its
# dependencies (JSON schema generation, server-side annotations) that Android doesn't have or need.
-dontwarn java.beans.**
-dontwarn javax.annotation.**
-dontwarn javax.lang.model.**
-dontwarn javax.validation.**
-dontwarn jakarta.validation.**
-dontwarn com.google.errorprone.annotations.**
-dontwarn io.swagger.v3.oas.annotations.**
-dontwarn com.github.victools.jsonschema.**
-dontwarn io.opentelemetry.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# Keep stack traces readable in the crash log.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

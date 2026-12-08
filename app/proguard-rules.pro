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

# Keep stack traces readable in the crash log.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

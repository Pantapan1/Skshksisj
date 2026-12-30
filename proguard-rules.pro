# Coil
-keepattributes *Annotation*
-dontwarn okhttp3.**
-dontwarn okio.**

# Media3 / ExoPlayer
-keep class androidx.media3.** { *; }

# Biometric
-keep class androidx.biometric.** { *; }

# ExifInterface
-keep class androidx.exifinterface.** { *; }

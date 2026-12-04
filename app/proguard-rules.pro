# kotlinx.serialization ships its own consumer rules; keep our DTO serializers' companions just in case.
-keepclassmembers @kotlinx.serialization.Serializable class io.github.nishankk18.tuneline.** {
    *** Companion;
    kotlinx.serialization.KSerializer serializer(...);
}

# FFmpeg decoder uses JNI.
-keep class androidx.media3.decoder.ffmpeg.** { *; }

# XmlPullParser is provided by the platform.
-dontwarn org.xmlpull.v1.**
-dontwarn org.kxml2.**

# audcalc v3.7.0 ProGuard / R8 Rules
-keep class com.arcalc.audcalc.model.** { *; }
-keep class com.arcalc.audcalc.data.** { *; }
-keep class com.arcalc.audcalc.providers.** { *; }
-keep class com.arcalc.audcalc.core.** { *; }
-keep class com.arcalc.audcalc.player.** { *; }
-keep class com.arcalc.audcalc.theme.** { *; }
-keep class com.arcalc.audcalc.widget.** { *; }
-keep class com.arcalc.audcalc.tile.** { *; }
-keep class com.arcalc.audcalc.receiver.** { *; }
-keep class com.arcalc.audcalc.service.** { *; }

-keepclassmembers class * extends androidx.room.RoomDatabase {
    public <init>();
}
-keepclassmembers class * extends android.appwidget.AppWidgetProvider {
    public <init>();
}

# OkHttp & Coroutines
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}

# Media3 & Palette
-dontwarn androidx.media3.**
-keep class androidx.media3.** { *; }
-keep class androidx.media3.exoplayer.hls.** { *; }
-keep class androidx.media3.exoplayer.trackselection.** { *; }
-keep class androidx.palette.** { *; }
-keep class coil.** { *; }

# NewPipeExtractor & Rhino JS
-keep class org.schabi.newpipe.extractor.** { *; }
-keep class org.mozilla.javascript.** { *; }
-keep class org.mozilla.classfile.ClassFileWriter
-dontwarn org.mozilla.javascript.tools.**
-dontwarn org.jsoup.**

# youtubedl-android
-keep class com.yausername.** { *; }
-dontwarn com.yausername.**

# Mozilla Rhino JavaScript Engine & Desktop JDK Runtime Exclusions (R8 / NewPipeExtractor)
-keep class org.mozilla.classfile.** { *; }
-dontwarn org.mozilla.javascript.**
-dontwarn org.mozilla.classfile.**
-dontwarn org.schabi.newpipe.extractor.**
-dontwarn java.beans.**
-dontwarn jdk.dynalink.**
-dontwarn java.lang.invoke.**
-dontwarn javax.script.**
-dontwarn org.w3c.dom.**
-dontwarn org.xml.sax.**

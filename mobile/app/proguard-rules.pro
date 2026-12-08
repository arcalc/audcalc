-keep class com.arcalc.audcalc.model.** { *; }
-keep class com.arcalc.audcalc.data.** { *; }
-keep class com.arcalc.audcalc.providers.** { *; }
-keepclassmembers class * extends androidx.room.RoomDatabase {
    public <init>();
}
-dontwarn androidx.media3.**

# Add project specific ProGuard rules here.
# Preserve line numbers and source filenames for clear Play Console crash stack traces.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Preserve Kotlin metadata and coroutines internals
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}

# Preserve Room database, DAOs, and entity models
-keep class * extends androidx.room.RoomDatabase { *; }
-keepclassmembers class * extends androidx.room.RoomDatabase { *; }
-keep class com.example.data.local.** { *; }

# Preserve Jetpack DataStore Preferences
-keepclassmembers class * extends androidx.datastore.preferences.protobuf.GeneratedMessageLite { *; }

# Keep Coil and Android runtime components cleanly
-dontwarn okhttp3.**
-dontwarn okio.**

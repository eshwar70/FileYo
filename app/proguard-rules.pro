# JNI entry points are looked up by name.
-keep class dev.offlineoffice.pdf.PdfiumNative { native <methods>; }

# Native callbacks, Office service/IPC/JNI classes, and WebView JS bridges.
-keep class org.libreoffice.androidlib.** { *; }
-keep class dev.offlineoffice.office.** { *; }
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

# Room database, DAOs, and entities.
-keep class * extends androidx.room.RoomDatabase { *; }
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao interface * { *; }
-keep @androidx.room.Dao class * { *; }

# App entry points referenced by AndroidManifest.xml.
-keep class dev.offlineoffice.app.OfficeApp { *; }
-keep class dev.offlineoffice.app.MainActivity { *; }

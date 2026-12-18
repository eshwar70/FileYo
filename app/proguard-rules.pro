# JNI entry points are looked up by name.
-keep class dev.offlineoffice.pdf.PdfiumNative { native <methods>; }

# Native callbacks, Office automation, scanner instrumentation and persisted model names.
-keep class org.libreoffice.androidlib.** { *; }
-keep class dev.offlineoffice.** { *; }
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

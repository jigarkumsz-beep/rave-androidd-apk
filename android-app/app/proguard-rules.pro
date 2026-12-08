# Keep WebView JS interfaces and AndroidX WebKit classes intact
-keepattributes *Annotation*
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

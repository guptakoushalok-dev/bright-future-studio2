# Keep methods exposed to JavaScript.
-keepclassmembers class com.brightfuture.ai.learningstudio.AndroidBridge {
    @android.webkit.JavascriptInterface <methods>;
}
-keepattributes JavascriptInterface

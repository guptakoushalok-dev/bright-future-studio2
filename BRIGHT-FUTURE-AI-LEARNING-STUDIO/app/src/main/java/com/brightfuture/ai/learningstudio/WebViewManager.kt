package com.brightfuture.ai.learningstudio

import android.annotation.SuppressLint
import android.graphics.Color
import android.view.ViewGroup
import android.webkit.WebSettings
import android.webkit.WebView
import android.widget.FrameLayout
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewAssetLoader
import androidx.webkit.WebViewFeature

/** Creates, configures and destroys the WebView. */
class WebViewManager(private val activity: MainActivity) {

    lateinit var webView: WebView
        private set

    /** True only while a page from a trusted https host is loaded. Read by the JS bridge. */
    @Volatile
    var pageTrusted: Boolean = false

    private val assetLoader: WebViewAssetLoader = WebViewAssetLoader.Builder()
        .setDomain(AppConfig.LOCAL_HOST)
        .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(activity))
        .build()

    @SuppressLint("SetJavaScriptEnabled")
    fun create(container: FrameLayout): WebView {
        val wv = WebView(activity)
        wv.layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        )
        wv.setBackgroundColor(Color.WHITE)

        val s = wv.settings
        s.javaScriptEnabled = true                 // required: the app is JavaScript
        s.domStorageEnabled = true                 // localStorage (API key, history)
        s.allowFileAccess = false                  // no file:// access
        s.allowContentAccess = false
        s.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        s.mediaPlaybackRequiresUserGesture = false // generated audio auto-plays after async work
        s.setSupportMultipleWindows(false)         // target=_blank / window.open -> same view -> routed externally
        s.javaScriptCanOpenWindowsAutomatically = false
        s.cacheMode = WebSettings.LOAD_DEFAULT
        s.useWideViewPort = true                   // honours <meta name="viewport">
        s.loadWithOverviewMode = false
        s.setSupportZoom(true)                     // keep pinch-zoom for accessibility
        s.builtInZoomControls = true
        s.displayZoomControls = false

        if (WebViewFeature.isFeatureSupported(WebViewFeature.SAFE_BROWSING_ENABLE)) {
            WebSettingsCompat.setSafeBrowsingEnabled(s, true)
        }
        // The web app has its own dark mode toggle; do not let the system darken it twice.
        if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
            WebSettingsCompat.setAlgorithmicDarkeningAllowed(s, false)
        } else if (WebViewFeature.isFeatureSupported(WebViewFeature.FORCE_DARK)) {
            @Suppress("DEPRECATION")
            WebSettingsCompat.setForceDark(s, WebSettingsCompat.FORCE_DARK_OFF)
        }

        WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG)

        wv.webViewClient = WebViewClientHandler(activity, this, assetLoader)
        wv.webChromeClient = WebChromeHandler(activity)
        wv.setDownloadListener { url, _, _, _, _ ->
            activity.downloadHandler.openHttpDownloadExternally(url)
        }
        wv.addJavascriptInterface(AndroidBridge(activity, this), AndroidBridge.NAME)

        container.addView(wv)
        webView = wv
        return wv
    }

    fun destroy() {
        if (!::webView.isInitialized) return
        (webView.parent as? ViewGroup)?.removeView(webView)
        webView.stopLoading()
        webView.webViewClient = android.webkit.WebViewClient()
        webView.webChromeClient = null
        webView.removeJavascriptInterface(AndroidBridge.NAME)
        webView.destroy()
    }
}

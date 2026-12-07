package com.brightfuture.ai.learningstudio

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.webkit.JavascriptInterface

/**
 * Methods callable from the page as window.AndroidBridge.*.
 * Only a page served from a trusted https host may use them (checked on every call).
 * JavaScript-interface methods run on a background thread: touch the UI via runOnUiThread.
 * No data passed through here is ever logged.
 */
class AndroidBridge(
    private val activity: MainActivity,
    private val manager: WebViewManager
) {
    companion object {
        const val NAME = "AndroidBridge"
        private const val MAX_BASE64_CHARS = 40_000_000   // ~30 MB of file data
    }

    @JavascriptInterface
    fun isAndroid(): Boolean = true

    @JavascriptInterface
    fun getAppVersion(): String = BuildConfig.VERSION_NAME

    /** base64Data must be plain base64 (no "data:...;base64," prefix). */
    @JavascriptInterface
    fun saveFile(fileName: String?, mimeType: String?, base64Data: String?) {
        if (!manager.pageTrusted || fileName == null || base64Data == null) return
        if (base64Data.length > MAX_BASE64_CHARS) return
        activity.downloadHandler.offerExport(fileName, mimeType ?: "", base64Data)
    }

    @JavascriptInterface
    fun printPage() {
        if (!manager.pageTrusted) return
        activity.runOnUiThread { activity.downloadHandler.printWebView(manager.webView) }
    }

    @JavascriptInterface
    fun copyText(text: String?) {
        if (!manager.pageTrusted || text == null) return
        activity.runOnUiThread {
            val cm = activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("Bright Future", text))
        }
    }

    /** Lets the native status/navigation bar follow the page's Light/Dark mode. */
    @JavascriptInterface
    fun setTheme(dark: Boolean) {
        if (!manager.pageTrusted) return
        activity.runOnUiThread { activity.applyPageTheme(dark) }
    }
}

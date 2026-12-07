package com.brightfuture.ai.learningstudio

import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.net.http.SslError
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.webkit.WebViewAssetLoader

/** Navigation policy, asset serving and network / SSL error handling. */
class WebViewClientHandler(
    private val activity: MainActivity,
    private val manager: WebViewManager,
    private val assetLoader: WebViewAssetLoader
) : WebViewClient() {

    override fun shouldInterceptRequest(
        view: WebView?, request: WebResourceRequest
    ): WebResourceResponse? = assetLoader.shouldInterceptRequest(request.url)

    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest): Boolean =
        route(request.url)

    /** @return true when the app handled the URL (WebView must NOT load it). */
    private fun route(uri: Uri): Boolean {
        val scheme = uri.scheme?.lowercase()
        return when {
            AppConfig.isTrusted(uri) -> false                 // internal page: stay in the WebView
            scheme == "about" -> false                        // about:blank
            scheme == "http" || scheme == "https" ||
                scheme == "mailto" || scheme == "tel" -> {    // external: system browser / app
                openExternal(uri); true
            }
            else -> true                                      // block file:, blob:, data:, intent: ...
        }
    }

    private fun openExternal(uri: Uri) {
        try {
            activity.startActivity(Intent(Intent.ACTION_VIEW, uri))
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(activity, R.string.no_app_for_link, Toast.LENGTH_SHORT).show()
        }
    }

    override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
        manager.pageTrusted = url != null && AppConfig.isTrusted(Uri.parse(url))
        activity.onPageStarted()
    }

    override fun onPageFinished(view: WebView?, url: String?) {
        activity.onPageFinished()
    }

    override fun onReceivedError(
        view: WebView?, request: WebResourceRequest, error: WebResourceError
    ) {
        val host = request.url.host
        val critical = request.isForMainFrame || host == "cdn.tailwindcss.com"
        if (!critical) return                                  // other resources fail quietly
        val offline = !NetworkUtils.isOnline(activity) ||
            error.errorCode == ERROR_HOST_LOOKUP ||
            error.errorCode == ERROR_CONNECT ||
            error.errorCode == ERROR_TIMEOUT
        if (offline) activity.showLoadError(R.string.error_title_offline, R.string.error_msg_offline)
        else activity.showLoadError(R.string.error_title_load, R.string.error_msg_load)
    }

    override fun onReceivedHttpError(
        view: WebView?, request: WebResourceRequest, errorResponse: WebResourceResponse
    ) {
        if (request.isForMainFrame) {
            activity.showLoadError(R.string.error_title_load, R.string.error_msg_load)
        }
    }

    // Never bypass certificate validation.
    override fun onReceivedSslError(view: WebView?, handler: SslErrorHandler, error: SslError?) {
        handler.cancel()
        activity.showLoadError(R.string.error_title_load, R.string.error_msg_ssl)
    }

    override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
        activity.onRendererGone()
        return true   // we handled it; the app must not crash
    }
}

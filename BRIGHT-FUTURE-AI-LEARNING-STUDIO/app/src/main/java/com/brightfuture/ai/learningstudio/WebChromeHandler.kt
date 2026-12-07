package com.brightfuture.ai.learningstudio

import android.net.Uri
import android.webkit.JsResult
import android.webkit.PermissionRequest
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebView
import androidx.appcompat.app.AlertDialog

/**
 * Handles progress, the file chooser and JavaScript dialogs.
 * Without onJsAlert/onJsConfirm, alert() and confirm() do nothing in a WebView
 * (confirm() would always return false and "Reset" / "Clear history" would never run).
 */
class WebChromeHandler(private val activity: MainActivity) : WebChromeClient() {

    override fun onProgressChanged(view: WebView?, newProgress: Int) {
        activity.onLoadProgress(newProgress)
    }

    override fun onShowFileChooser(
        webView: WebView?,
        filePathCallback: ValueCallback<Array<Uri>>,
        fileChooserParams: FileChooserParams
    ): Boolean = activity.fileChooserManager.show(filePathCallback, fileChooserParams)

    override fun onJsAlert(
        view: WebView?, url: String?, message: String?, result: JsResult
    ): Boolean {
        if (activity.isFinishing || activity.isDestroyed) {
            result.cancel(); return true
        }
        AlertDialog.Builder(activity)
            .setTitle(R.string.app_subtitle)
            .setMessage(message)
            .setPositiveButton(R.string.ok) { _, _ -> result.confirm() }
            .setOnCancelListener { result.cancel() }
            .show()
        return true
    }

    override fun onJsConfirm(
        view: WebView?, url: String?, message: String?, result: JsResult
    ): Boolean {
        if (activity.isFinishing || activity.isDestroyed) {
            result.cancel(); return true
        }
        AlertDialog.Builder(activity)
            .setTitle(R.string.app_subtitle)
            .setMessage(message)
            .setPositiveButton(R.string.ok) { _, _ -> result.confirm() }
            .setNegativeButton(R.string.cancel) { _, _ -> result.cancel() }
            .setOnCancelListener { result.cancel() }
            .show()
        return true
    }

    // No camera / microphone / location needed.
    override fun onPermissionRequest(request: PermissionRequest) {
        request.deny()
    }

    // Intentionally no onConsoleMessage override: page logs are never forwarded to logcat.
}

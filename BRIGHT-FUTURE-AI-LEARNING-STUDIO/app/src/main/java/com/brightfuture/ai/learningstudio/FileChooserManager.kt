package com.brightfuture.ai.learningstudio

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts

/**
 * Bridges <input type="file"> in the WebView to the Android document picker
 * (Storage Access Framework). No storage permission is required.
 *
 * Must be constructed in Activity.onCreate (before the activity is STARTED).
 */
class FileChooserManager(private val activity: ComponentActivity) {

    private var pendingCallback: ValueCallback<Array<Uri>>? = null

    private val launcher = activity.registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val callback = pendingCallback
        pendingCallback = null
        if (callback != null) {
            // Always answer the callback, otherwise the file input stops working until reload.
            val uris: Array<Uri>? =
                if (result.resultCode == Activity.RESULT_OK)
                    WebChromeClient.FileChooserParams.parseResult(result.resultCode, result.data)
                else null
            callback.onReceiveValue(uris)
        }
    }

    fun show(
        callback: ValueCallback<Array<Uri>>,
        params: WebChromeClient.FileChooserParams
    ): Boolean {
        // A previous chooser that never returned must be cancelled first.
        pendingCallback?.onReceiveValue(null)
        pendingCallback = callback

        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(Intent.EXTRA_MIME_TYPES, AppConfig.ALLOWED_MIME_TYPES)
            putExtra(
                Intent.EXTRA_ALLOW_MULTIPLE,
                params.mode == WebChromeClient.FileChooserParams.MODE_OPEN_MULTIPLE
            )
        }
        return try {
            launcher.launch(intent)
            true
        } catch (e: ActivityNotFoundException) {
            pendingCallback = null
            callback.onReceiveValue(null)
            Toast.makeText(activity, R.string.no_file_picker, Toast.LENGTH_LONG).show()
            true
        }
    }

    /** Call from onDestroy so a dangling callback does not leak. */
    fun cancelPending() {
        pendingCallback?.onReceiveValue(null)
        pendingCallback = null
    }
}

package com.brightfuture.ai.learningstudio

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.print.PrintAttributes
import android.print.PrintManager
import android.util.Base64
import android.webkit.WebView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.core.content.FileProvider
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Export handling. (Named DownloadHandler to avoid clashing with android.app.DownloadManager.)
 *
 * WebView ignores blob: downloads (<a download>), so the web page hands the file
 * to AndroidBridge.saveFile(); this class then lets the user either
 *   - save it anywhere through the system "Create document" screen (SAF, no permission), or
 *   - share it through the Android share sheet (FileProvider).
 *
 * Must be constructed in Activity.onCreate.
 */
class DownloadHandler(private val activity: ComponentActivity) {

    private val io = Executors.newSingleThreadExecutor()

    private var pendingBytes: ByteArray? = null

    private val createDocumentLauncher = activity.registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val bytes = pendingBytes
        pendingBytes = null
        val uri = result.data?.data
        if (result.resultCode != Activity.RESULT_OK || uri == null || bytes == null) return@registerForActivityResult
        io.execute {
            val ok = try {
                activity.contentResolver.openOutputStream(uri, "wt")?.use { it.write(bytes) } != null
            } catch (e: Exception) {
                false
            }
            activity.runOnUiThread {
                Toast.makeText(
                    activity,
                    if (ok) R.string.file_saved else R.string.file_save_failed,
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    /** Called from the JS bridge (any thread). */
    fun offerExport(fileName: String, mimeType: String, base64Data: String) {
        val bytes = try {
            Base64.decode(base64Data, Base64.DEFAULT)
        } catch (e: IllegalArgumentException) {
            activity.runOnUiThread {
                Toast.makeText(activity, R.string.file_save_failed, Toast.LENGTH_LONG).show()
            }
            return
        }
        val safeName = sanitizeFileName(fileName)
        val safeMime = normalizeMime(mimeType)
        activity.runOnUiThread { showChoiceDialog(safeName, safeMime, bytes) }
    }

    private fun showChoiceDialog(name: String, mime: String, bytes: ByteArray) {
        if (activity.isFinishing || activity.isDestroyed) return
        val items = arrayOf(
            activity.getString(R.string.save_to_device),
            activity.getString(R.string.share)
        )
        AlertDialog.Builder(activity)
            .setTitle(activity.getString(R.string.export_title) + ": " + name)
            .setItems(items) { _, which ->
                if (which == 0) saveToDevice(name, mime, bytes) else share(name, mime, bytes)
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun saveToDevice(name: String, mime: String, bytes: ByteArray) {
        pendingBytes = bytes
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = mime
            putExtra(Intent.EXTRA_TITLE, name)
        }
        try {
            createDocumentLauncher.launch(intent)
        } catch (e: ActivityNotFoundException) {
            pendingBytes = null
            Toast.makeText(activity, R.string.file_save_failed, Toast.LENGTH_LONG).show()
        }
    }

    private fun share(name: String, mime: String, bytes: ByteArray) {
        io.execute {
            try {
                val dir = File(activity.cacheDir, "exports").apply { mkdirs() }
                dir.listFiles()?.forEach { it.delete() }          // keep cache small
                val file = File(dir, name)
                file.writeBytes(bytes)
                val uri = FileProvider.getUriForFile(
                    activity, "${activity.packageName}.fileprovider", file
                )
                activity.runOnUiThread {
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = mime
                        putExtra(Intent.EXTRA_STREAM, uri)
                        putExtra(Intent.EXTRA_SUBJECT, name)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    try {
                        activity.startActivity(
                            Intent.createChooser(send, activity.getString(R.string.share_chooser))
                        )
                    } catch (e: ActivityNotFoundException) {
                        Toast.makeText(activity, R.string.share_failed, Toast.LENGTH_LONG).show()
                    }
                }
            } catch (e: Exception) {
                activity.runOnUiThread {
                    Toast.makeText(activity, R.string.share_failed, Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    /** Opens the Android print dialog (Print / "Save as PDF"). Main thread only. */
    fun printWebView(webView: WebView) {
        try {
            val pm = activity.getSystemService(Context.PRINT_SERVICE) as PrintManager
            val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
            val jobName = "BrightFuture_Chapter_$stamp"
            pm.print(
                jobName,
                webView.createPrintDocumentAdapter(jobName),
                PrintAttributes.Builder().setMediaSize(PrintAttributes.MediaSize.ISO_A4).build()
            )
        } catch (e: Exception) {
            Toast.makeText(activity, R.string.print_failed, Toast.LENGTH_LONG).show()
        }
    }

    /** Plain http(s) download links are handed to the system browser. */
    fun openHttpDownloadExternally(url: String) {
        val uri = Uri.parse(url)
        if (uri.scheme != "https" && uri.scheme != "http") return
        try {
            activity.startActivity(Intent(Intent.ACTION_VIEW, uri))
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(activity, R.string.no_app_for_link, Toast.LENGTH_LONG).show()
        }
    }

    private fun sanitizeFileName(raw: String): String {
        val cleaned = raw.replace(Regex("[^A-Za-z0-9._ \\-]"), "_").trim().take(100)
        return if (cleaned.isBlank() || cleaned.startsWith(".")) "BrightFuture_export.txt" else cleaned
    }

    private fun normalizeMime(raw: String): String = when (raw.lowercase().substringBefore(';').trim()) {
        "text/plain" -> "text/plain"
        "text/html" -> "text/html"
        "application/msword" -> "application/msword"
        "application/pdf" -> "application/pdf"
        "audio/wav", "audio/x-wav", "audio/wave" -> "audio/wav"
        else -> "application/octet-stream"
    }

    fun shutdown() = io.shutdown()
}

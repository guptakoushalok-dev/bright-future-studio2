package com.brightfuture.ai.learningstudio

import android.os.Bundle
import android.os.SystemClock
import android.view.View
import android.webkit.WebView
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatActivity
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat

class MainActivity : AppCompatActivity() {

    lateinit var fileChooserManager: FileChooserManager
        private set
    lateinit var downloadHandler: DownloadHandler
        private set

    private lateinit var webViewManager: WebViewManager
    private lateinit var rootLayout: FrameLayout
    private lateinit var webContainer: FrameLayout
    private lateinit var progressBar: ProgressBar
    private lateinit var errorLayout: View
    private lateinit var errorTitle: TextView
    private lateinit var errorMessage: TextView

    private var lastBackPressMs = 0L

    private val webView: WebView get() = webViewManager.webView

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_main)

        rootLayout = findViewById(R.id.rootLayout)
        webContainer = findViewById(R.id.webContainer)
        progressBar = findViewById(R.id.progressBar)
        errorLayout = findViewById(R.id.errorLayout)
        errorTitle = findViewById(R.id.errorTitle)
        errorMessage = findViewById(R.id.errorMessage)
        findViewById<Button>(R.id.retryButton).setOnClickListener { loadStart() }

        // Activity-result launchers must be registered before the activity is STARTED.
        fileChooserManager = FileChooserManager(this)
        downloadHandler = DownloadHandler(this)
        webViewManager = WebViewManager(this)
        webViewManager.create(webContainer)

        // Edge-to-edge: keep content clear of system bars, cutout and the keyboard.
        ViewCompat.setOnApplyWindowInsetsListener(rootLayout) { v, insets ->
            val types = WindowInsetsCompat.Type.systemBars() or
                WindowInsetsCompat.Type.displayCutout() or
                WindowInsetsCompat.Type.ime()
            val bars = insets.getInsets(types)
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            WindowInsetsCompat.CONSUMED
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = onBack()
        })

        val restored = savedInstanceState?.let { webView.restoreState(it) } != null
        if (!restored) loadStart()
    }

    // ---------------------------------------------------------------- loading

    fun loadStart() {
        hideError()
        if (AppConfig.REQUIRE_INTERNET_AT_LAUNCH && !NetworkUtils.isOnline(this)) {
            showLoadError(R.string.error_title_offline, R.string.error_msg_offline)
            return
        }
        webView.loadUrl(AppConfig.startUrl())
    }

    fun showLoadError(@StringRes title: Int, @StringRes message: Int) {
        runOnUiThread {
            errorTitle.setText(title)
            errorMessage.setText(message)
            errorLayout.visibility = View.VISIBLE
            progressBar.visibility = View.GONE
        }
    }

    private fun hideError() {
        errorLayout.visibility = View.GONE
    }

    fun onPageStarted() {
        progressBar.progress = 0
        progressBar.visibility = View.VISIBLE
    }

    fun onLoadProgress(progress: Int) {
        progressBar.progress = progress
        progressBar.visibility = if (progress in 0..99) View.VISIBLE else View.GONE
    }

    fun onPageFinished() {
        progressBar.visibility = View.GONE
    }

    /** The WebView's renderer process died (low memory / crash): rebuild instead of crashing. */
    fun onRendererGone() {
        runOnUiThread {
            webViewManager.destroy()
            webViewManager.create(webContainer)
            Toast.makeText(this, R.string.renderer_crashed, Toast.LENGTH_LONG).show()
            loadStart()
        }
    }

    /** Called through AndroidBridge.setTheme so the bars match the page's Light/Dark mode. */
    fun applyPageTheme(dark: Boolean) {
        rootLayout.setBackgroundColor(
            getColor(if (dark) R.color.page_dark else R.color.page_light)
        )
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.isAppearanceLightStatusBars = !dark
        controller.isAppearanceLightNavigationBars = !dark
    }

    // ------------------------------------------------------------------- back

    private fun onBack() {
        if (errorLayout.visibility == View.VISIBLE) {
            confirmExit(); return
        }
        // 1) close the "Saved chapters" dialog if it is open
        val closeModalJs = "(function(){var m=document.getElementById('historyModal');" +
            "if(m&&!m.classList.contains('hidden')){m.classList.add('hidden');return 'closed';}" +
            "return 'none';})()"
        webView.evaluateJavascript(closeModalJs) { result ->
            if (result?.contains("closed") == true) return@evaluateJavascript
            // 2) navigate back in WebView history, 3) otherwise exit (with a double-press guard)
            if (webView.canGoBack()) webView.goBack() else confirmExit()
        }
    }

    private fun confirmExit() {
        val now = SystemClock.elapsedRealtime()
        if (now - lastBackPressMs < 2000) {
            finish()
        } else {
            lastBackPressMs = now
            Toast.makeText(this, R.string.press_back_again, Toast.LENGTH_SHORT).show()
        }
    }

    // -------------------------------------------------------------- lifecycle

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        webView.saveState(outState)
    }

    override fun onResume() {
        super.onResume()
        webView.onResume()
    }

    override fun onPause() {
        webView.onPause()
        super.onPause()
    }

    override fun onDestroy() {
        fileChooserManager.cancelPending()
        downloadHandler.shutdown()
        webViewManager.destroy()
        super.onDestroy()
    }
}

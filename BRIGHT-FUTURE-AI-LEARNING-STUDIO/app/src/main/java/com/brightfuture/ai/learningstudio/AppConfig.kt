package com.brightfuture.ai.learningstudio

import android.net.Uri

/**
 * Central configuration. Edit this file to switch between hosted and local mode.
 */
object AppConfig {

    enum class LoadMode { LOCAL, HOSTED }

    // ------------------------------------------------------------------
    // >>> CHANGE THIS to switch modes <<<
    //   LOCAL  : loads app/src/main/assets/index.html (works out of the box)
    //   HOSTED : loads HOSTED_URL (the hosted page must include the Android
    //            adapter block that is at the end of assets/index.html)
    // ------------------------------------------------------------------
    val LOAD_MODE: LoadMode = LoadMode.LOCAL

    // >>> OPTION A: put your website address here (https only) <<<
    const val HOSTED_URL = "https://YOUR-WEBSITE-URL.com"

    // OPTION B: local assets are served through WebViewAssetLoader on this
    // secure origin (instead of file:///android_asset/), so localStorage,
    // fetch() and the PDF.js worker behave like a normal https site and no
    // file:// access has to be enabled.
    const val LOCAL_HOST = "appassets.androidplatform.net"
    const val LOCAL_URL = "https://$LOCAL_HOST/assets/index.html"

    // Optional extra hosts that may stay inside the WebView (usually none).
    val EXTRA_TRUSTED_HOSTS: Set<String> = emptySet()

    // The page loads Tailwind, PDF.js and Lucide from CDNs. Keep true until you
    // bundle those libraries into assets (see README "Offline mode").
    const val REQUIRE_INTERNET_AT_LAUNCH = true

    // File picker filter. If a device hides .txt files, replace with arrayOf("*/*");
    // the web app validates the file type anyway.
    val ALLOWED_MIME_TYPES = arrayOf("application/pdf", "text/plain")

    private const val PLACEHOLDER_MARKER = "YOUR-WEBSITE-URL"

    private fun hostedConfigured(): Boolean =
        HOSTED_URL.startsWith("https://") && !HOSTED_URL.contains(PLACEHOLDER_MARKER)

    /** Hosted mode silently falls back to local while the placeholder URL is unchanged. */
    fun startUrl(): String =
        if (LOAD_MODE == LoadMode.HOSTED && hostedConfigured()) HOSTED_URL else LOCAL_URL

    private fun startHost(): String? = Uri.parse(startUrl()).host?.lowercase()

    /** A URL is "internal" (stays in the WebView, may use the Android bridge) only if https + trusted host. */
    fun isTrusted(uri: Uri): Boolean {
        if (uri.scheme?.lowercase() != "https") return false
        val host = uri.host?.lowercase() ?: return false
        return host == startHost() || host in EXTRA_TRUSTED_HOSTS
    }
}

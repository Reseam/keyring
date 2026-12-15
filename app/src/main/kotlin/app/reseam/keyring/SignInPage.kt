// SPDX-FileCopyrightText: 2013-2026 microG Project Team
// SPDX-FileCopyrightText: 2026 Reseam contributors <https://reseam.app>
// SPDX-License-Identifier: Apache-2.0

package app.reseam.keyring

import android.annotation.SuppressLint
import android.app.Activity
import android.net.Uri
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.webkit.CookieManager
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.ProgressBar
import java.io.IOException
import java.util.Locale

internal const val EMBEDDED_SETUP_URL = "https://accounts.google.com/EmbeddedSetup"
private const val PROGRAMMATIC_AUTH_URL = "https://accounts.google.com/o/oauth2/programmatic_auth"
private const val GOOGLE_SUITE_URL = "https://accounts.google.com/signin/continue"
private const val OAUTH_TOKEN_COOKIE = "oauth_token"

/**
 * Google's Android sign-in page, which fills [activity] once it loads. It hands Play services an
 * `oauth_token` cookie once the user is through and drives its host over the `mm` JavaScript bridge.
 */
internal class SignInPage(
    private val activity: Activity,
    private val onOauthToken: (String) -> Unit,
    private val onFailure: (IOException) -> Unit,
) {
    private val progress = ProgressBar(activity)
    private val webView = createWebView()
    private var closed = false

    init {
        val background = activity.obtainStyledAttributes(intArrayOf(android.R.attr.colorBackground))
        activity.setContentView(FrameLayout(activity).apply {
            fitsSystemWindows = true
            setBackgroundColor(background.getColor(0, 0))
            addView(webView, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
            addView(progress, FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.CENTER))
        })
        background.recycle()
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun createWebView() = WebView(activity).apply {
        settings.apply {
            userAgentString = "$userAgentString MinuteMaid"
            javaScriptEnabled = true
            setSupportMultipleWindows(false)
            allowFileAccess = false
            setSupportZoom(false)
            useWideViewPort = false
        }
        addJavascriptInterface(SignInBridge(activity, this@SignInPage, this), "mm")
        webViewClient = PageClient()
    }

    fun load() {
        closed = false
        hide()
        CookieManager.getInstance().apply {
            setAcceptCookie(true)
            removeAllCookies { webView.loadUrl(setupUrl(Locale.getDefault())) }
        }
    }

    fun goBack(): Boolean {
        val canGoBack = webView.visibility == View.VISIBLE && webView.canGoBack()
        if (canGoBack) webView.goBack()
        return canGoBack
    }

    // The page leaves the browser signed in to the whole account, which nothing needs once it has closed.
    fun destroy() {
        CookieManager.getInstance().removeAllCookies(null)
        webView.destroy()
    }

    fun show() = activity.runOnUiThread {
        webView.visibility = View.VISIBLE
        progress.visibility = View.GONE
    }

    private fun hide() {
        webView.visibility = View.INVISIBLE
        progress.visibility = View.VISIBLE
    }

    fun close(url: String) = activity.runOnUiThread {
        if (closed) return@runOnUiThread
        closed = true
        hide()
        val oauthToken = CookieManager.getInstance().getCookie(url).orEmpty().split(';')
            .map { it.trim().split('=', limit = 2) }
            .firstOrNull { it.size == 2 && it[0] == OAUTH_TOKEN_COOKIE }?.get(1)
        if (oauthToken == null) onFailure(AuthException("No $OAUTH_TOKEN_COOKIE cookie")) else onOauthToken(oauthToken)
    }

    private fun setupUrl(locale: Locale): String =
        Uri.parse(EMBEDDED_SETUP_URL).buildUpon()
            .appendQueryParameter("source", "android")
            .appendQueryParameter("xoauth_display_name", "Android Device")
            .appendQueryParameter("lang", locale.language)
            .appendQueryParameter("cc", locale.country.lowercase(Locale.ROOT))
            .appendQueryParameter("langCountry", locale.toString().lowercase(Locale.ROOT))
            .appendQueryParameter("hl", locale.toLanguageTag())
            .appendQueryParameter("tmpl", "new_account")
            .build().toString()

    private inner class PageClient : WebViewClient() {
        override fun onPageFinished(view: WebView, url: String) {
            val uri = Uri.parse(url)
            if (uri.fragment == "identifier" || uri.path.orEmpty().endsWith("/identifier")) show()
            when {
                uri.fragment == "close" || url.startsWith(GOOGLE_SUITE_URL) -> close(EMBEDDED_SETUP_URL)
                url.startsWith(PROGRAMMATIC_AUTH_URL) -> close(PROGRAMMATIC_AUTH_URL)
            }
        }

        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
            if (!request.isForMainFrame || closed) return
            closed = true
            hide()
            onFailure(IOException(error.description.toString()))
        }
    }
}

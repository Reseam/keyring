// SPDX-FileCopyrightText: 2013-2026 microG Project Team
// SPDX-FileCopyrightText: 2026 Reseam contributors <https://reseam.app>
// SPDX-License-Identifier: Apache-2.0

package app.reseam.keyring

import android.accounts.Account
import android.accounts.AccountAuthenticatorResponse
import android.accounts.AccountManager
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.util.Log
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
import kotlin.concurrent.thread

internal const val EMBEDDED_SETUP_URL = "https://accounts.google.com/EmbeddedSetup"
private const val PROGRAMMATIC_AUTH_URL = "https://accounts.google.com/o/oauth2/programmatic_auth"
private const val GOOGLE_SUITE_URL = "https://accounts.google.com/signin/continue"
private const val OAUTH_TOKEN_COOKIE = "oauth_token"
private const val EXTRA_CLIENT = "client"

// The app asking starts this intent itself and could name another app in it. That only lets the user
// grant the named app its own access, as tokens go to the caller Android names.
internal fun signInIntent(context: Context, client: Client, response: AccountAuthenticatorResponse): Intent =
    Intent(context, SignInActivity::class.java)
        .putExtra(EXTRA_CLIENT, client.packageName)
        .putExtra(AccountManager.KEY_ACCOUNT_AUTHENTICATOR_RESPONSE, response)

/**
 * Asks which account an app may use. A new one signs in on Google's Android sign-in page, which hands
 * Play services an `oauth_token` cookie once the user is through and drives its host over the `mm`
 * JavaScript bridge.
 */
class SignInActivity : Activity() {
    private lateinit var client: Client
    private lateinit var response: AccountAuthenticatorResponse
    private val accounts by lazy { GoogleAccounts(this) }
    private var page: SignInPage? = null
    private var answered = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        @Suppress("DEPRECATION")
        response = intent.getParcelableExtra(AccountManager.KEY_ACCOUNT_AUTHENTICATOR_RESPONSE) ?: return finish()
        client = intent.getStringExtra(EXTRA_CLIENT)?.let(::clientFor) ?: return finish()
        val known = accounts.list()
        if (known.isEmpty()) openPage() else choose(known)
    }

    private fun choose(known: List<Account>) {
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.sign_in_to, client.name))
            .setItems((known.map { it.name } + getString(R.string.add_account)).toTypedArray()) { _, index ->
                known.getOrNull(index)?.let(::succeed) ?: openPage()
            }
            .setOnCancelListener { finish() }
            .show()
    }

    private fun openPage() {
        val page = page ?: SignInPage(this).also { page = it }
        page.load()
    }

    internal fun signIn(oauthToken: String) = thread {
        try {
            val account = accounts.add(oauthToken)
            runOnUiThread { succeed(account) }
        } catch (exception: IOException) {
            runOnUiThread { fail(exception) }
        }
    }

    private fun succeed(account: Account) {
        if (isDestroyed) return
        accounts.grant(account, client)
        answered = true
        response.onResult(Bundle().apply {
            putString(AccountManager.KEY_ACCOUNT_NAME, account.name)
            putString(AccountManager.KEY_ACCOUNT_TYPE, account.type)
        })
        finish()
    }

    internal fun fail(exception: IOException) {
        Log.e("ReseamKeyring", "Google sign-in failed", exception)
        if (isDestroyed) return
        AlertDialog.Builder(this)
            .setMessage(if (exception is AuthException) R.string.sign_in_refused else R.string.sign_in_unreachable)
            .setPositiveButton(R.string.try_again) { _, _ -> openPage() }
            .setNegativeButton(android.R.string.cancel) { _, _ -> finish() }
            .setOnCancelListener { finish() }
            .show()
    }

    // The manifest keeps this activity on it.
    @SuppressLint("GestureBackNavigation")
    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (page?.goBack() != true) super.onBackPressed()
    }

    override fun onDestroy() {
        if (::response.isInitialized && !answered) response.onError(AccountManager.ERROR_CODE_CANCELED, "Canceled")
        page?.destroy()
        super.onDestroy()
    }
}

/** Google's sign-in page, which fills [activity] once it loads. */
internal class SignInPage(private val activity: SignInActivity) {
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
        if (oauthToken == null) activity.fail(AuthException("No $OAUTH_TOKEN_COOKIE cookie")) else activity.signIn(oauthToken)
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
            activity.fail(IOException(error.description.toString()))
        }
    }
}

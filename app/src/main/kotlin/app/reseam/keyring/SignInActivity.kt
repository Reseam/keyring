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
import android.os.Bundle
import android.util.Log
import java.io.IOException
import kotlin.concurrent.thread

private const val EXTRA_CLIENT = "client"

// The app asking starts this intent itself and could name another app in it. That only lets the user
// grant the named app its own access, as tokens go to the caller Android names.
internal fun signInIntent(context: Context, client: Client, response: AccountAuthenticatorResponse): Intent =
    Intent(context, SignInActivity::class.java)
        .putExtra(EXTRA_CLIENT, client.packageName)
        .putExtra(AccountManager.KEY_ACCOUNT_AUTHENTICATOR_RESPONSE, response)

/** Asks which account an app may use. A new one signs in on Google's [SignInPage]. */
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
                val account = known.getOrNull(index)
                if (account == null || accounts.isRefused(account)) openPage() else succeed(account)
            }
            .setOnCancelListener { finish() }
            .show()
    }

    private fun openPage() {
        (page ?: SignInPage(this, ::signIn, ::fail).also { page = it }).load()
    }

    private fun signIn(oauthToken: String) {
        thread {
            try {
                val account = accounts.add(oauthToken)
                runOnUiThread { succeed(account) }
            } catch (exception: IOException) {
                runOnUiThread { fail(exception) }
            }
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

    private fun fail(exception: IOException) {
        Log.e(TAG, "Google sign-in failed", exception)
        if (isDestroyed) return
        AlertDialog.Builder(this)
            .setMessage(if (exception is AuthException) R.string.sign_in_refused else R.string.sign_in_unreachable)
            .setPositiveButton(R.string.try_again) { _, _ -> openPage() }
            .setNegativeButton(android.R.string.cancel) { _, _ -> finish() }
            .setOnCancelListener { finish() }
            .show()
    }

    // The manifest turns the back callback off, so Android still calls this.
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

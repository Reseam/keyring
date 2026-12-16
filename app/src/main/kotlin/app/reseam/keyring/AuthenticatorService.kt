// SPDX-FileCopyrightText: 2026 Reseam contributors <https://reseam.app>
// SPDX-License-Identifier: AGPL-3.0-or-later

package app.reseam.keyring

import android.accounts.AbstractAccountAuthenticator
import android.accounts.Account
import android.accounts.AccountAuthenticatorResponse
import android.accounts.AccountManager
import android.accounts.NetworkErrorException
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.IBinder
import android.util.Log
import java.io.IOException

internal const val TAG = "ReseamKeyring"
private const val OPTION_NONCE = "nonce"
private const val RESULT_EXPIRES_AT = "expiresAt"
private const val RESULT_SCOPES = "scopes"

/** Owns [ACCOUNT_TYPE]. Patched apps reach it only through Android's AccountManager, which names the caller. */
class AuthenticatorService : Service() {
    override fun onCreate() {
        super.onCreate()
        LauncherIcon(this).showUnlessHidden()
    }

    override fun onBind(intent: Intent): IBinder = Authenticator(this).iBinder
}

private class Authenticator(private val context: Context) : AbstractAccountAuthenticator(context) {
    private val accounts = GoogleAccounts(context)

    override fun addAccount(
        response: AccountAuthenticatorResponse,
        accountType: String,
        authTokenType: String?,
        requiredFeatures: Array<String>?,
        options: Bundle,
    ): Bundle {
        val client = caller(options) ?: throw UnsupportedOperationException()
        return Bundle().apply { putParcelable(AccountManager.KEY_INTENT, signInIntent(context, client, response)) }
    }

    override fun getAuthToken(
        response: AccountAuthenticatorResponse,
        account: Account,
        authTokenType: String,
        options: Bundle,
    ): Bundle {
        val client = caller(options)
        if (client == null || !accounts.isGranted(account, client) || !client.allows(authTokenType)) {
            Log.w(TAG, "Refused ${client?.name ?: "an unknown app"} $authTokenType")
            return refusal("INVALID_SCOPE")
        }
        return try {
            val token = accounts.token(account, client, authTokenType, options.getString(OPTION_NONCE))
            Bundle().apply {
                putString(AccountManager.KEY_ACCOUNT_NAME, account.name)
                putString(AccountManager.KEY_ACCOUNT_TYPE, account.type)
                putString(AccountManager.KEY_AUTHTOKEN, token.value)
                token.expiresAt?.let { putLong(RESULT_EXPIRES_AT, it) }
                putStringArray(RESULT_SCOPES, token.scopes.toTypedArray())
            }
        } catch (exception: AuthException) {
            Log.w(TAG, "Google refused ${client.name} $authTokenType", exception)
            refusal(exception.error)
        } catch (exception: IOException) {
            throw NetworkErrorException(exception)
        }
    }

    // [error] is worded as Play services words it, since the app's Google client reads it.
    private fun refusal(error: String) = Bundle().apply {
        putInt(AccountManager.KEY_ERROR_CODE, AccountManager.ERROR_CODE_BAD_AUTHENTICATION)
        putString(AccountManager.KEY_ERROR_MESSAGE, error)
    }

    // Android sets the caller's uid itself, so an app cannot pass for another one.
    private fun caller(options: Bundle): Client? =
        context.packageManager.getPackagesForUid(options.getInt(AccountManager.KEY_CALLER_UID)).orEmpty()
            .firstNotNullOfOrNull(::clientFor)

    override fun hasFeatures(response: AccountAuthenticatorResponse, account: Account, features: Array<String>) =
        Bundle().apply { putBoolean(AccountManager.KEY_BOOLEAN_RESULT, features.isEmpty()) }

    override fun getAuthTokenLabel(authTokenType: String) = throw UnsupportedOperationException()

    override fun editProperties(response: AccountAuthenticatorResponse, accountType: String) = throw UnsupportedOperationException()

    override fun confirmCredentials(response: AccountAuthenticatorResponse, account: Account, options: Bundle?) =
        throw UnsupportedOperationException()

    override fun updateCredentials(
        response: AccountAuthenticatorResponse,
        account: Account,
        authTokenType: String?,
        options: Bundle?,
    ) = throw UnsupportedOperationException()
}

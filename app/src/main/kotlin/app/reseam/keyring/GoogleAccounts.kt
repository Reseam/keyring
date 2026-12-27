// SPDX-FileCopyrightText: 2026 Reseam contributors <https://reseam.app>
// SPDX-License-Identifier: AGPL-3.0-or-later

package app.reseam.keyring

import android.accounts.Account
import android.accounts.AccountManager
import android.content.Context

internal const val ACCOUNT_TYPE = "app.reseam.keyring.google"
private const val USER_DATA_ACCOUNT_ID = "accountId"
// A token is refreshed this long before Google lets it expire, so a request never carries a dead one.
private const val EXPIRY_MARGIN_SECONDS = 300
private const val BAD_AUTHENTICATION = "BadAuthentication"
private const val USER_DATA_REFUSED = "refused"

/** The Google accounts on this phone. Android stores their master tokens and which apps may use them. */
internal class GoogleAccounts(context: Context) {
    private val manager = AccountManager.get(context)
    private val google by lazy { GoogleAuthClient(context) }

    fun list(): List<Account> = manager.getAccountsByType(ACCOUNT_TYPE).asList()

    fun add(oauthToken: String): Account {
        val credentials = google.signIn(oauthToken)
        val account = Account(credentials.email, ACCOUNT_TYPE)
        if (!manager.addAccountExplicitly(account, credentials.masterToken, null)) manager.setPassword(account, credentials.masterToken)
        manager.setUserData(account, USER_DATA_REFUSED, null)
        return account
    }

    fun grant(account: Account, client: Client) {
        manager.setAccountVisibility(account, client.packageName, AccountManager.VISIBILITY_VISIBLE)
    }

    /** Whether Google no longer accepts the login, as after a changed password. Only a new sign-in helps. */
    fun isRefused(account: Account): Boolean = manager.getUserData(account, USER_DATA_REFUSED) != null

    fun remove(account: Account) {
        manager.removeAccountExplicitly(account)
    }

    /** The apps that may use [account]. */
    fun clients(account: Account): List<Client> = CLIENTS.filter { isGranted(account, it) }

    fun isGranted(account: Account, client: Client): Boolean =
        when (manager.getAccountVisibility(account, client.packageName)) {
            AccountManager.VISIBILITY_VISIBLE, AccountManager.VISIBILITY_USER_MANAGED_VISIBLE -> true
            else -> false
        }

    fun token(account: Account, client: Client, type: String, nonce: String?): AppToken = when {
        type == ACCOUNT_ID -> AppToken(accountId(account, client), null, emptyList(), null)
        type.startsWith(ID_TOKEN) -> request(account, client, type, nonce?.let(::nonceOptions))
        else -> cached(account, client, type) ?: request(account, client, type).also { store(account, client, type, it) }
    }

    private fun request(account: Account, client: Client, type: String, options: String? = null): AppToken {
        val masterToken = manager.getPassword(account) ?: throw AuthException(BAD_AUTHENTICATION)
        return try {
            google.appToken(account.name, masterToken, client, type, options)
        } catch (exception: AuthException) {
            if (exception.error == BAD_AUTHENTICATION) manager.setUserData(account, USER_DATA_REFUSED, "true")
            throw exception
        }
    }

    // Google sends the ID with any token, so one for the basic profile scope fetches it.
    private fun accountId(account: Account, client: Client): String =
        manager.getUserData(account, USER_DATA_ACCOUNT_ID)
            ?: request(account, client, "$OAUTH2${SCOPE}userinfo.profile").accountId
                ?.also { manager.setUserData(account, USER_DATA_ACCOUNT_ID, it) }
            ?: throw AuthException("ServiceUnavailable")

    private fun store(account: Account, client: Client, type: String, token: AppToken) {
        val key = key(client, type)
        manager.setUserData(account, expiryKey(key), token.expiresAt?.toString())
        manager.setUserData(account, scopesKey(key), token.scopes.joinToString(" "))
        manager.setAuthToken(account, key, token.value)
    }

    private fun cached(account: Account, client: Client, type: String): AppToken? {
        val key = key(client, type)
        val value = manager.peekAuthToken(account, key) ?: return null
        val expiresAt = manager.getUserData(account, expiryKey(key))?.toLong() ?: return null
        if (expiresAt - EXPIRY_MARGIN_SECONDS < System.currentTimeMillis() / 1000) return null
        return AppToken(value, expiresAt, manager.getUserData(account, scopesKey(key)).split(' '), null)
    }

    private fun key(client: Client, type: String) = "${client.packageName} $type"

    private fun expiryKey(key: String) = "expiry:$key"

    private fun scopesKey(key: String) = "scopes:$key"
}

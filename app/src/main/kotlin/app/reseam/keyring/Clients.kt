// SPDX-FileCopyrightText: 2026 Reseam contributors <https://reseam.app>
// SPDX-License-Identifier: AGPL-3.0-or-later

package app.reseam.keyring

internal const val OAUTH2 = "oauth2:"
internal const val SCOPE = "https://www.googleapis.com/auth/"
internal const val ID_TOKEN = "audience:server:client_id:"
// The token type Play services answers with the account's ID instead of a token.
internal const val ACCOUNT_ID = "^^_account_id_^^"

/**
 * A patched app that may sign in, and all it can get. [googlePackage] and [signature], a certificate's
 * SHA-1, are the app Google knows it as.
 */
internal class Client(
    val name: String,
    val packageName: String,
    val googlePackage: String,
    val signature: String,
    private val scopes: Set<String> = emptySet(),
    private val audiences: Set<String> = emptySet(),
) {
    fun allows(tokenType: String): Boolean = when {
        tokenType == ACCOUNT_ID -> true
        tokenType.startsWith(OAUTH2) -> scopes.containsAll(tokenType.removePrefix(OAUTH2).split(' '))
        tokenType.startsWith(ID_TOKEN) -> tokenType.removePrefix(ID_TOKEN) in audiences
        else -> false
    }
}

private const val META_SIGNATURE = "8a3c4b262d721acd49a4bf97d5213199c86fa2b9"
private const val META_AUDIENCE = "15057814354-80cg059cn49j6kmhhkjam4b00on1gb2n.apps.googleusercontent.com"

private val YOUTUBE_SCOPES = setOf(
    "${SCOPE}youtube",
    "${SCOPE}youtube.force-ssl",
    "${SCOPE}identity.lateimpersonation",
    "${SCOPE}accounts.reauth",
    "${SCOPE}notifications",
)

internal val CLIENTS = listOf(
    Client(
        name = "YouTube",
        packageName = "app.reseam.android.youtube",
        googlePackage = "com.google.android.youtube",
        signature = "24bb24c05e47e0aefa68a58a766179d9b613a600",
        scopes = YOUTUBE_SCOPES,
    ),
    Client(
        name = "YouTube Music",
        packageName = "app.reseam.android.apps.youtube.music",
        googlePackage = "com.google.android.apps.youtube.music",
        signature = "afb0fed5eeaebdd86f56a97742f4b6b33ef59875",
        scopes = YOUTUBE_SCOPES,
    ),
    Client(
        name = "Pinterest",
        packageName = "app.reseam.android.pinterest",
        googlePackage = "com.pinterest",
        signature = "b6a74dbcb894b0f73d8c485c72eb1247a8f027ca",
        audiences = setOf("694505692171-31closf3bcmlt59aeulg2j81ej68j6hk.apps.googleusercontent.com"),
    ),
    Client(
        name = "Deezer",
        packageName = "app.reseam.android.deezer",
        googlePackage = "deezer.android.app",
        signature = "5de8eb4098d2e35a2c3951a169bf9e19a680e2d4",
        audiences = setOf("630457285321-d5nmkpnjktjoeh426nvdu40rch1b1qe0.apps.googleusercontent.com"),
    ),
    Client(
        name = "Reddit",
        packageName = "com.reddit.frontpage",
        googlePackage = "com.reddit.frontpage",
        signature = "8bca1dda8b2418e5300fc91ac43bbf211290792e",
        audiences = setOf("933360113277-g4k2347k1vc7eilji66hmo5jnopqsdfg.apps.googleusercontent.com"),
    ),
    Client(
        name = "Nothing X",
        packageName = "com.nothing.smartcenter",
        googlePackage = "com.nothing.smartcenter",
        signature = "54f2dc06e05e44c9a5e54068a46a21932e0ff5a5",
        audiences = setOf("65319385718-ao7mdi1l4bmtsvfp8ff3n2g319c377f2.apps.googleusercontent.com"),
    ),
    Client(
        name = "Facebook",
        packageName = "app.reseam.android.facebook",
        googlePackage = "com.facebook.katana",
        signature = META_SIGNATURE,
        audiences = setOf(META_AUDIENCE),
    ),
    Client(
        name = "Messenger",
        packageName = "app.reseam.android.messenger",
        googlePackage = "com.facebook.orca",
        signature = META_SIGNATURE,
        scopes = setOf("${SCOPE}drive.appdata"),
        audiences = setOf(META_AUDIENCE),
    ),
)

internal fun clientFor(packageName: String): Client? = CLIENTS.find { it.packageName == packageName }

// SPDX-FileCopyrightText: 2013-2026 microG Project Team
// SPDX-FileCopyrightText: 2026 Reseam contributors <https://reseam.app>
// SPDX-License-Identifier: Apache-2.0

package app.reseam.keyring

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Base64
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

private const val PLAY_SERVICES = "com.google.android.gms"
private const val AUTH_URL = "https://android.googleapis.com/auth"
private const val GMS_SIGNATURE = "38918a453d07199354f8b19af05ec6562ced5788"
private const val TIMEOUT_MILLIS = 15_000

internal class AuthException(val error: String) : IOException(error)

internal class Credentials(val email: String, val masterToken: String)

/** [expiresAt] is in epoch seconds, as Play services hands it to apps, and null for a value that does not expire. */
internal class AppToken(val value: String, val expiresAt: Long?, val scopes: List<String>, val accountId: String?)

@SuppressLint("HardwareIds")
internal fun androidId(context: Context): String =
    Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)

@Suppress("DEPRECATION")
internal fun playServicesVersion(context: Context): Int = context.packageManager.getPackageInfo(PLAY_SERVICES, 0).versionCode

internal class GoogleAuthClient(context: Context) {
    private val androidId = androidId(context)
    private val gmsVersion = playServicesVersion(context)

    fun signIn(oauthToken: String): Credentials {
        val response = post(
            "service" to "ac2dm",
            "app" to PLAY_SERVICES,
            "client_sig" to GMS_SIGNATURE,
            "callerPkg" to PLAY_SERVICES,
            "callerSig" to GMS_SIGNATURE,
            "Token" to oauthToken,
            "ACCESS_TOKEN" to "1",
            "add_account" to "1",
            // Google answers MissingDroidguard without this field; the placeholder is what microG sends.
            "droidguard_results" to "null",
        )
        return Credentials(response.getValue("Email"), response.getValue("Token"))
    }

    fun appToken(email: String, masterToken: String, client: Client, type: String, options: String?): AppToken {
        val response = post(
            "service" to type,
            "app" to client.googlePackage,
            "client_sig" to client.signature,
            "callerPkg" to client.googlePackage,
            "callerSig" to client.signature,
            "Email" to email,
            "Token" to masterToken,
            "has_permission" to "1",
            "get_accountid" to "1",
            "token_request_options" to options,
        )
        return AppToken(
            response.getValue("Auth"),
            response.getValue("Expiry").toLong(),
            (response["grantedScopes"] ?: type.removePrefix(OAUTH2)).split(' '),
            response["accountId"],
        )
    }

    private fun post(vararg fields: Pair<String, String?>): Map<String, String> {
        val locale = Locale.getDefault()
        val form = listOf(
            "androidId" to androidId,
            "sdk_version" to Build.VERSION.SDK_INT.toString(),
            "google_play_services_version" to gmsVersion.toString(),
            "lang" to locale.toString(),
            "device_country" to locale.country.lowercase(Locale.ROOT),
            "operatorCountry" to locale.country.lowercase(Locale.ROOT),
            "source" to "android",
        ) + fields.mapNotNull { (key, value) -> value?.let { key to it } }
        val body = form.joinToString("&") { (key, value) -> "${Uri.encode(key)}=${Uri.encode(value)}" }
        val connection = URL(AUTH_URL).openConnection() as HttpURLConnection
        return connection.run {
            connectTimeout = TIMEOUT_MILLIS
            readTimeout = TIMEOUT_MILLIS
            doOutput = true
            setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            setRequestProperty("User-Agent", "GoogleAuth/1.4 (${Build.DEVICE} ${Build.ID})")
            setRequestProperty("device", androidId)
            outputStream.use { it.write(body.toByteArray()) }
            val ok = responseCode == HttpURLConnection.HTTP_OK
            val response = (if (ok) inputStream else errorStream).bufferedReader().readLines()
                .mapNotNull { line -> line.split('=', limit = 2).takeIf { it.size == 2 }?.let { it[0] to it[1] } }
                .toMap()
            if (!ok) throw AuthException(response["Error"] ?: "HTTP $responseCode")
            response
        }
    }
}

/** The token request options that put [nonce] into an ID token: protobuf with remote 1, the nonce and version 6. */
internal fun nonceOptions(nonce: String): String {
    val wrapper = lengthDelimited(1, nonce.toByteArray())
    val options = varintField(7, 1) + lengthDelimited(8, wrapper) + varintField(10, 6)
    return Base64.encodeToString(options, Base64.NO_WRAP)
}

private fun varintField(field: Int, value: Int) = varint(field shl 3) + varint(value)

private fun lengthDelimited(field: Int, value: ByteArray) = varint((field shl 3) or 2) + varint(value.size) + value

private fun varint(value: Int): ByteArray {
    val bytes = ArrayList<Byte>()
    var rest = value
    while (rest >= 0x80) {
        bytes += ((rest and 0x7F) or 0x80).toByte()
        rest = rest ushr 7
    }
    bytes += rest.toByte()
    return bytes.toByteArray()
}

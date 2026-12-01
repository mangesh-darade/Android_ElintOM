package com.elintpos.wrapper.api

import android.net.Uri
import com.elintpos.wrapper.config.AppConfig
import com.elintpos.wrapper.utils.AppLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Resolves a Superadmin pairing code ([android_code] / order_taking_code)
 * to the merchant store URL stored on `elint_master.merchants.url`.
 *
 * Matches Superadmin `index.php` routes:
 * - POST {host}/attendance_api/setup
 * - POST {host}/ordertakingapi/setup
 */
class MerchantPairingApiService {

    companion object {
        private const val TAG = "MerchantPairingApi"
        private const val CONNECT_TIMEOUT = 15000
        private const val READ_TIMEOUT = 15000

        /**
         * Superadmin pairing host must be http(s) with a real host — no file/javascript/etc.
         */
        fun validatePairingHost(rawHost: String): String? {
            val trimmed = rawHost.trim()
            if (trimmed.isBlank()) return null
            val withSlash = if (trimmed.endsWith("/")) trimmed else "$trimmed/"
            val uri = try {
                Uri.parse(withSlash)
            } catch (_: Exception) {
                return null
            }
            val scheme = uri.scheme?.lowercase()
            if (scheme != "http" && scheme != "https") return null
            val host = uri.host?.trim().orEmpty()
            if (host.isBlank()) return null
            if (host.contains(" ") || host.contains("..")) return null
            return withSlash
        }

        /**
         * Store URL from Superadmin must be http(s) with host (same rules as Superadmin filter_var).
         */
        fun validateStoreUrl(rawUrl: String): String? {
            val trimmed = rawUrl.trim()
            if (trimmed.isBlank()) return null
            val uri = try {
                Uri.parse(trimmed)
            } catch (_: Exception) {
                return null
            }
            val scheme = uri.scheme?.lowercase()
            if (scheme != "http" && scheme != "https") return null
            val host = uri.host?.trim().orEmpty()
            if (host.isBlank()) return null
            if (host.contains(" ") || host.contains("..")) return null
            return if (trimmed.endsWith("/")) trimmed else "$trimmed/"
        }
    }

    data class PairingInfo(
        val url: String,
        val code: String,
        val name: String,
        val app: String
    )

    sealed class PairingResult {
        data class Success(val info: PairingInfo) : PairingResult()
        data class Error(val message: String) : PairingResult()
    }

    /**
     * @param androidCode pairing code from Superadmin (android_code or order_taking_code)
     * @param appType "attendance" (default for POS wrapper) or "order_taking"
     * @param pairingHost Superadmin base URL, e.g. http://10.0.2.2/elintom_superadmin/
     */
    suspend fun resolveMerchantUrl(
        androidCode: String,
        appType: String = AppConfig.Network.PAIRING_APP_TYPE,
        pairingHost: String = AppConfig.Network.PAIRING_HOST_URL
    ): PairingResult = withContext(Dispatchers.IO) {
        val code = androidCode.trim()
        if (code.length < 3) {
            return@withContext PairingResult.Error("Merchant code is required")
        }
        if (!code.matches(Regex("^[A-Za-z0-9_-]{3,64}$"))) {
            return@withContext PairingResult.Error("Invalid merchant code format")
        }

        val host = validatePairingHost(pairingHost)
            ?: return@withContext PairingResult.Error("Invalid Superadmin URL. Use http:// or https://")

        val safeAppType = if (appType == "order_taking") "order_taking" else "attendance"
        val path = if (safeAppType == "order_taking") {
            AppConfig.Network.PAIRING_ORDER_TAKING_PATH
        } else {
            AppConfig.Network.PAIRING_ATTENDANCE_PATH
        }
        val endpoint = host + path.trimStart('/')

        var connection: HttpURLConnection? = null
        try {
            AppLogger.logNetworkRequest(endpoint, "POST", TAG)
            AppLogger.logSensitive("Pairing code length=${code.length} app=$safeAppType", TAG)

            connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "ElintOM-Android")
                connectTimeout = CONNECT_TIMEOUT
                readTimeout = READ_TIMEOUT
                instanceFollowRedirects = false
                doOutput = true
                doInput = true
            }

            val body = JSONObject().apply {
                put("android_code", code)
                put("app", safeAppType)
            }
            connection.outputStream.use { out ->
                out.write(body.toString().toByteArray(Charsets.UTF_8))
                out.flush()
            }

            val responseCode = connection.responseCode
            // Do not follow 3xx to attacker-controlled hosts
            if (responseCode in 300..399) {
                return@withContext PairingResult.Error("Unexpected redirect from pairing server")
            }

            val raw = try {
                val stream = if (responseCode in 200..299) {
                    connection.inputStream
                } else {
                    connection.errorStream ?: connection.inputStream
                }
                stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            } catch (e: Exception) {
                AppLogger.e("Read body failed", e, TAG)
                ""
            }

            AppLogger.logNetworkResponse(endpoint, responseCode, TAG)
            AppLogger.d("Pairing response length=${raw.length}", TAG)

            if (raw.isBlank()) {
                return@withContext PairingResult.Error(
                    if (responseCode == 429) "Too many attempts. Try again later."
                    else "Empty response from pairing server"
                )
            }

            val json = try {
                JSONObject(raw)
            } catch (e: Exception) {
                return@withContext PairingResult.Error("Invalid response from pairing server")
            }

            val status = json.optString("status", "")
            if (!status.equals("success", ignoreCase = true)) {
                val msg = json.optString(
                    "message",
                    "Android code was not found or is not active. Please contact customer care."
                )
                return@withContext PairingResult.Error(msg)
            }

            val data = json.optJSONObject("data")
            val urlRaw = (data?.optString("url") ?: json.optString("url", "")).trim()
            val merchantCode = (data?.optString("code") ?: json.optString("code", "")).trim()
            val name = (data?.optString("name") ?: json.optString("name", "")).trim()
            val app = (data?.optString("app") ?: safeAppType).trim().ifBlank { safeAppType }

            val normalizedUrl = validateStoreUrl(urlRaw)
                ?: return@withContext PairingResult.Error("This merchant does not have a valid URL.")

            PairingResult.Success(
                PairingInfo(
                    url = normalizedUrl,
                    code = merchantCode,
                    name = name,
                    app = app
                )
            )
        } catch (e: java.net.SocketTimeoutException) {
            AppLogger.e("Timeout", e, TAG)
            PairingResult.Error("Connection timeout. Check internet and Superadmin URL.")
        } catch (e: java.net.UnknownHostException) {
            AppLogger.e("Unknown host", e, TAG)
            PairingResult.Error("Cannot reach pairing server. Check Superadmin URL.")
        } catch (e: java.net.ConnectException) {
            AppLogger.e("Connect refused", e, TAG)
            PairingResult.Error("Cannot connect to pairing server. Is WAMP/Superadmin running?")
        } catch (e: Exception) {
            AppLogger.e("Pairing failed", e, TAG)
            PairingResult.Error(e.message ?: "Pairing failed")
        } finally {
            try {
                connection?.disconnect()
            } catch (_: Exception) {
            }
        }
    }
}

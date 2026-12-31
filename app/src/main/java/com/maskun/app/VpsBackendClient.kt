package com.maskun.app

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class VpsConnectionResult(
    val connected: Boolean,
    val message: String,
    val version: String = "",
    val remainingSeconds: Long? = null
)

object VpsBackendClient {
    suspend fun check(baseUrl: String, apiToken: String, gatewayToken: String): VpsConnectionResult =
        withContext(Dispatchers.IO) {
            val normalized = baseUrl.trim().trimEnd('/')
            if (!normalized.startsWith("https://")) {
                return@withContext VpsConnectionResult(false, "Gunakan URL HTTPS dari Instabox.")
            }
            if (apiToken.isBlank() || gatewayToken.isBlank()) {
                return@withContext VpsConnectionResult(false, "Token MasKun dan token private Instabox wajib diisi.")
            }
            var connection: HttpURLConnection? = null
            try {
                connection = (URL("$normalized/v1/status").openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 10000
                    readTimeout = 10000
                    setRequestProperty("Authorization", "Bearer $gatewayToken")
                    setRequestProperty("X-Maskun-Token", apiToken)
                }
                val code = connection.responseCode
                val body = (if (code in 200..299) connection.inputStream else connection.errorStream)
                    ?.bufferedReader()?.use { it.readText() }.orEmpty()
                if (code !in 200..299) {
                    return@withContext VpsConnectionResult(false, "Server menolak koneksi (HTTP $code).")
                }
                val json = JSONObject(body)
                if (json.optBoolean("backend_connected", false)) {
                    VpsConnectionResult(
                        connected = true,
                        message = "Terhubung ke VPS MasKun.",
                        version = json.optString("version", ""),
                        remainingSeconds = json.optLong("remaining_seconds_today", -1L).takeIf { it >= 0 }
                    )
                } else {
                    VpsConnectionResult(false, "Backend merespons, tetapi status koneksi tidak valid.")
                }
            } catch (e: Exception) {
                VpsConnectionResult(false, "Gagal terhubung: ${e.message ?: "periksa URL dan jaringan"}.")
            } finally {
                connection?.disconnect()
            }
        }
}

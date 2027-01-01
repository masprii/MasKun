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
    val remainingSeconds: Long? = null,
    val usedSeconds: Long? = null,
    val usageActive: Boolean = false,
    val browserWorker: String = "unknown"
)

data class VpsJobResult(
    val jobId: String,
    val state: String,
    val result: String = "",
    val error: String = ""
)

data class VpsJobCreateResult(
    val success: Boolean,
    val jobId: String = "",
    val message: String = ""
)

data class VpsUsageResult(
    val success: Boolean,
    val message: String,
    val active: Boolean = false,
    val remainingSeconds: Long? = null
)

object VpsBackendClient {
    private fun request(baseUrl: String, apiToken: String, path: String, method: String = "GET", body: String? = null): Pair<Int, String> {
        val normalized = baseUrl.trim().trimEnd('/')
        require(normalized.startsWith("https://")) { "Gunakan URL HTTPS dari Instabox." }
        require(apiToken.isNotBlank()) { "Token API MasKun wajib diisi." }
        val connection = URL("$normalized$path").openConnection() as HttpURLConnection
        return try {
            connection.requestMethod = method
            connection.connectTimeout = 12000
            connection.readTimeout = 12000
            connection.setRequestProperty("Authorization", "Bearer $apiToken")
            if (body != null) {
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json")
                connection.outputStream.bufferedWriter(Charsets.UTF_8).use { it.write(body) }
            }
            val code = connection.responseCode
            val response = (if (code in 200..299) connection.inputStream else connection.errorStream)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
            code to response
        } finally {
            connection.disconnect()
        }
    }

    suspend fun check(baseUrl: String, apiToken: String): VpsConnectionResult = withContext(Dispatchers.IO) {
        try {
            val (code, body) = request(baseUrl, apiToken, "/v1/status")
            if (code !in 200..299) return@withContext VpsConnectionResult(false, "Server menolak koneksi (HTTP $code).")
            val json = JSONObject(body)
            if (!json.optBoolean("backend_connected", false)) return@withContext VpsConnectionResult(false, "Backend merespons, tetapi status koneksi tidak valid.")
            VpsConnectionResult(
                connected = true,
                message = "Terhubung ke VPS MasKun.",
                version = json.optString("version", ""),
                remainingSeconds = json.optLong("remaining_seconds_today", -1L).takeIf { it >= 0 },
                usedSeconds = json.optLong("used_seconds_today", -1L).takeIf { it >= 0 },
                usageActive = json.optBoolean("usage_active", false),
                browserWorker = json.optString("browser_worker", "unknown")
            )
        } catch (e: Exception) {
            VpsConnectionResult(false, "Gagal terhubung: ${e.message ?: "periksa URL dan jaringan"}.")
        }
    }

    suspend fun startUsage(baseUrl: String, apiToken: String): VpsUsageResult = withContext(Dispatchers.IO) {
        try {
            val (code, body) = request(baseUrl, apiToken, "/v1/usage/start", "POST", """{"client_label":"MasKun Android"}""")
            val json = runCatching { JSONObject(body) }.getOrNull()
            if (code !in 200..299) return@withContext VpsUsageResult(false, json?.optString("detail") ?: "Gagal memulai sesi (HTTP $code).")
            VpsUsageResult(true, if (json?.optBoolean("started", false) == true) "Sesi VPS dimulai." else "Sesi VPS sudah aktif.", true,
                json?.optLong("remaining_seconds_today", -1L)?.takeIf { it >= 0 })
        } catch (e: Exception) {
            VpsUsageResult(false, "Gagal memulai sesi: ${e.message ?: "periksa koneksi"}.")
        }
    }

    suspend fun stopUsage(baseUrl: String, apiToken: String): VpsUsageResult = withContext(Dispatchers.IO) {
        try {
            val (code, body) = request(baseUrl, apiToken, "/v1/usage/stop", "POST", "{}")
            val json = runCatching { JSONObject(body) }.getOrNull()
            if (code !in 200..299) return@withContext VpsUsageResult(false, json?.optString("detail") ?: "Gagal menghentikan sesi (HTTP $code).")
            VpsUsageResult(true, if (json?.optBoolean("stopped", false) == true) "Sesi VPS dihentikan." else "Tidak ada sesi VPS yang aktif.", false,
                json?.optLong("remaining_seconds_today", -1L)?.takeIf { it >= 0 })
        } catch (e: Exception) {
            VpsUsageResult(false, "Gagal menghentikan sesi: ${e.message ?: "periksa koneksi"}.")
        }
    }
    suspend fun syncAccountCredential(baseUrl: String, apiToken: String, account: AiAccount): VpsJobCreateResult =
        withContext(Dispatchers.IO) {
            if (!AiApiClient.supportsApi(account) || account.apiKey.isBlank()) {
                return@withContext VpsJobCreateResult(false, message = "Akun ini tidak memiliki kredensial API untuk disinkronkan.")
            }
            try {
                val provider = when (account.provider) {
                    "OpenAI" -> "openai"
                    "Claude" -> "claude"
                    "Gemini" -> "gemini"
                    "DeepSeek" -> "deepseek"
                    else -> return@withContext VpsJobCreateResult(false, message = "Provider tidak didukung.")
                }
                val model = account.modelName.trim().ifBlank { AiApiClient.defaultModel(account.provider) }
                val body = JSONObject().put("provider", provider).put("model", model)
                    .put("api_key", account.apiKey).toString()
                val (code, response) = request(baseUrl, apiToken,
                    "/v1/accounts/${account.id}/credentials", "PUT", body)
                val json = runCatching { JSONObject(response) }.getOrNull()
                if (code !in 200..299) return@withContext VpsJobCreateResult(false,
                    message = json?.optString("detail") ?: "Gagal sinkron kredensial (HTTP $code).")
                VpsJobCreateResult(true, account.id, "Kredensial akun tersinkron aman ke VPS.")
            } catch (e: Exception) {
                VpsJobCreateResult(false, message = "Gagal sinkron akun: ${e.message ?: "periksa koneksi"}")
            }
        }

    suspend fun deleteAccountCredential(baseUrl: String, apiToken: String, accountId: String): Boolean =
        withContext(Dispatchers.IO) {
            runCatching {
                val (code, _) = request(baseUrl, apiToken,
                    "/v1/accounts/$accountId/credentials", "DELETE")
                code in 200..299
            }.getOrDefault(false)
        }


    suspend fun createJob(baseUrl: String, apiToken: String, groupId: String, accountId: String, prompt: String): VpsJobCreateResult =
        withContext(Dispatchers.IO) {
            try {
                val body = JSONObject().put("group_id", groupId).put("account_id", accountId)
                    .put("job_type", "api_task").put("prompt", prompt).toString()
                val (code, response) = request(baseUrl, apiToken, "/v1/jobs", "POST", body)
                val json = runCatching { JSONObject(response) }.getOrNull()
                if (code !in 200..299) return@withContext VpsJobCreateResult(false, message = json?.optString("detail") ?: "Gagal memasukkan tugas ke antrean VPS (HTTP $code).")
                VpsJobCreateResult(true, json?.optString("job_id").orEmpty(), "Tugas masuk antrean VPS.")
            } catch (e: Exception) {
                VpsJobCreateResult(false, message = "Gagal mengirim tugas ke VPS: ${e.message ?: "periksa koneksi"}")
            }
        }

    suspend fun getJob(baseUrl: String, apiToken: String, jobId: String): VpsJobResult? =
        withContext(Dispatchers.IO) {
            try {
                val (code, response) = request(baseUrl, apiToken, "/v1/jobs/$jobId")
                if (code !in 200..299) return@withContext null
                val json = JSONObject(response)
                VpsJobResult(json.optString("id"), json.optString("state"),
                    json.optString("result"), json.optString("error"))
            } catch (_: Exception) { null }
        }

    suspend fun cancelJob(baseUrl: String, apiToken: String, jobId: String): Boolean =
        withContext(Dispatchers.IO) {
            runCatching {
                val (code, _) = request(baseUrl, apiToken, "/v1/jobs/$jobId/cancel", "POST", "{}")
                code in 200..299
            }.getOrDefault(false)
        }

}

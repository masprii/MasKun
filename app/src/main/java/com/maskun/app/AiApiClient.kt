package com.maskun.app

import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

object AiApiClient {
    fun generate(account: AiAccount, prompt: String): String {
        require(account.apiKey.isNotBlank()) { "Akun ${account.label} belum memiliki API key. Browser login tidak dapat dipakai untuk eksekusi API." }
        require(account.provider.equals("Claude", true)) {
            "Eksekusi API untuk akun Muse belum diaktifkan. MasKun menggunakan situs muse.ai untuk browser login dan belum memiliki endpoint AI generatif resmi yang terverifikasi. Akun Muse tetap dapat dipakai melalui browser terpisah."
        }
        val endpoint = "https://api.anthropic.com/v1/messages"
        val body = JSONObject()
            .put("model", "claude-sonnet-5-6")
            .put("max_tokens", 3000)
            .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", prompt)))

        val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 20000
            readTimeout = 90000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("x-api-key", account.apiKey)
            setRequestProperty("anthropic-version", "2023-06-01")
        }

        try {
            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val responseText = BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
            val json = runCatching { JSONObject(responseText) }.getOrElse {
                throw IllegalStateException("Server mengembalikan respons yang tidak dapat dibaca (HTTP $code).")
            }
            if (code !in 200..299) {
                val message = json.optJSONObject("error")?.optString("message")
                    ?: json.optString("message").ifBlank { "HTTP $code" }
                throw IllegalStateException("API ${account.provider}: $message")
            }
            val blocks = json.optJSONArray("content") ?: JSONArray()
            val answer = buildString {
                for (i in 0 until blocks.length()) {
                    val block = blocks.optJSONObject(i) ?: continue
                    if (block.optString("type") == "text") append(block.optString("text"))
                }
            }
            return answer.trim().ifBlank { "Model tidak mengembalikan teks." }
        } finally {
            connection.disconnect()
        }
    }
}

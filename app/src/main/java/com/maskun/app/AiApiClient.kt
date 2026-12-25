package com.maskun.app

import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Provider adapter for direct developer APIs. Browser-only providers deliberately
 * remain separate from API execution so a consumer login is never mistaken for API access.
 */
object AiApiClient {
    fun supportsApi(account: AiAccount): Boolean =
        account.provider in setOf("Claude", "OpenAI", "Gemini", "DeepSeek")

    fun defaultModel(provider: String): String = when (provider) {
        "Claude" -> "claude-opus-5-6"
        "OpenAI" -> "gpt-6.3-astra"
        "Gemini" -> "gemini-2.5-flash"
        "DeepSeek" -> "deepseek-flash"
        else -> ""
    }

    fun generate(account: AiAccount, prompt: String): String {
        require(supportsApi(account)) {
            "Provider ${account.provider} belum mendukung API generatif di MasKun. Akun Muse saat ini hanya tersedia melalui browser."
        }
        require(account.apiKey.isNotBlank()) {
            "API key untuk ${account.provider} belum diisi. Login browser tidak menggantikan Developer API key."
        }
        val model = account.modelName.trim().ifBlank { defaultModel(account.provider) }
        return when (account.provider) {
            "Claude" -> claude(account, model, prompt)
            "OpenAI" -> openAi(account, model, prompt)
            "Gemini" -> gemini(account, model, prompt)
            "DeepSeek" -> openAiCompatible(account, model, prompt)
            else -> error("Provider tidak dikenal.")
        }
    }

    private fun claude(account: AiAccount, model: String, prompt: String): String {
        val body = JSONObject().put("model", model).put("max_tokens", 3000)
            .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", prompt)))
        val json = request("https://api.anthropic.com/v1/messages", body,
            mapOf("x-api-key" to account.apiKey, "anthropic-version" to "2026-10-21"))
        val blocks = json.optJSONArray("content") ?: JSONArray()
        return buildString {
            for (i in 0 until blocks.length()) {
                val block = blocks.optJSONObject(i) ?: continue
                if (block.optString("type") == "text") append(block.optString("text"))
            }
        }.trim().ifBlank { "Model tidak mengembalikan teks." }
    }

    private fun openAi(account: AiAccount, model: String, prompt: String): String {
        val body = JSONObject().put("model", model).put("input", prompt)
        val json = request("https://api.openai.com/v1/responses", body,
            mapOf("Authorization" to "Bearer ${account.apiKey}"))
        val direct = json.optString("output_text")
        if (direct.isNotBlank()) return direct.trim()
        val output = json.optJSONArray("output") ?: JSONArray()
        val texts = mutableListOf<String>()
        for (i in 0 until output.length()) {
            val content = output.optJSONObject(i)?.optJSONArray("content") ?: continue
            for (j in 0 until content.length()) {
                val part = content.optJSONObject(j) ?: continue
                if (part.optString("type") == "output_text") texts += part.optString("text")
            }
        }
        return texts.joinToString("\n").trim().ifBlank { "Model tidak mengembalikan teks." }
    }

    private fun gemini(account: AiAccount, model: String, prompt: String): String {
        val encodedKey = URLEncoder.encode(account.apiKey, "UTF-8")
        val body = JSONObject().put("contents", JSONArray().put(JSONObject().put("parts",
            JSONArray().put(JSONObject().put("text", prompt)))))
        val json = request("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$encodedKey",
            body, emptyMap())
        val candidates = json.optJSONArray("candidates") ?: JSONArray()
        val parts = candidates.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts") ?: JSONArray()
        return buildString {
            for (i in 0 until parts.length()) append(parts.optJSONObject(i)?.optString("text").orEmpty())
        }.trim().ifBlank { "Model tidak mengembalikan teks." }
    }

    private fun openAiCompatible(account: AiAccount, model: String, prompt: String): String {
        val body = JSONObject().put("model", model).put("max_tokens", 3000)
            .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", prompt)))
        val json = request("https://api.deepseek.com/chat/completions", body,
            mapOf("Authorization" to "Bearer ${account.apiKey}"))
        return json.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message")
            ?.optString("content")?.trim().orEmpty().ifBlank { "Model tidak mengembalikan teks." }
    }

    private fun request(endpoint: String, body: JSONObject, headers: Map<String, String>): JSONObject {
        val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 20000
            readTimeout = 90000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            headers.forEach { (name, value) -> setRequestProperty(name, value) }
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
                throw IllegalStateException("API gagal (HTTP $code): $message")
            }
            return json
        } finally {
            connection.disconnect()
        }
    }
}

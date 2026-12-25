package com.maskun.app

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class AiAccount(
    val id: String, val provider: String, val label: String, val apiKey: String,
    val proxy: String, val enabled: Boolean,
    val proxyEnabled: Boolean = false, val proxyType: String = "HTTP",
    val proxyHost: String = "", val proxyPort: String = "",
    val proxyUsername: String = "", val proxyPassword: String = "",
    val modelName: String = ""
)

class AccountStore(context: Context) {
    private val prefs = context.getSharedPreferences("maskun_accounts", Context.MODE_PRIVATE)
    private val alias = "maskun_account_key"
    fun load(): List<AiAccount> {
        val array = JSONArray(prefs.getString("items", "[]"))
        return (0 until array.length()).mapNotNull { i -> runCatching {
            val o = array.getJSONObject(i)
            val legacy = o.optString("proxy", "")
            val match = Regex("^(?:(http|https|socks5?)://)?([^:/]+|\\[[^]]+]):(\\d+)$", RegexOption.IGNORE_CASE).matchEntire(legacy)
            val auth = runCatching { JSONObject(decrypt(o.optString("proxy_auth", ""))) }.getOrDefault(JSONObject())
            AiAccount(o.getString("id"), o.getString("provider"), o.getString("label"),
                decrypt(o.optString("key", "")), legacy, o.optBoolean("enabled", true),
                o.optBoolean("proxy_enabled", match != null),
                o.optString("proxy_type", match?.groupValues?.get(1)?.ifBlank { "HTTP" }?.uppercase() ?: "HTTP"),
                o.optString("proxy_host", match?.groupValues?.get(2)?.removeSurrounding("[", "]") ?: ""),
                o.optString("proxy_port", match?.groupValues?.get(3) ?: ""),
                auth.optString("username", ""), auth.optString("password", ""), o.optString("model", ""))
        }.getOrNull() }
    }
    fun save(accounts: List<AiAccount>) {
        val array = JSONArray()
        accounts.forEach { a ->
            val auth = if (a.proxyUsername.isBlank() && a.proxyPassword.isBlank()) "" else
                encrypt(JSONObject().put("username", a.proxyUsername).put("password", a.proxyPassword).toString())
            array.put(JSONObject().put("id", a.id).put("provider", a.provider).put("label", a.label)
                .put("key", if (a.apiKey.isBlank()) "" else encrypt(a.apiKey)).put("proxy", "")
                .put("enabled", a.enabled).put("proxy_enabled", a.proxyEnabled).put("proxy_type", a.proxyType)
                .put("proxy_host", a.proxyHost).put("proxy_port", a.proxyPort).put("proxy_auth", auth).put("model", a.modelName))
        }
        prefs.edit().putString("items", array.toString()).apply()
    }
    private fun secretKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(alias, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true).build())
        return generator.generateKey()
    }
    private fun encrypt(value: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding"); cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        return Base64.encodeToString(cipher.iv + cipher.doFinal(value.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
    }
    private fun decrypt(value: String): String {
        if (value.isBlank()) return ""
        return runCatching {
            val bytes = Base64.decode(value, Base64.NO_WRAP)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, bytes.copyOfRange(0, 12)))
            String(cipher.doFinal(bytes.copyOfRange(12, bytes.size)), Charsets.UTF_8)
        }.getOrDefault("")
    }
}
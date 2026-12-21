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
    val id: String,
    val provider: String,
    val label: String,
    val apiKey: String,
    val proxy: String,
    val enabled: Boolean
)

class AccountStore(context: Context) {
    private val prefs = context.getSharedPreferences("maskun_accounts", Context.MODE_PRIVATE)
    private val alias = "maskun_account_key"

    fun load(): List<AiAccount> {
        val array = JSONArray(prefs.getString("items", "[]"))
        return (0 until array.length()).mapNotNull { i ->
            runCatching {
                val o = array.getJSONObject(i)
                AiAccount(o.getString("id"), o.getString("provider"), o.getString("label"),
                    decrypt(o.optString("key", "")), o.optString("proxy", ""), o.optBoolean("enabled", true))
            }.getOrNull()
        }
    }

    fun save(accounts: List<AiAccount>) {
        val array = JSONArray()
        accounts.forEach { a ->
            val encrypted = if (a.apiKey.isBlank()) "" else encrypt(a.apiKey)
            val o = JSONObject().put("id", a.id).put("provider", a.provider)
                .put("label", a.label).put("key", encrypted).put("proxy", a.proxy)
                .put("enabled", a.enabled)
            array.put(o)
        }
        prefs.edit().putString("items", array.toString()).apply()
    }

    private fun secretKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(alias, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(KeyGenParameterSpec.Builder(alias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true).build())
        return generator.generateKey()
    }

    private fun encrypt(value: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val bytes = cipher.iv + cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(bytes, Base64.NO_WRAP)
    }

    private fun decrypt(value: String): String {
        if (value.isBlank()) return ""
        return runCatching {
            val bytes = Base64.decode(value, Base64.NO_WRAP)
            val iv = bytes.copyOfRange(0, 12)
            val encrypted = bytes.copyOfRange(12, bytes.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(encrypted), Charsets.UTF_8)
        }.getOrDefault("")
    }
}

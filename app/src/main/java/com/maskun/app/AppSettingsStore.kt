package com.maskun.app

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class AppSettings(
    val mode: String = "Lokal",
    val vpsName: String = "",
    val vpsHost: String = "",
    val backendUrl: String = "",
    val backendPort: String = "8000",
    val apiToken: String = "",
    val gatewayToken: String = "",
    val theme: String = "Ungu"
)

class AppSettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("maskun_settings", Context.MODE_PRIVATE)
    private val alias = "maskun_settings_key"

    fun load(): AppSettings = runCatching {
        AppSettings(
            mode = prefs.getString("mode", "Lokal") ?: "Lokal",
            vpsName = prefs.getString("vps_name", "") ?: "",
            vpsHost = prefs.getString("vps_host", "") ?: "",
            backendUrl = prefs.getString("backend_url", "") ?: "",
            backendPort = prefs.getString("backend_port", "8000") ?: "8000",
            apiToken = decrypt(prefs.getString("api_token", "") ?: ""),
            gatewayToken = decrypt(prefs.getString("gateway_token", "") ?: ""),
            theme = prefs.getString("theme", "Ungu") ?: "Ungu"
        )
    }.getOrDefault(AppSettings())

    fun save(settings: AppSettings) {
        prefs.edit()
            .putString("mode", settings.mode)
            .putString("vps_name", settings.vpsName)
            .putString("vps_host", settings.vpsHost)
            .putString("backend_url", settings.backendUrl)
            .putString("backend_port", settings.backendPort)
            .putString("theme", settings.theme)
            .putString("api_token", if (settings.apiToken.isBlank()) "" else encrypt(settings.apiToken))
            .putString("gateway_token", if (settings.gatewayToken.isBlank()) "" else encrypt(settings.gatewayToken))
            .apply()
    }

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(alias, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true).build())
        return generator.generateKey()
    }

    private fun encrypt(value: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        return Base64.encodeToString(cipher.iv + cipher.doFinal(value.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
    }

    private fun decrypt(value: String): String {
        if (value.isBlank()) return ""
        return runCatching {
            val bytes = Base64.decode(value, Base64.NO_WRAP)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes.copyOfRange(0, 12)))
            String(cipher.doFinal(bytes.copyOfRange(12, bytes.size)), Charsets.UTF_8)
        }.getOrDefault("")
    }
}

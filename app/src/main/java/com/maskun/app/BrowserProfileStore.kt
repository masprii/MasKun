package com.maskun.app

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import org.json.JSONObject

data class BrowserProfile(val slot: Int, val resetBeforeUse: Boolean)

class BrowserProfileStore(context: Context) {
    private val prefs = context.getSharedPreferences("maskun_browser_profiles", Context.MODE_PRIVATE)

    @Synchronized
    fun profileFor(accountId: String): BrowserProfile? {
        val profiles = readProfiles()
        val existing = profiles.optInt(accountId, 0)
        if (existing in 1..MAX_PROFILES) return BrowserProfile(existing, false)

        val occupied = (1..MAX_PROFILES).filter { slot ->
            (0 until profiles.length()).any { index -> profiles.optInt(profiles.names()?.optString(index), 0) == slot }
        }.toSet()
        val slot = (1..MAX_PROFILES).firstOrNull { it !in occupied } ?: return null
        val dirty = prefs.getStringSet(KEY_DIRTY, emptySet()).orEmpty().toMutableSet()
        val reset = slot.toString() in dirty
        dirty.remove(slot.toString())
        profiles.put(accountId, slot)
        prefs.edit().putString(KEY_PROFILES, profiles.toString()).putStringSet(KEY_DIRTY, dirty).apply()
        return BrowserProfile(slot, reset)
    }

    @Synchronized
    fun release(accountId: String) {
        val profiles = readProfiles()
        val slot = profiles.optInt(accountId, 0)
        if (slot !in 1..MAX_PROFILES) return
        profiles.remove(accountId)
        val dirty = prefs.getStringSet(KEY_DIRTY, emptySet()).orEmpty().toMutableSet()
        dirty.add(slot.toString())
        prefs.edit().putString(KEY_PROFILES, profiles.toString()).putStringSet(KEY_DIRTY, dirty).apply()
    }

    fun open(context: Context, account: AiAccount): Boolean {
        val profile = profileFor(account.id) ?: return false
        val alias = "com.maskun.app.BrowserProfile${profile.slot}"
        val intent = Intent().apply {
            component = ComponentName(context.packageName, alias)
            putExtra(BrowserActivity.EXTRA_ACCOUNT_ID, account.id)
            putExtra(BrowserActivity.EXTRA_ACCOUNT_LABEL, account.label)
            putExtra(BrowserActivity.EXTRA_PROVIDER, account.provider)
            putExtra(BrowserActivity.EXTRA_RESET_PROFILE, profile.resetBeforeUse)
        }
        context.startActivity(intent)
        return true
    }

    private fun readProfiles(): JSONObject =
        runCatching { JSONObject(prefs.getString(KEY_PROFILES, "{}") ?: "{}") }.getOrDefault(JSONObject())

    companion object {
        private const val MAX_PROFILES = 8
        private const val KEY_PROFILES = "account_profiles"
        private const val KEY_DIRTY = "profiles_needing_reset"
    }
}

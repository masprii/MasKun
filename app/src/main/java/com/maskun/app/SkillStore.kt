package com.maskun.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class WorkSkill(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val description: String = "",
    val instructions: String,
    val enabled: Boolean = true
)

class SkillStore(context: Context) {
    private val prefs = context.getSharedPreferences("maskun_skills", Context.MODE_PRIVATE)
    fun load(): List<WorkSkill> = runCatching {
        val a = JSONArray(prefs.getString("skills", "[]"))
        (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            WorkSkill(o.optString("id"), o.optString("name"), o.optString("description"),
                o.optString("instructions"), o.optBoolean("enabled", true))
        }
    }.getOrDefault(emptyList())
    fun save(items: List<WorkSkill>) {
        val a = JSONArray()
        items.forEach { a.put(JSONObject().put("id", it.id).put("name", it.name)
            .put("description", it.description).put("instructions", it.instructions).put("enabled", it.enabled)) }
        prefs.edit().putString("skills", a.toString()).apply()
    }
}

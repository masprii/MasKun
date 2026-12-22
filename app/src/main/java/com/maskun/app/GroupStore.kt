package com.maskun.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class GroupMember(val accountId: String, val role: String = "Anggota")
data class GroupMessage(
    val id: String = UUID.randomUUID().toString(),
    val senderId: String = "user",
    val senderName: String = "Kamu",
    val text: String,
    val createdAt: Long = System.currentTimeMillis(),
    val kind: String = "chat"
)
data class GroupTask(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val description: String = "",
    val assigneeId: String = "",
    val status: String = "Menunggu",
    val result: String = "",
    val skillId: String = ""
)
data class WorkGroup(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val goal: String = "",
    val managerId: String = "auto",
    val autoAssign: Boolean = true,
    val discussionEnabled: Boolean = true,
    val approvalRequired: Boolean = true,
    val members: List<GroupMember> = emptyList(),
    val tasks: List<GroupTask> = emptyList(),
    val messages: List<GroupMessage> = emptyList(),
    val createdAt: Long = System.currentTimeMillis()
)

class GroupStore(context: Context) {
    private val prefs = context.getSharedPreferences("maskun_groups", Context.MODE_PRIVATE)

    fun load(): List<WorkGroup> = runCatching {
        val root = JSONArray(prefs.getString("groups", "[]"))
        (0 until root.length()).mapNotNull { i ->
            runCatching {
                val o = root.getJSONObject(i)
                val members = o.optJSONArray("members") ?: JSONArray()
                val tasks = o.optJSONArray("tasks") ?: JSONArray()
                val messages = o.optJSONArray("messages") ?: JSONArray()
                WorkGroup(
                    id = o.optString("id", UUID.randomUUID().toString()),
                    name = o.optString("name"),
                    goal = o.optString("goal"),
                    managerId = o.optString("managerId", "auto"),
                    autoAssign = o.optBoolean("autoAssign", true),
                    discussionEnabled = o.optBoolean("discussionEnabled", true),
                    approvalRequired = o.optBoolean("approvalRequired", true),
                    members = (0 until members.length()).map { j ->
                        val m = members.getJSONObject(j)
                        GroupMember(m.optString("accountId"), m.optString("role", "Anggota"))
                    },
                    tasks = (0 until tasks.length()).map { j ->
                        val t = tasks.getJSONObject(j)
                        GroupTask(t.optString("id"), t.optString("title"), t.optString("description"),
                            t.optString("assigneeId"), t.optString("status", "Menunggu"), t.optString("result"), t.optString("skillId"))
                    },
                    messages = (0 until messages.length()).map { j ->
                        val m = messages.getJSONObject(j)
                        GroupMessage(m.optString("id"), m.optString("senderId"), m.optString("senderName"),
                            m.optString("text"), m.optLong("createdAt"), m.optString("kind", "chat"))
                    },
                    createdAt = o.optLong("createdAt", System.currentTimeMillis())
                )
            }.getOrNull()
        }
    }.getOrDefault(emptyList())

    fun save(groups: List<WorkGroup>) {
        val root = JSONArray()
        groups.forEach { g ->
            val members = JSONArray()
            g.members.forEach { members.put(JSONObject().put("accountId", it.accountId).put("role", it.role)) }
            val tasks = JSONArray()
            g.tasks.forEach { tasks.put(JSONObject().put("id", it.id).put("title", it.title)
                .put("description", it.description).put("assigneeId", it.assigneeId)
                .put("status", it.status).put("result", it.result).put("skillId", it.skillId)) }
            val messages = JSONArray()
            g.messages.forEach { messages.put(JSONObject().put("id", it.id).put("senderId", it.senderId)
                .put("senderName", it.senderName).put("text", it.text).put("createdAt", it.createdAt).put("kind", it.kind)) }
            root.put(JSONObject().put("id", g.id).put("name", g.name).put("goal", g.goal)
                .put("managerId", g.managerId).put("autoAssign", g.autoAssign)
                .put("discussionEnabled", g.discussionEnabled).put("approvalRequired", g.approvalRequired)
                .put("members", members).put("tasks", tasks).put("messages", messages).put("createdAt", g.createdAt))
        }
        prefs.edit().putString("groups", root.toString()).apply()
    }
}

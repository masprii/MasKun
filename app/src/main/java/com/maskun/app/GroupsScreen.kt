package com.maskun.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.UUID

private val GroupPurple = Color(0xFF9B7BFF)
private val GroupSurface = Color(0xFF1B1B2A)
private val GroupMuted = Color(0xFFAAA8BD)


private suspend fun executeVpsJob(
    baseUrl: String,
    apiToken: String,
    groupId: String,
    accountId: String,
    prompt: String
): String {
    val created = VpsBackendClient.createJob(baseUrl, apiToken, groupId, accountId, prompt)
    check(created.success && created.jobId.isNotBlank()) { created.message.ifBlank { "Gagal membuat tugas VPS." } }
    repeat(600) {
        val job = VpsBackendClient.getJob(baseUrl, apiToken, created.jobId)
        if (job != null) {
            when (job.state) {
                "succeeded" -> return job.result
                "failed" -> error(job.error.ifBlank { "Worker VPS gagal menjalankan tugas." })
                "cancelled" -> error("Tugas VPS dibatalkan.")
            }
        }
        delay(3000)
    }
    error("Waktu tunggu tugas VPS habis. Tugas mungkin masih berjalan; periksa antrean VPS.")
}

@Composable
fun GroupsScreen(
    store: GroupStore,
    accounts: List<AiAccount>,
    groups: List<WorkGroup>,
    skills: List<WorkSkill>,
    onGroupsChange: (List<WorkGroup>) -> Unit,
    onOpenBrowser: (AiAccount) -> Unit,
    mode: String = "Lokal",
    backendUrl: String = "",
    apiToken: String = ""
) {
    var selectedId by remember { mutableStateOf<String?>(null) }
    var showCreate by remember { mutableStateOf(false) }
    var showTask by remember { mutableStateOf(false) }
    var groupName by remember { mutableStateOf("") }
    var groupGoal by remember { mutableStateOf("") }
    var draftMembers by remember { mutableStateOf(setOf<String>()) }
    var draftRoles by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var managerId by remember { mutableStateOf("auto") }
    var autoAssign by remember { mutableStateOf(true) }
    var discussion by remember { mutableStateOf(true) }
    var approval by remember { mutableStateOf(true) }
    var taskTitle by remember { mutableStateOf("") }
    var taskDescription by remember { mutableStateOf("") }
    var taskAssignee by remember { mutableStateOf("auto") }
    var taskSkillId by remember { mutableStateOf("") }
    var chatText by remember { mutableStateOf("") }
    var runningTaskId by remember { mutableStateOf<String?>(null) }
    var consolidating by remember { mutableStateOf(false) }
    var runningBatch by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val latestGroups by rememberUpdatedState(groups)

    fun save(next: List<WorkGroup>) {
        onGroupsChange(next)
        store.save(next)
    }
    val selected = groups.firstOrNull { it.id == selectedId }
    val managerAccount = selected?.let { group ->
        if (group.managerId == "auto") {
            group.members.mapNotNull { member -> accounts.firstOrNull { it.id == member.accountId && it.enabled } }
                .firstOrNull { AiExecutionRouter.route(it) == AiExecutionRoute.API }
                ?: group.members.mapNotNull { member -> accounts.firstOrNull { it.id == member.accountId && it.enabled } }
                    .firstOrNull { AiExecutionRouter.route(it) == AiExecutionRoute.BROWSER_ASSISTED }
        } else accounts.firstOrNull { it.id == group.managerId }
    }

    if (selected != null) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { selectedId = null }) { Icon(Icons.Default.ArrowBack, null, tint = Color.White) }
                Column(Modifier.weight(1f)) {
                    Text(selected.name, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Text("${selected.members.size} anggota • ${selected.tasks.size} tugas", color = GroupMuted, fontSize = 11.sp)
                }
                IconButton(onClick = {
                    val updated = selected.copy(messages = selected.messages + GroupMessage(
                        senderName = "MasKun", text = "Pengaturan grup: Manager ${if (selected.managerId == "auto") "Otomatis" else "Manual"} • Pembagian tugas ${if (selected.autoAssign) "Otomatis" else "Manual"}"
                    ))
                    save(groups.map { if (it.id == selected.id) updated else it })
                }) { Icon(Icons.Default.MoreVert, null, tint = GroupMuted) }
            }
            Card(Modifier.fillMaxWidth().padding(horizontal = 14.dp), colors = CardDefaults.cardColors(containerColor = GroupSurface)) {
                Column(Modifier.padding(12.dp)) {
                    Text("Tujuan proyek", color = GroupPurple, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    Text(selected.goal.ifBlank { "Belum ada deskripsi tujuan." }, color = Color.White, fontSize = 13.sp)
                    Spacer(Modifier.height(8.dp))
                    Text("Manager: " + (managerAccount?.label ?: "Belum tersedia") +
                        (if (selected.managerId == "auto") " (otomatis)" else " (manual)") +
                        (managerAccount?.let { " • ${AiExecutionRouter.routeLabel(it)}" } ?: ""),
                        color = GroupMuted, fontSize = 11.sp)
                    Text("Anggota: " + selected.members.joinToString { member ->
                        (accounts.firstOrNull { it.id == member.accountId }?.label ?: "Akun dihapus") + " (" + member.role + ")"
                    }, color = GroupMuted, fontSize = 11.sp)
                    Text("Diskusi AI: ${if (selected.discussionEnabled) "Aktif" else "Nonaktif"} • Persetujuan: ${if (selected.approvalRequired) "Wajib" else "Opsional"}",
                        color = GroupMuted, fontSize = 11.sp)
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Tugas proyek", color = Color.White, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                TextButton(onClick = { taskTitle = ""; taskDescription = ""; taskAssignee = if (selected.autoAssign) "auto" else (selected.members.firstOrNull()?.accountId ?: "auto"); taskSkillId = ""; showTask = true }) { Text("Tambah tugas", color = GroupPurple) }
            }
            val batchCandidates = selected.members.mapNotNull { member ->
                accounts.firstOrNull { it.id == member.accountId && it.enabled &&
                    AiExecutionRouter.route(it) == AiExecutionRoute.API }
            }.distinctBy { it.id }
            val pendingBatchTasks = selected.tasks.filter { it.status == "Menunggu" || it.status == "Gagal" }
            if (pendingBatchTasks.isNotEmpty()) {
                TextButton(
                    enabled = !runningBatch && batchCandidates.isNotEmpty(),
                    onClick = {
                        val candidates = batchCandidates
                        val tasksToRun = pendingBatchTasks
                        runningBatch = true
                        val initiallyStarted = selected.copy(
                            tasks = selected.tasks.map { task ->
                                if (tasksToRun.any { it.id == task.id }) task.copy(status = "Berjalan") else task
                            },
                            messages = selected.messages + GroupMessage(
                                senderName = "MasKun",
                                text = "Menjalankan ${tasksToRun.size} tugas secara paralel dengan pembagian anggota otomatis.",
                                kind = "system"
                            )
                        )
                        save(groups.map { if (it.id == selected.id) initiallyStarted else it })
                        scope.launch {
                            val semaphore = Semaphore(if (mode == "VPS") 10 else 5)
                            val updateMutex = Mutex()
                            val load = candidates.associate { account ->
                                account.id to selected.tasks.count { it.assigneeId == account.id && it.status == "Berjalan" }
                            }.toMutableMap()
                            val assignments = tasksToRun.map { task ->
                                val requested = candidates.firstOrNull { it.id == task.assigneeId }
                                val assigned = requested ?: candidates.minByOrNull { load[it.id] ?: 0 }!!
                                load[assigned.id] = (load[assigned.id] ?: 0) + 1
                                task to assigned
                            }
                            assignments.map { (task, account) ->
                                async {
                                    semaphore.withPermit {
                                        val role = selected.members.firstOrNull { it.accountId == account.id }?.role ?: "Anggota"
                                        val assignedTask = task.copy(assigneeId = account.id)
                                        val prompt = AiExecutionRouter.buildTaskPrompt(selected, assignedTask,
                                            skills.firstOrNull { it.id == task.skillId && it.enabled }) +
                                            " Peran Anda dalam grup: $role. Kerjakan tugas ini secara mandiri dan berikan hasil akhir yang dapat diperiksa."
                                        val result = runCatching {
                                            if (mode == "VPS") executeVpsJob(backendUrl, apiToken, selected.id, account.id, prompt)
                                            else withContext(Dispatchers.IO) { AiApiClient.generate(account, prompt) }
                                        }
                                        updateMutex.withLock {
                                            val latest = latestGroups.firstOrNull { it.id == selected.id } ?: initiallyStarted
                                            val succeeded = result.isSuccess
                                            val answer = result.getOrElse { it.message ?: "Kesalahan eksekusi AI." }
                                            val updated = latest.copy(
                                                tasks = latest.tasks.map { current ->
                                                    if (current.id == task.id) current.copy(
                                                        assigneeId = account.id,
                                                        status = if (succeeded) "Selesai" else "Gagal",
                                                        result = if (succeeded) answer else ""
                                                    ) else current
                                                },
                                                messages = latest.messages + GroupMessage(
                                                    senderId = account.id,
                                                    senderName = account.label,
                                                    text = if (succeeded) answer else "Tugas '${task.title}' gagal: $answer",
                                                    kind = if (succeeded) "result" else "system"
                                                )
                                            )
                                            save(latestGroups.map { if (it.id == selected.id) updated else it })
                                        }
                                    }
                                }
                            }.awaitAll()

                            // Manager evaluates the completed work automatically after the batch.
                            val manager = managerAccount
                            val completedGroup = latestGroups.firstOrNull { it.id == selected.id } ?: initiallyStarted
                            val successfulResults = completedGroup.tasks.filter { it.result.isNotBlank() }
                            if (manager != null &&
                                AiExecutionRouter.route(manager) == AiExecutionRoute.API &&
                                successfulResults.isNotEmpty()
                            ) {
                                consolidating = true
                                try {
                                    val resultText = successfulResults.joinToString("\n\n") {
                                        "Tugas: ${it.title}\nPenanggung jawab: ${accounts.firstOrNull { a -> a.id == it.assigneeId }?.label ?: "Anggota"}\nHasil:\n${it.result}"
                                    }
                                    val managerPrompt = "Anda adalah Manager proyek MasKun. Tujuan proyek: ${selected.goal}. " +
                                        "Tinjau seluruh hasil anggota berikut. Periksa konsistensi, ketepatan, kekurangan, dan pertentangan. " +
                                        "Jika ada bagian yang belum cukup didukung, nyatakan keterbatasannya. Susun satu laporan akhir terpadu " +
                                        "dengan ringkasan, temuan utama, rekomendasi, dan daftar hal yang masih perlu ditindaklanjuti. " +
                                        "Jangan mengarang hasil yang tidak diberikan anggota.\n\n$resultText"
                                    val finalAnswer = if (mode == "VPS") {
                                        executeVpsJob(backendUrl, apiToken, selected.id, manager.id, managerPrompt)
                                    } else {
                                        withContext(Dispatchers.IO) { AiApiClient.generate(manager, managerPrompt) }
                                    }
                                    val latest = latestGroups.firstOrNull { it.id == selected.id } ?: completedGroup
                                    val consolidated = latest.copy(messages = latest.messages + GroupMessage(
                                        senderId = manager.id,
                                        senderName = manager.label + " • Manager",
                                        text = finalAnswer,
                                        kind = "final"
                                    ))
                                    save(latestGroups.map { if (it.id == selected.id) consolidated else it })
                                } catch (e: Exception) {
                                    val latest = latestGroups.firstOrNull { it.id == selected.id } ?: completedGroup
                                    val notice = latest.copy(messages = latest.messages + GroupMessage(
                                        senderName = "MasKun",
                                        text = "Tugas anggota selesai, tetapi evaluasi Manager gagal: ${e.message ?: "kesalahan API"}. Gunakan tombol evaluasi untuk mencoba lagi.",
                                        kind = "system"
                                    ))
                                    save(latestGroups.map { if (it.id == selected.id) notice else it })
                                } finally {
                                    consolidating = false
                                }
                            }
                            runningBatch = false
                        }
                    }
                ) {
                    Text(if (runningBatch) "Menjalankan tugas..." else "Jalankan semua tugas (${pendingBatchTasks.size})", color = GroupPurple)
                }
            }
            if (selected.tasks.any { it.result.isNotBlank() }) {
                TextButton(
                    enabled = !consolidating && managerAccount?.let { AiExecutionRouter.route(it) != AiExecutionRoute.UNAVAILABLE } == true,
                    onClick = {
                        val manager = managerAccount
                        if (manager != null) {
                            val resultText = selected.tasks.filter { it.result.isNotBlank() }
                                .joinToString("\\n\\n") { "Tugas: " + it.title + "\\nHasil: " + it.result }
                            val prompt = "Anda adalah Manager proyek MasKun. Tujuan proyek: " + selected.goal +
                                ". Evaluasi hasil anggota, temukan konflik atau kekurangan, lalu susun satu hasil akhir terpadu dengan kesimpulan dan rekomendasi.\\n\\n" + resultText
                            if (AiExecutionRouter.route(manager) == AiExecutionRoute.BROWSER_ASSISTED) {
                                val updated = selected.copy(messages = selected.messages + GroupMessage(
                                    senderId = manager.id, senderName = manager.label + " • Manager",
                                    text = "Mode browser-assisted: salin prompt evaluasi berikut ke percakapan ${manager.provider}, lalu tempel hasilnya kembali ke grup.\\n\\nPROMPT:\\n" + prompt,
                                    kind = "final"))
                                save(groups.map { if (it.id == selected.id) updated else it })
                                onOpenBrowser(manager)
                            } else {
                                consolidating = true
                                scope.launch {
                                    try {
                                        val answer = if (mode == "VPS") {
                                            executeVpsJob(backendUrl, apiToken, selected.id, manager.id, prompt)
                                        } else {
                                            withContext(Dispatchers.IO) { AiApiClient.generate(manager, prompt) }
                                        }
                                        val latest = groups.firstOrNull { it.id == selected.id } ?: selected
                                        val updated = latest.copy(messages = latest.messages + GroupMessage(
                                            senderId = manager.id, senderName = manager.label + " • Manager", text = answer, kind = "final"))
                                        save(groups.map { if (it.id == selected.id) updated else it })
                                    } catch (e: Exception) {
                                        val latest = groups.firstOrNull { it.id == selected.id } ?: selected
                                        val updated = latest.copy(messages = latest.messages + GroupMessage(
                                            senderName = "MasKun", text = "Penggabungan hasil gagal: " + (e.message ?: "kesalahan API"), kind = "system"))
                                        save(groups.map { if (it.id == selected.id) updated else it })
                                    } finally { consolidating = false }
                                }
                            }
                        }
                    }
                ) { Text(if (consolidating) "Manager sedang mengevaluasi…" else "Manager: Evaluasi & gabungkan hasil", color = GroupPurple) }
            }
            if (selected.tasks.isNotEmpty()) {
                LazyColumn(Modifier.heightIn(max = 180.dp).padding(horizontal = 14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(selected.tasks, key = { it.id }) { task ->
                        Card(colors = CardDefaults.cardColors(containerColor = GroupSurface)) {
                            Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(task.title, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                    Text("${accounts.firstOrNull { it.id == task.assigneeId }?.label ?: if (task.assigneeId == "auto") "Belum ditentukan" else "Anggota"} • ${task.status}",
                                        color = GroupMuted, fontSize = 10.sp)
                                }
                                if (task.status != "Selesai") {
                                    TextButton(enabled = runningTaskId != task.id && task.status != "Berjalan", onClick = {
                                        val member = accounts.firstOrNull { it.id == task.assigneeId && it.enabled }
                                            ?: selected.members.mapNotNull { m -> accounts.firstOrNull { it.id == m.accountId && it.enabled } }
                                                .firstOrNull { AiExecutionRouter.route(it) == AiExecutionRoute.API }
                                            ?: selected.members.mapNotNull { m -> accounts.firstOrNull { it.id == m.accountId && it.enabled } }
                                                .firstOrNull { AiExecutionRouter.route(it) == AiExecutionRoute.BROWSER_ASSISTED }
                                        if (member == null) {
                                            val updated = selected.copy(messages = selected.messages + GroupMessage(
                                                senderName = "MasKun", text = "Tugas belum dapat dijalankan: belum ada anggota AI yang tersedia.", kind = "system"))
                                            save(groups.map { if (it.id == selected.id) updated else it })
                                        } else when (AiExecutionRouter.route(member)) {
                                            AiExecutionRoute.BROWSER_ASSISTED -> {
                                                val skill = skills.firstOrNull { it.id == task.skillId && it.enabled }
                                                val prompt = AiExecutionRouter.buildTaskPrompt(selected, task, skill)
                                                val waiting = task.copy(status = "Menunggu browser", assigneeId = member.id)
                                                val updated = selected.copy(
                                                    tasks = selected.tasks.map { if (it.id == task.id) waiting else it },
                                                    messages = selected.messages + GroupMessage(
                                                        senderId = member.id, senderName = member.label,
                                                        text = "Mode browser-assisted: sesi ${member.provider} dibuka. Salin prompt berikut ke percakapan AI, lalu masukkan hasilnya kembali ke grup.\n\nPROMPT:\n${prompt}",
                                                        kind = "task"
                                                    )
                                                )
                                                save(groups.map { if (it.id == selected.id) updated else it })
                                                onOpenBrowser(member)
                                            }
                                            AiExecutionRoute.API -> {
                                                runningTaskId = task.id
                                                val running = task.copy(status = "Berjalan", assigneeId = member.id)
                                                val started = selected.copy(tasks = selected.tasks.map { if (it.id == task.id) running else it },
                                                    messages = selected.messages + GroupMessage(senderId = member.id, senderName = member.label,
                                                        text = "Saya mulai mengerjakan: ${task.title}", kind = "task"))
                                                save(groups.map { if (it.id == selected.id) started else it })
                                                scope.launch {
                                                    try {
                                                        val skill = skills.firstOrNull { it.id == task.skillId && it.enabled }
                                                        val prompt = AiExecutionRouter.buildTaskPrompt(selected, task, skill)
                                                        val answer = if (mode == "VPS") {
                                            executeVpsJob(backendUrl, apiToken, selected.id, member.id, prompt)
                                        } else {
                                            withContext(Dispatchers.IO) { AiApiClient.generate(member, prompt) }
                                        }
                                                        val latest = groups.firstOrNull { it.id == selected.id } ?: started
                                                        val done = latest.copy(tasks = latest.tasks.map { if (it.id == task.id) it.copy(status = "Selesai", result = answer) else it },
                                                            messages = latest.messages + GroupMessage(senderId = member.id, senderName = member.label,
                                                                text = answer, kind = "result"))
                                                        save(groups.map { if (it.id == selected.id) done else it })
                                                    } catch (e: Exception) {
                                                        val latest = groups.firstOrNull { it.id == selected.id } ?: started
                                                        val failed = latest.copy(tasks = latest.tasks.map { if (it.id == task.id) it.copy(status = "Gagal") else it },
                                                            messages = latest.messages + GroupMessage(senderName = "MasKun",
                                                                text = "Tugas '${task.title}' gagal: ${e.message ?: "Kesalahan koneksi API"}. Periksa API key, koneksi internet, dan kuota akun.", kind = "system"))
                                                        save(groups.map { if (it.id == selected.id) failed else it })
                                                    } finally { runningTaskId = null }
                                                }
                                            }
                                            AiExecutionRoute.UNAVAILABLE -> {
                                                val updated = selected.copy(messages = selected.messages + GroupMessage(
                                                    senderName = "MasKun",
                                                    text = "Akun ${member.label} belum memiliki jalur eksekusi yang tersedia. Isi API key provider yang didukung atau gunakan akun Muse/Claude melalui browser.",
                                                    kind = "system"))
                                                save(groups.map { if (it.id == selected.id) updated else it })
                                            }
                                        }
                                    }) { Text(if (runningTaskId == task.id) "Proses…" else if (selected.approvalRequired) "Setujui & jalankan" else "Jalankan", color = GroupPurple, fontSize = 10.sp) }
                                }
                            }
                        }
                    }
                }
            }
            Text("Percakapan grup", color = Color.White, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 16.dp, top = 8.dp, bottom = 6.dp))
            LazyColumn(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 14.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                items(selected.messages, key = { it.id }) { message ->
                    val mine = message.senderId == "user"
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start) {
                        Column(Modifier.widthIn(max = 300.dp).background(
                            if (mine) Color(0xFF493A70) else GroupSurface, RoundedCornerShape(14.dp)
                        ).padding(10.dp)) {
                            Text(message.senderName, color = if (mine) Color(0xFFD7C9FF) else GroupPurple, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            SelectionContainer {
                                Text(message.text, color = Color.White, fontSize = 13.sp)
                            }
                        }
                    }
                }
                if (selected.messages.isEmpty()) item {
                    Text("Percakapan dimulai di sini. Tambahkan tugas atau kirim catatan untuk anggota grup.",
                        color = GroupMuted, fontSize = 12.sp, modifier = Modifier.padding(12.dp))
                }
            }
            Row(Modifier.fillMaxWidth().background(GroupSurface).padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(value = chatText, onValueChange = { chatText = it }, modifier = Modifier.weight(1f),
                    placeholder = { Text("Tulis pesan grup…", color = GroupMuted) }, maxLines = 3)
                IconButton(onClick = {
                    if (chatText.isNotBlank()) {
                        val userText = chatText.trim()
                        val withUser = selected.copy(messages = selected.messages + GroupMessage(text = userText))
                        save(groups.map { if (it.id == selected.id) withUser else it })
                        chatText = ""
                        if (selected.discussionEnabled) {
                            val apiMembers = selected.members.mapNotNull { member ->
                                accounts.firstOrNull { it.id == member.accountId && it.enabled &&
                                    AiExecutionRouter.route(it) == AiExecutionRoute.API }?.let { account -> member to account }
                            }.distinctBy { it.second.id }
                            val browserMembers = selected.members.mapNotNull { member ->
                                accounts.firstOrNull { it.id == member.accountId && it.enabled &&
                                    AiExecutionRouter.route(it) == AiExecutionRoute.BROWSER_ASSISTED }?.let { account -> member to account }
                            }.distinctBy { it.second.id }

                            // Browser-first path: prepare a role-specific prompt and open the user's
                            // isolated browser profile. The user remains in control of provider interaction.
                            val browserPrompts = browserMembers.map { (member, account) ->
                                val prompt = "Anda adalah ${member.role} dalam grup AI ${selected.name}. Tujuan grup: ${selected.goal}. " +
                                    "Balas pesan pengguna secara langsung sesuai peran Anda. Jangan mengaku sebagai anggota lain. Pesan pengguna: $userText"
                                GroupMessage(
                                    senderId = account.id,
                                    senderName = account.label + " • Siap dijalankan di browser",
                                    text = "Salin prompt berikut ke percakapan ${account.provider}, lalu tempel jawaban AI kembali ke grup.\n\nPROMPT:\n" + prompt,
                                    kind = "system"
                                )
                            }
                            if (browserPrompts.isNotEmpty()) {
                                val latest = latestGroups.firstOrNull { it.id == selected.id } ?: withUser
                                save(latestGroups.map { if (it.id == selected.id) latest.copy(messages = latest.messages + browserPrompts) else it })
                                browserMembers.forEach { (_, account) -> onOpenBrowser(account) }
                            }
                            if (apiMembers.isNotEmpty()) {
                                scope.launch {
                                    val responses = apiMembers.map { (member, account) ->
                                        async(Dispatchers.IO) {
                                            val prompt = "Anda adalah ${member.role} dalam grup AI ${selected.name}. Tujuan grup: ${selected.goal}. " +
                                                "Balas pesan pengguna secara langsung, berikan analisis atau tindakan yang relevan dengan peran Anda. " +
                                                "Jangan mengaku sebagai anggota lain. Pesan pengguna: $userText"
                                            runCatching {
                                                val answer = if (mode == "VPS") {
                                                    executeVpsJob(backendUrl, apiToken, selected.id, account.id, prompt)
                                                } else {
                                                    AiApiClient.generate(account, prompt)
                                                }
                                                account to answer
                                            }.fold(
                                                onSuccess = { it },
                                                onFailure = { account to "Gagal merespons: ${it.message ?: "periksa koneksi, API key, dan kuota"}" }
                                            )
                                        }
                                    }.awaitAll()
                                    val latest = latestGroups.firstOrNull { it.id == selected.id } ?: withUser
                                    val appended = responses.fold(latest.messages) { messages, (account, answer) ->
                                        messages + GroupMessage(
                                            senderId = account.id,
                                            senderName = account.label,
                                            text = answer,
                                            kind = if (answer.startsWith("Gagal merespons:")) "system" else "chat"
                                        )
                                    }
                                    save(latestGroups.map { if (it.id == selected.id) latest.copy(messages = appended) else it })
                                }
                            } else if (browserMembers.isEmpty()) {
                                val notice = withUser.copy(messages = withUser.messages + GroupMessage(
                                    senderName = "MasKun",
                                    text = "Pesan tersimpan. Belum ada anggota AI aktif yang siap digunakan. Tambahkan akun browser atau API.",
                                    kind = "system"))
                                save(latestGroups.map { if (it.id == selected.id) notice else it })
                            }
                        }
                    }
                }) { Icon(Icons.Default.Send, null, tint = GroupPurple) }
            }
        }
    } else {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Grup Kerja", fontSize = 25.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    Text("Ruang kolaborasi dan pembagian tugas AI", color = GroupMuted, fontSize = 13.sp)
                }
                Button(onClick = {
                    groupName = ""; groupGoal = ""; draftMembers = emptySet(); draftRoles = emptyMap(); managerId = "auto"
                    autoAssign = true; discussion = true; approval = true; showCreate = true
                }) { Icon(Icons.Default.Add, null); Text("Buat") }
            }
            if (groups.isEmpty()) {
                Column(Modifier.fillMaxSize().padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    Icon(Icons.Default.Groups, null, tint = GroupPurple, modifier = Modifier.size(54.dp))
                    Spacer(Modifier.height(12.dp))
                    Text("Belum ada grup kerja", color = Color.White, fontWeight = FontWeight.Bold)
                    Text("Buat proyek, pilih anggota AI, tentukan Manager, lalu bagi tugas dalam satu ruang percakapan.",
                        color = GroupMuted, fontSize = 12.sp)
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = { showCreate = true }) { Text("Buat grup pertama") }
                }
            } else {
                LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(groups, key = { it.id }) { group ->
                        Card(onClick = { selectedId = group.id }, colors = CardDefaults.cardColors(containerColor = GroupSurface),
                            shape = RoundedCornerShape(16.dp)) {
                            Column(Modifier.fillMaxWidth().padding(15.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.Groups, null, tint = GroupPurple)
                                    Spacer(Modifier.width(10.dp))
                                    Text(group.name, color = Color.White, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                    Text("${group.tasks.count { it.status == "Selesai" }}/${group.tasks.size}", color = GroupPurple, fontSize = 11.sp)
                                }
                                Spacer(Modifier.height(6.dp))
                                Text(group.goal.ifBlank { "Belum ada tujuan proyek" }, color = GroupMuted, fontSize = 12.sp, maxLines = 2)
                                Spacer(Modifier.height(8.dp))
                                Text("${group.members.size} anggota • ${group.tasks.size} tugas • ${group.messages.size} pesan",
                                    color = GroupMuted, fontSize = 11.sp)
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                    TextButton(onClick = { save(groups.filterNot { it.id == group.id }) }) { Text("Hapus", color = Color(0xFFFF8A8A)) }
                                    TextButton(onClick = { selectedId = group.id }) { Text("Buka grup", color = GroupPurple) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreate) AlertDialog(
        onDismissRequest = { showCreate = false },
        title = { Text("Buat grup kerja") },
        text = {
            Column(Modifier.heightIn(max = 480.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                androidx.compose.foundation.rememberScrollState().let { scroll ->
                    Column(Modifier.verticalScroll(scroll), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(groupName, { groupName = it }, label = { Text("Nama grup / proyek") }, singleLine = true)
                        OutlinedTextField(groupGoal, { groupGoal = it }, label = { Text("Tujuan dan konteks proyek") }, minLines = 2)
                        Text("Anggota AI", fontWeight = FontWeight.SemiBold)
                        accounts.forEach { account ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked = account.id in draftMembers, onCheckedChange = { checked ->
                                    draftMembers = if (checked) draftMembers + account.id else draftMembers - account.id
                                })
                                Column(Modifier.weight(1f)) {
                                    Text(account.label, fontSize = 13.sp)
                                    Text(account.provider, color = GroupMuted, fontSize = 10.sp)
                                }
                                OutlinedTextField(
                                    value = draftRoles[account.id] ?: "Anggota",
                                    onValueChange = { draftRoles = draftRoles + (account.id to it) },
                                    label = { Text("Peran") },
                                    modifier = Modifier.width(118.dp),
                                    singleLine = true
                                )
                            }
                        }
                        Text("Manager", fontWeight = FontWeight.SemiBold)
                        var managerExpanded by remember { mutableStateOf(false) }
                        Box {
                            OutlinedButton(onClick = { managerExpanded = true }) {
                                Text(if (managerId == "auto") "Otomatis memilih Manager" else accounts.firstOrNull { it.id == managerId }?.label ?: "Pilih Manager")
                            }
                            DropdownMenu(expanded = managerExpanded, onDismissRequest = { managerExpanded = false }) {
                                DropdownMenuItem(text = { Text("Otomatis") }, onClick = { managerId = "auto"; managerExpanded = false })
                                accounts.filter { it.id in draftMembers }.forEach { a ->
                                    DropdownMenuItem(text = { Text(a.label) }, onClick = { managerId = a.id; managerExpanded = false })
                                }
                            }
                        }
                        SettingSwitch("Pembagian tugas otomatis", autoAssign) { autoAssign = it }
                        SettingSwitch("Diskusi antar-AI", discussion) { discussion = it }
                        SettingSwitch("Persetujuan pengguna sebelum eksekusi", approval) { approval = it }
                        Text("Peran anggota dapat disesuaikan setelah grup dibuat.", color = GroupMuted, fontSize = 10.sp)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = groupName.isNotBlank() && draftMembers.isNotEmpty(), onClick = {
                val members = draftMembers.map { GroupMember(it, draftRoles[it]?.trim()?.ifBlank { "Anggota" } ?: "Anggota") }
                val initial = WorkGroup(name = groupName.trim(), goal = groupGoal.trim(), managerId = managerId,
                    autoAssign = autoAssign, discussionEnabled = discussion, approvalRequired = approval,
                    members = members, messages = listOf(GroupMessage(senderName = "MasKun",
                        text = "Grup dibuat. Tambahkan tugas untuk memulai proyek.", kind = "system")))
                save(groups + initial); selectedId = initial.id; showCreate = false
            }) { Text("Buat grup") }
        },
        dismissButton = { TextButton(onClick = { showCreate = false }) { Text("Batal") } }
    )

    if (showTask && selected != null) AlertDialog(
        onDismissRequest = { showTask = false },
        title = { Text("Tambah tugas") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(taskTitle, { taskTitle = it }, label = { Text("Judul tugas") }, singleLine = true)
                OutlinedTextField(taskDescription, { taskDescription = it }, label = { Text("Instruksi / detail") }, minLines = 2)
                var expanded by remember { mutableStateOf(false) }
                Box {
                    OutlinedButton(onClick = { expanded = true }) {
                        Text(if (taskAssignee == "auto") "Penugasan otomatis" else accounts.firstOrNull { it.id == taskAssignee }?.label ?: "Pilih anggota")
                    }
                    DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                        DropdownMenuItem(text = { Text("Otomatis") }, onClick = { taskAssignee = "auto"; expanded = false })
                        selected.members.forEach { member ->
                            val account = accounts.firstOrNull { it.id == member.accountId }
                            if (account != null && account.enabled) DropdownMenuItem(text = { Text(account.label) }, onClick = { taskAssignee = account.id; expanded = false })
                        }
                    }
                }
                if (skills.any { it.enabled }) {
                    var skillExpanded by remember { mutableStateOf(false) }
                    Box {
                        OutlinedButton(onClick = { skillExpanded = true }) {
                            Text(skills.firstOrNull { it.id == taskSkillId }?.name ?: "Tanpa Skill")
                        }
                        DropdownMenu(expanded = skillExpanded, onDismissRequest = { skillExpanded = false }) {
                            DropdownMenuItem(text = { Text("Tanpa Skill") }, onClick = { taskSkillId = ""; skillExpanded = false })
                            skills.filter { it.enabled }.forEach { skill ->
                                DropdownMenuItem(text = { Text(skill.name) }, onClick = { taskSkillId = skill.id; skillExpanded = false })
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = taskTitle.isNotBlank(), onClick = {
                val assignee = if (taskAssignee == "auto" && selected.members.isNotEmpty()) {
                    val candidates = selected.members.mapNotNull { member ->
                        accounts.firstOrNull { it.id == member.accountId && it.enabled }
                    }
                    val apiReady = candidates.filter { AiExecutionRouter.route(it) == AiExecutionRoute.API }
                    val browserReady = candidates.filter { AiExecutionRouter.route(it) == AiExecutionRoute.BROWSER_ASSISTED }
                    val pool = apiReady.ifEmpty { browserReady }
                    pool.minByOrNull { account -> selected.tasks.count { it.assigneeId == account.id } }?.id ?: "auto"
                } else taskAssignee
                val task = GroupTask(title = taskTitle.trim(), description = taskDescription.trim(), assigneeId = assignee, skillId = taskSkillId)
                val updated = selected.copy(tasks = selected.tasks + task,
                    messages = selected.messages + GroupMessage(senderName = "MasKun",
                        text = "Tugas baru: ${task.title}. Penanggung jawab: ${accounts.firstOrNull { it.id == assignee }?.label ?: "belum ditentukan"}.", kind = "task"))
                save(groups.map { if (it.id == selected.id) updated else it }); showTask = false
            }) { Text("Tambah") }
        },
        dismissButton = { TextButton(onClick = { showTask = false }) { Text("Batal") } }
    )
}

@Composable
private fun SettingSwitch(title: String, checked: Boolean, onChecked: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, fontSize = 12.sp, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChecked)
    }
}

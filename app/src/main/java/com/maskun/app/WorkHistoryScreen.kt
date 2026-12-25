package com.maskun.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val HistoryBg = Color(0xFF10101A)
private val HistorySurface = Color(0xFF1B1B2A)
private val HistoryMuted = Color(0xFFAAA8BD)

@Composable
fun WorkHistoryScreen(
    groups: List<WorkGroup>,
    accounts: List<AiAccount>,
    onBack: () -> Unit
) {
    val entries = groups.flatMap { group ->
        group.tasks.map { task -> Triple(group, task, accounts.firstOrNull { it.id == task.assigneeId }) }
    }.sortedByDescending { it.second.id }
    val dateFormat = SimpleDateFormat("dd MMM yyyy", Locale("id", "ID"))

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Row(Modifier.fillMaxWidth().padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, null, tint = Color.White) }
            Column(Modifier.weight(1f)) {
                Text("Riwayat pekerjaan", color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.Bold)
                Text("Daftar tugas dari seluruh grup", color = HistoryMuted, fontSize = 12.sp)
            }
        }
        if (entries.isEmpty()) {
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Text("Belum ada riwayat tugas", color = Color.White, fontWeight = FontWeight.SemiBold)
                Text("Tugas yang dibuat di Grup akan muncul di sini.", color = HistoryMuted, fontSize = 12.sp)
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(entries) { entry ->
                    val group = entry.first
                    val task = entry.second
                    val account = entry.third
                    Card(colors = CardDefaults.cardColors(containerColor = HistorySurface), shape = RoundedCornerShape(15.dp)) {
                        Column(Modifier.fillMaxWidth().padding(14.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(task.title, color = Color.White, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                                Text(task.status, color = when (task.status) {
                                    "Selesai" -> Color(0xFF78D6A0)
                                    "Gagal" -> Color(0xFFFF8A8A)
                                    "Berjalan" -> Color(0xFFFFC36B)
                                    else -> HistoryMuted
                                }, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                            }
                            Spacer(Modifier.height(5.dp))
                            Text(group.name, color = Color(0xFFB9A6FF), fontSize = 12.sp)
                            Text("Penanggung jawab: ${account?.label ?: "Belum ditentukan"}", color = HistoryMuted, fontSize = 11.sp)
                            if (task.description.isNotBlank()) {
                                Spacer(Modifier.height(7.dp))
                                Text(task.description, color = HistoryMuted, fontSize = 12.sp, maxLines = 3)
                            }
                            if (task.result.isNotBlank()) {
                                Spacer(Modifier.height(9.dp))
                                Text("HASIL", color = Color(0xFFB9A6FF), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                Text(task.result, color = Color.White, fontSize = 12.sp, maxLines = 6)
                            }
                        }
                    }
                }
            }
        }
    }
}

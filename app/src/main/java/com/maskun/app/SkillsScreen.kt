package com.maskun.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun SkillsScreen(store: SkillStore, skills: List<WorkSkill>, onSkillsChange: (List<WorkSkill>) -> Unit) {
    var editing by remember { mutableStateOf<WorkSkill?>(null) }
    var showEditor by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var instructions by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    fun save(next: List<WorkSkill>) { onSkillsChange(next); store.save(next) }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 18.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Skill AI", color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Bold)
                Text("Instruksi reusable untuk tugas dan proyek", color = Color(0xFFAAA8BD), fontSize = 13.sp)
            }
            Button(onClick = { editing = null; name = ""; description = ""; instructions = ""; error = ""; showEditor = true }) {
                Icon(Icons.Default.Add, null); Text("Buat")
            }
        }
        if (skills.isEmpty()) {
            Column(Modifier.fillMaxSize().padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Icon(Icons.Default.AutoAwesome, null, tint = Color(0xFF9B7BFF), modifier = Modifier.size(52.dp))
                Text("Belum ada Skill", color = Color.White, fontWeight = FontWeight.Bold)
                Text("Buat instruksi seperti analis, peneliti, penulis, atau reviewer untuk digunakan kembali pada tugas grup.",
                    color = Color(0xFFAAA8BD), fontSize = 12.sp)
                Button(onClick = { editing = null; name = ""; description = ""; instructions = ""; showEditor = true }) { Text("Buat Skill") }
            }
        } else LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            items(skills, key = { it.id }) { skill ->
                Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF1B1B2A)), shape = RoundedCornerShape(16.dp)) {
                    Column(Modifier.fillMaxWidth().padding(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.AutoAwesome, null, tint = Color(0xFF9B7BFF))
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(skill.name, color = Color.White, fontWeight = FontWeight.SemiBold)
                                Text(skill.description, color = Color(0xFFAAA8BD), fontSize = 11.sp)
                            }
                            Switch(checked = skill.enabled, onCheckedChange = { on ->
                                save(skills.map { if (it.id == skill.id) it.copy(enabled = on) else it })
                            })
                        }
                        Text(skill.instructions, color = Color(0xFFAAA8BD), fontSize = 12.sp, maxLines = 3)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            TextButton(onClick = {
                                editing = skill; name = skill.name; description = skill.description
                                instructions = skill.instructions; error = ""; showEditor = true
                            }) { Text("Edit", color = Color(0xFF9B7BFF)) }
                            TextButton(onClick = { save(skills.filterNot { it.id == skill.id }) }) {
                                Text("Hapus", color = Color(0xFFFF8A8A))
                            }
                        }
                    }
                }
            }
        }
    }
    if (showEditor) AlertDialog(
        onDismissRequest = { showEditor = false },
        title = { Text(if (editing == null) "Buat Skill" else "Edit Skill") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("Nama Skill") }, singleLine = true)
                OutlinedTextField(description, { description = it }, label = { Text("Deskripsi singkat") }, singleLine = true)
                OutlinedTextField(instructions, { instructions = it }, label = { Text("Instruksi untuk AI") }, minLines = 5)
                if (error.isNotBlank()) Text(error, color = Color.Red, fontSize = 12.sp)
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank() && instructions.isNotBlank(), onClick = {
                val old = editing
                val item = WorkSkill(id = old?.id ?: java.util.UUID.randomUUID().toString(),
                    name = name.trim(), description = description.trim(), instructions = instructions.trim(),
                    enabled = old?.enabled ?: true)
                save(if (old == null) skills + item else skills.map { if (it.id == old.id) item else it })
                showEditor = false
            }) { Text("Simpan") }
        },
        dismissButton = { TextButton(onClick = { showEditor = false }) { Text("Batal") } }
    )
}

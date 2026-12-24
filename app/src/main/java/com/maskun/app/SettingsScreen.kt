package com.maskun.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun SettingsScreen(
    mode: String,
    settings: AppSettings,
    proxySupported: Boolean,
    webViewVersion: String,
    onMode: (String) -> Unit,
    onVps: () -> Unit,
    onAccounts: () -> Unit,
    onTheme: (String) -> Unit,
    onSkills: () -> Unit
) {
    val muted = Color(0xFFAAA8BD)
    val accent = Color(0xFF9B7BFF)
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 18.dp)) {
                Text("Atur", color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Bold)
                Text("Pengaturan aplikasi MasKun", color = muted, fontSize = 13.sp)
            }
        }
        item {
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Color(0xFF1B1B2A)), shape = RoundedCornerShape(18.dp)) {
                    Column(Modifier.padding(16.dp)) {
                        Text("Tampilan", color = Color.White, fontWeight = FontWeight.SemiBold)
                        Text("Pilih warna aksen aplikasi. Tema dasar tetap gelap.", color = muted, fontSize = 11.sp)
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("Ungu", "Biru", "Hijau").forEach { option ->
                                FilterChip(selected = settings.theme == option, onClick = { onTheme(option) }, label = { Text(option) })
                            }
                        }
                    }
                }
                Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Color(0xFF1B1B2A)), shape = RoundedCornerShape(18.dp)) {
                    Column(Modifier.padding(16.dp)) {
                        Text("Mode aplikasi", color = Color.White, fontWeight = FontWeight.SemiBold)
                        Text("Mode aktif: $mode", color = muted, fontSize = 12.sp)
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { onMode("Lokal") }, modifier = Modifier.weight(1f)) { Text("Lokal") }
                            OutlinedButton(onClick = onVps, modifier = Modifier.weight(1f)) { Text("Atur VPS") }
                        }
                        Text(if (settings.backendUrl.isNotBlank()) "Backend: ${settings.backendUrl}" else "Backend belum dikonfigurasi",
                            color = if (settings.backendUrl.isNotBlank()) Color(0xFF78D6A0) else Color(0xFFFFB36B), fontSize = 11.sp)
                        if (settings.vpsName.isNotBlank()) Text("Nama server: ${settings.vpsName}", color = muted, fontSize = 11.sp)
                    }
                }
                Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Color(0xFF1B1B2A)), shape = RoundedCornerShape(18.dp)) {
                    Column(Modifier.padding(16.dp)) {
                        Text("Proxy & jaringan", color = Color.White, fontWeight = FontWeight.SemiBold)
                        Text("Proxy dikonfigurasi per akun, sehingga setiap akun dapat memakai proxy berbeda atau tanpa proxy.", color = muted, fontSize = 12.sp)
                        Text("Dukungan WebView: ${if (proxySupported) "Tersedia" else "Tidak Support"}", color = if (proxySupported) Color(0xFF78D6A0) else Color(0xFFFFB36B), fontSize = 12.sp)
                        Text("Tipe HTTP, HTTPS, dan SOCKS5. Pengaturan host, port, dan autentikasi tersedia di menu Akun.", color = muted, fontSize = 11.sp)
                        TextButton(onClick = onAccounts) { Text("Kelola proxy akun", color = accent) }
                    }
                }
                Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Color(0xFF1B1B2A)), shape = RoundedCornerShape(18.dp)) {
                    Column(Modifier.padding(16.dp)) {
                        Text("Browser & keamanan", color = Color.White, fontWeight = FontWeight.SemiBold)
                        Text("Android System WebView: $webViewVersion", color = muted, fontSize = 12.sp)
                        Text("Setiap akun memiliki profil browser terpisah. Reset sesi browser tersedia di menu Akun.", color = muted, fontSize = 11.sp)
                        TextButton(onClick = onAccounts) { Text("Pengaturan akun dan sesi", color = accent) }
                    }
                }
                Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Color(0xFF1B1B2A)), shape = RoundedCornerShape(18.dp)) {
                    Column(Modifier.padding(16.dp)) {
                        Text("Instruksi AI", color = Color.White, fontWeight = FontWeight.SemiBold)
                        Text("Kelola instruksi Skill yang dapat diterapkan pada tugas Grup.", color = muted, fontSize = 12.sp)
                        TextButton(onClick = onSkills) { Text("Kelola instruksi AI", color = accent) }
                    }
                }
                Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Color(0xFF1B1B2A)), shape = RoundedCornerShape(18.dp)) {
                    Column(Modifier.padding(16.dp)) {
                        Text("Tentang MasKun", color = Color.White, fontWeight = FontWeight.SemiBold)
                        Text("MasKun • AI Multi-Account Workspace", color = muted, fontSize = 12.sp)
                        Text("Versi pengembangan", color = muted, fontSize = 11.sp)
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

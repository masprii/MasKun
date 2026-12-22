package com.maskun.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

data class IntegrationItem(val name: String, val category: String, val description: String, val status: String, val icon: androidx.compose.ui.graphics.vector.ImageVector)

@Composable
fun StoreScreen(onManageAccounts: () -> Unit, onVpsSettings: () -> Unit) {
    val items = listOf(
        IntegrationItem("Claude API", "Model AI", "Eksekusi tugas melalui Anthropic Messages API. Memerlukan Developer API key.", "Tersedia", Icons.Default.Psychology),
        IntegrationItem("Muse Browser", "Browser", "Login ke situs muse.ai melalui profil WebView yang terisolasi per akun.", "Tersedia", Icons.Default.Language),
        IntegrationItem("Claude Browser", "Browser", "Login ke claude.ai melalui profil WebView yang terisolasi per akun.", "Tersedia", Icons.Default.Language),
        IntegrationItem("Proxy per akun", "Jaringan", "Konfigurasi HTTP, HTTPS, atau SOCKS5 tanpa autentikasi SOCKS5.", "Tersedia", Icons.Default.Security),
        IntegrationItem("VPS Backend", "Server", "Konektor backend khusus untuk sinkronisasi dan pemrosesan jarak jauh.", "Perlu konfigurasi server", Icons.Default.Cloud)
    )
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 18.dp)) {
            Text("Toko Integrasi", color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Bold)
            Text("Katalog konektor dan layanan MasKun", color = Color(0xFFAAA8BD), fontSize = 13.sp)
        }
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            items(items.size) { index ->
                val item = items[index]
                Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF1B1B2A)), shape = RoundedCornerShape(16.dp)) {
                    Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(item.icon, null, tint = Color(0xFF9B7BFF), modifier = Modifier.size(30.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(item.name, color = Color.White, fontWeight = FontWeight.SemiBold)
                            Text(item.category, color = Color(0xFF9B7BFF), fontSize = 10.sp)
                            Text(item.description, color = Color(0xFFAAA8BD), fontSize = 11.sp)
                            Text(item.status, color = if (item.status == "Tersedia") Color(0xFF78D6A0) else Color(0xFFFFB36B), fontSize = 10.sp)
                        }
                        when (item.name) {
                            "Claude API", "Muse Browser", "Claude Browser", "Proxy per akun" ->
                                TextButton(onClick = onManageAccounts) { Text("Kelola", color = Color(0xFF9B7BFF)) }
                            else -> TextButton(onClick = onVpsSettings) { Text("Atur", color = Color(0xFF9B7BFF)) }
                        }
                    }
                }
            }
            item {
                Text("Catatan: katalog ini menampilkan integrasi yang tersedia di aplikasi, bukan marketplace plugin pihak ketiga. Integrasi baru hanya akan diaktifkan setelah endpoint dan metode autentikasinya terverifikasi.",
                    color = Color(0xFFAAA8BD), fontSize = 11.sp, modifier = Modifier.padding(8.dp))
            }
        }
    }
}

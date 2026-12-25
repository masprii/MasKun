package com.maskun.app

import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.UUID

@Composable
fun AccountsScreen(
    store: AccountStore,
    accounts: List<AiAccount>,
    onAccountsChange: (List<AiAccount>) -> Unit,
    onOpenBrowser: (AiAccount) -> Unit,
    onResetBrowser: (String) -> Unit,
    onDeleteAccount: (String) -> Unit
) {
    var showEditor by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<AiAccount?>(null) }
    var provider by remember { mutableStateOf("Claude") }
    var modelName by remember { mutableStateOf("") }
    var label by remember { mutableStateOf("") }
    var key by remember { mutableStateOf("") }
    var proxyEnabled by remember { mutableStateOf(false) }
    var proxyType by remember { mutableStateOf("HTTP") }
    var proxyHost by remember { mutableStateOf("") }
    var proxyPort by remember { mutableStateOf("") }
    var proxyUsername by remember { mutableStateOf("") }
    var proxyPassword by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    var testingAccountId by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    fun persist(next: List<AiAccount>) {
        onAccountsChange(next)
        store.save(next)
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 18.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Akun AI", fontSize = 25.sp, fontWeight = FontWeight.Bold, color = Color.White)
                Text("Kelola akun multi-provider: Claude, OpenAI, Gemini, DeepSeek, dan Muse", color = Color(0xFFAAA8BD), fontSize = 13.sp)
            }
            Button(onClick = {
                editing = null; provider = "Claude"; modelName = ""; label = ""; key = ""; proxyEnabled = false; proxyType = "HTTP"; proxyHost = ""; proxyPort = ""; proxyUsername = ""; proxyPassword = ""; error = ""
                showEditor = true
            }) { Icon(Icons.Default.Add, null); Spacer(Modifier.width(4.dp)); Text("Tambah") }
        }
        if (accounts.isEmpty()) {
            Column(Modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Default.AccountCircle, null, tint = Color(0xFF9B7BFF), modifier = Modifier.size(52.dp))
                Spacer(Modifier.height(12.dp))
                Text("Belum ada akun", color = Color.White, fontWeight = FontWeight.SemiBold)
                Text("Tambahkan akun, lalu buka browser terpisah untuk login ke Muse atau Claude.",
                    color = Color(0xFFAAA8BD), fontSize = 12.sp)
            }
        } else {
            LazyColumn(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(accounts, key = { it.id }) { account ->
                    Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF1B1B2A)),
                        shape = RoundedCornerShape(16.dp)) {
                        Column(Modifier.padding(14.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(if (account.provider == "Muse") Icons.Default.AutoAwesome else Icons.Default.Psychology,
                                    null, tint = Color(0xFF9B7BFF), modifier = Modifier.size(28.dp))
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(account.label, color = Color.White, fontWeight = FontWeight.SemiBold)
                                    Text("${account.provider} • ${AiExecutionRouter.routeLabel(account)} • ${if (account.apiKey.isBlank()) "API key belum diisi" else "API key tersimpan"}",
                                        color = Color(0xFFAAA8BD), fontSize = 11.sp)
                                }
                                Switch(checked = account.enabled, onCheckedChange = { enabled ->
                                    persist(accounts.map { if (it.id == account.id) it.copy(enabled = enabled) else it })
                                })
                            }
                            if (account.proxyEnabled) Text("Proxy: ${account.proxyType} • ${account.proxyHost}:${account.proxyPort}",
                                color = Color(0xFFAAA8BD), fontSize = 11.sp)
                            Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                                if (AiApiClient.supportsApi(account) && account.apiKey.isNotBlank()) {
                                    TextButton(enabled = testingAccountId != account.id, onClick = {
                                        testingAccountId = account.id
                                        scope.launch {
                                            val result = runCatching {
                                                withContext(Dispatchers.IO) {
                                                    AiApiClient.generate(account, "Balas singkat: koneksi API MasKun berhasil.")
                                                }
                                            }
                                            val message = if (result.isSuccess) "Koneksi API berhasil dihubungi." else "Tes API gagal: " + (result.exceptionOrNull()?.message ?: "kesalahan")
                                            android.widget.Toast.makeText(context, message, android.widget.Toast.LENGTH_LONG).show()
                                            testingAccountId = null
                                        }
                                    }) { Text(if (testingAccountId == account.id) "Menguji…" else "Tes API") }
                                }
                                if (account.provider == "Muse" || account.provider == "Claude") TextButton(onClick = { onOpenBrowser(account) }) { Text("Login Browser") }
                                TextButton(onClick = { onResetBrowser(account.id) }) { Text("Reset sesi") }
                                TextButton(onClick = {
                                    editing = account; provider = account.provider; label = account.label
                                    key = account.apiKey; modelName = account.modelName; proxyEnabled = account.proxyEnabled; proxyType = account.proxyType
                                    proxyHost = account.proxyHost; proxyPort = account.proxyPort
                                    proxyUsername = account.proxyUsername; proxyPassword = account.proxyPassword
                                    error = ""; showEditor = true
                                }) { Text("Edit") }
                                TextButton(onClick = { onDeleteAccount(account.id); persist(accounts.filterNot { it.id == account.id }) }) {
                                    Text("Hapus", color = Color(0xFFFF8A8A))
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showEditor) {
        AlertDialog(
            onDismissRequest = { showEditor = false },
            title = { Text(if (editing == null) "Tambah akun" else "Edit akun") },
            text = {
                Column(
                    modifier = Modifier
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Penyedia layanan")
                    var providerExpanded by remember { mutableStateOf(false) }
                    Box(Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = { providerExpanded = true },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text(provider, modifier = Modifier.weight(1f), color = Color.White)
                            Icon(Icons.Default.ArrowDropDown, contentDescription = "Pilih provider")
                        }
                        DropdownMenu(
                            expanded = providerExpanded,
                            onDismissRequest = { providerExpanded = false }
                        ) {
                            listOf("Muse", "Claude", "OpenAI", "Gemini", "DeepSeek").forEach { option ->
                                DropdownMenuItem(
                                    text = {
                                        Column {
                                            Text(option)
                                            Text(
                                                when (option) {
                                                    "Muse" -> "Browser-assisted"
                                                    "Claude" -> "API atau browser"
                                                    else -> "API otomatis"
                                                },
                                                color = Color(0xFFAAA8BD),
                                                fontSize = 10.sp
                                            )
                                        }
                                    },
                                    trailingIcon = {
                                        if (provider == option) Icon(Icons.Default.Check, contentDescription = "Terpilih")
                                    },
                                    onClick = {
                                        provider = option
                                        providerExpanded = false
                                        if (option == "Muse") {
                                            key = ""
                                            modelName = ""
                                        }
                                    }
                                )
                            }
                        }
                    }
                    OutlinedTextField(value = label, onValueChange = { label = it }, label = { Text("Nama akun") }, singleLine = true)
                    OutlinedTextField(value = key, onValueChange = { key = it }, label = { Text(if (provider == "Muse") "API key (belum digunakan)" else "$provider API key") },
                        singleLine = true, visualTransformation = PasswordVisualTransformation())
                    if (provider != "Muse") {
                        OutlinedTextField(value = modelName, onValueChange = { modelName = it }, label = { Text("Model API (kosong = default)") }, singleLine = true)
                        Text("Default: Claude claude-opus-5-6 • OpenAI gpt-6.3-astra • Gemini gemini-2.5-flash • DeepSeek deepseek-flash.", color = Color(0xFFAAA8BD), fontSize = 10.sp)
                    }
                    if (provider == "Claude") Text(
                        "Eksekusi tugas grup membutuhkan Developer API key dari Claude Console. Login browser claude.ai tidak menggantikan API key.",
                        color = Color(0xFFAAA8BD), fontSize = 10.sp
                    )
                    HorizontalDivider()
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Gunakan proxy", fontWeight = FontWeight.SemiBold)
                            Text("Proxy khusus untuk akun ini", color = Color(0xFFAAA8BD), fontSize = 11.sp)
                        }
                        Switch(checked = proxyEnabled, onCheckedChange = { proxyEnabled = it })
                    }
                    if (proxyEnabled) {
                        Text("Jenis proxy")
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            listOf("HTTP", "HTTPS", "SOCKS5").forEach { type ->
                                FilterChip(selected = proxyType == type, onClick = { proxyType = type }, label = { Text(type) })
                            }
                        }
                        OutlinedTextField(value = proxyHost, onValueChange = { proxyHost = it }, label = { Text("Host / IP") }, singleLine = true)
                        OutlinedTextField(value = proxyPort, onValueChange = { proxyPort = it.filter(Char::isDigit) }, label = { Text("Port") }, singleLine = true)
                        if (proxyType == "SOCKS5") Text("Autentikasi SOCKS5 tidak diaktifkan; gunakan host dan port saja.", color = Color(0xFFFFB36B), fontSize = 11.sp)
                        else {
                            Text("Autentikasi (opsional)")
                            OutlinedTextField(value = proxyUsername, onValueChange = { proxyUsername = it }, label = { Text("Username") }, singleLine = true)
                            OutlinedTextField(value = proxyPassword, onValueChange = { proxyPassword = it }, label = { Text("Password") }, singleLine = true, visualTransformation = PasswordVisualTransformation())
                        }
                    }
                    if (error.isNotBlank()) Text(error, color = Color.Red, fontSize = 12.sp)
                    Text("API key dan kredensial proxy disimpan terenkripsi. Jika proxy tidak didukung, MasKun tidak akan memaksakannya.",
                        color = Color(0xFFAAA8BD), fontSize = 11.sp)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (label.isBlank()) { error = "Nama akun wajib diisi." }
                    else {
                        val old = editing
                        val parsedPort = proxyPort.toIntOrNull()
                        if (proxyEnabled && (proxyHost.isBlank() || parsedPort == null || parsedPort !in 1..65535)) {
                            error = "Host dan port proxy yang valid wajib diisi."
                            return@TextButton
                        }
                        if (proxyEnabled && proxyType != "SOCKS5" && (proxyUsername.isBlank() xor proxyPassword.isBlank())) {
                            error = "Isi username dan password sekaligus, atau kosongkan keduanya."
                            return@TextButton
                        }
                        val item = AiAccount(old?.id ?: UUID.randomUUID().toString(), provider,
                            label.trim(), key.trim(), "", old?.enabled ?: true, proxyEnabled, proxyType,
                            proxyHost.trim(), proxyPort.trim(),
                            if (proxyType == "SOCKS5") "" else proxyUsername.trim(),
                            if (proxyType == "SOCKS5") "" else proxyPassword, modelName.trim())
                        persist(if (old == null) accounts + item else accounts.map { if (it.id == old.id) item else it })
                        showEditor = false
                    }
                }) { Text("Simpan") }
            },
            dismissButton = { TextButton(onClick = { showEditor = false }) { Text("Batal") }
            }
        )
    }
}

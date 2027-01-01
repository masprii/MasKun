package com.maskun.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import kotlinx.coroutines.launch

private val Bg = Color(0xFF10101A)
private val Surface = Color(0xFF1B1B2A)
private val Accent = mutableStateOf(Color(0xFF9B7BFF))
private val Purple: Color get() = Accent.value
private val Muted = Color(0xFFAAA8BD)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MasKunApp() }
    }
}

private enum class Page(val label: String, val icon: ImageVector) {
    HOME("Beranda", Icons.Default.Home),
    ACCOUNTS("Akun", Icons.Default.Person),
    GROUPS("Grup", Icons.Default.Groups),
    ATUR("Atur", Icons.Default.Settings)
}

@Composable
private fun MasKunApp() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var vpsTestMessage by remember { mutableStateOf("") }
    var vpsTesting by remember { mutableStateOf(false) }
    var vpsUsageActive by remember { mutableStateOf(false) }
    var vpsRemainingSeconds by remember { mutableStateOf<Long?>(null) }
    var vpsUsageBusy by remember { mutableStateOf(false) }
    val accountStore = remember(context) { AccountStore(context) }
    val settingsStore = remember(context) { AppSettingsStore(context) }
    val browserProfileStore = remember(context) { BrowserProfileStore(context) }
    val groupStore = remember(context) { GroupStore(context) }
    val skillStore = remember(context) { SkillStore(context) }
    var accounts by remember { mutableStateOf(accountStore.load()) }
    var groups by remember { mutableStateOf(groupStore.load()) }
    var skills by remember { mutableStateOf(skillStore.load()) }
    var page by remember { mutableStateOf(Page.HOME) }
    var showSkillManager by remember { mutableStateOf(false) }
    var showWorkHistory by remember { mutableStateOf(false) }
    var settings by remember { mutableStateOf(settingsStore.load()) }
    var mode by remember { mutableStateOf(settings.mode) }
    var showVpsForm by remember { mutableStateOf(false) }
    var vpsName by remember { mutableStateOf(settings.vpsName) }
    var vpsHost by remember { mutableStateOf(settings.vpsHost) }
    var backendUrl by remember { mutableStateOf(settings.backendUrl) }
    var backendPort by remember { mutableStateOf(settings.backendPort) }
    var apiToken by remember { mutableStateOf(settings.apiToken) }

    fun updateMode(value: String) {
        mode = value
        settings = settings.copy(mode = value)
        settingsStore.save(settings)
    }
    fun updateTheme(value: String) {
        settings = settings.copy(theme = value)
        Accent.value = when (value) {
            "Biru" -> Color(0xFF64B5F6)
            "Hijau" -> Color(0xFF69C99A)
            else -> Color(0xFF9B7BFF)
        }
        settingsStore.save(settings)
    }
    SideEffect {
        Accent.value = when (settings.theme) {
            "Biru" -> Color(0xFF64B5F6)
            "Hijau" -> Color(0xFF69C99A)
            else -> Color(0xFF9B7BFF)
        }
    }

    MaterialTheme(colorScheme = darkColorScheme(
        background = Bg, surface = Surface, primary = Purple,
        onBackground = Color.White, onSurface = Color.White
    )) {
        Scaffold(containerColor = Bg, bottomBar = {
            NavigationBar(containerColor = Surface, contentColor = Muted) {
                Page.entries.forEach { item ->
                    NavigationBarItem(
                        selected = page == item,
                        onClick = { page = item },
                        icon = { Icon(item.icon, contentDescription = item.label) },
                        label = { Text(item.label, fontSize = 10.sp) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = Purple, selectedTextColor = Purple,
                            indicatorColor = Purple.copy(alpha = .15f),
                            unselectedIconColor = Muted, unselectedTextColor = Muted
                        )
                    )
                }
            }
        }) { padding ->
            Column(Modifier.fillMaxSize().padding(padding)) {
                if (showVpsForm) {
                    VpsForm(
                        name = vpsName, onName = { vpsName = it },
                        host = vpsHost, onHost = { vpsHost = it },
                        url = backendUrl, onUrl = { backendUrl = it },
                        port = backendPort, onPort = { backendPort = it },
                        token = apiToken, onToken = { apiToken = it },
                        testMessage = vpsTestMessage, testing = vpsTesting,
                        usageActive = vpsUsageActive, remainingSeconds = vpsRemainingSeconds, usageBusy = vpsUsageBusy,
                        onStartUsage = {
                            scope.launch {
                                vpsUsageBusy = true
                                val result = VpsBackendClient.startUsage(backendUrl, apiToken)
                                vpsTestMessage = result.message
                                if (result.success) { vpsUsageActive = result.active; vpsRemainingSeconds = result.remainingSeconds }
                                vpsUsageBusy = false
                            }
                        },
                        onStopUsage = {
                            scope.launch {
                                vpsUsageBusy = true
                                val result = VpsBackendClient.stopUsage(backendUrl, apiToken)
                                vpsTestMessage = result.message
                                if (result.success) { vpsUsageActive = result.active; vpsRemainingSeconds = result.remainingSeconds }
                                vpsUsageBusy = false
                            }
                        },
                        onTest = {
                            scope.launch {
                                vpsTesting = true
                                val result = VpsBackendClient.check(backendUrl, apiToken)
                                vpsTestMessage = if (result.connected) "Berhasil: ${result.message} Versi ${result.version}. Worker browser: ${result.browserWorker}. Sisa kuota: ${result.remainingSeconds ?: 0} detik." else result.message
                                vpsUsageActive = result.usageActive
                                vpsRemainingSeconds = result.remainingSeconds
                                vpsTesting = false
                            }
                        },
                        onBack = { showVpsForm = false },
                        onSave = {
                            settings = AppSettings("VPS", vpsName.trim(), vpsHost.trim(), backendUrl.trim(),
                                backendPort.trim(), apiToken)
                            settingsStore.save(settings)
                            mode = "VPS"
                            showVpsForm = false
                            scope.launch {
                                accounts.filter { AiApiClient.supportsApi(it) && it.apiKey.isNotBlank() }.forEach { account ->
                                    val synced = VpsBackendClient.syncAccountCredential(settings.backendUrl, settings.apiToken, account)
                                    if (!synced.success) android.widget.Toast.makeText(context, synced.message, android.widget.Toast.LENGTH_LONG).show()
                                }
                            }
                        }
                    )
                } else when (page) {
                    Page.HOME -> if (showWorkHistory) {
                        WorkHistoryScreen(groups, accounts, onBack = { showWorkHistory = false })
                    } else HomeScreen(
                        mode = mode,
                        groups = groups,
                        onOpenHistory = { showWorkHistory = true },
                        accounts = accounts,
                        onMode = { updateMode(it) },
                        onVps = { showVpsForm = true },
                        onOpenAccount = { account ->
                            val opened = browserProfileStore.open(context, account)
                            if (!opened) android.widget.Toast.makeText(context, "Maksimal 8 profil browser terpisah. Hapus profil akun yang tidak digunakan.", android.widget.Toast.LENGTH_LONG).show()
                        },
                        onGoToAccounts = { page = Page.ACCOUNTS }
                    )
                    Page.ACCOUNTS -> AccountsScreen(accountStore, accounts = accounts, onAccountsChange = { nextAccounts ->
                        accounts = nextAccounts
                        if (mode == "VPS" && settings.backendUrl.isNotBlank() && settings.apiToken.isNotBlank()) {
                            scope.launch {
                                nextAccounts.filter { AiApiClient.supportsApi(it) && it.apiKey.isNotBlank() }.forEach { account ->
                                    val synced = VpsBackendClient.syncAccountCredential(settings.backendUrl, settings.apiToken, account)
                                    if (!synced.success) android.widget.Toast.makeText(context, synced.message, android.widget.Toast.LENGTH_LONG).show()
                                }
                            }
                        }
                    }, onOpenBrowser = { account ->
                        val opened = browserProfileStore.open(context, account)
                        if (!opened) android.widget.Toast.makeText(context, "Maksimal 8 profil browser terpisah. Hapus profil akun yang tidak digunakan.", android.widget.Toast.LENGTH_LONG).show()
                    }, onResetBrowser = { accountId ->
                        browserProfileStore.markForLogout(accountId)
                        android.widget.Toast.makeText(context, "Sesi browser akan dihapus saat akun dibuka kembali.", android.widget.Toast.LENGTH_LONG).show()
                    }, onDeleteAccount = { accountId ->
                        browserProfileStore.release(accountId)
                        if (mode == "VPS" && settings.backendUrl.isNotBlank() && settings.apiToken.isNotBlank()) {
                            scope.launch { VpsBackendClient.deleteAccountCredential(settings.backendUrl, settings.apiToken, accountId) }
                        }
                    })
                    Page.GROUPS -> GroupsScreen(
                        groupStore, accounts, groups, skills,
                        onGroupsChange = { groups = it },
                        mode = mode,
                        backendUrl = settings.backendUrl,
                        apiToken = settings.apiToken,
                        onOpenBrowser = { account ->
                            val opened = browserProfileStore.open(context, account)
                            if (!opened) android.widget.Toast.makeText(
                                context,
                                "Maksimal 8 profil browser terpisah. Hapus profil akun yang tidak digunakan.",
                                android.widget.Toast.LENGTH_LONG
                            ).show()
                        }
                    )
                    Page.ATUR -> if (showSkillManager) {
                        Column(Modifier.fillMaxSize()) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(onClick = { showSkillManager = false }) { Icon(Icons.Default.ArrowBack, null, tint = Color.White) }
                                Text("Kembali ke Atur", color = Color.White)
                            }
                            SkillsScreen(skillStore, skills, onSkillsChange = { skills = it })
                        }
                    } else SettingsScreen(
                        mode = mode, settings = settings,
                        proxySupported = runCatching { WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE) }.getOrDefault(false),
                        webViewVersion = runCatching { WebViewCompat.getCurrentWebViewPackage(context)?.versionName ?: "Tidak terdeteksi" }.getOrDefault("Tidak dapat dibaca"),
                        onMode = { updateMode(it) }, onVps = { showVpsForm = true },
                        onAccounts = { page = Page.ACCOUNTS }, onTheme = { updateTheme(it) },
                        onSkills = { showSkillManager = true }
                    )
                }
            }
        }
    }
}

@Composable
private fun Header(title: String, subtitle: String) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 18.dp)) {
        Text(title, fontSize = 25.sp, fontWeight = FontWeight.Bold, color = Color.White)
        Text(subtitle, color = Muted, fontSize = 13.sp)
    }
}

@Composable
private fun HomeScreen(
    mode: String,
    accounts: List<AiAccount>,
    groups: List<WorkGroup>,
    onOpenHistory: () -> Unit,
    onMode: (String) -> Unit,
    onVps: () -> Unit,
    onOpenAccount: (AiAccount) -> Unit,
    onGoToAccounts: () -> Unit
) {
    LazyColumn(Modifier.fillMaxSize()) {
        item { Header("MasKun", "AI Multi-Account Workspace") }
        item {
            Column(Modifier.padding(horizontal = 16.dp)) {
                Text("Mode Operasi", color = Color.White, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ModeCard("Tanpa VPS", "Proses lokal di perangkat", mode == "Lokal", Modifier.weight(1f)) { onMode("Lokal") }
                    ModeCard("Dengan VPS", "Mode backend jarak jauh", mode == "VPS", Modifier.weight(1f)) { onMode("VPS") }
                }
                if (mode == "VPS") {
                    Spacer(Modifier.height(8.dp))
                    TextButton(onClick = onVps) { Text("Atur konfigurasi VPS", color = Purple) }
                }
                Spacer(Modifier.height(22.dp))
                Text("Ringkasan", color = Color.White, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatCard("Akun AI", accounts.size.toString(), Modifier.weight(1f))
                    StatCard("Muse", accounts.count { it.provider == "Muse" }.toString(), Modifier.weight(1f))
                    StatCard("Claude", accounts.count { it.provider == "Claude" }.toString(), Modifier.weight(1f))
                }
                Spacer(Modifier.height(22.dp))
                val allTasks = groups.flatMap { group -> group.tasks.map { task -> group to task } }
                val completedTasks = allTasks.count { it.second.status == "Selesai" }
                val runningTasks = allTasks.count { it.second.status == "Berjalan" }
                val failedTasks = allTasks.count { it.second.status == "Gagal" }
                Text("Aktivitas pekerjaan", color = Color.White, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatCard("Total tugas", allTasks.size.toString(), Modifier.weight(1f))
                    StatCard("Selesai", completedTasks.toString(), Modifier.weight(1f))
                    StatCard("Berjalan", runningTasks.toString(), Modifier.weight(1f))
                }
                if (failedTasks > 0) Text("$failedTasks tugas gagal perlu diperiksa", color = Color(0xFFFFB36B), fontSize = 11.sp)
                TextButton(onClick = onOpenHistory, modifier = Modifier.align(Alignment.End)) {
                    Text("Lihat riwayat pekerjaan", color = Purple)
                    Icon(Icons.Default.ChevronRight, null, tint = Purple)
                }
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Akun AI Saya", color = Color.White, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    TextButton(onClick = onGoToAccounts) { Text("Kelola akun", color = Purple) }
                }
                Spacer(Modifier.height(4.dp))
                if (accounts.isEmpty()) {
                    Card(
                        modifier = Modifier.fillMaxWidth().clickable { onGoToAccounts() },
                        colors = CardDefaults.cardColors(containerColor = Surface),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.AddCircleOutline, null, tint = Purple, modifier = Modifier.size(30.dp))
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text("Belum ada akun AI", color = Color.White, fontWeight = FontWeight.SemiBold)
                                Text("Ketuk di sini untuk menambahkan akun pertama.", color = Muted, fontSize = 12.sp)
                            }
                            Icon(Icons.Default.ChevronRight, null, tint = Muted)
                        }
                    }
                } else {
                    accounts.forEach { account ->
                        Card(
                            modifier = Modifier.fillMaxWidth().padding(bottom = 9.dp)
                                .clickable { onOpenAccount(account) },
                            colors = CardDefaults.cardColors(containerColor = Surface),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    if (account.provider == "Muse") Icons.Default.AutoAwesome else Icons.Default.Psychology,
                                    null, tint = Purple, modifier = Modifier.size(28.dp)
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(account.label, color = Color.White, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        "${account.provider} • ${if (account.enabled) "Aktif" else "Dinonaktifkan"}",
                                        color = if (account.enabled) Muted else Color(0xFFFFB36B),
                                        fontSize = 11.sp
                                    )
                                }
                                Text("Buka", color = Purple, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                Spacer(Modifier.width(4.dp))
                                Icon(Icons.Default.ChevronRight, null, tint = Muted)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(20.dp))
                Text("Catatan", color = Muted, fontSize = 12.sp)
                Text("Ketuk salah satu akun untuk membuka browser dengan profil terpisah milik akun tersebut.", color = Muted, fontSize = 12.sp)
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun ModeCard(title: String, desc: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Card(modifier.clickable { onClick() }, colors = CardDefaults.cardColors(containerColor = if (selected) Purple.copy(alpha = .18f) else Surface), shape = RoundedCornerShape(18.dp), border = if (selected) androidx.compose.foundation.BorderStroke(1.dp, Purple) else null) {
        Column(Modifier.padding(14.dp)) {
            Icon(if (title == "Tanpa VPS") Icons.Default.PhoneAndroid else Icons.Default.Cloud, null, tint = Purple)
            Spacer(Modifier.height(8.dp))
            Text(title, color = Color.White, fontWeight = FontWeight.Bold)
            Text(desc, color = Muted, fontSize = 11.sp)
            Text(if (selected) "Aktif" else "Pilih mode", color = Purple, fontSize = 11.sp)
        }
    }
}

@Composable
private fun StatCard(title: String, value: String, modifier: Modifier = Modifier) {
    Card(modifier, colors = CardDefaults.cardColors(containerColor = Surface), shape = RoundedCornerShape(16.dp)) {
        Column(Modifier.padding(14.dp)) {
            Text(value, color = Purple, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            Text(title, color = Muted, fontSize = 11.sp)
        }
    }
}

@Composable
private fun ProviderCard(name: String, status: String, icon: ImageVector) {
    Card(Modifier.fillMaxWidth().padding(bottom = 9.dp), colors = CardDefaults.cardColors(containerColor = Surface), shape = RoundedCornerShape(16.dp)) {
        Row(Modifier.padding(15.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = Purple, modifier = Modifier.size(28.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(name, color = Color.White, fontWeight = FontWeight.SemiBold)
                Text(status, color = Muted, fontSize = 11.sp)
            }
            Icon(Icons.Default.ChevronRight, null, tint = Muted)
        }
    }
}

@Composable
private fun PlaceholderScreen(title: String, description: String, icon: ImageVector) {
    Column(Modifier.fillMaxSize().padding(20.dp)) {
        Header(title, "MasKun Workspace")
        Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Surface), shape = RoundedCornerShape(20.dp)) {
            Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(icon, null, tint = Purple, modifier = Modifier.size(42.dp))
                Spacer(Modifier.height(12.dp))
                Text(title, color = Color.White, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Text(description, color = Muted, fontSize = 13.sp)
                Spacer(Modifier.height(14.dp))
                Text("Akan dibangun pada tahap berikutnya", color = Purple, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun ProfileScreen(mode: String, settings: AppSettings, onMode: (String) -> Unit, onVps: () -> Unit) {
    val context = LocalContext.current
    val proxySupported = remember {
        runCatching { WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE) }.getOrDefault(false)
    }
    val webViewVersion = remember {
        runCatching { WebViewCompat.getCurrentWebViewPackage(context)?.versionName ?: "Tidak terdeteksi" }
            .getOrDefault("Tidak dapat dibaca")
    }

    Column(Modifier.fillMaxSize()) {
        Header("Saya", "Pengaturan aplikasi MasKun")
        Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp), colors = CardDefaults.cardColors(containerColor = Surface), shape = RoundedCornerShape(18.dp)) {
            Column(Modifier.padding(16.dp)) {
                Text("Mode aktif: $mode", color = Color.White, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(10.dp))
                OutlinedButton(onClick = { onMode("Lokal") }, modifier = Modifier.fillMaxWidth()) { Text("Gunakan mode lokal") }
                OutlinedButton(onClick = onVps, modifier = Modifier.fillMaxWidth()) { Text("Pengaturan VPS") }
                if (settings.vpsName.isNotBlank() || settings.backendUrl.isNotBlank() || settings.vpsHost.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text("Konfigurasi tersimpan: ${settings.vpsName.ifBlank { settings.vpsHost }}", color = Muted, fontSize = 12.sp)
                    Text("Status: belum diuji / belum terhubung ke backend", color = Color(0xFFFFB36B), fontSize = 11.sp)
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp), colors = CardDefaults.cardColors(containerColor = Surface), shape = RoundedCornerShape(18.dp)) {
            Column(Modifier.padding(16.dp)) {
                Text("Kompatibilitas Proxy", color = Color.White, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                Text("Android System WebView", color = Muted, fontSize = 12.sp)
                Text(webViewVersion, color = Color.White, fontSize = 14.sp)
                Spacer(Modifier.height(10.dp))
                Text("Dukungan PROXY_OVERRIDE", color = Muted, fontSize = 12.sp)
                Text(
                    if (proxySupported) "Tersedia" else "Tidak Support",
                    color = if (proxySupported) Color(0xFF78D6A0) else Color(0xFFFFB36B),
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "Pemeriksaan ini hanya memastikan API proxy WebView tersedia. Dukungan jenis proxy dan autentikasi akan diuji terpisah.",
                    color = Muted, fontSize = 11.sp
                )
            }
        }
    }
}

@Composable
private fun VpsForm(name: String, onName: (String) -> Unit, host: String, onHost: (String) -> Unit,
                    url: String, onUrl: (String) -> Unit, port: String, onPort: (String) -> Unit,
                    token: String, onToken: (String) -> Unit,
                    testMessage: String, testing: Boolean,
                    usageActive: Boolean, remainingSeconds: Long?, usageBusy: Boolean,
                    onStartUsage: () -> Unit, onStopUsage: () -> Unit,
                    onTest: () -> Unit, onBack: () -> Unit, onSave: () -> Unit) {
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 18.dp)) {
        item {
            Row(Modifier.fillMaxWidth().padding(vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, null, tint = Color.White) }
                Text("Konfigurasi VPS", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            }
            Text("Detail Server", color = Purple, fontWeight = FontWeight.SemiBold)
            FormField("Nama server", name, onName)
            FormField("IP address / Hostname", host, onHost)
            FormField("Backend URL (HTTPS)", url, onUrl)
            FormField("Backend port", port, onPort, KeyboardType.Number)
            FormField("API access token MasKun", token, onToken, secret = true)
            Spacer(Modifier.height(12.dp))
            Text("Gunakan URL HTTPS publik dari Instabox dan token API MasKun. Token disimpan terenkripsi di Android Keystore.", color = Muted, fontSize = 12.sp)
            Spacer(Modifier.height(18.dp))
            OutlinedButton(onClick = onTest, modifier = Modifier.fillMaxWidth(), enabled = !testing && url.isNotBlank() && token.isNotBlank()) {
                Text(if (testing) "Memeriksa koneksi..." else "Uji koneksi VPS")
            }
            if (testMessage.isNotBlank()) Text(testMessage, color = if (testMessage.startsWith("Berhasil:") || testMessage.startsWith("Sesi VPS")) Color(0xFF78D6A0) else Color(0xFFFFB36B), fontSize = 12.sp)
            if (remainingSeconds != null) {
                val hours = remainingSeconds / 3600
                val minutes = (remainingSeconds % 3600) / 60
                Text("Kuota MasKun hari ini: ${hours} jam ${minutes} menit", color = Color(0xFF78D6A0), fontSize = 12.sp)
            }
            OutlinedButton(
                onClick = if (usageActive) onStopUsage else onStartUsage,
                modifier = Modifier.fillMaxWidth(),
                enabled = !usageBusy && url.isNotBlank() && token.isNotBlank()
            ) {
                Text(if (usageBusy) "Memproses..." else if (usageActive) "Hentikan sesi VPS" else "Mulai sesi VPS (hitung kuota)")
            }
            Text("Penghitung ini mencatat sesi MasKun, bukan menyalakan atau mematikan mesin Instabox.", color = Muted, fontSize = 10.sp)
            Spacer(Modifier.height(10.dp))
            Button(onClick = onSave, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = Purple), enabled = name.isNotBlank() && url.isNotBlank()) {
                Text("Simpan konfigurasi")
            }
            Spacer(Modifier.height(30.dp))
        }
    }
}

@Composable
private fun FormField(label: String, value: String, onValue: (String) -> Unit, keyboard: KeyboardType = KeyboardType.Text, secret: Boolean = false) {
    Column(Modifier.fillMaxWidth().padding(top = 12.dp)) {
        Text(label, color = Muted, fontSize = 12.sp)
        OutlinedTextField(value = value, onValueChange = onValue, modifier = Modifier.fillMaxWidth(), singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = keyboard),
            visualTransformation = if (secret) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Purple, unfocusedBorderColor = Color(0xFF45445A), focusedTextColor = Color.White, unfocusedTextColor = Color.White))
    }
}

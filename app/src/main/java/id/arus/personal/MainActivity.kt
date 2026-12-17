package id.arus.personal

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.ClipData
import android.content.ClipboardManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.input.KeyboardType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

class MainActivity : ComponentActivity() {
    private lateinit var ledger: Ledger
    private var reload by mutableIntStateOf(0)
    private val receiver = object : BroadcastReceiver() { override fun onReceive(context: Context?, intent: Intent?) { reload++ } }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ledger = Ledger(this)
        setContent {
            ArusTheme {
                ArusApp(ledger, reload, onSettings = { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }) { reload++ }
            }
        }
    }
    override fun onStart() {
        super.onStart()
        val filter = IntentFilter(TransactionNotificationService.ACTION_LEDGER_CHANGED)
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(receiver, filter, RECEIVER_NOT_EXPORTED) else @Suppress("DEPRECATION") registerReceiver(receiver, filter)
        reload++
    }
    override fun onStop() { unregisterReceiver(receiver); super.onStop() }
    override fun onResume() { super.onResume(); reload++ }
}

@Composable
private fun ArusApp(ledger: Ledger, reload: Int, onSettings: () -> Unit, refresh: () -> Unit) {
    var tab by remember { mutableIntStateOf(0) }
    var activityFilter by remember { mutableStateOf("Semua") }
    var addOpen by remember { mutableStateOf(false) }
    var verifyAccount by remember { mutableStateOf<Account?>(null) }
    var editEntry by remember { mutableStateOf<Entry?>(null) }
    var importAccount by remember { mutableStateOf<Account?>(null) }
    var preview by remember { mutableStateOf<ImportPreview?>(null) }
    var importing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val accounts = remember(reload) { ledger.accounts() }
    val entries = remember(reload) { ledger.entries() }
    val context = androidx.compose.ui.platform.LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val accountId = importAccount?.id
        if (uri != null && accountId != null) {
            importing = true
            scope.launch {
                preview = withContext(Dispatchers.IO) { StatementImporter.preview(context, uri, accountId, ledger.entries()) }
                importing = false
            }
        }
    }
    BoxWithConstraints {
        val wide = maxWidth >= 600.dp
        Row(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            if (wide) NavigationRail(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                Spacer(Modifier.height(24.dp))
                destinations.forEach { (label, icon, index) -> NavigationRailItem(selected = tab == index, onClick = { tab = index }, icon = { Icon(icon, label) }, label = { Text(label) }) }
            }
            Scaffold(
                modifier = Modifier.weight(1f),
                containerColor = MaterialTheme.colorScheme.background,
                bottomBar = { if (!wide) NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer, tonalElevation = 0.dp) { destinations.forEach { (label, icon, index) -> NavigationBarItem(selected = tab == index, onClick = { tab = index }, icon = { Icon(icon, label) }, label = { Text(label) }, alwaysShowLabel = true) } } },
                floatingActionButton = {
                    if (tab != 3) ExtendedFloatingActionButton(onClick = { addOpen = true }, icon = { Icon(Icons.Default.Add, null) }, text = { Text("Tambah") }, containerColor = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer)
                }
            ) { padding ->
                Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
                    Column(Modifier.fillMaxWidth().widthIn(max = 880.dp)) {
                        when (tab) {
                            0 -> HomeScreen(accounts, entries, onActivity = { activityFilter = "Semua"; tab = 1 }, onAccount = { tab = 2 }, onReview = { activityFilter = "Perlu dicek"; tab = 1 })
                            1 -> ActivityScreen(entries, accounts, activityFilter, { activityFilter = it }, onEntry = { editEntry = it })
                            2 -> AccountsScreen(accounts, entries, onVerify = { verifyAccount = it }, onImport = { importAccount = it; launcher.launch(arrayOf("text/*", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "application/octet-stream")) })
                            else -> SettingsScreen(notificationAccessEnabled(context), ledger, reload, onSettings, refresh)
                        }
                    }
                }
            }
        }
    }
    if (addOpen) EntryDialog(accounts, onDismiss = { addOpen = false }) { newEntries -> newEntries.forEach(ledger::add); addOpen = false; refresh() }
    verifyAccount?.let { account -> VerifyDialog(account, onDismiss = { verifyAccount = null }) { amount -> ledger.verify(account.id, amount); verifyAccount = null; refresh() } }
    editEntry?.let { entry ->
        val partners = entries.filter { it.id != entry.id && it.accountId != entry.accountId && it.direction != entry.direction && it.amountCents == entry.amountCents && it.transferGroup == null && kotlin.math.abs(it.occurredAt - entry.occurredAt) < 48 * 60 * 60 * 1000L }
        EditDialog(entry, accounts, partners, onDismiss = { editEntry = null }, onSave = { ledger.update(it); editEntry = null; refresh() }, onDelete = { ledger.delete(entry.id); editEntry = null; refresh() }, onLink = { partner -> ledger.linkTransfer(entry, partner); editEntry = null; refresh() })
    }
    preview?.let { result -> ImportDialog(result, onDismiss = { preview = null; importAccount = null }) { selected ->
        importing = true; preview = null
        scope.launch {
            withContext(Dispatchers.IO) { selected.forEach(ledger::add) }
            importing = false; importAccount = null; refresh()
        }
    } }
    if (importing) AlertDialog(onDismissRequest = {}, title = { Text("Memproses mutasi") }, text = { Row(verticalAlignment = Alignment.CenterVertically) { CircularProgressIndicator(Modifier.size(24.dp)); Spacer(Modifier.width(14.dp)); Text("Tunggu sebentar…") } }, confirmButton = {})
}

private val destinations = listOf(Triple("Beranda", Icons.Default.Home, 0), Triple("Aktivitas", Icons.Default.ReceiptLong, 1), Triple("Akun", Icons.Default.AccountBalanceWallet, 2), Triple("Pengaturan", Icons.Default.Settings, 3))

@Composable private fun ScreenHeader(title: String, subtitle: String) {
    Column(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 28.dp, bottom = 8.dp)) {
        Text(title, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onBackground)
        Spacer(Modifier.height(5.dp)); Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
@Composable private fun SurfaceCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Card(modifier, shape = MaterialTheme.shapes.large, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) { Column(Modifier.padding(20.dp), content = content) }
}
@Composable private fun SectionTitle(title: String, action: String? = null, onAction: () -> Unit = {}) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Text(title, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onBackground)
        if (action != null) TextButton(onClick = onAction) { Text(action); Icon(Icons.AutoMirrored.Filled.ArrowForward, null, Modifier.size(17.dp)) }
    }
}

@Composable private fun HomeScreen(accounts: List<Account>, entries: List<Entry>, onActivity: () -> Unit, onAccount: () -> Unit, onReview: () -> Unit) {
    val now = System.currentTimeMillis()
    val month = java.text.SimpleDateFormat("yyyy-MM", java.util.Locale.ROOT).format(java.util.Date(now))
    val monthEntries = entries.filter { !it.review && java.text.SimpleDateFormat("yyyy-MM", java.util.Locale.ROOT).format(java.util.Date(it.occurredAt)) == month && it.transferGroup == null }
    val income = monthEntries.filter { it.direction == "in" }.sumOf { it.amountCents }
    val expense = monthEntries.filter { it.direction == "out" }.sumOf { it.amountCents }
    val categoryTotals = monthEntries.filter { it.direction == "out" }.groupBy { it.category }.mapValues { (_, items) -> items.sumOf { it.amountCents } }.entries.sortedByDescending { it.value }
    val total = accounts.sumOf { balance(it, entries) }
    val reviewCount = entries.count { it.review }
    LazyColumn(contentPadding = PaddingValues(bottom = 100.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item { ScreenHeader("Arus", "Ruang tenang buat uang kamu") }
        item {
            Card(Modifier.fillMaxWidth().padding(horizontal = 20.dp), shape = RoundedCornerShape(topStart = 36.dp, topEnd = 36.dp, bottomStart = 36.dp, bottomEnd = 12.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                Column(Modifier.padding(24.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.AccountBalanceWallet, null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp)); Text("Saldo semua akun", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onPrimaryContainer)
                    }
                    Spacer(Modifier.height(20.dp)); Text(rupiah(total), style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
                    Spacer(Modifier.height(18.dp))
                    Surface(color = MaterialTheme.colorScheme.surface.copy(alpha = .8f), shape = CircleShape) {
                        Text("PERKIRAAN · cek saldo resmi secara berkala", modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface)
                    }
                    if (accounts.any { it.verifiedAt == 0L }) { Spacer(Modifier.height(16.dp)); TextButton(onClick = onAccount, contentPadding = PaddingValues(0.dp)) { Text("Atur saldo awal akun"); Icon(Icons.AutoMirrored.Filled.ArrowForward, null) } }
                }
            }
        }
        if (reviewCount > 0) item {
            Card(onClick = onReview, modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp), shape = MaterialTheme.shapes.large, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)) {
                Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Default.Rule, null, tint = MaterialTheme.colorScheme.onTertiaryContainer); Spacer(Modifier.width(12.dp)); Column(Modifier.weight(1f)) { Text("Perlu perhatian", style = MaterialTheme.typography.titleMedium); Text("$reviewCount transaksi menunggu pemeriksaan", style = MaterialTheme.typography.bodySmall) }; Icon(Icons.AutoMirrored.Filled.ArrowForward, null) }
            }
        }
        item { Row(Modifier.padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatCard("Masuk bulan ini", rupiah(income), Icons.Default.SouthWest, true, Modifier.weight(1f))
            StatCard("Keluar bulan ini", rupiah(expense), Icons.Default.NorthEast, false, Modifier.weight(1f))
        } }
        if (categoryTotals.isNotEmpty()) item { Column(Modifier.padding(horizontal = 20.dp)) {
            SectionTitle("Pengeluaran per kategori")
            Spacer(Modifier.height(8.dp))
            SurfaceCard(Modifier.fillMaxWidth()) {
                categoryTotals.take(5).forEachIndexed { index, (category, amount) ->
                    if (index > 0) Spacer(Modifier.height(14.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(category, style = MaterialTheme.typography.bodyMedium)
                        Text(rupiah(amount), style = MaterialTheme.typography.labelLarge)
                    }
                    Spacer(Modifier.height(7.dp))
                    LinearProgressIndicator(progress = { if (expense > 0) amount.toFloat() / expense else 0f }, modifier = Modifier.fillMaxWidth().height(8.dp), color = MaterialTheme.colorScheme.primary, trackColor = MaterialTheme.colorScheme.surfaceVariant)
                }
            }
        } }
        item { Column(Modifier.padding(horizontal = 20.dp)) { SectionTitle("Akun kamu", "Lihat semua", onAccount); Spacer(Modifier.height(8.dp)); SurfaceCard { accounts.forEachIndexed { index, account -> if (index > 0) HorizontalDivider(Modifier.padding(vertical = 10.dp), color = MaterialTheme.colorScheme.outlineVariant); AccountLine(account, balance(account, entries)) } } } }
        item { Column(Modifier.padding(horizontal = 20.dp)) { SectionTitle("Transaksi terbaru", "Lihat semua", onActivity); Spacer(Modifier.height(8.dp)); if (entries.isEmpty()) EmptyState("Belum ada transaksi", "Mulai dengan menambah transaksi atau aktifkan akses notifikasi.") else SurfaceCard { entries.take(4).forEachIndexed { index, entry -> if (index > 0) HorizontalDivider(Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.outlineVariant); EntryLine(entry, accounts) } } } }
    }
}
@Composable private fun StatCard(label: String, value: String, icon: ImageVector, income: Boolean, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Card(modifier, shape = MaterialTheme.shapes.large, colors = CardDefaults.cardColors(containerColor = if (income) scheme.secondaryContainer else scheme.surfaceContainerHigh)) {
        Column(Modifier.padding(18.dp)) {
            Icon(icon, null, tint = if (income) scheme.onSecondaryContainer else scheme.onSurfaceVariant, modifier = Modifier.size(22.dp))
            Spacer(Modifier.height(16.dp)); Text(label, style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
            Spacer(Modifier.height(5.dp)); Text(value, style = MaterialTheme.typography.titleMedium, color = scheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
@Composable private fun AccountLine(account: Account, amount: Long) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(48.dp).background(Color(account.color).copy(alpha = .16f), MaterialTheme.shapes.medium), contentAlignment = Alignment.Center) { Text(account.name.take(1).uppercase(), color = Color(account.color), style = MaterialTheme.typography.titleLarge) }
        Spacer(Modifier.width(12.dp)); Column(Modifier.weight(1f)) { Text(account.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis); Text(if (account.verifiedAt == 0L) "Saldo awal belum diatur" else "Diverifikasi ${displayDate(account.verifiedAt)}", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall) }
        Spacer(Modifier.width(8.dp)); Text(rupiah(amount), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
@Composable private fun EntryLine(entry: Entry, accounts: List<Account>, onClick: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        val isIn = entry.direction == "in"
        val scheme = MaterialTheme.colorScheme
        Box(Modifier.size(48.dp).background(if (isIn) scheme.secondaryContainer else scheme.tertiaryContainer, MaterialTheme.shapes.medium), contentAlignment = Alignment.Center) { Icon(if (isIn) Icons.Default.SouthWest else Icons.Default.NorthEast, null, tint = if (isIn) scheme.onSecondaryContainer else scheme.onTertiaryContainer, modifier = Modifier.size(22.dp)) }
        Spacer(Modifier.width(12.dp)); Column(Modifier.weight(1f)) { Text(entry.description, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis); Text("${accounts.firstOrNull { it.id == entry.accountId }?.name ?: entry.accountId} · ${displayDate(entry.occurredAt)}${if (entry.review) " · Perlu dicek" else ""}", color = if (entry.review) scheme.error else scheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, maxLines = 1) }
        Spacer(Modifier.width(8.dp)); Text("${if (isIn) "+" else "−"}${rupiah(entry.amountCents)}", color = if (isIn) scheme.primary else scheme.onSurface, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
@Composable private fun EmptyText(message: String) { Text(message, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 10.dp)) }
@Composable private fun EmptyState(title: String, detail: String) { SurfaceCard(Modifier.fillMaxWidth()) { Icon(Icons.Default.Inbox, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(30.dp)); Spacer(Modifier.height(10.dp)); Text(title, style = MaterialTheme.typography.titleMedium); Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) } }

@Composable private fun ActivityScreen(entries: List<Entry>, accounts: List<Account>, filter: String, onFilter: (String) -> Unit, onEntry: (Entry) -> Unit) {
    var query by remember { mutableStateOf("") }
    val visible = entries.filter { (filter == "Semua" || (filter == "Perlu dicek" && it.review) || it.accountId == filter) && (query.isBlank() || it.description.contains(query, true) || it.category.contains(query, true)) }
    Column {
        ScreenHeader("Aktivitas", "Semua aliran uang kamu")
        OutlinedTextField(query, { query = it }, label = { Text("Cari transaksi") }, leadingIcon = { Icon(Icons.Default.Search, null) }, singleLine = true, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp))
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            (listOf("Semua", "Perlu dicek") + accounts.map { it.id }).forEach { option ->
                FilterChip(selected = filter == option, onClick = { onFilter(option) }, label = { Text(accounts.firstOrNull { it.id == option }?.name?.substringBefore(" by ") ?: option) })
            }
        }
        LazyColumn(contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 100.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (visible.isEmpty()) item { EmptyState("Belum ada hasil", "Coba kata kunci atau filter akun lain.") }
            items(visible, key = { it.id }) { entry ->
                Column(Modifier.fillMaxWidth()) {
                    EntryLine(entry, accounts) { onEntry(entry) }
                    Text("${entry.category} · ${entry.source} · ${displayTime(entry.occurredAt)}", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(start = 60.dp))
                    HorizontalDivider(Modifier.padding(top = 12.dp), color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
        }
    }
}

@Composable private fun AccountsScreen(accounts: List<Account>, entries: List<Entry>, onVerify: (Account) -> Unit, onImport: (Account) -> Unit) {
    LazyColumn(contentPadding = PaddingValues(bottom = 100.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { ScreenHeader("Akun", "Cocokkan saldo dengan sumber aslinya") }
        items(accounts) { account ->
            SurfaceCard(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
                AccountLine(account, balance(account, entries)); Spacer(Modifier.height(14.dp)); HorizontalDivider(); Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = { onVerify(account) }, modifier = Modifier.weight(1f)) { Text(if (account.verifiedAt == 0L) "Atur saldo" else "Cocokkan saldo", maxLines = 1) }
                    OutlinedButton(onClick = { onImport(account) }, modifier = Modifier.weight(1f)) { Text("Impor mutasi", maxLines = 1) }
                }
            }
        }
        item { Text("Saldo di atas adalah perkiraan setelah tanggal verifikasi terakhir. Impor mutasi untuk menemukan transaksi yang terlewat, lalu cocokkan dengan saldo resmi.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp)) }
    }
}
@Composable private fun SettingsScreen(access: Boolean, ledger: Ledger, reload: Int, onSettings: () -> Unit, refresh: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val sources = remember { context.getSharedPreferences("sources", Context.MODE_PRIVATE) }
    val enabled = remember { mutableStateMapOf<String, Boolean>().apply { accountNames.keys.forEach { put(it, sources.getBoolean(it, true)) } } }
    val trainingPrefs = remember { context.getSharedPreferences("training", Context.MODE_PRIVATE) }
    var trainingEnabled by remember { mutableStateOf(trainingPrefs.getBoolean("enabled", false)) }
    var reportOpen by remember { mutableStateOf(false) }
    var reportText by remember { mutableStateOf("") }
    var confirmClear by remember { mutableStateOf(false) }
    var confirmGoPayCleanup by remember { mutableStateOf(false) }
    var testOpen by remember { mutableStateOf(false) }
    var testText by remember { mutableStateOf("") }
    var testSource by remember { mutableStateOf("blu") }
    val diagnostics = remember { context.getSharedPreferences("diagnostics", Context.MODE_PRIVATE) }
    val sampleCount = remember(reload) { ledger.trainingSamples().size }
    val goPayAutoCounts = remember(reload) { ledger.goPayAutoCounts() }
    LazyColumn(contentPadding = PaddingValues(bottom = 100.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item { ScreenHeader("Pengaturan", "Kendalikan sumber dan data kamu") }
        item { SurfaceCard(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) { Row(verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Default.NotificationsActive, null, tint = MaterialTheme.colorScheme.primary); Spacer(Modifier.width(12.dp)); Column(Modifier.weight(1f)) { Text("Akses notifikasi", style = MaterialTheme.typography.titleMedium); Text(if (access) "Aktif" else "Belum aktif", color = if (access) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) } }; Spacer(Modifier.height(12.dp)); Button(onClick = onSettings, modifier = Modifier.fillMaxWidth()) { Text(if (access) "Buka pengaturan akses" else "Aktifkan akses") } } }
        item { SurfaceCard(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
            Text("Diagnostik notifikasi", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            val connectedAt = diagnostics.getLong("listener_connected_at", 0L)
            Text(if (connectedAt == 0L) "Listener belum pernah tersambung sejak versi ini dipasang." else "Listener terakhir tersambung: ${displayDate(connectedAt)} ${displayTime(connectedAt)}", style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(8.dp))
            accountNames.forEach { (id, name) ->
                val seenAt = diagnostics.getLong("last_${id}_at", 0L)
                val status = if (seenAt == 0L) "Belum terlihat" else "${displayDate(seenAt)} ${displayTime(seenAt)} · ${diagnostics.getString("last_${id}_outcome", "Diterima")}" 
                Text("$name: $status", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 3.dp))
            }
            Spacer(Modifier.height(8.dp))
            Text("Kalau akses aktif tapi blu tetap ‘Belum terlihat’ saat notifikasinya muncul, cek izin akses notifikasi dan apakah sumber blu aktif. Laporan latihan hanya berisi notifikasi yang benar-benar sampai ke Arus.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(12.dp))
            OutlinedButton(onClick = { testOpen = true }, modifier = Modifier.fillMaxWidth()) { Text("Uji teks notifikasi") }
        } }
        item { SurfaceCard(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
            Text("Sumber yang dipantau", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            accountNames.forEach { (id, name) ->
                Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(name, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = enabled[id] == true, onCheckedChange = { value -> enabled[id] = value; sources.edit().putBoolean(id, value).apply() })
                }
            }
            Text("Hanya notifikasi dengan pola transaksi yang dikenali yang dicatat.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        } }
        item { SurfaceCard(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Mode latihan", style = MaterialTheme.typography.titleMedium)
                    Text(if (trainingEnabled) "Aktif · $sampleCount contoh tersimpan" else "Mati · $sampleCount contoh tersimpan", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = trainingEnabled, onCheckedChange = { value -> trainingEnabled = value; trainingPrefs.edit().putBoolean("enabled", value).apply() })
            }
            Spacer(Modifier.height(8.dp))
            Text("Saat aktif, Arus merekam maksimal 100 contoh notifikasi dari sumber di atas, termasuk yang belum dikenali. Pesan keamanan dilewati. Transaksi otomatis dijeda agar saldo tidak berubah selama latihan. Nominal, angka, dan sebagian identitas disamarkan; periksa lagi sebelum berbagi.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(12.dp))
            OutlinedButton(enabled = sampleCount > 0, onClick = { reportText = TrainingCapture.report(ledger.trainingSamples()); reportOpen = true }, modifier = Modifier.fillMaxWidth()) { Text("Lihat laporan latihan") }
        } }
        if (goPayAutoCounts.first + goPayAutoCounts.second > 0) item { SurfaceCard(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
            Text("Bersihkan catatan GoPay lama", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            Text("Versi sebelumnya bisa membaca notifikasi GoPay Merchant sebagai GoPay. Sumber catatan lama tidak menyimpan ID aplikasi, jadi keduanya tidak bisa dipisahkan otomatis. Ada ${goPayAutoCounts.first} transaksi notifikasi dan ${goPayAutoCounts.second} contoh latihan GoPay yang bisa dihapus bersama.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(12.dp))
            OutlinedButton(onClick = { confirmGoPayCleanup = true }, modifier = Modifier.fillMaxWidth()) { Text("Hapus data otomatis GoPay") }
        } }
        item { SurfaceCard(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) { Text("Privasi", style = MaterialTheme.typography.titleMedium); Spacer(Modifier.height(8.dp)); Text("Data disimpan di perangkat ini. Arus tidak meminta kata sandi bank, tidak masuk ke akun keuangan, dan tidak mengirim data ke server.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium) } }
        item { Text("Arus 0.6 · APK pribadi", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, modifier = Modifier.fillMaxWidth().padding(24.dp)) }
    }
    if (testOpen) AlertDialog(onDismissRequest = { testOpen = false }, title = { Text("Uji teks notifikasi") }, text = {
        Column {
            Text("Tempel teks yang sudah disamarkan. Uji ini tidak menambah transaksi atau laporan latihan.", style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(8.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                accountNames.forEach { (id, name) -> FilterChip(selected = testSource == id, onClick = { testSource = id }, label = { Text(name) }) }
            }
            OutlinedTextField(value = testText, onValueChange = { testText = it }, modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp, max = 220.dp), label = { Text("Teks notifikasi") })
            if (testText.isNotBlank()) {
                Spacer(Modifier.height(10.dp))
                val result = NoticeParser.parse(testText, testSource)
                Text(when {
                    result == null -> "Belum dikenali sebagai transaksi bernominal."
                    result.review -> "${rupiah(result.amountCents)} · ${if (result.direction == "in") "Masuk" else "Keluar"} · Perlu dicek"
                    else -> "${rupiah(result.amountCents)} · ${if (result.direction == "in") "Masuk" else "Keluar"}"
                }, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }, confirmButton = { TextButton(onClick = { testOpen = false }) { Text("Tutup") } })
    if (reportOpen) AlertDialog(onDismissRequest = { reportOpen = false }, title = { Text("Laporan latihan") }, text = {
        Column {
            Text("Tinjau dan edit teks sebelum dikirim. Tidak ada pengiriman otomatis.", style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(value = reportText, onValueChange = { reportText = it }, modifier = Modifier.fillMaxWidth().heightIn(min = 220.dp, max = 380.dp), label = { Text("Isi laporan") })
        }
    }, confirmButton = {
        TextButton(onClick = {
            val send = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, reportText) }
            context.startActivity(Intent.createChooser(send, "Bagikan laporan latihan"))
        }) { Text("Bagikan") }
    }, dismissButton = {
        Row {
            TextButton(onClick = { val clipboard = context.getSystemService(ClipboardManager::class.java); clipboard.setPrimaryClip(ClipData.newPlainText("Laporan Arus", reportText)); Toast.makeText(context, "Laporan disalin", Toast.LENGTH_SHORT).show() }) { Text("Salin") }
            TextButton(onClick = { confirmClear = true }, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) { Text("Hapus log") }
            TextButton(onClick = { reportOpen = false }) { Text("Tutup") }
        }
    })
    if (confirmClear) AlertDialog(onDismissRequest = { confirmClear = false }, title = { Text("Hapus semua contoh?") }, text = { Text("Semua rekaman mode latihan akan dihapus dari perangkat. Catatan transaksi dan saldo tetap ada.") }, confirmButton = { Button(onClick = { ledger.clearTrainingSamples(); confirmClear = false; reportOpen = false; refresh() }, colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)) { Text("Hapus") } }, dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Batal") } })
    if (confirmGoPayCleanup) AlertDialog(onDismissRequest = { confirmGoPayCleanup = false }, title = { Text("Hapus data otomatis GoPay?") }, text = { Text("Semua transaksi dari notifikasi GoPay, termasuk yang benar, dan contoh latihan GoPay akan dihapus. Transaksi manual serta impor mutasi tetap ada. Setelahnya cocokkan ulang saldo GoPay dengan aplikasi resmi.") }, confirmButton = { Button(onClick = { ledger.purgeGoPayAutoData(); confirmGoPayCleanup = false; refresh() }, colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)) { Text("Hapus data") } }, dismissButton = { TextButton(onClick = { confirmGoPayCleanup = false }) { Text("Batal") } })
}

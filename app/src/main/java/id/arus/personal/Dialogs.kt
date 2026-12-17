package id.arus.personal

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.util.UUID

@Composable private fun MoneyField(value: String, onChange: (String) -> Unit, label: String = "Nominal (Rp)") {
    OutlinedTextField(value = value, onValueChange = { onChange(it.filter(Char::isDigit)) }, label = { Text(label) }, prefix = { Text("Rp ") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.fillMaxWidth())
}
@Composable private fun AccountPicker(accounts: List<Account>, selected: String, onSelected: (String) -> Unit, label: String) {
    var expanded by remember { mutableStateOf(false) }
    Column { Text(label, style = MaterialTheme.typography.labelMedium); Spacer(Modifier.height(4.dp)); OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) { Text(accounts.firstOrNull { it.id == selected }?.name ?: "Pilih akun") }; DropdownMenu(expanded, onDismissRequest = { expanded = false }) { accounts.forEach { account -> DropdownMenuItem(text = { Text(account.name) }, onClick = { onSelected(account.id); expanded = false }) } } }
}

@Composable fun EntryDialog(accounts: List<Account>, onDismiss: () -> Unit, onSave: (List<Entry>) -> Unit) {
    var type by remember { mutableStateOf("out") }; var account by remember { mutableStateOf(accounts.first().id) }; var destination by remember { mutableStateOf(accounts.getOrElse(1) { accounts.first() }.id) }
    var amount by remember { mutableStateOf("") }; var description by remember { mutableStateOf("") }
    val cents = amount.toLongOrNull()?.times(100)
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Tambah transaksi") }, text = {
        Column(Modifier.heightIn(max = 430.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                listOf("out" to "Keluar", "in" to "Masuk", "transfer" to "Transfer").forEachIndexed { i, (key, label) -> SegmentedButton(selected = type == key, onClick = { type = key }, shape = SegmentedButtonDefaults.itemShape(i, 3)) { Text(label, style = MaterialTheme.typography.labelSmall) } }
            }
            AccountPicker(accounts, account, { account = it }, if (type == "transfer") "Dari akun" else "Akun")
            if (type == "transfer") AccountPicker(accounts, destination, { destination = it }, "Ke akun")
            MoneyField(amount, { amount = it })
            OutlinedTextField(description, { description = it }, label = { Text("Keterangan") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        }
    }, confirmButton = {
        Button(enabled = cents != null && cents > 0 && description.isNotBlank() && (type != "transfer" || account != destination), onClick = {
            val now = System.currentTimeMillis(); val group = if (type == "transfer") UUID.randomUUID().toString() else null
            val base = Entry(accountId = account, amountCents = cents!!, direction = if (type == "in") "in" else "out", description = description.trim(), category = if (type == "transfer") "Transfer" else categoryFor(description), occurredAt = now, source = "Manual", sourceKey = UUID.randomUUID().toString(), transferGroup = group)
            onSave(if (type == "transfer") listOf(base, base.copy(accountId = destination, direction = "in", sourceKey = UUID.randomUUID().toString())) else listOf(base))
        }) { Text("Simpan") }
    }, dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } })
}

@Composable fun VerifyDialog(account: Account, onDismiss: () -> Unit, onSave: (Long) -> Unit) {
    var amount by remember(account.id) { mutableStateOf("") }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Cocokkan saldo") }, text = { Column { Text("Masukkan saldo resmi ${account.name} saat ini. Ini menjadi titik awal baru perhitungan saldo."); Spacer(Modifier.height(14.dp)); MoneyField(amount, { amount = it }, "Saldo resmi (Rp)") } }, confirmButton = { Button(enabled = amount.toLongOrNull() != null, onClick = { onSave(amount.toLong() * 100) }) { Text("Verifikasi") } }, dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } })
}

@Composable fun EditDialog(entry: Entry, accounts: List<Account>, partners: List<Entry>, onDismiss: () -> Unit, onSave: (Entry) -> Unit, onDelete: () -> Unit, onLink: (Entry) -> Unit) {
    var account by remember(entry.id) { mutableStateOf(entry.accountId) }; var amount by remember(entry.id) { mutableStateOf((entry.amountCents / 100).toString()) }; var description by remember(entry.id) { mutableStateOf(entry.description) }; var direction by remember(entry.id) { mutableStateOf(entry.direction) }; var category by remember(entry.id) { mutableStateOf(entry.category) }
    val categories = listOf("Makan & minum", "Transportasi", "Tagihan", "Belanja", "Transfer", "Gaji", "Lainnya")
    var categoryOpen by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var partnerMenu by remember { mutableStateOf(false) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(if (entry.review) "Periksa transaksi" else "Edit transaksi") }, text = {
        Column(Modifier.heightIn(max = 430.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            if (entry.transferGroup == null) AccountPicker(accounts, account, { account = it }, "Akun")
            else Text("Akun: ${accounts.firstOrNull { it.id == account }?.name ?: account}", style = MaterialTheme.typography.bodyMedium)
            MoneyField(amount, { amount = it })
            OutlinedTextField(description, { description = it }, label = { Text("Keterangan") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            if (entry.transferGroup == null) Row { RadioButton(selected = direction == "out", onClick = { direction = "out" }); Text("Keluar", modifier = Modifier.padding(top = 12.dp)); Spacer(Modifier.width(10.dp)); RadioButton(selected = direction == "in", onClick = { direction = "in" }); Text("Masuk", modifier = Modifier.padding(top = 12.dp)) }
            else Text("Transfer antar akun · nominal pasangan ikut diperbarui", style = MaterialTheme.typography.bodySmall)
            if (entry.transferGroup == null) {
                OutlinedButton(onClick = { categoryOpen = true }, modifier = Modifier.fillMaxWidth()) { Text("Kategori: $category") }
                DropdownMenu(categoryOpen, onDismissRequest = { categoryOpen = false }) { categories.forEach { item -> DropdownMenuItem(text = { Text(item) }, onClick = { category = item; categoryOpen = false }) } }
            }
            Text("Sumber: ${entry.source} · ${displayDate(entry.occurredAt)} ${displayTime(entry.occurredAt)}", style = MaterialTheme.typography.bodySmall)
            if (entry.transferGroup == null && partners.isNotEmpty()) {
                OutlinedButton(onClick = { partnerMenu = true }, modifier = Modifier.fillMaxWidth()) { Text("Pasangkan sebagai transfer") }
                DropdownMenu(partnerMenu, onDismissRequest = { partnerMenu = false }) {
                    partners.forEach { partner -> DropdownMenuItem(text = { Text("${accounts.firstOrNull { it.id == partner.accountId }?.name ?: partner.accountId} · ${displayDate(partner.occurredAt)}") }, onClick = { partnerMenu = false; onLink(partner) }) }
                }
            }
        }
    }, confirmButton = { Button(enabled = amount.toLongOrNull()?.let { it > 0 } == true && description.isNotBlank(), onClick = { onSave(entry.copy(accountId = account, amountCents = amount.toLong() * 100, description = description.trim(), direction = direction, category = category, review = false)) }) { Text("Simpan") } }, dismissButton = { Row { TextButton(onClick = { confirmDelete = true }, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) { Text("Hapus") }; TextButton(onClick = onDismiss) { Text("Batal") } } })
    if (confirmDelete) AlertDialog(onDismissRequest = { confirmDelete = false }, title = { Text(if (entry.transferGroup == null) "Hapus transaksi?" else "Hapus transfer?") }, text = { Text(if (entry.transferGroup == null) "Transaksi ini akan dihapus dari catatan dan saldo perkiraan akan diperbarui." else "Kedua sisi transfer akan dihapus dan saldo kedua akun akan diperbarui.") }, confirmButton = { Button(onClick = onDelete, colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)) { Text("Hapus") } }, dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Batal") } })
}

@Composable fun ImportDialog(preview: ImportPreview, onDismiss: () -> Unit, onImport: (List<Entry>) -> Unit) {
    val selected = remember(preview) { mutableStateListOf<Boolean>().apply { addAll(preview.candidates.map { !it.duplicate }) } }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Pratinjau mutasi") }, text = {
        Column {
            if (preview.error != null) Text(preview.error, color = MaterialTheme.colorScheme.error)
            else {
                Text("${preview.candidates.size} transaksi terbaca · ${preview.candidates.count { it.duplicate }} kemungkinan duplikat · ${preview.skipped} baris dilewati", style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(10.dp))
                LazyColumn(Modifier.heightIn(max = 320.dp)) {
                    itemsIndexed(preview.candidates) { index, candidate ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            Checkbox(selected[index], onCheckedChange = { selected[index] = it })
                            Column(Modifier.weight(1f)) {
                                Text(candidate.entry.description, maxLines = 1, style = MaterialTheme.typography.bodySmall)
                                Text("${displayDate(candidate.entry.occurredAt)} · ${if (candidate.entry.direction == "in") "+" else "−"}${rupiah(candidate.entry.amountCents)}${if (candidate.duplicate) " · kemungkinan dobel" else ""}", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
                Text("Periksa pilihan sebelum mengimpor. Transaksi lama yang sama tidak dipilih otomatis.", style = MaterialTheme.typography.labelSmall)
            }
        }
    }, confirmButton = { Button(enabled = preview.error == null && selected.any { it }, onClick = { onImport(preview.candidates.filterIndexed { index, _ -> selected[index] }.map { it.entry }) }) { Text("Impor ${selected.count { it }}") } }, dismissButton = { TextButton(onClick = onDismiss) { Text("Tutup") } })
}

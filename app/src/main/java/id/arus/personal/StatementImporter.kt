package id.arus.personal

import android.content.Context
import android.net.Uri
import org.w3c.dom.Element
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.Locale
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory

data class ImportCandidate(val entry: Entry, val duplicate: Boolean)
data class ImportPreview(val candidates: List<ImportCandidate>, val skipped: Int, val error: String? = null)

object StatementImporter {
    fun preview(context: Context, uri: Uri, accountId: String, existing: List<Entry>): ImportPreview {
        return try {
        val name = context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else ""
        }.orEmpty()
        val bytes = context.contentResolver.openInputStream(uri)?.use { stream ->
            val out = ByteArrayOutputStream(); val chunk = ByteArray(8192)
            while (out.size() <= 20 * 1024 * 1024) {
                val count = stream.read(chunk)
                if (count < 0) break
                out.write(chunk, 0, count)
            }
            out.toByteArray()
        } ?: return ImportPreview(emptyList(), 0, "File tidak bisa dibaca")
        if (bytes.size > 20 * 1024 * 1024) return ImportPreview(emptyList(), 0, "File terlalu besar (maksimum 20 MB)")
        previewBytes(name, bytes, accountId, existing)
        } catch (e: Exception) { ImportPreview(emptyList(), 0, "Gagal membaca file: ${e.message ?: "format tidak didukung"}") }
    }

    fun previewBytes(name: String, bytes: ByteArray, accountId: String, existing: List<Entry>): ImportPreview {
      return try {
        val rows = if (name.lowercase(Locale.ROOT).endsWith(".xlsx") || bytes.take(2) == listOf(0x50.toByte(), 0x4b.toByte())) xlsxRows(bytes) else csvRows(bytes)
        if (rows.isEmpty()) return ImportPreview(emptyList(), 0, "File kosong")
        val headerRow = rows.indexOfFirst { row -> row.any { normalize(it) in dateHeaders } && row.any { normalize(it) in amountHeaders + debitHeaders + creditHeaders } }
        if (headerRow < 0) return ImportPreview(emptyList(), rows.size, "Kolom tanggal dan nominal tidak ditemukan. Perlu contoh file untuk menambah format ini.")
        val headers = rows[headerRow].map(::normalize)
        fun idx(keys: Set<String>) = headers.indexOfFirst { it in keys }
        val dateI = idx(dateHeaders); val amountI = idx(amountHeaders); val debitI = idx(debitHeaders); val creditI = idx(creditHeaders)
        val descI = idx(descriptionHeaders); val typeI = idx(typeHeaders)
        var skipped = 0
        val seen = existing.toMutableList()
        val candidates = rows.drop(headerRow + 1).mapIndexedNotNull { rowIndex, row ->
            fun field(i: Int) = if (i >= 0) row.getOrNull(i).orEmpty().trim() else ""
            val date = parseDate(field(dateI))
            val debit = parseRupiahNumber(field(debitI))
            val credit = parseRupiahNumber(field(creditI))
            val rawAmount = field(amountI).replace("Rp", "", true).replace("IDR", "", true).trim()
            val amount = if (debit != null || credit != null) debit ?: credit else parseRupiahNumber(rawAmount.trimStart('-', '+'))
            if (date == null || amount == null) { skipped++; null } else {
                val type = field(typeI).lowercase(Locale.ROOT)
                val direction = when {
                    debit != null -> "out"
                    credit != null -> "in"
                    rawAmount.startsWith("-") || type in setOf("debit", "debet", "keluar", "out", "pengeluaran", "withdrawal") -> "out"
                    rawAmount.startsWith("+") || type in setOf("kredit", "credit", "masuk", "in", "pemasukan", "deposit") -> "in"
                    else -> "unknown"
                }
                if (direction == "unknown") { skipped++; null } else {
                    val description = field(descI).ifBlank { "Transaksi dari mutasi" }
                    val key = fingerprint("statement:$accountId:$date:$amount:$direction:$description:$rowIndex")
                    val entry = Entry(accountId = accountId, amountCents = amount, direction = direction, description = description,
                        category = categoryFor(description), occurredAt = date, source = "Mutasi", sourceKey = key)
                    val duplicate = seen.any { it.sourceKey == key || (it.accountId == accountId && it.amountCents == amount && it.direction == direction &&
                        (kotlin.math.abs(it.occurredAt - date) <= 15 * 60 * 1000L ||
                            (kotlin.math.abs(it.occurredAt - date) < 24 * 60 * 60 * 1000L && similar(it.description, description)))) }
                    seen.add(entry)
                    ImportCandidate(entry, duplicate)
                }
            }
        }
        ImportPreview(candidates, skipped)
      } catch (e: Exception) { ImportPreview(emptyList(), 0, "Gagal membaca file: ${e.message ?: "format tidak didukung"}") }
    }

    private fun similar(a: String, b: String): Boolean {
        val x = normalize(a); val y = normalize(b)
        return x == y || x.contains(y) || y.contains(x)
    }
    private fun normalize(s: String) = s.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]"), "")
    private val dateHeaders = setOf("tanggal", "tanggaltransaksi", "date", "datetime", "transactiondate", "waktu", "transactiontime", "tgl")
    private val amountHeaders = setOf("nominal", "jumlah", "amount", "nilai", "transactionamount", "total")
    private val debitHeaders = setOf("debit", "debet", "uangkeluar", "withdrawal", "out", "pengeluaran")
    private val creditHeaders = setOf("credit", "kredit", "uangmasuk", "deposit", "in", "pemasukan")
    private val descriptionHeaders = setOf("deskripsi", "keterangan", "description", "detail", "merchant", "transaksi", "transactiondescription", "remark", "notes", "catatan")
    private val typeHeaders = setOf("tipe", "jenis", "type", "transactiontype", "arah", "direction")

    private fun csvRows(bytes: ByteArray): List<List<String>> {
        val text = when {
            bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte() -> bytes.copyOfRange(2, bytes.size).toString(Charsets.UTF_16LE)
            bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte() -> bytes.copyOfRange(2, bytes.size).toString(Charsets.UTF_16BE)
            else -> bytes.toString(Charsets.UTF_8).removePrefix("\uFEFF")
        }
        val firstLine = text.lineSequence().firstOrNull().orEmpty()
        val separator = listOf(',', ';', '\t').maxBy { sep -> firstLine.count { it == sep } }
        val rows = mutableListOf<List<String>>(); val row = mutableListOf<String>(); val cell = StringBuilder()
        var quoted = false; var i = 0
        while (i < text.length) {
            val c = text[i]
            when {
                c == '"' && quoted && i + 1 < text.length && text[i + 1] == '"' -> { cell.append('"'); i++ }
                c == '"' -> quoted = !quoted
                c == separator && !quoted -> { row.add(cell.toString()); cell.clear() }
                (c == '\n' || c == '\r') && !quoted -> {
                    if (c == '\r' && i + 1 < text.length && text[i + 1] == '\n') i++
                    row.add(cell.toString()); cell.clear(); if (row.any(String::isNotBlank)) rows.add(row.toList()); row.clear()
                }
                else -> cell.append(c)
            }
            i++
        }
        row.add(cell.toString()); if (row.any(String::isNotBlank)) rows.add(row)
        return rows
    }

    private fun xlsxRows(bytes: ByteArray): List<List<String>> {
        val files = mutableMapOf<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            var item = zip.nextEntry
            while (item != null) {
                if (!item.isDirectory && (item.name == "xl/sharedStrings.xml" || item.name.startsWith("xl/worksheets/sheet") && item.name.endsWith(".xml"))) {
                    val out = ByteArrayOutputStream(); zip.copyTo(out); files[item.name] = out.toByteArray()
                }
                item = zip.nextEntry
            }
        }
        val shared = files["xl/sharedStrings.xml"]?.let { xml(it).getElementsByTagName("si").let { nodes -> (0 until nodes.length).map { nodes.item(it).textContent } } }.orEmpty()
        val sheet = files.entries.filter { it.key.startsWith("xl/worksheets/sheet") }.minByOrNull { it.key }?.value ?: return emptyList()
        val rowNodes = xml(sheet).getElementsByTagName("row")
        return (0 until rowNodes.length).map { r ->
            val nodes = (rowNodes.item(r) as Element).getElementsByTagName("c")
            val cells = mutableMapOf<Int, String>()
            for (c in 0 until nodes.length) {
                val cell = nodes.item(c) as Element
                val col = cell.getAttribute("r").takeWhile(Char::isLetter).fold(0) { acc, char -> acc * 26 + (char.uppercaseChar() - 'A' + 1) } - 1
                val raw = cell.getElementsByTagName("v").item(0)?.textContent ?: cell.getElementsByTagName("is").item(0)?.textContent.orEmpty()
                val value = if (cell.getAttribute("t") == "s") shared.getOrNull(raw.toIntOrNull() ?: -1).orEmpty() else raw
                if (col >= 0) cells[col] = value
            }
            (0..(cells.keys.maxOrNull() ?: -1)).map { cells[it].orEmpty() }
        }
    }
    private fun xml(bytes: ByteArray) = DocumentBuilderFactory.newInstance().apply {
        setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
        setFeature("http://xml.org/sax/features/external-general-entities", false)
        setFeature("http://xml.org/sax/features/external-parameter-entities", false)
    }.newDocumentBuilder().parse(ByteArrayInputStream(bytes))
}

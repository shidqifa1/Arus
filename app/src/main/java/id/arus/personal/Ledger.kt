package id.arus.personal

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.security.MessageDigest
import java.text.NumberFormat
import java.util.Locale

data class Account(val id: String, val name: String, val color: Long, val verifiedCents: Long, val verifiedAt: Long)
data class Entry(
    val id: Long = 0, val accountId: String, val amountCents: Long, val direction: String,
    val description: String, val category: String, val occurredAt: Long, val source: String,
    val sourceKey: String, val review: Boolean = false, val transferGroup: String? = null
)
data class TrainingSample(val id: Long, val accountId: String, val capturedAt: Long, val maskedText: String, val result: String)

val accountNames = linkedMapOf("blu" to "blu by BCA Digital", "wondr" to "wondr by BNI", "gopay" to "GoPay", "dana" to "DANA")
val accountColors = mapOf("blu" to 0xFF2386D1, "wondr" to 0xFFED863D, "gopay" to 0xFF1E9BA5, "dana" to 0xFF2875DD)

fun rupiah(cents: Long): String = NumberFormat.getCurrencyInstance(Locale.forLanguageTag("id-ID")).format(cents / 100.0).replace(",00", "")
fun fingerprint(value: String): String = MessageDigest.getInstance("SHA-256").digest(value.toByteArray()).joinToString("") { "%02x".format(it) }

data class AutoTransferDecision(val firstId: Long, val secondId: Long, val group: String) {
    val category: String = "Transfer"
    val review: Boolean = true
    fun applyTo(entry: Entry): Entry = if (entry.id == firstId || entry.id == secondId)
        entry.copy(transferGroup = group, category = category, review = review) else entry
}

fun autoTransferDecision(entry: Entry, candidates: List<Entry>, group: String): AutoTransferDecision? {
    val matches = candidates.filter {
        it.id != entry.id && !it.review && it.transferGroup == null && it.accountId != entry.accountId &&
            it.amountCents == entry.amountCents && it.direction != entry.direction &&
            kotlin.math.abs(it.occurredAt - entry.occurredAt) <= 10 * 60 * 1000L
    }
    if (matches.size != 1) return null
    val other = matches.single()
    val transferWords = listOf("transfer", "top up", "topup", "isi saldo")
    if (transferWords.none { word -> entry.description.contains(word, true) || other.description.contains(word, true) }) return null
    return AutoTransferDecision(entry.id, other.id, group)
}

data class TransferPartnerEdit(val group: String, val editedId: Long, val amountCents: Long, val clearReview: Boolean) {
    fun appliesTo(partner: Entry): Boolean = partner.id != editedId && partner.transferGroup == group
    fun applyTo(partner: Entry): Entry = if (appliesTo(partner))
        partner.copy(amountCents = amountCents, review = if (clearReview) false else partner.review)
    else partner
}

fun transferPartnerEdit(entry: Entry): TransferPartnerEdit? = entry.transferGroup?.let {
    TransferPartnerEdit(it, entry.id, entry.amountCents, !entry.review)
}

class Ledger(context: Context) : SQLiteOpenHelper(context, "arus.db", null, 2) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE accounts (id TEXT PRIMARY KEY, name TEXT NOT NULL, color INTEGER NOT NULL, verified_cents INTEGER NOT NULL DEFAULT 0, verified_at INTEGER NOT NULL DEFAULT 0)")
        db.execSQL("CREATE TABLE entries (id INTEGER PRIMARY KEY AUTOINCREMENT, account_id TEXT NOT NULL, amount_cents INTEGER NOT NULL, direction TEXT NOT NULL, description TEXT NOT NULL, category TEXT NOT NULL, occurred_at INTEGER NOT NULL, source TEXT NOT NULL, source_key TEXT NOT NULL UNIQUE, review INTEGER NOT NULL DEFAULT 0, transfer_group TEXT)")
        db.execSQL("CREATE INDEX entries_time ON entries(occurred_at DESC)")
        createTrainingTable(db)
        accountNames.forEach { (id, name) ->
            val values = ContentValues().apply { put("id", id); put("name", name); put("color", accountColors[id]!!.toLong()) }
            db.insert("accounts", null, values)
        }
    }
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) createTrainingTable(db)
    }
    private fun createTrainingTable(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS training_samples (id INTEGER PRIMARY KEY AUTOINCREMENT, account_id TEXT NOT NULL, captured_at INTEGER NOT NULL, masked_text TEXT NOT NULL, result TEXT NOT NULL, source_key TEXT NOT NULL UNIQUE)")
        db.execSQL("CREATE INDEX IF NOT EXISTS training_samples_time ON training_samples(captured_at DESC)")
    }

    fun accounts(): List<Account> = readableDatabase.rawQuery("SELECT id,name,color,verified_cents,verified_at FROM accounts ORDER BY CASE id WHEN 'blu' THEN 0 WHEN 'wondr' THEN 1 WHEN 'gopay' THEN 2 ELSE 3 END", null).use { cursor ->
        buildList { while (cursor.moveToNext()) add(Account(cursor.getString(0), cursor.getString(1), cursor.getLong(2), cursor.getLong(3), cursor.getLong(4))) }
    }
    fun entries(): List<Entry> = readableDatabase.rawQuery("SELECT id,account_id,amount_cents,direction,description,category,occurred_at,source,source_key,review,transfer_group FROM entries ORDER BY occurred_at DESC, id DESC", null).use { cursor ->
        buildList { while (cursor.moveToNext()) add(Entry(cursor.getLong(0), cursor.getString(1), cursor.getLong(2), cursor.getString(3), cursor.getString(4), cursor.getString(5), cursor.getLong(6), cursor.getString(7), cursor.getString(8), cursor.getInt(9) == 1, cursor.getString(10))) }
    }
    fun add(entry: Entry): Boolean {
        val values = ContentValues().apply {
            put("account_id", entry.accountId); put("amount_cents", entry.amountCents); put("direction", entry.direction)
            put("description", entry.description); put("category", entry.category); put("occurred_at", entry.occurredAt)
            put("source", entry.source); put("source_key", entry.sourceKey); put("review", if (entry.review) 1 else 0)
            put("transfer_group", entry.transferGroup)
        }
        val id = writableDatabase.insertWithOnConflict("entries", null, values, SQLiteDatabase.CONFLICT_IGNORE)
        if (id != -1L && !entry.review && entry.transferGroup == null) matchTransfer(id, entry)
        return id != -1L
    }
    private fun matchTransfer(id: Long, entry: Entry) {
        val decision = autoTransferDecision(entry.copy(id = id), entries(), java.util.UUID.randomUUID().toString()) ?: return
        val values = ContentValues().apply {
            put("transfer_group", decision.group)
            put("category", decision.category)
            put("review", if (decision.review) 1 else 0)
        }
        writableDatabase.update("entries", values, "id IN (?,?)", arrayOf(decision.firstId.toString(), decision.secondId.toString()))
    }
    fun update(entry: Entry) {
        val values = ContentValues().apply {
            put("account_id", entry.accountId); put("amount_cents", entry.amountCents); put("direction", entry.direction)
            put("description", entry.description); put("category", entry.category); put("occurred_at", entry.occurredAt)
            put("review", if (entry.review) 1 else 0); put("transfer_group", entry.transferGroup)
        }
        writableDatabase.beginTransaction()
        try {
            writableDatabase.update("entries", values, "id=?", arrayOf(entry.id.toString()))
            transferPartnerEdit(entry)?.let { decision ->
                val paired = ContentValues().apply {
                    put("amount_cents", decision.amountCents)
                    if (decision.clearReview) put("review", 0)
                }
                writableDatabase.update("entries", paired, "transfer_group=? AND id!=?", arrayOf(decision.group, decision.editedId.toString()))
            }
            writableDatabase.setTransactionSuccessful()
        } finally { writableDatabase.endTransaction() }
        if (!entry.review && entry.transferGroup == null) matchTransfer(entry.id, entry)
    }
    fun linkTransfer(first: Entry, second: Entry): Boolean {
        if (first.accountId == second.accountId || first.direction == second.direction || first.amountCents != second.amountCents || first.transferGroup != null || second.transferGroup != null) return false
        val group = java.util.UUID.randomUUID().toString()
        val values = ContentValues().apply { put("transfer_group", group); put("category", "Transfer"); put("review", 0) }
        writableDatabase.beginTransaction()
        return try {
            val count = writableDatabase.update("entries", values, "id IN (?,?) AND transfer_group IS NULL", arrayOf(first.id.toString(), second.id.toString()))
            if (count == 2) writableDatabase.setTransactionSuccessful()
            count == 2
        } finally { writableDatabase.endTransaction() }
    }
    fun delete(id: Long) {
        val group = readableDatabase.rawQuery("SELECT transfer_group FROM entries WHERE id=?", arrayOf(id.toString())).use { if (it.moveToFirst()) it.getString(0) else null }
        if (group != null) writableDatabase.delete("entries", "transfer_group=?", arrayOf(group))
        else writableDatabase.delete("entries", "id=?", arrayOf(id.toString()))
    }
    fun verify(accountId: String, cents: Long, at: Long = System.currentTimeMillis()) {
        val values = ContentValues().apply { put("verified_cents", cents); put("verified_at", at) }
        writableDatabase.update("accounts", values, "id=?", arrayOf(accountId))
    }
    fun addTrainingSample(accountId: String, capturedAt: Long, maskedText: String, result: String, sourceKey: String): Boolean {
        val values = ContentValues().apply {
            put("account_id", accountId); put("captured_at", capturedAt); put("masked_text", maskedText)
            put("result", result); put("source_key", sourceKey)
        }
        val inserted = writableDatabase.insertWithOnConflict("training_samples", null, values, SQLiteDatabase.CONFLICT_IGNORE) != -1L
        if (inserted) writableDatabase.execSQL("DELETE FROM training_samples WHERE id NOT IN (SELECT id FROM training_samples ORDER BY captured_at DESC, id DESC LIMIT 100)")
        return inserted
    }
    fun trainingSamples(): List<TrainingSample> = readableDatabase.rawQuery("SELECT id,account_id,captured_at,masked_text,result FROM training_samples ORDER BY captured_at DESC, id DESC", null).use { cursor ->
        buildList { while (cursor.moveToNext()) add(TrainingSample(cursor.getLong(0), cursor.getString(1), cursor.getLong(2), cursor.getString(3), cursor.getString(4))) }
    }
    fun clearTrainingSamples() { writableDatabase.delete("training_samples", null, null) }
    fun goPayAutoCounts(): Pair<Int, Int> {
        val entriesCount = readableDatabase.rawQuery("SELECT COUNT(*) FROM entries WHERE account_id='gopay' AND source='Notifikasi'", null).use { it.moveToFirst(); it.getInt(0) }
        val samplesCount = readableDatabase.rawQuery("SELECT COUNT(*) FROM training_samples WHERE account_id='gopay'", null).use { it.moveToFirst(); it.getInt(0) }
        return entriesCount to samplesCount
    }
    fun purgeGoPayAutoData() {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val groups = db.rawQuery("SELECT DISTINCT transfer_group FROM entries WHERE account_id='gopay' AND source='Notifikasi' AND transfer_group IS NOT NULL", null).use { cursor ->
                buildList { while (cursor.moveToNext()) add(cursor.getString(0)) }
            }
            groups.forEach { group ->
                val values = ContentValues().apply { putNull("transfer_group") }
                db.update("entries", values, "transfer_group=? AND NOT (account_id='gopay' AND source='Notifikasi')", arrayOf(group))
            }
            db.delete("entries", "account_id='gopay' AND source='Notifikasi'", null)
            db.delete("training_samples", "account_id='gopay'", null)
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }
}

fun balance(account: Account, entries: List<Entry>): Long = account.verifiedCents + entries.asSequence()
    .filter { it.accountId == account.id && it.occurredAt > account.verifiedAt && !it.review }
    .sumOf { if (it.direction == "in") it.amountCents else -it.amountCents }

fun categoryFor(text: String): String {
    val t = text.lowercase(Locale.ROOT)
    return when {
        listOf("makan", "resto", "food", "kopi", "coffee", "cafe").any(t::contains) -> "Makan & minum"
        listOf("grab", "gojek", "transport", "parkir", "tol").any(t::contains) -> "Transportasi"
        listOf("listrik", "internet", "pulsa", "tagihan", "pln").any(t::contains) -> "Tagihan"
        listOf("gaji", "salary").any(t::contains) -> "Gaji"
        listOf("top up", "topup", "transfer").any(t::contains) -> "Transfer"
        else -> "Lainnya"
    }
}

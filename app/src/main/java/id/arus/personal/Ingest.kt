package id.arus.personal

import android.app.Notification
import android.app.NotificationManager
import android.os.Build
import android.content.ComponentName
import android.content.Intent
import android.util.Log
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.provider.Settings
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class ParsedNotice(val amountCents: Long, val direction: String, val description: String, val review: Boolean, val category: String? = null)

object NoticeParser {
    private val sourcePackages = mapOf(
        "com.bcadigital.blu" to "blu",
        "id.bni.wondr" to "wondr",
        "com.gojek.gopay" to "gopay",
        "id.dana" to "dana"
    )
    private val money = Regex("(?i)(?:rp\\.?|idr\\s*)\\s*([0-9][0-9.,]*)")
    private val contextualMoney = Regex("(?i)\\b(?:sebesar|sejumlah|senilai|sebanyak)\\s+(?:(?:rp\\.?|idr)\\s*)?([0-9][0-9.,]*)")
    private val currencyMarker = Regex("(?i)(?<![a-z])(?:rp\\.?|idr)(?![a-z])")
    private val strongOut = listOf(
        "keluar", "dibayar", "pembayaran berhasil", "transfer berhasil", "debit",
        "penarikan", "tarik tunai", "pembelian berhasil", "qris berhasil", "beli berhasil",
        "berhasil mengirim", "pembayaran sebesar"
    )
    private val weakOut = listOf("transaksi berhasil", "berhasil transfer", "transaksi di ")
    private val strongIn = listOf(
        "uang masuk", "dana masuk", "diterima", "menerima", "kredit", "setor tunai",
        "setoran tunai", "transfer masuk", "saldo bertambah", "telah masuk"
    )
    private val security = listOf("otp", "kode verifikasi", "jangan berikan kode")
    private val incomplete = listOf("gagal", "dibatalkan")
    private val pending = listOf("pending", "masih diproses", "sedang diproses", "menunggu pembayaran", "menunggu konfirmasi pembayaran", "belum dibayar", "belum lunas")
    private val promo = listOf("promo", "cashback", "diskon", "voucher", "hemat", "beli sekarang", "klaim")
    private val completed = listOf("berhasil", "sukses", "dibayar", "didebit", "diterima", "telah masuk", "dana masuk", "total bayar", "total debit")
    private val refundWords = listOf("pengembalian dana", "dana dikembalikan", "dikembalikan", "refund")
    private val topUp = Regex("\\b(?:top[ -]?up|isi ulang|isi saldo)\\b")
    private val total = Regex("(?i)\\btotal\\s+(?:didebit|debit|bayar)(?:\\s+pakai\\s+(?:gopay|dana))?\\s+(?:(?:rp\\.?|idr)\\s*)?([0-9][0-9.,]*)")
    private val incomingSplitBill = Regex("\\bke\\s+saldo\\s+gopay\\s+kamu\\b")

    fun accountForPackage(packageName: String): String? = sourcePackages[packageName]
    fun hasMonetaryAmount(raw: String): Boolean = monetaryAmounts(raw).isNotEmpty()
    fun hasCurrencyMarker(raw: String): Boolean = currencyMarker.containsMatchIn(raw)
    fun isBlocked(raw: String): Boolean {
        val text = raw.lowercase(Locale.ROOT)
        return security.any(text::contains) || pending.any(text::contains) ||
            (refundWords.none(text::contains) && incomplete.any(text::contains)) ||
            (promo.any(text::contains) && completed.none(text::contains))
    }
    private fun monetaryAmounts(raw: String): List<Long> = (
        money.findAll(raw).mapNotNull { parseRupiahNumber(it.groupValues[1]) } +
            contextualMoney.findAll(raw).mapNotNull { parseRupiahNumber(it.groupValues[1]) }
        ).distinct().toList()

    @JvmOverloads
    fun parse(raw: String, accountId: String? = null): ParsedNotice? {
        if (isBlocked(raw)) return null
        val amounts = monetaryAmounts(raw)
        if (amounts.isEmpty()) return null
        val text = raw.lowercase(Locale.ROOT)
        val refund = refundWords.any(text::contains)
        val topup = topUp.containsMatchIn(text)
        val bank = accountId == "blu" || accountId == "wondr"
        val wallet = accountId == "gopay" || accountId == "dana"
        val outgoingWalletTopup = wallet && topup && Regex("\\bdari\\s+(?:saldo\\s+)?${Regex.escape(accountId!!)}\\b").containsMatchIn(text)
        val splitBillReceived = accountId == "gopay" && text.contains("split bill") &&
            (text.contains("temanmu") || text.contains("patungan")) && incomingSplitBill.containsMatchIn(text)
        val hasStrongOut = !refund && !splitBillReceived &&
            (strongOut.any(text::contains) || (topup && bank) || outgoingWalletTopup)
        val hasStrongIn = refund || splitBillReceived || strongIn.any(text::contains) ||
            (topup && wallet && !outgoingWalletTopup)
        val hasWeakOut = weakOut.any(text::contains)
        val direction = if (hasStrongIn && !hasStrongOut) "in" else "out"
        val review = refund || amounts.size > 1 || hasStrongOut == hasStrongIn ||
            (hasWeakOut && !hasStrongOut && !hasStrongIn) || (topup && accountId == null)
        val amount = total.find(text)?.groupValues?.get(1)?.let(::parseRupiahNumber) ?: amounts.first()
        return ParsedNotice(amount, direction, raw.trim().take(140), review,
            if (refund) "Refund" else null)
    }
}

fun parseRupiahNumber(value: String): Long? {
    val clean = value.trim().trimEnd('.', ',').replace(" ", "")
    if (clean.isBlank()) return null
    val lastComma = clean.lastIndexOf(',')
    val lastDot = clean.lastIndexOf('.')
    val decimalIndex = maxOf(lastComma, lastDot)
    val hasDecimal = decimalIndex >= 0 && clean.length - decimalIndex - 1 == 2
    val whole = (if (hasDecimal) clean.substring(0, decimalIndex) else clean).filter(Char::isDigit)
    if (whole.isBlank()) return null
    val fraction = if (hasDecimal) clean.substring(decimalIndex + 1).toLongOrNull() ?: return null else 0L
    return whole.toLongOrNull()?.takeIf { it > 0 }?.let { it * 100 + fraction }
}

fun buildSourceKey(pkg: String, title: String?, text: String?, bigText: String?, postTime: Long): String {
    val content = listOfNotNull(title, text, bigText).joinToString("|").lowercase(Locale.ROOT).trim()
    val bucket = postTime / 120_000L
    return fingerprint("notice:$pkg:$content:$bucket")
}

fun notificationEntry(
    accountId: String, pkg: String, title: String?, text: String?, bigText: String?,
    raw: String, postTime: Long
): Entry? {
    if (NoticeParser.isBlocked(raw)) return null
    val parsed = NoticeParser.parse(raw, accountId)
    if (parsed == null && !NoticeParser.hasCurrencyMarker(raw)) return null
    return Entry(
        accountId = accountId,
        amountCents = parsed?.amountCents ?: 0L,
        direction = parsed?.direction ?: "out",
        description = parsed?.description ?: raw.take(140),
        category = parsed?.category ?: if (parsed == null) "Lainnya" else categoryFor(parsed.description),
        occurredAt = postTime,
        source = "Notifikasi",
        sourceKey = buildSourceKey(pkg, title, text, bigText, postTime),
        review = parsed?.review ?: true
    )
}

class TransactionNotificationService : NotificationListenerService() {
    override fun onListenerConnected() {
        super.onListenerConnected()
        getSharedPreferences("diagnostics", MODE_PRIVATE).edit().putLong("listener_connected_at", System.currentTimeMillis()).apply()
        sendBroadcast(Intent(ACTION_LEDGER_CHANGED).setPackage(packageName))
    }
    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val notification = sbn.notification
        val extras = notification.extras
        if (BuildConfig.DEBUG) Log.d("ArusNotif", "packageName=${sbn.packageName} isGroupSummary=${notification.flags and Notification.FLAG_GROUP_SUMMARY != 0} extrasKeys=${extras.keySet().sorted().joinToString(",")}")
        val account = NoticeParser.accountForPackage(sbn.packageName) ?: return
        if (!getSharedPreferences("sources", MODE_PRIVATE).getBoolean(account, true)) return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()
        val message = notificationText(notification)
        val sourceKey = buildSourceKey(sbn.packageName, title, text, bigText, sbn.postTime)
        val ledger = Ledger(this)
        val trainingEnabled = getSharedPreferences("training", MODE_PRIVATE).getBoolean("enabled", false)
        val parsed = NoticeParser.parse(message, account)
        val outcome = if (trainingEnabled) {
            val capture = TrainingCapture.shouldCapture(message) && !NoticeParser.isBlocked(message)
            if (capture) ledger.addTrainingSample(
                account, sbn.postTime, TrainingCapture.sanitize(message), TrainingCapture.result(parsed), sourceKey
            )
            if (capture) "Mode latihan: contoh direkam" else "Mode latihan: dilewati (kosong/keamanan/gagal)"
        } else {
            val entry = notificationEntry(account, sbn.packageName, title, text, bigText, message, sbn.postTime)
            val inserted = entry?.let(ledger::add) == true
            when {
                entry == null -> "Belum dikenali: tidak dicatat"
                !inserted -> "Duplikat: tidak ditambah"
                entry.review -> "Perlu dicek: tersimpan"
                entry.direction == "in" -> "Tercatat masuk"
                else -> "Tercatat keluar"
            }
        }
        getSharedPreferences("diagnostics", MODE_PRIVATE).edit()
            .putLong("last_${account}_at", System.currentTimeMillis())
            .putString("last_${account}_outcome", outcome).apply()
        sendBroadcast(Intent(ACTION_LEDGER_CHANGED).setPackage(packageName))
    }
    companion object { const val ACTION_LEDGER_CHANGED = "id.arus.personal.LEDGER_CHANGED" }
}

fun notificationText(notification: Notification): String {
    val extras = notification.extras
    val fields = listOfNotNull(
        extras.getCharSequence(Notification.EXTRA_TITLE)?.toString(),
        extras.getCharSequence(Notification.EXTRA_TITLE_BIG)?.toString(),
        extras.getCharSequence(Notification.EXTRA_TEXT)?.toString(),
        extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString(),
        extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString(),
        extras.getCharSequence(Notification.EXTRA_SUMMARY_TEXT)?.toString(),
        extras.getCharSequence(Notification.EXTRA_INFO_TEXT)?.toString(),
        notification.tickerText?.toString()
    ) + (extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.map { it.toString() } ?: emptyList())
    return fields.map(String::trim).filter(String::isNotEmpty).distinct().joinToString(". ")
}

fun notificationAccessEnabled(context: android.content.Context): Boolean {
    val listener = ComponentName(context, TransactionNotificationService::class.java)
    return if (Build.VERSION.SDK_INT >= 27) {
        context.getSystemService(NotificationManager::class.java).isNotificationListenerAccessGranted(listener)
    } else {
        Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners")
            ?.split(':')?.any { ComponentName.unflattenFromString(it) == listener } == true
    }
}

fun displayDate(time: Long): String = SimpleDateFormat("dd MMM yyyy", Locale.forLanguageTag("id-ID")).format(Date(time))
fun displayTime(time: Long): String = SimpleDateFormat("HH:mm", Locale.forLanguageTag("id-ID")).format(Date(time))

fun parseDate(value: String): Long? {
    val cleaned = value.trim().replace('T', ' ').replace(Regex("\\s+"), " ")
    cleaned.toDoubleOrNull()?.takeIf { it in 20000.0..100000.0 }?.let { serial ->
        val days = serial.toLong()
        val seconds = ((serial - days) * 86400).toLong()
        return java.time.LocalDate.of(1899, 12, 30).plusDays(days).atStartOfDay()
            .plusSeconds(seconds).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
    }
    val patterns = listOf("yyyy-MM-dd HH:mm:ss", "yyyy-MM-dd HH:mm", "yyyy-MM-dd", "dd/MM/yyyy HH:mm:ss", "dd/MM/yyyy HH:mm", "dd/MM/yyyy", "dd-MM-yyyy HH:mm:ss", "dd-MM-yyyy HH:mm", "dd-MM-yyyy", "dd MMM yyyy HH:mm", "dd MMM yyyy")
    for (pattern in patterns) try {
        val format = SimpleDateFormat(pattern, Locale.forLanguageTag("id-ID")).apply { isLenient = false; timeZone = TimeZone.getDefault() }
        return format.parse(cleaned)?.time
    } catch (_: Exception) { }
    return null
}

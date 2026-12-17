package id.arus.personal

import android.app.Notification
import android.app.NotificationManager
import android.os.Build
import android.content.ComponentName
import android.content.Intent
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.provider.Settings
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class ParsedNotice(val amountCents: Long, val direction: String, val description: String, val review: Boolean)

object NoticeParser {
    private val sourcePackages = mapOf(
        "com.bcadigital.blu" to "blu",
        "id.bni.wondr" to "wondr",
        "com.gojek.gopay" to "gopay",
        "id.dana" to "dana"
    )
    private val money = Regex("(?i)(?:rp\\.?|idr\\s*)\\s*([0-9][0-9.,]*)")
    private val contextualMoney = Regex("(?i)\\b(?:sebesar|sejumlah|senilai|sebanyak)\\s+(?:(?:rp\\.?|idr)\\s*)?([0-9][0-9.,]*)")
    private val outgoing = listOf("transaksi berhasil", "berhasil dibayar", "pembayaran berhasil", "pembayaran sebesar", "transfer berhasil", "berhasil transfer", "berhasil mengirim", "uang keluar", "debit", "pembelian berhasil", "transaksi keluar", "penarikan berhasil")
    private val incoming = listOf("uang masuk", "dana masuk", "menerima", "diterima", "transfer masuk", "kredit", "saldo bertambah", "telah masuk", "setor tunai", "setoran tunai")
    private val transactionHints = listOf("transaksi", "pembayaran", "transfer", "top up", "topup", "top-up", "pembelian", "penarikan", "isi saldo", "isi ulang", "setor tunai", "pengembalian dana", "refund")
    private val security = listOf("otp", "kode verifikasi", "jangan berikan kode")
    private val incomplete = listOf("gagal", "dibatalkan", "pending", "menunggu pembayaran")
    private val refundWords = listOf("pengembalian dana", "dana dikembalikan", "dikembalikan", "refund")
    private val topUp = Regex("\\b(?:top[ -]?up|isi ulang|isi saldo)\\b")

    fun accountForPackage(packageName: String): String? = sourcePackages[packageName]
    fun hasMonetaryAmount(raw: String): Boolean = monetaryAmounts(raw).isNotEmpty()
    private fun monetaryAmounts(raw: String): List<Long> = (
        money.findAll(raw).mapNotNull { parseRupiahNumber(it.groupValues[1]) } +
            contextualMoney.findAll(raw).mapNotNull { parseRupiahNumber(it.groupValues[1]) }
        ).distinct().toList()
    @JvmOverloads
    fun parse(raw: String, accountId: String? = null): ParsedNotice? {
        val t = raw.lowercase(Locale.ROOT)
        if (security.any(t::contains)) return null
        val isRefund = refundWords.any(t::contains)
        if (!isRefund && incomplete.any(t::contains)) return null
        val isTopUp = topUp.containsMatchIn(t)
        val isWallet = accountId == "gopay" || accountId == "dana"
        val isBank = accountId == "blu" || accountId == "wondr"
        val genericSuccess = t.contains("transaksi berhasil") || (t.contains("transaksi di ") && t.contains("berhasil"))
        val explicitOut = outgoing.filterNot { it == "transaksi berhasil" }.any(t::contains)
        val hasOut = !isRefund && (explicitOut || (genericSuccess && !(isTopUp && isWallet)) || (isTopUp && isBank))
        val hasIn = isRefund || incoming.any(t::contains) || (isTopUp && isWallet)
        if (!hasOut && !hasIn && transactionHints.none(t::contains)) return null
        val amounts = monetaryAmounts(raw)
        if (amounts.isEmpty()) return null
        val direction = if (hasIn && !hasOut) "in" else "out"
        return ParsedNotice(amounts.first(), direction, raw.trim().take(140), amounts.size > 1 || hasIn == hasOut || (isTopUp && accountId == null))
    }
}

fun parseRupiahNumber(value: String): Long? {
    val clean = value.trim().replace(" ", "")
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

class TransactionNotificationService : NotificationListenerService() {
    override fun onListenerConnected() {
        super.onListenerConnected()
        getSharedPreferences("diagnostics", MODE_PRIVATE).edit().putLong("listener_connected_at", System.currentTimeMillis()).apply()
        sendBroadcast(Intent(ACTION_LEDGER_CHANGED).setPackage(packageName))
    }
    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val account = NoticeParser.accountForPackage(sbn.packageName) ?: return
        if (!getSharedPreferences("sources", MODE_PRIVATE).getBoolean(account, true)) return
        val message = notificationText(sbn.notification)
        val parsed = NoticeParser.parse(message, account)
        val key = "notice:${sbn.packageName}:${sbn.key}:${sbn.postTime}"
        val ledger = Ledger(this)
        val trainingEnabled = getSharedPreferences("training", MODE_PRIVATE).getBoolean("enabled", false)
        val outcome = when {
            trainingEnabled && TrainingCapture.shouldCapture(message) -> "Mode latihan: contoh direkam"
            trainingEnabled -> "Mode latihan: dilewati (kosong/keamanan)"
            parsed == null -> "Belum dikenali: tidak dicatat"
            parsed.review -> "Perlu dicek: saldo belum berubah"
            parsed.direction == "in" -> "Tercatat masuk"
            else -> "Tercatat keluar"
        }
        getSharedPreferences("diagnostics", MODE_PRIVATE).edit()
            .putLong("last_${account}_at", System.currentTimeMillis())
            .putString("last_${account}_outcome", outcome).apply()
        if (trainingEnabled) {
            if (TrainingCapture.shouldCapture(message)) ledger.addTrainingSample(
                account, sbn.postTime, TrainingCapture.sanitize(message), TrainingCapture.result(parsed), fingerprint(key)
            )
            sendBroadcast(Intent(ACTION_LEDGER_CHANGED).setPackage(packageName))
            return
        }
        if (parsed == null) {
            sendBroadcast(Intent(ACTION_LEDGER_CHANGED).setPackage(packageName))
            return
        }
        val inserted = ledger.add(Entry(
            accountId = account, amountCents = parsed.amountCents, direction = parsed.direction,
            description = parsed.description, category = categoryFor(parsed.description),
            occurredAt = sbn.postTime, source = "Notifikasi", sourceKey = fingerprint(key), review = parsed.review
        ))
        if (inserted) sendBroadcast(Intent(ACTION_LEDGER_CHANGED).setPackage(packageName))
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

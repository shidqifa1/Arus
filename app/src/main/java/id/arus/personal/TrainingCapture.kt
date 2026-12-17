package id.arus.personal

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object TrainingCapture {
    private val securityWords = listOf("otp", "kode verifikasi", "kode rahasia", "pin", "password", "kata sandi", "token", "kode keamanan", "kode akses", "jangan berikan kode")
    private val email = Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}")
    private val url = Regex("(?i)https?://\\S+")
    private val party = Regex("(?i)\\b(dari|ke|di|untuk|oleh)\\s+([^.,]+?)(?=\\s+(?:dengan|sebesar|sejumlah|sebanyak|senilai|rp\\.?|idr|telah|berhasil)\\b|[.,]|$)")

    fun shouldCapture(text: String): Boolean {
        val lower = text.lowercase(Locale.ROOT)
        return text.isNotBlank() && securityWords.none(lower::contains)
    }

    fun sanitize(text: String): String {
        var output = text.replace(Regex("\\s+"), " ").trim().take(500)
        output = url.replace(output, "[tautan]")
        output = email.replace(output, "[email]")
        output = party.replace(output) { "${it.groupValues[1]} [pihak]" }
        output = output.replace(Regex("\\d"), "*")
        return output
    }

    fun result(parsed: ParsedNotice?): String = when {
        parsed == null -> "Belum dikenali"
        parsed.review -> "Perlu dicek"
        parsed.direction == "in" -> "Tercatat masuk"
        else -> "Tercatat keluar"
    }

    fun report(samples: List<TrainingSample>): String = buildString {
        appendLine("Laporan latihan Arus")
        appendLine("Contoh notifikasi tersamarkan. Periksa lagi sebelum dibagikan.")
        appendLine("Jumlah contoh: ${samples.size}")
        samples.forEachIndexed { index, sample ->
            appendLine()
            appendLine("${index + 1}. ${accountNames[sample.accountId] ?: sample.accountId} | ${SimpleDateFormat("dd MMM yyyy HH:mm", Locale.forLanguageTag("id-ID")).format(Date(sample.capturedAt))} | ${sample.result}")
            appendLine(sample.maskedText)
        }
    }
}

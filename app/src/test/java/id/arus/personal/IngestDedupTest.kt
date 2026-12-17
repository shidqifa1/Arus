package id.arus.personal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IngestDedupTest {
    private val pkg = "com.bcadigital.blu"
    private val title = "Pembayaran"
    private val text = "Pembayaran berhasil Rp25.000"

    private fun entry(raw: String, postTime: Long, title: String? = this.title, text: String? = this.text): Entry? =
        notificationEntry("blu", pkg, title, text, null, raw, postTime)

    @Test fun sameNoticeWithinWindow_dedupToOneEntry() {
        val first = requireNotNull(entry(text, 240_000L))
        val second = requireNotNull(entry(text, 260_000L))
        assertEquals(1, listOf(first, second).map { it.sourceKey }.toSet().size)
    }

    @Test fun updatedNotice_sameContentDifferentPostTime_inSameWindow_dedupToOne() {
        val first = buildSourceKey(pkg, title, text, null, 240_000L)
        val update = buildSourceKey(pkg, title, text, null, 300_000L)
        assertEquals(first, update)
    }

    @Test fun sameNoticeAfterWindow_storedSeparately() {
        val first = requireNotNull(entry(text, 240_000L))
        val later = requireNotNull(entry(text, 480_001L))
        assertEquals(2, listOf(first, later).map { it.sourceKey }.toSet().size)
    }

    @Test fun failedParseWithRp_storedAsReview() {
        val raw = "Jumlah Rp tidak terbaca"
        assertNull(NoticeParser.parse(raw, "blu"))
        val result = requireNotNull(entry(raw, 240_000L, "Jumlah", raw))
        assertEquals(0L, result.amountCents)
        assertEquals("out", result.direction)
        assertEquals("Lainnya", result.category)
        assertEquals("Notifikasi", result.source)
        assertTrue(result.review)
    }

    @Test fun failedParseWithoutRp_discarded() {
        assertNull(entry("Pesan tanpa nominal", 240_000L, "Info", "Pesan tanpa nominal"))
    }

    @Test fun otpNotice_discarded() {
        assertNull(entry("Kode OTP untuk transfer Rp25.000", 240_000L))
    }

    @Test fun failedNotice_discarded() {
        assertNull(entry("Transaksi gagal Rp25.000", 240_000L))
    }

    @Test fun refundEntryIsReviewedAndCategorized() {
        val raw = "Pengembalian dana sebesar Rp25.000"
        val result = requireNotNull(entry(raw, 240_000L, "Refund", raw))
        assertEquals("in", result.direction)
        assertEquals("Refund", result.category)
        assertTrue(result.review)
    }
}

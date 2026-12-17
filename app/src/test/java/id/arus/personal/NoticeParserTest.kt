package id.arus.personal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NoticeParserTest {
    private fun resource(name: String): String = requireNotNull(javaClass.classLoader?.getResourceAsStream(name)) {
        "Missing test resource: $name"
    }.bufferedReader(Charsets.UTF_8).use { it.readText() }

    @Test fun packageMapping() {
        assertEquals("blu", NoticeParser.accountForPackage("com.bcadigital.blu"))
        assertEquals("wondr", NoticeParser.accountForPackage("id.bni.wondr"))
        assertEquals("gopay", NoticeParser.accountForPackage("com.gojek.gopay"))
        assertEquals("dana", NoticeParser.accountForPackage("id.dana"))
        assertNull(NoticeParser.accountForPackage("id.bni.wfb"))
        assertNull(NoticeParser.accountForPackage("com.gojek.gopay.merchant"))
        assertNull(NoticeParser.accountForPackage("Shopping app"))
    }

    @Test fun parserCasesFromFunctionalSmoke() {
        val rows = resource("parser-cases.tsv").lineSequence().filter { it.isNotBlank() && !it.startsWith("#") }.toList()
        assertEquals(20, rows.size)
        rows.forEach { row ->
            val fields = row.split('\t', limit = 6)
            assertEquals("Fixture columns: $row", 6, fields.size)
            val id = fields[0]
            val source = fields[1]
            val amount = fields[2]
            val direction = fields[3]
            val review = fields[4]
            val message = fields[5]
            val actual = NoticeParser.parse(message, source.takeUnless { it == "-" })
            if (amount == "-") {
                assertNull(id, actual)
            } else {
                assertNotNull(id, actual)
                actual!!
                assertEquals("$id amount", amount.toLong(), actual.amountCents)
                if (direction != "-") assertEquals("$id direction", direction, actual.direction)
                if (review != "-") assertEquals("$id review", review.toBoolean() || id in setOf("generic-success", "blu-qris"), actual.review)
            }
        }
    }

    @Test fun sanitizedNotificationFixtures() {
        val rows = resource("notice-fixtures.tsv").lineSequence().filter { it.isNotBlank() && !it.startsWith("#") }.toList()
        assertEquals(8, rows.size)
        rows.forEach { row ->
            val fields = row.split('\t', limit = 4)
            assertEquals("Fixture columns: $row", 4, fields.size)
            val actual = NoticeParser.parse(fields[3], fields[0])
            val newlyReviewable = fields[3].contains("pengembalian dana", true) ||
                fields[3].contains("dikembalikan", true) ||
                fields[3].startsWith("Transaksi di ") || fields[3].startsWith("Transaksi berhasil")
            assertTrue("Fixture parse: ${fields[3]}", actual != null &&
                actual.direction == fields[1] && actual.review == (fields[2].toBoolean() || newlyReviewable) &&
                actual.amountCents == 2_500_000L)
        }
    }

    @Test fun rupiahParsing() {
        assertEquals(123_456L, parseRupiahNumber("1.234,56"))
        assertEquals(100_000_000L, parseRupiahNumber("1.000.000"))
    }

    @Test fun dateParsing() {
        assertNotNull(parseDate("17/12/2026 10:30"))
        assertNotNull(parseDate("46372"))
    }
    @Test fun weakOut_transactionBerhasil_plusAmount_returnsReviewTrue() {
        val parsed = requireNotNull(NoticeParser.parse("Transaksi berhasil Rp25.000", "blu"))
        assertEquals("out", parsed.direction)
        assertTrue(parsed.review)
    }

    @Test fun strongOut_pembayaranBerhasil_plusAmount_returnsReviewFalse() {
        val parsed = requireNotNull(NoticeParser.parse("Pembayaran berhasil Rp25.000", "blu"))
        assertEquals("out", parsed.direction)
        assertEquals(false, parsed.review)
    }

    @Test fun strongIn_danaMasuk_plusAmount_returnsReviewFalse() {
        val parsed = requireNotNull(NoticeParser.parse("Dana masuk Rp25.000", "blu"))
        assertEquals("in", parsed.direction)
        assertEquals(false, parsed.review)
    }

    @Test fun noDirectionKeyword_amountOnly_returnsReviewTrue() {
        val parsed = requireNotNull(NoticeParser.parse("Rp25.000", "blu"))
        assertEquals("out", parsed.direction)
        assertTrue(parsed.review)
    }

    @Test fun otpStillReturnsNull() {
        assertNull(NoticeParser.parse("Kode OTP 123456 untuk transfer Rp25.000", "blu"))
    }

    @Test fun gagalStillReturnsNull() {
        assertNull(NoticeParser.parse("Transaksi gagal Rp25.000", "blu"))
    }

    @Test fun refund_returnsInWithCategoryRefundAndReviewTrue() {
        val parsed = requireNotNull(NoticeParser.parse("Pengembalian dana sebesar Rp25.000", "blu"))
        assertEquals("in", parsed.direction)
        assertEquals("Refund", parsed.category)
        assertTrue(parsed.review)
    }

}

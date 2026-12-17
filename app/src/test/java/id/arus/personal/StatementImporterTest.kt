package id.arus.personal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

class StatementImporterTest {
    private fun resource(name: String): ByteArray = requireNotNull(javaClass.classLoader?.getResourceAsStream(name)) {
        "Missing test resource: $name"
    }.use { it.readBytes() }

    private fun entry(accountId: String, amountCents: Long, direction: String, description: String, time: Long) = Entry(
        accountId = accountId, amountCents = amountCents, direction = direction,
        description = description, category = "Lainnya", occurredAt = time,
        source = "Test", sourceKey = UUID.randomUUID().toString()
    )

    private fun sample(existing: List<Entry> = emptyList()) =
        StatementImporter.previewBytes("mutasi.csv", resource("sample-statement.csv"), "blu", existing)

    @Test fun csvRowsDebitAndCredit() {
        val preview = sample()
        assertTrue(preview.error == null && preview.candidates.size == 2)
        assertTrue(preview.candidates[0].entry.direction == "out" && preview.candidates[0].entry.amountCents == 2_500_000L)
        assertEquals("in", preview.candidates[1].entry.direction)
    }

    @Test fun notificationAndStatementDuplicate() {
        val date = requireNotNull(parseDate("17/12/2026 10:30"))
        val preview = sample(listOf(entry("blu", 2_500_000L, "out", "Pembayaran berhasil", date)))
        assertTrue(preview.candidates[0].duplicate)
    }

    @Test fun repeatImportDuplicate() {
        val first = sample()
        val repeated = sample(first.candidates.map { it.entry })
        assertTrue(repeated.candidates.all { it.duplicate })
    }

    @Test fun duplicateWithinOneFile() {
        val preview = StatementImporter.previewBytes("repeat.csv", resource("repeated-statement.csv"), "blu", emptyList())
        assertTrue(preview.candidates.size == 2 && preview.candidates[1].duplicate)
    }

    @Test fun unknownDirectionSkipped() {
        val preview = StatementImporter.previewBytes("unknown.csv", resource("unknown-direction.csv"), "blu", emptyList())
        assertTrue(preview.candidates.isEmpty() && preview.skipped == 1)
    }

    @Test fun xlsxRow() {
        val preview = StatementImporter.previewBytes("mutasi.xlsx", resource("sample-statement.xlsx"), "blu", emptyList())
        assertTrue(preview.error == null && preview.candidates.size == 1 && preview.candidates[0].entry.amountCents == 2_500_000L)
    }
}

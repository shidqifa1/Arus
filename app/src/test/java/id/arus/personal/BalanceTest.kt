package id.arus.personal

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.UUID

class BalanceTest {
    private fun entry(accountId: String, amountCents: Long, direction: String, description: String, time: Long, review: Boolean) = Entry(
        accountId = accountId, amountCents = amountCents, direction = direction,
        description = description, category = "Lainnya", occurredAt = time,
        source = "Test", sourceKey = UUID.randomUUID().toString(), review = review
    )

    @Test fun ignoresReviewAndOtherAccounts() {
        val baseline = requireNotNull(parseDate("17/12/2026 09:00"))
        val date = requireNotNull(parseDate("17/12/2026 10:30"))
        val account = Account("blu", "blu", 0, 10_000_000L, baseline)
        val entries = listOf(
            entry("blu", 2_500_000L, "out", "Beli kopi", date, false),
            entry("blu", 99_900L, "in", "Perlu cek", date, true),
            entry("gopay", 1_000_000L, "in", "Other account", date, false)
        )
        assertEquals(7_500_000L, balance(account, entries))
    }
    @Test fun reviewEntryDoesNotAffectBalance() {
        val baseline = requireNotNull(parseDate("17/12/2026 09:00"))
        val date = requireNotNull(parseDate("17/12/2026 10:30"))
        val account = Account("blu", "blu", 0, 10_000_000L, baseline)
        assertEquals(10_000_000L, balance(account,
            listOf(entry("blu", 2_500_000L, "out", "Perlu cek", date, true))))
    }

}

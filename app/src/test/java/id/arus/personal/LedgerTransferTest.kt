package id.arus.personal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LedgerTransferTest {
    private fun entry(id: Long, account: String, direction: String, group: String? = null, review: Boolean = false): Entry =
        Entry(id = id, accountId = account, amountCents = 2_500_000L, direction = direction,
            description = "Transfer Rp25.000", category = "Lainnya", occurredAt = 240_000L,
            source = "Test", sourceKey = "test-$id", review = review, transferGroup = group)

    @Test fun autoMatchedTransfer_setsReviewTrueOnBoth() {
        val first = entry(1, "blu", "out")
        val second = entry(2, "gopay", "in")
        val decision = requireNotNull(autoTransferDecision(second, listOf(first), "group-a"))
        assertTrue(decision.review)
        assertTrue(decision.applyTo(first).review)
        assertTrue(decision.applyTo(second).review)
        assertEquals("group-a", decision.applyTo(first).transferGroup)
        assertEquals("group-a", decision.applyTo(second).transferGroup)
    }

    @Test fun confirmTransfer_editOneSide_alsoSetsPartnerReviewFalse() {
        val edited = entry(1, "blu", "out", "group-a", review = false)
        val partner = entry(2, "gopay", "in", "group-a", review = true)
        val decision = requireNotNull(transferPartnerEdit(edited))
        assertTrue(decision.clearReview)
        assertTrue(decision.appliesTo(partner))
        assertFalse(decision.applyTo(partner).review)
    }

    @Test fun confirmTransfer_editOneSide_partnerInOtherGroup_unchanged() {
        val edited = entry(1, "blu", "out", "group-a", review = false)
        val unrelated = entry(3, "gopay", "in", "group-b", review = true)
        val decision = requireNotNull(transferPartnerEdit(edited))
        assertFalse(decision.appliesTo(unrelated))
        assertEquals(unrelated, decision.applyTo(unrelated))
    }
}

package id.arus.personal

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TrainingCaptureTest {
    private fun sampleText(): String = requireNotNull(javaClass.classLoader?.getResourceAsStream("training-sample.txt")) {
        "Missing training sample"
    }.bufferedReader(Charsets.UTF_8).use { it.readText().trim() }

    @Test fun capturePolicy() {
        assertTrue(TrainingCapture.shouldCapture("Transaksi di Alfamart Rp. 25.000 berhasil"))
        assertFalse(TrainingCapture.shouldCapture("Kode OTP untuk transfer Rp. 25.000"))
        assertTrue(TrainingCapture.shouldCapture("Promo diskon hari ini"))
        assertFalse(TrainingCapture.shouldCapture(""))
    }

    @Test fun masksPrivateFieldsAndPreservesAmountShape() {
        val masked = TrainingCapture.sanitize(sampleText())
        assertTrue(!masked.contains("Alfamart") && !masked.contains("Budi") &&
            !masked.contains("25.000") && !masked.contains("1234567890") &&
            !masked.contains("example.com"))
        assertTrue(masked.contains("Rp. **.***"))
    }

    @Test fun reportContainsMaskedSampleAndResult() {
        val masked = TrainingCapture.sanitize(sampleText())
        val sample = TrainingSample(1, "blu", System.currentTimeMillis(), masked, "Tercatat keluar")
        val report = TrainingCapture.report(listOf(sample))
        assertTrue(report.contains("blu by BCA Digital") && report.contains("Tercatat keluar") && !report.contains("Alfamart"))
    }
}

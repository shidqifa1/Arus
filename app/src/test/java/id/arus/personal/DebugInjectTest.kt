package id.arus.personal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DebugInjectTest {
    @Test fun joinsMessageAndRejectsUnknownPackage() {
        assertEquals(
            "Pembayaran Transaksi berhasil Rp25.000 Detail QRIS",
            buildInjectMessage("Pembayaran", "Transaksi berhasil Rp25.000", "Detail QRIS")
        )
        assertEquals("blu", resolveInjectAccount("com.bcadigital.blu"))
        assertNull(resolveInjectAccount("id.arus.unknown"))
    }
}

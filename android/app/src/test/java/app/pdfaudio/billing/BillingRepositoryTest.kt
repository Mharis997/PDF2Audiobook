package app.pdfaudio.billing

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BillingRepositoryTest {
    private val acked = mutableListOf<String>()
    private val verified = mutableListOf<String>()
    private fun verifier(result: Boolean): suspend (String) -> Boolean = { verified += it; result }
    private val ack: suspend (String) -> Unit = { acked += it }
    private fun pro(token: String, purchased: Boolean = true, acknowledged: Boolean = false) =
        PurchaseInfo(token, listOf(PRO_PRODUCT_ID), purchased, acknowledged)

    @Test fun acknowledgesOnlyAfterVerify() = runTest {
        assertFalse(handlePurchases(listOf(pro("t1")), verifier(false), ack))
        assertEquals(emptyList<String>(), acked)
        assertTrue(handlePurchases(listOf(pro("t1")), verifier(true), ack))
        assertEquals(listOf("t1"), acked)
    }

    @Test fun alreadyAcknowledgedIsNotAcknowledgedAgain() = runTest {
        assertTrue(handlePurchases(listOf(pro("t1", acknowledged = true)), verifier(true), ack))
        assertEquals(emptyList<String>(), acked)
    }

    @Test fun pendingAndOtherProductsIgnored() = runTest {
        val other = PurchaseInfo("t3", listOf("something_else"), true, false)
        assertFalse(handlePurchases(listOf(pro("t2", purchased = false), other), verifier(true), ack))
        assertEquals(emptyList<String>(), verified)
    }

    @Test fun verifyErrorMeansNotPro() = runTest {
        assertFalse(handlePurchases(listOf(pro("t1")), { error("offline") }, ack))
        assertEquals(emptyList<String>(), acked)
    }
}

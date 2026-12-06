package io.github.sunjirapath.slipverify

import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Fixed-clock twins of two [AuditRegressionTest] quota tests that read the system clock: crossing a minute boundary
 * mid-test opens a new per-minute allowance and makes them flaky. Here the minute cannot change.
 */
class QuotaFixedClockTest {
    private val clock = Clock.fixed(Instant.parse("2026-10-05T03:00:30Z"), ZoneOffset.UTC)

    private fun guard() = ConfiguredQuotaGuard(mapOf("p" to ProviderLimit(maxPerMinute = 1)), emptyMap(), clock)

    @Test
    fun `settled paid receipt cannot later refund another call (fixed clock)`() {
        val guard = guard()
        val paid = assertNotNull(guard.reserve("p"))
        paid.settle(Charge.YES)
        paid.settle(Charge.NO)
        assertNull(guard.reserve("p"))
    }

    @Test
    fun `built-in verifier refunds free same-period calls while retaining unknown charges (fixed clock)`() {
        val provider = FakeProvider("p") { ProviderOutcome.notFound(Charge.NO) }
        val verifier =
            SlipVerifier
                .builder()
                .provider(provider)
                .quotaGuard(guard())
                .build()
        repeat(3) { assertEquals(VerificationStatus.INVALID, verifier.verify(SlipRequest(payload = Slips.standard())).status) }
        provider.outcome = { error("network failure") }
        assertTrue(verifier.verify(SlipRequest(payload = Slips.standard())).hasReason(ReasonCode.PROVIDER_ERROR))
        assertTrue(verifier.verify(SlipRequest(payload = Slips.standard())).hasReason(ReasonCode.QUOTA_CAPPED))
        assertEquals(4, provider.calls.get())
    }
}

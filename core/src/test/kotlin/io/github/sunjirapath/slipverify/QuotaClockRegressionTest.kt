package io.github.sunjirapath.slipverify

import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A clock that steps backwards (NTP correction) must not reset the quota counters. */
class QuotaClockRegressionTest {
    private class MutableClock(
        var now: Instant,
    ) : Clock() {
        override fun getZone(): ZoneId = ZoneOffset.UTC

        override fun withZone(zone: ZoneId): Clock = this

        override fun instant(): Instant = now
    }

    private fun at(text: String) = Instant.parse(text)

    @Test
    fun `a backward step into the previous minute does not reopen the minute limit`() {
        val clock = MutableClock(at("2026-10-19T10:01:30Z"))
        val guard = ConfiguredQuotaGuard(mapOf("p" to ProviderLimit(maxPerMinute = 1)), clock = clock)
        assertTrue(guard.tryReserve("p"))
        clock.now = at("2026-10-19T10:00:50Z")
        assertFalse(guard.tryReserve("p"), "stepped back into the previous minute")
        clock.now = at("2026-10-19T10:01:40Z")
        assertFalse(guard.tryReserve("p"), "back in the minute that is already full")
        clock.now = at("2026-10-19T10:02:00Z")
        assertTrue(guard.tryReserve("p"))
    }

    @Test
    fun `a backward step across a billing cutoff does not reopen the cycle limit`() {
        val clock = MutableClock(at("2026-11-01T00:00:30Z"))
        val guard = ConfiguredQuotaGuard(mapOf("p" to ProviderLimit(maxPerCycle = 1)), mapOf("p" to BillingCycle(1)), clock)
        assertTrue(guard.tryReserve("p"))
        clock.now = at("2026-10-31T23:59:50Z")
        assertEquals(1, guard.usedThisCycle("p"))
        assertFalse(guard.tryReserve("p"), "stepped back into the previous round")
        clock.now = at("2026-11-01T00:01:00Z")
        assertFalse(guard.tryReserve("p"), "back in the round that is already full")
        assertEquals(1, guard.usedThisCycle("p"))
        clock.now = at("2026-12-01T00:00:00Z")
        assertTrue(guard.tryReserve("p"))
    }

    @Test
    fun `a free answer settled after a backward step still returns its unit`() {
        val clock = MutableClock(at("2026-10-19T10:01:30Z"))
        val guard = ConfiguredQuotaGuard(mapOf("p" to ProviderLimit(maxPerCycle = 5, maxPerMinute = 1)), mapOf("p" to BillingCycle(1)), clock)
        val free = assertNotNull(guard.reserve("p"))
        clock.now = at("2026-10-19T10:00:50Z")
        assertNull(guard.reserve("p"))
        free.settle(Charge.NO)
        assertEquals(0, guard.usedThisCycle("p"))
        assertNotNull(guard.reserve("p"))
    }
}

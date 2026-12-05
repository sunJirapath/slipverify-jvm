package io.github.sunjirapath.slipverify

import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** Regression tests for the P3 review findings on the verifier and receiver matching. */
class VerifierHardeningTest {
    private fun cp(vararg codePoints: Int) = String(codePoints, 0, codePoints.size)

    private val acute = cp(0x301)
    private val maiEk = cp(0x0E48) // Thai tone mark, canonical class 107
    private val saraUu = cp(0x0E39) // Thai vowel below, canonical class 103

    // ---- P3-1: canonically equivalent names match ----

    @Test
    fun `a precomposed and a decomposed accent are the same name`() {
        val composed = "Jos" + cp(0xE9)
        val decomposed = "Jose$acute"
        assertTrue(ReceiverMatcher.nameMatches(composed, "Mr. $decomposed Smith"))
        assertTrue(ReceiverMatcher.nameMatches(decomposed, "$composed Smith"))
    }

    @Test
    fun `Thai marks typed in either order are the same name`() {
        val canonical = "ป" + saraUu + maiEk + "ทอง" // ปู่ทอง as NFC orders it
        val toneFirst = "ป" + maiEk + saraUu + "ทอง" // the same name with the tone mark typed first
        assertTrue(ReceiverMatcher.nameMatches(toneFirst, "นาย $canonical"))
        assertTrue(ReceiverMatcher.nameMatches(canonical, "นาย $toneFirst"))
        val provider = FakeProvider("p") { verified(receiverName = "นาย $canonical") }
        val result =
            SlipVerifier.builder().provider(provider).build().verify(
                SlipRequest(payload = Slips.standard(), expectedReceiver = ReceiverRule("1234", toneFirst)),
            )
        assertEquals(VerificationStatus.VALID, result.status)
    }

    @Test
    fun `names that differ only in case still match after NFC`() {
        val caron = cp(0x30C)
        // "J" + caron has no precomposed capital, while its lowercase form has one (U+01F0).
        val spellings = listOf("J${caron}an", "j${caron}an", cp(0x1F0) + "an", "J${caron}AN")
        for (expected in spellings) {
            for (actual in spellings) {
                assertTrue(ReceiverMatcher.nameMatches(expected, "Mr. $actual Smith"), "$expected ~ $actual")
            }
        }
        assertTrue(ReceiverMatcher.nameMatches("JOS" + cp(0xC9), "jose$acute"))
        assertTrue(ReceiverMatcher.nameMatches("JOSE$acute", "Jos" + cp(0xE9)))
    }

    @Test
    fun `NFC keeps different names apart`() {
        val cases =
            listOf(
                "ศิริชัย" to "ศรีชัย",
                "ปาน" to "ป่าน",
                "ป" + saraUu + "ทอง" to "ป" + saraUu + maiEk + "ทอง",
                "Jose" to "Jos" + cp(0xE9),
            )
        for ((expected, actual) in cases) {
            assertFalse(ReceiverMatcher.nameMatches(expected, actual), "$expected != $actual")
        }
    }

    // ---- P3-2: a capped provider keeps the result at ERROR ----

    private fun cappedFor(vararg names: String) =
        object : ReservationQuotaGuard {
            override fun reserve(provider: String): QuotaReservation? = if (provider in names) null else QuotaReservation { }

            override fun tryReserve(provider: String): Boolean = error("not used")

            override fun settle(
                provider: String,
                charge: Charge,
            ): Unit = error("not used")
        }

    private fun verifyWith(
        guard: QuotaGuard?,
        vararg providers: SlipProvider,
    ) = SlipVerifier
        .builder()
        .providers(providers.toList())
        .quotaGuard(guard)
        .build()
        .verify(SlipRequest(payload = Slips.standard()))

    @Test
    fun `a capped provider next to one that cannot check the slip gives ERROR`() {
        for (order in listOf(listOf("capped", "refuses"), listOf("refuses", "capped"))) {
            val providers =
                order.map { name ->
                    FakeProvider(name) { if (name == "refuses") ProviderOutcome.unsupported() else verified() }
                }
            val result = verifyWith(cappedFor("capped"), *providers.toTypedArray())
            assertEquals(VerificationStatus.ERROR, result.status, "$order")
            assertTrue(result.hasReason(ReasonCode.QUOTA_CAPPED))
            assertTrue(result.hasReason(ReasonCode.PROVIDER_UNSUPPORTED_SLIP_TYPE))
            assertEquals(0, providers.first { it.name == "capped" }.calls.get())
        }
    }

    @Test
    fun `without a cap the status for unsupported or capped slips is unchanged`() {
        val refuses = FakeProvider("refuses") { ProviderOutcome.unsupported() }
        val onlyUnsupported = verifyWith(cappedFor(), refuses)
        assertEquals(VerificationStatus.UNVERIFIED, onlyUnsupported.status)
        assertFalse(onlyUnsupported.hasReason(ReasonCode.QUOTA_CAPPED))
        val onlyCapped = verifyWith(cappedFor("p"), FakeProvider("p") { verified() })
        assertEquals(VerificationStatus.ERROR, onlyCapped.status)
        assertEquals(listOf(ReasonCode.QUOTA_CAPPED), onlyCapped.reasons)
        val noType = verifyWith(null, FakeProvider("p", setOf(SlipType.TRUEMONEY)) { verified() })
        assertEquals(VerificationStatus.UNVERIFIED, noType.status)
    }

    // ---- P3-4: a reservation is settled even when the provider throws past safeVerify ----

    @Test
    fun `a provider throwing an Error or a checked exception still settles its reservation`() {
        val failures: List<() -> Throwable> = listOf({ IOException("synthetic") }, { AssertionError("synthetic") })
        for (failure in failures) {
            val charges = mutableListOf<Charge>()
            val guard =
                object : ReservationQuotaGuard {
                    override fun reserve(provider: String): QuotaReservation = QuotaReservation { charges += it }

                    override fun tryReserve(provider: String): Boolean = error("not used")

                    override fun settle(
                        provider: String,
                        charge: Charge,
                    ): Unit = error("not used")
                }
            val expected = failure()
            val provider = FakeProvider("p") { throw expected }
            val thrown = assertFailsWith<Throwable> { verifyWith(guard, provider) }
            assertEquals(expected, thrown)
            assertEquals(listOf(Charge.UNKNOWN), charges, expected.javaClass.simpleName)
        }
    }

    private fun settlingWith(onSettle: (Charge) -> Unit) =
        object : ReservationQuotaGuard {
            override fun reserve(provider: String): QuotaReservation = QuotaReservation { onSettle(it) }

            override fun tryReserve(provider: String): Boolean = error("not used")

            override fun settle(
                provider: String,
                charge: Charge,
            ): Unit = error("not used")
        }

    @Test
    fun `a failing settlement never hides the provider's own throwable`() {
        val providerFailures: List<() -> Throwable> = listOf({ AssertionError("provider") }, { IOException("provider") })
        val settleFailures: List<() -> Throwable> =
            listOf({ AssertionError("settle") }, { IOException("settle") }, { IllegalStateException("settle") })
        for (providerFailure in providerFailures) {
            for (settleFailure in settleFailures) {
                val primary = providerFailure()
                val secondary = settleFailure()
                val guard = settlingWith { throw secondary }
                val thrown = assertFailsWith<Throwable> { verifyWith(guard, FakeProvider("p") { throw primary }) }
                val label = "${primary.javaClass.simpleName} then ${secondary.javaClass.simpleName}"
                assertSame(primary, thrown, label)
                assertEquals(listOf(secondary), thrown.suppressed.toList(), label)
            }
        }
    }

    @Test
    fun `a settlement rethrowing the provider's own throwable does not suppress it into itself`() {
        val shared = AssertionError("shared")
        val charges = mutableListOf<Charge>()
        val guard =
            settlingWith {
                charges += it
                throw shared
            }
        val thrown = assertFailsWith<AssertionError> { verifyWith(guard, FakeProvider("p") { throw shared }) }
        assertSame(shared, thrown)
        assertTrue(thrown.suppressed.isEmpty())
        assertEquals(listOf(Charge.UNKNOWN), charges)
    }

    @Test
    fun `a legacy guard is settled once with UNKNOWN when the provider throws an Error`() {
        val settled = mutableListOf<Charge>()
        val guard =
            object : QuotaGuard {
                override fun tryReserve(provider: String): Boolean = true

                override fun settle(
                    provider: String,
                    charge: Charge,
                ) {
                    settled += charge
                }
            }
        assertFailsWith<StackOverflowError> { verifyWith(guard, FakeProvider("p") { throw StackOverflowError() }) }
        assertEquals(listOf(Charge.UNKNOWN), settled)
    }

    @Test
    fun `normal answers settle exactly once with their own charge`() {
        val charges = mutableListOf<Charge>()
        val guard =
            object : ReservationQuotaGuard {
                override fun reserve(provider: String): QuotaReservation = QuotaReservation { charges += it }

                override fun tryReserve(provider: String): Boolean = error("not used")

                override fun settle(
                    provider: String,
                    charge: Charge,
                ): Unit = error("not used")
            }
        val outcomes =
            listOf(
                ProviderOutcome.notFound(Charge.NO),
                ProviderOutcome.unavailable(ReasonCode.PROVIDER_TIMEOUT),
                verified(),
            )
        for (outcome in outcomes) {
            charges.clear()
            verifyWith(guard, FakeProvider("p") { error("runtime failures still become PROVIDER_ERROR") })
            assertEquals(listOf(Charge.UNKNOWN), charges)
            charges.clear()
            verifyWith(guard, FakeProvider("p") { outcome })
            assertEquals(listOf(outcome.charge), charges)
        }
    }
}

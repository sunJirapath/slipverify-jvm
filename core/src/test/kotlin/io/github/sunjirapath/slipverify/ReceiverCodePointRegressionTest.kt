package io.github.sunjirapath.slipverify

import java.math.BigDecimal
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ReceiverCodePointRegressionTest {
    private fun verify(
        expected: String,
        actual: String,
    ): SlipVerificationResult {
        val provider = FakeProvider("cp") { verified(receiverName = actual) }
        return SlipVerifier.builder().provider(provider).build().verify(
            SlipRequest(
                payload = Slips.standard(),
                expectedAmount = BigDecimal("150.00"),
                expectedReceiver = ReceiverRule("1234", expected),
            ),
        )
    }

    @Test
    fun `letters outside the BMP are not dropped, so different names do not collapse`() {
        // U+20000 and U+20001 (CJK Extension B, assigned since Unicode 3.1, so every supported JDK knows them).
        val cases =
            listOf(
                "Alex𠀀" to "Alex𠀁",
                "𠀀田" to "田",
            )
        for ((expected, actual) in cases) {
            assertFalse(ReceiverMatcher.nameMatches(expected, actual), "$expected vs $actual")
            val result = verify(expected, actual)
            assertEquals(VerificationStatus.INVALID, result.status, "$expected vs $actual")
            assertTrue(ReasonCode.RECEIVER_MISMATCH in result.reasons)
        }
        assertTrue(ReceiverMatcher.nameMatches("Alex𠀀", "ALEX𠀀 Co"))
    }

    @Test
    fun `characters a JDK does not know yet keep names apart instead of vanishing`() {
        // Georgian Mtavruli (Unicode 11) is unassigned on JDK 11 and a letter on JDK 17+: different letters must
        // never match on any of them.
        assertFalse(ReceiverMatcher.nameMatches("AlexᲐ", "AlexᲑ"))
        assertFalse(ReceiverMatcher.nameMatches("Ანა", "Ინა"))
        assertEquals(VerificationStatus.INVALID, verify("AlexᲐ", "AlexᲑ").status)
    }

    @Test
    fun `separators, punctuation and symbols are still ignored`() {
        assertTrue(ReceiverMatcher.nameMatches("Somchai-Jaidee", "SOMCHAI JAIDEE"))
        assertTrue(ReceiverMatcher.nameMatches("A&B (Thailand) Co., Ltd.", "A B Thailand Co Ltd"))
        assertTrue(ReceiverMatcher.nameMatches("สมชาย​ใจดี", "สมชาย ใจดี"))
    }
}

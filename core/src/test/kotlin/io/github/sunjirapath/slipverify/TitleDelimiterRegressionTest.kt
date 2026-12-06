package io.github.sunjirapath.slipverify

import java.math.BigDecimal
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The whole-word title rule accepted only a space or a dot after an English title. "Mr," kept its letters: a
 * title-only rule "Mr," then matched any name containing "mr", and "Mr, John Smith" no longer matched "John Smith".
 */
class TitleDelimiterRegressionTest {
    @Test
    fun `a title-only rule ending in a comma never matches a name that contains its letters`() {
        assertFalse(ReceiverMatcher.nameMatches("Mr,", "Amr Khan"))
        val provider = FakeProvider("title") { verified(receiverName = "Amr Khan") }
        val result =
            SlipVerifier.builder().provider(provider).build().verify(
                SlipRequest(
                    payload = Slips.standard(),
                    expectedAmount = BigDecimal("150.00"),
                    expectedReceiver = ReceiverRule("1234", "Mr,"),
                ),
            )
        assertEquals(VerificationStatus.INVALID, result.status)
        assertTrue(ReasonCode.RECEIVER_MISMATCH in result.reasons)
    }

    @Test
    fun `a title followed by any punctuation is still a title`() {
        assertTrue(ReceiverMatcher.nameMatches("Mr, John Smith", "John Smith Doe"))
        assertTrue(ReceiverMatcher.nameMatches("Ms-Jane Doe", "JANE DOE"))
        assertTrue(ReceiverMatcher.nameMatches("Mrs/Jane Doe", "Jane Doe"))
        // Letters and digits after the title letters still mean it is part of the name.
        assertFalse(ReceiverMatcher.nameMatches("Missy", "Y. Tan"))
        assertFalse(ReceiverMatcher.nameMatches("Mr1", "Smith"), "'mr1' is not a title, so it stays in the name")
    }
}

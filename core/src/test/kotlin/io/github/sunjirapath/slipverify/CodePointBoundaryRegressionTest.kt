package io.github.sunjirapath.slipverify

import java.math.BigDecimal
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Review of the code-point change: the title boundary and the 3-letter partial-name minimum count code points. */
class CodePointBoundaryRegressionTest {
    private fun status(
        expected: String,
        actual: String,
    ): VerificationStatus {
        val provider = FakeProvider("cp") { verified(receiverName = actual) }
        return SlipVerifier
            .builder()
            .provider(provider)
            .build()
            .verify(
                SlipRequest(
                    payload = Slips.standard(),
                    expectedAmount = BigDecimal("150.00"),
                    expectedReceiver = ReceiverRule("1234", expected),
                ),
            ).status
    }

    @Test
    fun `a letter outside the BMP after title letters is part of the name, not a delimiter`() {
        assertFalse(ReceiverMatcher.nameMatches("Mr\uD840\uDC00\u7530", "\uD840\uDC00\u7530"))
        assertEquals(VerificationStatus.INVALID, status("Mr\uD840\uDC00\u7530", "\uD840\uDC00\u7530"))
    }

    @Test
    fun `a partial provider name needs three letters, not three chars`() {
        // "𠀀田" is two letters in three UTF-16 chars.
        assertFalse(ReceiverMatcher.nameMatches("\u674E\uD840\uDC00\u7530", "\uD840\uDC00\u7530"))
        assertEquals(VerificationStatus.INVALID, status("\u674E\uD840\uDC00\u7530", "\uD840\uDC00\u7530"))
        assertTrue(ReceiverMatcher.nameMatches("\u674E\uD840\uDC00\u7530\u5B50", "\uD840\uDC00\u7530\u5B50"))
    }

    @Test
    fun `a name with an unpaired surrogate never matches half of a letter`() {
        assertFalse(ReceiverMatcher.nameMatches("\u7530\u4E2D\uD840\uDC00\u5B50", "\u7530\u4E2D\uD840"))
        assertFalse(ReceiverMatcher.nameMatches("\u7530\u4E2D\uD840", "\u7530\u4E2D\uD840"))
        assertEquals(VerificationStatus.INVALID, status("\u7530\u4E2D\uD840\uDC00\u5B50", "\u7530\u4E2D\uD840"))
    }

    @Test
    fun `surrogate halves separated by dropped characters do not join into a letter`() {
        assertFalse(ReceiverMatcher.nameMatches("\uD840\uDC00", "\uD840.\uDC00"))
        assertFalse(ReceiverMatcher.nameMatches("\uD840 \uDC00\u7530", "\uD840\uDC00\u7530"))
        assertEquals(VerificationStatus.INVALID, status("\uD840\uDC00\u7530", "\uD840.\uDC00\u7530"))
    }
}

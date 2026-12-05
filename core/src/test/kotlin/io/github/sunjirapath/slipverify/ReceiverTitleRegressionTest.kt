package io.github.sunjirapath.slipverify

import kotlin.test.Test
import kotlin.test.assertEquals

class ReceiverTitleRegressionTest {
    @Test
    fun `latin titles are stripped only as whole words`() {
        val cases =
            listOf(
                // Names that merely start with a title's letters keep them.
                Triple("Missy", "Y. Tan", false),
                Triple("Missy Lee", "Kylee Wong", false),
                Triple("Msomething", "Something Else", false),
                Triple("Mrsmith", "Mith Co", false),
                Triple("Missy", "MISSY K.", true),
                // Real titles followed by a space, a dot or nothing are still dropped.
                Triple("Mr. Smith", "SMITH J", true),
                Triple("Mr.Smith", "smith", true),
                Triple("Miss Smith", "Smith", true),
                Triple("Mrs Smith", "MRS. SMITH", true),
                Triple("Ms. Smith", "Smith", true),
                Triple("MS Smith", "smith", true),
                Triple("Mr Smith", "Mr Jones", false),
            )
        for ((want, have, expected) in cases) {
            assertEquals(expected, ReceiverMatcher.nameMatches(want, have), "$want vs $have")
        }
        assertEquals(false, ReceiverMatcher.nameMatches("Mr", "Mr"), "a bare title is not a name")
        assertEquals(false, ReceiverMatcher.nameMatches("Miss", "Miss."), "a bare title is not a name")
    }

    @Test
    fun `thai titles keep their prefix behaviour`() {
        val cases =
            listOf(
                Triple("นายสมชาย", "สมชาย ใจดี", true),
                Triple("นาย สมชาย", "สมชาย", true),
                Triple("น.ส. สมหญิง", "สมหญิง รักดี", true),
                Triple("นางสาวสมหญิง", "สมหญิง", true),
                Triple("นางสมศรี", "สมศรี", true),
                Triple("นางสาวสมหญิง", "สมศรี", false),
            )
        for ((want, have, expected) in cases) {
            assertEquals(expected, ReceiverMatcher.nameMatches(want, have), "$want vs $have")
        }
    }
}

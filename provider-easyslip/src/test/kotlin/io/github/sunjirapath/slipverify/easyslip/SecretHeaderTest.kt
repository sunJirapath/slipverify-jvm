package io.github.sunjirapath.slipverify.easyslip

import java.net.URI
import java.net.http.HttpRequest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SecretHeaderTest {
    private fun builder() = HttpRequest.newBuilder(URI.create("http://localhost/"))

    @Test
    fun `a refused header value is reported without the value or the JDK cause`() {
        val e = assertFailsWith<IllegalArgumentException> { builder().secretHeader("Authorization", "Bearer leak-check-7Q2\n") }
        assertNull(e.cause)
        assertFalse(e.stackTraceToString().contains("leak"))
        assertTrue(e.message.orEmpty().contains("Authorization"))
    }

    @Test
    fun `an accepted value is set as usual`() {
        val request = builder().secretHeader("Authorization", "Bearer plain-key").GET().build()
        assertEquals(listOf("Bearer plain-key"), request.headers().allValues("Authorization"))
    }

    @Test
    fun `the config rule never accepts what the JDK refuses`() {
        val samples = (0..0x200).map { "a${it.toChar()}b" }
        for (value in samples) {
            val jdk = runCatching { builder().header("x", value) }.isSuccess
            val code = value[1].code
            // U+00FF is accepted by newer JDKs but refused by JDK 11; the rule refuses it everywhere.
            if (code == 0xFF) {
                assertFalse(isHeaderValue(value), "U+%04X".format(code))
            } else {
                assertEquals(jdk, isHeaderValue(value), "U+%04X".format(code))
            }
        }
    }
}

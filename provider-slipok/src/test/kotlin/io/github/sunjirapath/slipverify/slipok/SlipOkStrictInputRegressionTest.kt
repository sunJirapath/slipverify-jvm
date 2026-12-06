package io.github.sunjirapath.slipverify.slipok

import com.github.tomakehurst.wiremock.WireMockServer
import com.github.tomakehurst.wiremock.client.WireMock.aResponse
import com.github.tomakehurst.wiremock.client.WireMock.get
import com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo
import com.github.tomakehurst.wiremock.core.WireMockConfiguration.options
import java.time.Duration
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class SlipOkStrictInputRegressionTest {
    private lateinit var server: WireMockServer
    private val path = "/api/line/apikey/BRANCH1/quota"

    @BeforeTest
    fun start() {
        server = WireMockServer(options().dynamicPort()).also { it.start() }
    }

    @AfterTest
    fun stop() = server.stop()

    private fun quotaFor(data: String): SlipOkQuota? {
        server.resetAll()
        server.stubFor(
            get(urlEqualTo(path)).willReturn(aResponse().withStatus(200).withBody("""{"success":true,"data":$data}""")),
        )
        val config = SlipOkConfig("secret-key", "BRANCH1", "http://localhost:${server.port()}/api/line/apikey", Duration.ofSeconds(5))
        return SlipOkProvider(config).quota()
    }

    @Test
    fun `a present but unreadable optional count is a malformed answer, not zero`() {
        for (bad in listOf("\"broken\"", "false", "[1]", "{}", "\"1e2147483648\"")) {
            assertNull(quotaFor("""{"quota":5,"overQuota":$bad}"""), "overQuota=$bad")
            assertNull(quotaFor("""{"quota":5,"specialQuota":$bad}"""), "specialQuota=$bad")
        }
        val absent = assertNotNull(quotaFor("""{"quota":5,"overQuota":null}"""))
        assertEquals(0, absent.overQuota)
        assertEquals(0, absent.specialRemaining)
    }

    @Test
    fun `branchId accepts ASCII only, the same on every JDK`() {
        for (branch in listOf("B\u0E01", "12\u0663", "B\u1C90", "\u00C9")) {
            assertFailsWith<IllegalArgumentException>(branch) { SlipOkConfig("k", branch) }
        }
        assertEquals("Ab-1_2", SlipOkConfig("k", "Ab-1_2").branchId)
    }
}

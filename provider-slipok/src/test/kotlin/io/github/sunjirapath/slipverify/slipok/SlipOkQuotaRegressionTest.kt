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
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** P3-6: quota counts are read exactly; a value that does not fit an Int is a malformed answer, not a wrapped one. */
class SlipOkQuotaRegressionTest {
    private lateinit var server: WireMockServer
    private val path = "/api/line/apikey/BRANCH1/quota"

    @BeforeTest
    fun start() {
        server = WireMockServer(options().dynamicPort()).also { it.start() }
    }

    @AfterTest
    fun stop() = server.stop()

    private fun quotaFor(data: String): SlipOkQuota? {
        server.stubFor(
            get(urlEqualTo(path)).willReturn(aResponse().withStatus(200).withBody("""{"success":true,"data":$data}""")),
        )
        val config = SlipOkConfig("secret-key", "BRANCH1", "http://localhost:${server.port()}/api/line/apikey", Duration.ofSeconds(5))
        return SlipOkProvider(config).quota()
    }

    @Test
    fun `a remaining quota beyond Int is not wrapped into a small or negative number`() {
        assertNull(quotaFor("""{"quota":4294967297,"overQuota":0}"""), "4294967297.toInt() would be 1")
        assertNull(quotaFor("""{"quota":2147483648,"overQuota":0}"""), "2147483648.toInt() would be negative")
        assertNull(quotaFor("""{"quota":1e20}"""))
    }

    @Test
    fun `a fractional count is a malformed answer, not a truncated one`() {
        assertNull(quotaFor("""{"quota":10.7,"overQuota":0}"""), "10.7 must not read as 10 slips left")
        assertNull(quotaFor("""{"quota":5,"overQuota":1.5}"""))
        assertNull(quotaFor("""{"quota":5,"specialQuota":99999999999}"""))
    }

    @Test
    fun `whole numbers still parse, including a trailing zero fraction and the Int limits`() {
        val q = assertNotNull(quotaFor("""{"quota":12.0,"overQuota":3,"specialQuota":2147483647}"""))
        assertEquals(12, q.remaining)
        assertEquals(3, q.overQuota)
        assertEquals(Int.MAX_VALUE, q.specialRemaining)
        val missing = assertNotNull(quotaFor("""{"quota":0}"""))
        assertEquals(0, missing.remaining)
        assertEquals(0, missing.overQuota)
        assertEquals(0, missing.specialRemaining)
    }
}

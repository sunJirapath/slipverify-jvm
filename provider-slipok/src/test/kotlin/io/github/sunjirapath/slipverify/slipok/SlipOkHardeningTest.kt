package io.github.sunjirapath.slipverify.slipok

import com.github.tomakehurst.wiremock.WireMockServer
import com.github.tomakehurst.wiremock.client.WireMock.aResponse
import com.github.tomakehurst.wiremock.client.WireMock.get
import com.github.tomakehurst.wiremock.client.WireMock.post
import com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo
import com.github.tomakehurst.wiremock.core.WireMockConfiguration.options
import io.github.sunjirapath.promptparse.SlipVerify
import io.github.sunjirapath.slipverify.Charge
import io.github.sunjirapath.slipverify.ProviderOutcome
import io.github.sunjirapath.slipverify.ProviderOutcomeKind
import io.github.sunjirapath.slipverify.ProviderQuery
import io.github.sunjirapath.slipverify.ReasonCode
import io.github.sunjirapath.slipverify.SlipProvider
import io.github.sunjirapath.slipverify.SlipRequest
import io.github.sunjirapath.slipverify.SlipType
import io.github.sunjirapath.slipverify.SlipVerifier
import io.github.sunjirapath.slipverify.VerificationStatus
import io.github.sunjirapath.slipverify.VerifiedSlip
import java.math.BigDecimal
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Regression tests for the P2 review findings on the SlipOK provider. */
class SlipOkHardeningTest {
    private lateinit var server: WireMockServer
    private val payload = SlipVerify.build("004", "SYNTH0003")
    private val path = "/api/line/apikey/BRANCH1"

    @BeforeTest
    fun start() {
        server = WireMockServer(options().dynamicPort()).also { it.start() }
    }

    @AfterTest
    fun stop() = server.stop()

    private fun base() = "http://localhost:${server.port()}/api/line/apikey"

    private fun provider(key: String = "slipok-test-key") = SlipOkProvider(SlipOkConfig(key, "BRANCH1", base()))

    private fun query() = ProviderQuery(SlipType.BOT_STANDARD, payload, null, null)

    private fun reply(
        status: Int,
        body: String,
    ) = aResponse().withStatus(status).withHeader("Content-Type", "application/json").withBody(body)

    private fun success(dataSuccess: String?) = """{"success":true,"data":{${dataSuccess?.let { "\"success\":$it," } ?: ""}"amount":150.00,"transRef":"SYNTH0003"}}"""

    // ---- P2-1: the API key never reaches an exception message ----

    @Test
    fun `a key the JDK would refuse in a header fails without the key in any message`() {
        val secret = "leak-check-7Q2"
        for (key in listOf("$secret\n", "$secret\r\n", "leak\u0000check-7Q2", "leak\u007Fcheck-7Q2", "leakกcheck-7Q2")) {
            // Before the fix the config was accepted and every request threw the JDK's error, which quotes the value.
            val failure =
                runCatching {
                    SlipOkProvider(SlipOkConfig(key, "BRANCH1", base())).verify(query())
                    SlipOkProvider(SlipOkConfig(key, "BRANCH1", base())).quota()
                }.exceptionOrNull()
            val e = assertNotNull(failure, "rejected: ${key.length}")
            assertTrue(e is IllegalArgumentException)
            for (t in generateSequence<Throwable>(e) { it.cause }) {
                assertFalse(t.message.orEmpty().contains("leak"))
                assertFalse(t.toString().contains("leak"))
                assertFalse(t.stackTraceToString().contains("leak"))
            }
        }
        assertEquals(0, server.allServeEvents.size)
    }

    @Test
    fun `keys the JDK accepts are still accepted and sent`() {
        // Same rule as the JDK 17+ header check: tab, space and visible Latin-1 characters stay valid.
        for (key in listOf("key with space", "key\twith-tab", "café-key", " padded ")) {
            assertFalse(SlipOkConfig(key, "BRANCH1").toString().contains(key))
        }
        server.stubFor(post(urlEqualTo(path)).willReturn(reply(200, success(null))))
        assertEquals(ProviderOutcomeKind.VERIFIED, provider("key with space").verify(query()).kind)
    }

    // ---- P2-2: an undocumented code on a 5xx keeps the fallback going ----

    @Test
    fun `an undocumented code on a server error is unavailable, not a rejection`() {
        for (status in listOf(500, 502, 503)) {
            for (code in listOf("9999", "\"E_INTERNAL\"")) {
                server.resetAll()
                server.stubFor(post(urlEqualTo(path)).willReturn(reply(status, """{"code":$code,"message":"m"}""")))
                val out = provider().verify(query())
                assertEquals(ProviderOutcomeKind.UNAVAILABLE, out.kind, "$code/$status")
                assertEquals(ReasonCode.PROVIDER_ERROR, out.reason)
                assertEquals(Charge.UNKNOWN, out.charge)
            }
        }
        // Documented codes keep their meaning whatever the status, and 4xx unknown codes still stop the chain.
        server.resetAll()
        server.stubFor(post(urlEqualTo(path)).willReturn(reply(503, """{"code":1007,"message":"m"}""")))
        assertEquals(ProviderOutcomeKind.NOT_FOUND, provider().verify(query()).kind)
        server.resetAll()
        server.stubFor(post(urlEqualTo(path)).willReturn(reply(400, """{"code":9999,"message":"m"}""")))
        assertEquals(ProviderOutcomeKind.REJECTED, provider().verify(query()).kind)
    }

    @Test
    fun `the verifier moves on to the next provider after a 5xx with an undocumented code`() {
        server.stubFor(post(urlEqualTo(path)).willReturn(reply(503, """{"code":9999,"message":"m"}""")))
        val backup =
            object : SlipProvider {
                override val name = "backup"

                override fun supports(type: SlipType) = true

                override fun verify(query: ProviderQuery) = ProviderOutcome.verified(VerifiedSlip(BigDecimal("150.00"), transRef = "SYNTH0003", sendingBank = "004"))
            }
        val result =
            SlipVerifier
                .builder()
                .provider(provider())
                .provider(backup)
                .build()
                .verify(SlipRequest(payload = payload))
        assertEquals(VerificationStatus.VALID, result.status)
        assertEquals("backup", result.providerName)
    }

    // ---- P2-3: an explicit data.success=false is not a confirmation ----

    @Test
    fun `data success false is unavailable while a missing flag is still accepted`() {
        server.stubFor(post(urlEqualTo(path)).willReturn(reply(200, success("false"))))
        val refused = provider().verify(query())
        assertEquals(ProviderOutcomeKind.UNAVAILABLE, refused.kind)
        assertEquals(ReasonCode.PROVIDER_ERROR, refused.reason)
        for (flag in listOf(null, "true")) {
            server.resetAll()
            server.stubFor(post(urlEqualTo(path)).willReturn(reply(200, success(flag))))
            assertEquals(ProviderOutcomeKind.VERIFIED, provider().verify(query()).kind, "data.success=$flag")
        }
    }

    @Test
    fun `quota still works with a valid key`() {
        server.stubFor(
            get(urlEqualTo("$path/quota")).willReturn(reply(200, """{"success":true,"data":{"quota":42,"overQuota":0}}""")),
        )
        assertEquals(42, assertNotNull(provider().quota()).remaining)
    }
}

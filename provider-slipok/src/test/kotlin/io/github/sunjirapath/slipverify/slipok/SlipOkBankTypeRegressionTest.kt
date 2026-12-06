package io.github.sunjirapath.slipverify.slipok

import com.github.tomakehurst.wiremock.WireMockServer
import com.github.tomakehurst.wiremock.client.WireMock.aResponse
import com.github.tomakehurst.wiremock.client.WireMock.post
import com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo
import com.github.tomakehurst.wiremock.core.WireMockConfiguration.options
import io.github.sunjirapath.promptparse.SlipVerify
import io.github.sunjirapath.slipverify.ProviderOutcomeKind
import io.github.sunjirapath.slipverify.ProviderQuery
import io.github.sunjirapath.slipverify.SlipRequest
import io.github.sunjirapath.slipverify.SlipType
import io.github.sunjirapath.slipverify.SlipVerifier
import io.github.sunjirapath.slipverify.VerificationStatus
import java.math.BigDecimal
import java.time.Duration
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

/** A boolean `sendingBank` must not read as "no bank given", which would skip the verifier's bank comparison. */
class SlipOkBankTypeRegressionTest {
    private lateinit var server: WireMockServer
    private val payload = SlipVerify.build("004", "SYNTH0002")
    private val path = "/api/line/apikey/BRANCH1"

    @BeforeTest
    fun start() {
        server = WireMockServer(options().dynamicPort()).also { it.start() }
    }

    @AfterTest
    fun stop() = server.stop()

    private fun provider() = SlipOkProvider(SlipOkConfig("slipok-key", "BRANCH1", "http://localhost:${server.port()}/api/line/apikey", Duration.ofSeconds(5)))

    private fun body(bank: String) = """{"success":true,"data":{"success":true,"sendingBank":$bank,"transRef":"SYNTH0002","amount":150.00}}"""

    private fun stub(bank: String) {
        server.resetAll()
        server.stubFor(post(urlEqualTo(path)).willReturn(aResponse().withStatus(200).withBody(body(bank))))
    }

    @Test
    fun `a boolean sendingBank is not a confirmation`() {
        for (bank in listOf("false", "true")) {
            stub(bank)
            assertEquals(ProviderOutcomeKind.UNAVAILABLE, provider().verify(ProviderQuery(SlipType.BOT_STANDARD, payload, null, null)).kind)
            stub(bank)
            val result =
                SlipVerifier
                    .builder()
                    .provider(provider())
                    .build()
                    .verify(SlipRequest(payload = payload, expectedAmount = BigDecimal("150")))
            assertNotEquals(VerificationStatus.VALID, result.status, bank)
        }
    }

    @Test
    fun `a string or missing sendingBank is unchanged`() {
        stub("\"004\"")
        assertEquals(ProviderOutcomeKind.VERIFIED, provider().verify(ProviderQuery(SlipType.BOT_STANDARD, payload, null, null)).kind)
        server.resetAll()
        server.stubFor(post(urlEqualTo(path)).willReturn(aResponse().withStatus(200).withBody(body("\"004\"").replace("\"sendingBank\":\"004\",", ""))))
        assertEquals(ProviderOutcomeKind.VERIFIED, provider().verify(ProviderQuery(SlipType.BOT_STANDARD, payload, null, null)).kind)
    }
}

package io.github.sunjirapath.slipverify.easyslip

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
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

/** A boolean sender bank id must not read as "no bank given", which would skip the verifier's bank comparison. */
class EasySlipBankTypeRegressionTest {
    private lateinit var server: WireMockServer
    private val payload = SlipVerify.build("004", "SYNTH0001")

    @BeforeTest
    fun start() {
        server = WireMockServer(options().dynamicPort()).also { it.start() }
    }

    @AfterTest
    fun stop() = server.stop()

    private fun provider() = EasySlipProvider(EasySlipConfig("easyslip-key", "http://localhost:${server.port()}/v2"))

    private fun stub(bankId: String) {
        server.resetAll()
        val body = """{"success":true,"data":{"rawSlip":{"transRef":"SYNTH0001","amount":{"amount":150.00},"sender":{"bank":{"id":$bankId}}}}}"""
        server.stubFor(post(urlEqualTo("/v2/verify/bank")).willReturn(aResponse().withStatus(200).withBody(body)))
    }

    @Test
    fun `a boolean sender bank id is not a confirmation`() {
        for (bankId in listOf("false", "true")) {
            stub(bankId)
            assertEquals(ProviderOutcomeKind.UNAVAILABLE, provider().verify(ProviderQuery(SlipType.BOT_STANDARD, payload, null, null)).kind)
            stub(bankId)
            val result =
                SlipVerifier
                    .builder()
                    .provider(provider())
                    .build()
                    .verify(SlipRequest(payload = payload, expectedAmount = BigDecimal("150")))
            assertNotEquals(VerificationStatus.VALID, result.status, bankId)
        }
    }

    @Test
    fun `a string sender bank id still verifies`() {
        stub("\"004\"")
        assertEquals(ProviderOutcomeKind.VERIFIED, provider().verify(ProviderQuery(SlipType.BOT_STANDARD, payload, null, null)).kind)
    }
}

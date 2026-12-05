package io.github.sunjirapath.slipverify.easyslip

import com.github.tomakehurst.wiremock.WireMockServer
import com.github.tomakehurst.wiremock.client.WireMock.aResponse
import com.github.tomakehurst.wiremock.client.WireMock.post
import com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo
import com.github.tomakehurst.wiremock.core.WireMockConfiguration.options
import io.github.sunjirapath.promptparse.SlipVerify
import io.github.sunjirapath.slipverify.ProviderOutcomeKind
import io.github.sunjirapath.slipverify.ProviderQuery
import io.github.sunjirapath.slipverify.ReasonCode
import io.github.sunjirapath.slipverify.SlipType
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Regression tests for the P2 review findings on the EasySlip provider. */
class EasySlipHardeningTest {
    private lateinit var server: WireMockServer
    private val payload = SlipVerify.build("004", "SYNTH0004")

    @BeforeTest
    fun start() {
        server = WireMockServer(options().dynamicPort()).also { it.start() }
    }

    @AfterTest
    fun stop() = server.stop()

    private fun url() = "http://localhost:${server.port()}/v2"

    private fun provider(
        checkDuplicate: Boolean,
        key: String = "easyslip-test-key",
    ) = EasySlipProvider(EasySlipConfig(key, url(), checkDuplicate = checkDuplicate))

    private fun bank() = ProviderQuery(SlipType.BOT_STANDARD, payload, null, null)

    private fun trueMoney() = ProviderQuery(SlipType.TRUEMONEY, "tm", byteArrayOf(1, 2, 3), null)

    private fun reply(body: String) = aResponse().withStatus(200).withHeader("Content-Type", "application/json").withBody(body)

    private fun bankBody(duplicate: String?) = """{"success":true,"data":{${field(duplicate)}"rawSlip":{"transRef":"SYNTH0004","amount":{"amount":150.00}}}}"""

    private fun walletBody(duplicate: String?) = """{"success":true,"data":{${field(duplicate)}"amountInSlip":500.00,"rawSlip":{"transactionId":"TM9","amount":500.00}}}"""

    private fun field(duplicate: String?) = duplicate?.let { "\"isDuplicate\":$it," } ?: ""

    // ---- P2-1: the API key never reaches an exception message ----

    @Test
    fun `a key the JDK would refuse in a header fails without the key in any message`() {
        val secret = "leak-check-7Q2"
        for (key in listOf("$secret\n", "$secret\r\n", "leak\u0000check-7Q2", "leak\u007Fcheck-7Q2", "leakกcheck-7Q2")) {
            // Before the fix the config was accepted and every request threw the JDK's error, which quotes the value.
            val failure = runCatching { provider(false, key).verify(bank()) }.exceptionOrNull()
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
    fun `keys the JDK accepts are still accepted`() {
        for (key in listOf("key with space", "key\twith-tab", "café-key", " padded ")) {
            assertFalse(EasySlipConfig(key).toString().contains(key))
        }
    }

    // ---- P2-4: with checkDuplicate on, a missing or mistyped isDuplicate fails safe ----

    @Test
    fun `checkDuplicate without a boolean isDuplicate is unavailable for bank and wallet slips`() {
        for (duplicate in listOf(null, "null", "\"false\"", "0", "{}")) {
            for ((path, body, query) in listOf(
                Triple("/v2/verify/bank", bankBody(duplicate), bank()),
                Triple("/v2/verify/truewallet", walletBody(duplicate), trueMoney()),
            )) {
                server.resetAll()
                server.stubFor(post(urlEqualTo(path)).willReturn(reply(body)))
                val out = provider(checkDuplicate = true).verify(query)
                assertEquals(ProviderOutcomeKind.UNAVAILABLE, out.kind, "$path isDuplicate=$duplicate")
                assertEquals(ReasonCode.PROVIDER_ERROR, out.reason)
            }
        }
    }

    @Test
    fun `a boolean isDuplicate or checkDuplicate off keeps the previous behaviour`() {
        val cases =
            listOf(
                Triple(true, "false", false),
                Triple(true, "true", true),
                Triple(false, null, false),
                Triple(false, "\"true\"", false),
            )
        for ((checkDuplicate, duplicate, flagged) in cases) {
            for ((path, body, query) in listOf(
                Triple("/v2/verify/bank", bankBody(duplicate), bank()),
                Triple("/v2/verify/truewallet", walletBody(duplicate), trueMoney()),
            )) {
                server.resetAll()
                server.stubFor(post(urlEqualTo(path)).willReturn(reply(body)))
                val out = provider(checkDuplicate).verify(query)
                assertEquals(ProviderOutcomeKind.VERIFIED, out.kind, "$path $checkDuplicate/$duplicate")
                assertEquals(flagged, out.slip!!.duplicateAtProvider)
            }
        }
    }
}

package io.github.sunjirapath.slipverify.provider

import io.github.sunjirapath.slipverify.ReasonCode
import java.net.Authenticator
import java.net.CookieHandler
import java.net.ProxySelector
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.util.Optional
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executor
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLParameters
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class JsonAndCancelRegressionTest {
    @Test
    fun `a boolean is a mistyped string field, not the text true or false`() {
        val json = Json.parseObject("""{"receiver":{"name":true,"account":false},"code":1012,"ref":"R1"}""")
        assertNull(Json.string(json, "receiver", "name"))
        assertNull(Json.string(json, "receiver", "account"))
        // Numbers keep their text: SlipOK sends its error codes as numbers.
        assertEquals("1012", Json.string(json, "code"))
        assertEquals("R1", Json.string(json, "ref"))
    }

    /** Returns an already-cancelled future, as a custom client may do. */
    private class CancellingClient : HttpClient() {
        override fun cookieHandler(): Optional<CookieHandler> = Optional.empty()

        override fun connectTimeout(): Optional<Duration> = Optional.empty()

        override fun followRedirects(): Redirect = Redirect.NEVER

        override fun proxy(): Optional<ProxySelector> = Optional.empty()

        override fun sslContext(): SSLContext = SSLContext.getDefault()

        override fun sslParameters(): SSLParameters = SSLParameters()

        override fun authenticator(): Optional<Authenticator> = Optional.empty()

        override fun version(): Version = Version.HTTP_1_1

        override fun executor(): Optional<Executor> = Optional.empty()

        override fun <T> send(
            request: HttpRequest,
            responseBodyHandler: HttpResponse.BodyHandler<T>,
        ): HttpResponse<T> = throw UnsupportedOperationException()

        override fun <T> sendAsync(
            request: HttpRequest,
            responseBodyHandler: HttpResponse.BodyHandler<T>,
        ): CompletableFuture<HttpResponse<T>> = CompletableFuture<HttpResponse<T>>().also { it.cancel(true) }

        override fun <T> sendAsync(
            request: HttpRequest,
            responseBodyHandler: HttpResponse.BodyHandler<T>,
            pushPromiseHandler: HttpResponse.PushPromiseHandler<T>?,
        ): CompletableFuture<HttpResponse<T>> = sendAsync(request, responseBodyHandler)
    }

    @Test
    fun `a cancelled response future gives PROVIDER_ERROR instead of throwing`() {
        val uri = URI.create("https://provider.invalid/verify")
        for (request in listOf(
            HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(1)).build(),
            HttpRequest.newBuilder(uri).build(),
        )) {
            val result = ProviderHttp(CancellingClient()).send(request)
            assertEquals(ReasonCode.PROVIDER_ERROR, result.transportFailure)
            assertEquals(false, result.notSent)
        }
    }
}

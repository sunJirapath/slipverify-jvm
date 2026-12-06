package io.github.sunjirapath.slipverify.provider

import io.github.sunjirapath.slipverify.ReasonCode
import java.io.UncheckedIOException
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
import kotlin.test.assertFalse

/** P3-3: a client that throws instead of returning a future must not make [ProviderHttp.send] throw. */
class ProviderHttpRefusalTest {
    private val secretUrl = "https://provider.invalid/verify?key=leak-check-3Q9"

    /** Throws [failure] from every send method, as a client may do for a request it cannot handle. */
    private class RefusingClient(
        private val failure: () -> RuntimeException,
    ) : HttpClient() {
        var attempts = 0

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
        ): HttpResponse<T> {
            attempts++
            throw failure()
        }

        override fun <T> sendAsync(
            request: HttpRequest,
            responseBodyHandler: HttpResponse.BodyHandler<T>,
        ): CompletableFuture<HttpResponse<T>> {
            attempts++
            throw failure()
        }

        override fun <T> sendAsync(
            request: HttpRequest,
            responseBodyHandler: HttpResponse.BodyHandler<T>,
            pushPromiseHandler: HttpResponse.PushPromiseHandler<T>?,
        ): CompletableFuture<HttpResponse<T>> {
            attempts++
            throw failure()
        }
    }

    @Test
    fun `a client that throws synchronously gives PROVIDER_ERROR without leaking the URL`() {
        val failures: List<() -> RuntimeException> =
            listOf(
                { IllegalArgumentException("unsupported request $secretUrl") },
                { UncheckedIOException(java.io.IOException("refused $secretUrl")) },
                { IllegalStateException("client closed") },
            )
        for (failure in failures) {
            val client = RefusingClient(failure)
            val request = HttpRequest.newBuilder(URI.create(secretUrl)).timeout(Duration.ofSeconds(1)).build()
            val result = ProviderHttp(client).send(request)
            assertEquals(1, client.attempts)
            assertEquals(ReasonCode.PROVIDER_ERROR, result.transportFailure)
            assertFalse(result.notSent, "a custom client's refusal cannot prove that nothing was sent")
            assertEquals(0, result.status)
            assertEquals("", result.body)
            assertFalse(result.toString().contains("leak-check"), result.toString())
        }
    }

    @Test
    fun `a request without a timeout is refused the same way`() {
        val client = RefusingClient { IllegalArgumentException(secretUrl) }
        val result = ProviderHttp(client).send(HttpRequest.newBuilder(URI.create(secretUrl)).build())
        assertEquals(ReasonCode.PROVIDER_ERROR, result.transportFailure)
        assertFalse(result.notSent)
    }
}

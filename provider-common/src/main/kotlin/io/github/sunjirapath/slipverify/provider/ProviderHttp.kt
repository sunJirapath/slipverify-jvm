package io.github.sunjirapath.slipverify.provider

import io.github.sunjirapath.slipverify.ReasonCode
import java.net.ConnectException
import java.net.http.HttpClient
import java.net.http.HttpConnectTimeoutException
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.net.http.HttpTimeoutException
import java.time.Duration
import java.util.concurrent.CancellationException
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/**
 * What came back from one HTTP call. Either [status] and [body] are set, or [transportFailure] says why not.
 * Bodies and URLs never appear in `toString()`: they can carry slip data and API keys.
 */
public class HttpResult private constructor(
    public val status: Int,
    public val body: String,
    public val transportFailure: ReasonCode?,
    /** True when the request provably never reached the server (connection refused or connect timeout). */
    public val notSent: Boolean = false,
) {
    public val isServerError: Boolean get() = status >= SERVER_ERROR_FROM

    override fun toString(): String = "HttpResult(status=$status, failure=$transportFailure)"

    internal companion object {
        private const val SERVER_ERROR_FROM = 500

        fun response(
            status: Int,
            body: String,
        ) = HttpResult(status, body, null)

        fun failure(
            reason: ReasonCode,
            notSent: Boolean = false,
        ) = HttpResult(0, "", reason, notSent)
    }
}

/**
 * Thin wrapper over `java.net.http.HttpClient` shared by provider modules. [send] never throws and maps timeouts
 * and I/O problems to reason codes, without keeping the exception message (it may contain URLs or credentials).
 */
public class ProviderHttp
    @JvmOverloads
    constructor(
        private val client: HttpClient = defaultClient(DEFAULT_CONNECT_TIMEOUT),
    ) {
        public fun send(request: HttpRequest): HttpResult {
            val started = System.nanoTime()
            val cancelled = AtomicBoolean()
            val body = AtomicReference<LimitedBodySubscriber>()
            // Not marked notSent when the client refuses: with a custom client that cannot be proven.
            val response = start(request, body, cancelled) ?: return HttpResult.failure(ReasonCode.PROVIDER_ERROR)

            fun cancel() {
                cancelled.set(true)
                // Cancelling only the response future does not stop a body download on JDK 11.
                body.get()?.cancel()
                response.cancel(true)
            }
            return try {
                val timeout =
                    request
                        .timeout()
                        .orElse(null)
                        ?.coerceAtMost(Duration.ofNanos(Long.MAX_VALUE))
                        ?.toNanos()
                val result =
                    if (timeout == null) {
                        response.get()
                    } else {
                        val remaining = timeout - (System.nanoTime() - started)
                        if (remaining <= 0) throw TimeoutException()
                        response.get(remaining, TimeUnit.NANOSECONDS)
                    }
                HttpResult.response(result.statusCode(), result.body() ?: "")
            } catch (
                @Suppress("SwallowedException") e: TimeoutException,
            ) {
                cancel()
                HttpResult.failure(ReasonCode.PROVIDER_TIMEOUT)
            } catch (
                @Suppress("SwallowedException") e: CancellationException,
            ) {
                // A future cancelled by someone else (a custom client): no answer, and whether it was sent is unknown.
                cancel()
                HttpResult.failure(ReasonCode.PROVIDER_ERROR)
            } catch (e: ExecutionException) {
                when (e.cause) {
                    is HttpConnectTimeoutException -> HttpResult.failure(ReasonCode.PROVIDER_TIMEOUT, notSent = true)
                    is HttpTimeoutException -> HttpResult.failure(ReasonCode.PROVIDER_TIMEOUT)
                    is ConnectException -> HttpResult.failure(ReasonCode.PROVIDER_ERROR, notSent = true)
                    else -> HttpResult.failure(ReasonCode.PROVIDER_ERROR)
                }
            } catch (
                @Suppress("SwallowedException") e: InterruptedException,
            ) {
                cancel()
                Thread.currentThread().interrupt()
                HttpResult.failure(ReasonCode.PROVIDER_ERROR)
            }
        }

        /**
         * Starts the call with a size-limited body that [body] exposes for cancellation (cancelled at once if
         * [cancelled] is already set). Returns `null` when the client refused the request outright (it threw instead
         * of returning a future); the message is dropped because it may quote the URL.
         */
        private fun start(
            request: HttpRequest,
            body: AtomicReference<LimitedBodySubscriber>,
            cancelled: AtomicBoolean,
        ): CompletableFuture<HttpResponse<String>>? {
            val handler =
                HttpResponse.BodyHandler { info ->
                    LimitedBodySubscriber(HttpResponse.BodyHandlers.ofString().apply(info), MAX_BODY_BYTES).also {
                        body.set(it)
                        if (cancelled.get()) it.cancel()
                    }
                }
            return try {
                client.sendAsync(request, handler)
            } catch (
                @Suppress("TooGenericExceptionCaught", "SwallowedException") e: RuntimeException,
            ) {
                null
            }
        }

        public companion object {
            private const val MAX_BODY_BYTES = 2_000_000L
            private val DEFAULT_CONNECT_TIMEOUT: Duration = Duration.ofSeconds(5)

            /** A client that never follows redirects, so a key header cannot be forwarded to another host. */
            @JvmStatic
            public fun defaultClient(connectTimeout: Duration): HttpClient =
                HttpClient
                    .newBuilder()
                    .connectTimeout(connectTimeout)
                    .followRedirects(HttpClient.Redirect.NEVER)
                    .build()
        }
    }

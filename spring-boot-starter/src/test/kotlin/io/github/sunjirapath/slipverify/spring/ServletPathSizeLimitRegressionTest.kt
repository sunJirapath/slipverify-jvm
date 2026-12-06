package io.github.sunjirapath.slipverify.spring

import org.springframework.boot.SpringApplication
import org.springframework.boot.autoconfigure.EnableAutoConfiguration
import org.springframework.context.annotation.Configuration
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import kotlin.test.Test
import kotlin.test.assertEquals

@Configuration
@EnableAutoConfiguration
open class ServletPathTestApp

/**
 * The size-limit filter was registered for `slipverify.web.path` only. With `spring.mvc.servlet.path=/api` the
 * endpoint moves to `/api/slips/verify`, the filter pattern no longer matched, and oversized bodies were read.
 * Runs a real embedded server, because the servlet-path mapping is done by the container.
 */
class ServletPathSizeLimitRegressionTest {
    private fun post(
        path: String,
        vararg props: String,
    ): HttpResponse<String> {
        val ctx =
            SpringApplication(ServletPathTestApp::class.java).run(
                "--server.port=0",
                "--slipverify.web.enabled=true",
                "--slipverify.web.max-request-bytes=50",
                *props,
            )
        try {
            // getWebServer() lives on a Boot-version-specific type; reflection keeps the test independent of it.
            val server = ctx.javaClass.getMethod("getWebServer").invoke(ctx)
            val port = server.javaClass.getMethod("getPort").invoke(server) as Int
            val body = """{"payload":"${"a".repeat(500)}"}"""
            val request =
                HttpRequest
                    .newBuilder(URI.create("http://127.0.0.1:$port$path"))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body))
                    .build()
            return HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString())
        } finally {
            ctx.close()
        }
    }

    @Test
    fun `oversized body is refused under the default servlet path`() {
        assertEquals(413, post("/slips/verify").statusCode())
    }

    @Test
    fun `oversized body is refused when the dispatcher servlet has its own path`() {
        val response = post("/api/slips/verify", "--spring.mvc.servlet.path=/api")
        assertEquals(413, response.statusCode(), response.body())
    }

    @Test
    fun `pattern follows the servlet path as Boot derives it`() {
        assertEquals("/slips/verify", sizeLimitPattern(null, "/slips/verify"))
        assertEquals("/slips/verify", sizeLimitPattern("/", "/slips/verify"))
        assertEquals("/api/slips/verify", sizeLimitPattern("/api", "/slips/verify"))
        assertEquals("/api/slips/verify", sizeLimitPattern("/api/", "/slips/verify"))
        assertEquals("/api/slips/verify", sizeLimitPattern("/api/*", "/slips/verify"))
    }
}

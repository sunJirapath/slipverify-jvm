package io.github.sunjirapath.slipverify.easyslip

import java.net.http.HttpRequest

private const val SPACE = 0x20
private const val DEL = 0x7F
private const val LATIN1_MAX = 0xFF

/** True when the JDK HTTP client accepts [value] as a header value: tab, space and visible Latin-1 characters. */
internal fun isHeaderValue(value: String): Boolean =
    value.all { it == '\t' || (it.code in SPACE..LATIN1_MAX && it.code != DEL) }

/**
 * Adds a header that carries a secret. The JDK's own error for a refused value quotes the value, so it is replaced
 * by one that names only the header, without the original exception as its cause.
 */
internal fun HttpRequest.Builder.secretHeader(
    name: String,
    value: String,
): HttpRequest.Builder =
    try {
        header(name, value)
    } catch (
        @Suppress("SwallowedException") e: IllegalArgumentException,
    ) {
        throw IllegalArgumentException("invalid value for the $name header (value not shown)")
    }

package io.github.sunjirapath.slipverify.redis

import io.lettuce.core.SetArgs
import io.lettuce.core.api.sync.RedisStringCommands
import io.lettuce.core.codec.StringCodec
import io.lettuce.core.protocol.CommandArgs
import java.lang.reflect.Proxy
import java.time.Duration
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** P3-9: the TTL sent to Redis is never `PX 0`, which Redis rejects as an invalid expire time. */
class TtlRegressionTest {
    /** Records the SET arguments as Redis would receive them; answers "OK" (the key was created). */
    @Suppress("UNCHECKED_CAST")
    private fun recording(sent: MutableList<String>): RedisStringCommands<String, String> =
        Proxy.newProxyInstance(javaClass.classLoader, arrayOf(RedisStringCommands::class.java)) { _, method, args ->
            check(method.name == "set" && args?.size == 3) { "unexpected call ${method.name}" }
            val command = CommandArgs(StringCodec.UTF8)
            (args[2] as SetArgs).build(command)
            sent += command.toCommandString()
            "OK"
        } as RedisStringCommands<String, String>

    /** The PX value of the one SET that was sent; fails when NX or PX is missing. */
    private fun sentPx(
        ttl: Duration,
        sent: List<String>,
    ): Long {
        val args = sent.single()
        assertTrue(Regex("\\bNX\\b").containsMatchIn(args), "$ttl sent $args")
        val px = Regex("\\bPX (\\d+)\\b").find(args) ?: error("$ttl sent no PX: $args")
        return px.groupValues[1].toLong()
    }

    @Test
    fun `a TTL under one millisecond is rounded up to PX 1`() {
        for (ttl in listOf(Duration.ofNanos(1), Duration.ofNanos(500_000), Duration.ofNanos(999_999))) {
            val sent = ArrayList<String>()
            assertTrue(RedisDuplicateStore(recording(sent)).markIfAbsent("k", ttl))
            assertEquals(1L, sentPx(ttl, sent), "$ttl")
        }
    }

    @Test
    fun `a TTL of a millisecond or more is sent unchanged`() {
        val cases = listOf(Duration.ofMillis(1) to 1L, Duration.ofMillis(1500) to 1500L, Duration.ofDays(2) to 172_800_000L)
        for ((ttl, px) in cases) {
            val sent = ArrayList<String>()
            assertTrue(RedisDuplicateStore(recording(sent)).markIfAbsent("k", ttl))
            assertEquals(px, sentPx(ttl, sent), "$ttl")
        }
    }
}

package io.github.sunjirapath.slipverify.spring

import io.micrometer.core.instrument.MeterRegistry
import org.springframework.boot.autoconfigure.AutoConfigurations
import org.springframework.boot.micrometer.metrics.autoconfigure.CompositeMeterRegistryAutoConfiguration
import org.springframework.boot.micrometer.metrics.autoconfigure.MetricsAutoConfiguration
import org.springframework.boot.micrometer.metrics.autoconfigure.export.simple.SimpleMetricsExportAutoConfiguration
import org.springframework.boot.test.context.runner.ApplicationContextRunner
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** Uses Spring Boot 4's real metrics auto-configurations instead of a hand-registered MeterRegistry bean. */
class MetricsOrderingRegressionTest {
    private fun runner(vararg metrics: Class<*>) =
        ApplicationContextRunner()
            .withPropertyValues("management.metrics.use-global-registry=false")
            .withConfiguration(AutoConfigurations.of(SlipVerifyAutoConfiguration::class.java, *metrics))

    @Test
    fun `micrometer metrics bind to the auto-configured composite registry`() {
        runner(MetricsAutoConfiguration::class.java, CompositeMeterRegistryAutoConfiguration::class.java)
            .run { context ->
                assertNull(context.startupFailure)
                assertIs<MicrometerSlipMetrics>(context.getBean(SlipMetrics::class.java))
            }
    }

    @Test
    fun `micrometer metrics record into an auto-configured exporting registry`() {
        runner(
            MetricsAutoConfiguration::class.java,
            CompositeMeterRegistryAutoConfiguration::class.java,
            SimpleMetricsExportAutoConfiguration::class.java,
        ).run { context ->
            assertNull(context.startupFailure)
            val metrics = assertIs<MicrometerSlipMetrics>(context.getBean(SlipMetrics::class.java))
            metrics.providerCall("easyslip", "VERIFIED", 1_000_000L)
            val timer = assertNotNull(context.getBean(MeterRegistry::class.java).find("slipverify.provider.requests").timer())
            assertEquals(1L, timer.count())
        }
    }
}

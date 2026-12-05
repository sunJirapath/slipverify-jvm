package io.github.sunjirapath.slipverify.spring

import io.github.sunjirapath.slipverify.SlipVerifier
import org.springframework.boot.autoconfigure.AutoConfigurations
import org.springframework.boot.test.context.runner.WebApplicationContextRunner
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** `slipverify.enabled=false` with `slipverify.web.enabled=true` used to fail startup (no SlipVerifyProperties bean). */
class WebDisabledRegressionTest {
    private val web =
        WebApplicationContextRunner().withConfiguration(
            AutoConfigurations.of(SlipVerifyAutoConfiguration::class.java, SlipVerifyWebAutoConfiguration::class.java),
        )

    @Test
    fun `web enabled while slipverify is disabled starts without the endpoint`() {
        web.withPropertyValues("slipverify.enabled=false", "slipverify.web.enabled=true").run { ctx ->
            assertNull(ctx.startupFailure)
            assertTrue(ctx.getBeansOfType(SlipVerifyController::class.java).isEmpty())
            assertTrue(ctx.getBeanNamesForType(org.springframework.boot.web.servlet.FilterRegistrationBean::class.java).isEmpty())
        }
    }

    @Test
    fun `an application supplied service still gets the endpoint and its size limit`() {
        val service = SlipVerificationService(SlipVerifier.builder().build(), SlipMetrics.NOOP)
        web
            .withBean(SlipVerificationService::class.java, { service })
            .withPropertyValues("slipverify.enabled=false", "slipverify.web.enabled=true")
            .run { ctx ->
                assertNull(ctx.startupFailure)
                assertNotNull(ctx.getBean(SlipVerifyController::class.java))
                assertNotNull(ctx.getBean("slipVerifySizeLimit"))
            }
    }

    @Test
    fun `defaults are unchanged`() {
        web.withPropertyValues("slipverify.web.enabled=true").run { ctx ->
            assertNull(ctx.startupFailure)
            assertNotNull(ctx.getBean(SlipVerifyController::class.java))
            assertNotNull(ctx.getBean("slipVerifySizeLimit"))
        }
        web.run { ctx -> assertTrue(ctx.getBeansOfType(SlipVerifyController::class.java).isEmpty()) }
    }
}

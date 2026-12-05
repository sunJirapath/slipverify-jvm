package io.github.sunjirapath.slipverify.zxing

import io.github.sunjirapath.promptparse.SlipVerify
import io.github.sunjirapath.slipverify.ReasonCode
import io.github.sunjirapath.slipverify.zxing.SlipImages.b64
import java.awt.image.BufferedImage
import java.time.Duration
import java.util.function.Predicate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Regression tests for the P3 review findings on the ZXing extractor. */
class ImageHardeningTest {
    private val payload = SlipVerify.build("004", "SYNTH202612050007")
    private val isSlip = Predicate<String> { SlipVerify.parse(it) != null || SlipVerify.parseTrueMoney(it) != null }

    /** Light QR modules on a dark background, as a dark-mode screenshot shows them. */
    private fun inverted(img: BufferedImage): BufferedImage {
        val out = BufferedImage(img.width, img.height, BufferedImage.TYPE_INT_RGB)
        for (y in 0 until img.height) {
            for (x in 0 until img.width) out.setRGB(x, y, img.getRGB(x, y).inv() and 0xFFFFFF)
        }
        return out
    }

    // ---- P3-7: ALSO_INVERTED is ignored by the QR readers, so inverted codes need their own pass ----

    @Test
    fun `an inverted slip QR is found`() {
        for (decoy in listOf(false, true)) {
            val image = inverted(SlipImages.slip(payload, decoy = decoy))
            val result = ZxingQrExtractor().extract(b64(SlipImages.png(image)), isSlip)
            assertEquals(payload, result.slipPayload, "decoy=$decoy")
            assertEquals(null, result.failure)
        }
    }

    @Test
    fun `a plain QR on its own is found inverted and not inverted`() {
        val qr = SlipImages.qr(payload, 8)
        val bordered = BufferedImage(qr.width + 160, qr.height + 160, BufferedImage.TYPE_INT_RGB)
        bordered.createGraphics().apply {
            color = java.awt.Color.WHITE
            fillRect(0, 0, bordered.width, bordered.height)
            drawImage(qr, 80, 80, null)
            dispose()
        }
        for (image in listOf(bordered, inverted(bordered))) {
            assertEquals(payload, ZxingQrExtractor().extract(b64(SlipImages.png(image)), isSlip).slipPayload)
        }
    }

    @Test
    fun `an image without a QR still reports NO_QR_FOUND after the inverted pass`() {
        val blank = SlipImages.slip(null, decoy = false)
        for (image in listOf(blank, inverted(blank))) {
            val result = ZxingQrExtractor().extract(b64(SlipImages.png(image)), isSlip)
            assertEquals(ReasonCode.NO_QR_FOUND, result.failure)
            assertTrue(result.candidates.isEmpty())
        }
    }

    @Test
    fun `the inverted pass is short and obeys the image caps`() {
        val limits = ImageLimits()
        for ((size, count) in listOf((2000 to 200) to 3, (500 to 500) to 2)) {
            val image = BufferedImage(size.first, size.second, BufferedImage.TYPE_BYTE_GRAY)
            val variants = QrScanner(Predicate { false }, limits).invertedVariants(image).map { it() }.toList()
            assertEquals(count, variants.size)
            for (v in variants) {
                assertTrue(v.width <= limits.maxDimension && v.height <= limits.maxDimension)
                assertTrue(v.width.toLong() * v.height <= limits.maxPixels)
            }
        }
    }

    // ---- P3-8: a huge decode timeout must not overflow ----

    @Test
    fun `the longest decode timeout is accepted`() {
        val extractor = ZxingQrExtractor(ImageLimits(decodeTimeout = Duration.ofSeconds(Long.MAX_VALUE)))
        val result = extractor.extract(b64(SlipImages.png(SlipImages.slip(payload))), isSlip)
        assertEquals(payload, result.slipPayload)
    }

    @Test
    fun `the decode wait keeps sub-millisecond timeouts and caps huge ones`() {
        val cases =
            listOf(
                Duration.ofNanos(1) to 1L,
                Duration.ofNanos(999_999) to 999_999L,
                Duration.ofMillis(1500) to 1_500_000_000L,
                Duration.ofNanos(Long.MAX_VALUE) to Long.MAX_VALUE,
                Duration.ofSeconds(Long.MAX_VALUE) to Long.MAX_VALUE,
                Duration.ofDays(1_000_000_000) to Long.MAX_VALUE,
            )
        for ((timeout, nanos) in cases) {
            assertEquals(nanos, ZxingQrExtractor.timeoutNanos(timeout), "$timeout")
        }
    }
}

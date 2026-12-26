package app.lumicare

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VolumeTest {
    private val full = Markers(.60f, .85f, .125f, .375f, .25f, .75f, .25f, .75f)

    private fun estimate(
        marks: Markers = full,
        cm: Double = 8.0,
        width: Int = 400,
        height: Int = 600,
        vessel: Vessel = Vessel.GLASS
    ) = Volume.estimateMl(marks, cm, width, height, vessel)

    @Test fun glassUsesPixelAspectRatioAndChangeInLevel() {
        // Diameter 8 cm, height 24 cm. A full glass holds 384 pi cubic centimeters.
        assertEquals(1210, estimate())
        assertEquals(1210, estimate(width = 800, height = 1200))
        assertEquals(800, estimate(height = 400))
        assertEquals(600, estimate(full.copy(before = .375f, after = .625f)))
        assertEquals(0, estimate(full.copy(before = .75f)))
        assertEquals(150, estimate(cm = 4.0))
    }

    @Test fun bottleIntegratesTheNeckShoulderAndBodySeparately() {
        fun bottle(start: Float, end: Float) =
            estimate(full.copy(before = start, after = end), vessel = Vessel.BOTTLE)

        assertEquals(1020, bottle(.25f, .75f))
        assertEquals(20, bottle(.25f, .30f))
        assertEquals(30, bottle(.30f, .3375f))
        assertEquals(70, bottle(.3375f, .375f))
        assertEquals(900, bottle(.375f, .75f))
    }

    @Test fun invalidCalibrationAndGeometryAreRejected() {
        for (invalid in listOf(-2.0, 0.0, Double.NaN, Double.POSITIVE_INFINITY, Double.MAX_VALUE)) {
            assertNull(estimate(cm = invalid))
        }
        assertNull(estimate(height = 0))
        assertNull(estimate(width = -10))
        assertNull(estimate(full.copy(handRight = .60f)))
        assertNull(estimate(full.copy(handRight = 1.1f)))
        assertNull(estimate(full.copy(handLeft = .20f)))
        assertNull(estimate(full.copy(right = .10f)))
        assertNull(estimate(full.copy(top = Float.NaN)))
        assertNull(estimate(full.copy(bottom = .25f)))
        assertNull(estimate(full.copy(before = .20f)))
        assertNull(estimate(full.copy(after = .80f)))
        assertNull(estimate(full.copy(before = .70f, after = .30f)))
    }

    @Test fun proposesSilhouettesDespiteLabelAndIsolatedStrayPixels() {
        val image = IntArray(200 * 300) { -1 }
        fun rectangle(left: Int, right: Int, top: Int, bottom: Int, argb: Int) {
            for (y in top until bottom) image.fill(argb, 200 * y + left, 200 * y + right)
        }
        rectangle(20, 64, 87, 252, 0xffb0bbcc.toInt())
        rectangle(33, 51, 33, 87, 0xffb0bbcc.toInt())
        rectangle(20, 64, 120, 170, 0xff221144.toInt())
        rectangle(136, 190, 118, 194, 0xff966245.toInt())
        rectangle(5, 193, 165, 166, 0xff000000.toInt())
        val marks = Volume.suggest(image, 200, 300)
        assertEquals(.10f, marks.left, .01f)
        assertEquals(.32f, marks.right, .01f)
        assertEquals(.11f, marks.top, .01f)
        assertEquals(.84f, marks.bottom, .01f)
        assertEquals(.68f, marks.handLeft, .01f)
        assertEquals(.95f, marks.handRight, .01f)
        assertEquals(marks.top, marks.before)
        assertEquals(marks.bottom, marks.after)
    }

    @Test fun blankMalformedAndSmallImagesUseEditableDefaults() {
        val fallback = Volume.suggest(IntArray(100 * 100), 100, 100)
        val texture = IntArray(100 * 100) { if ((it + it / 100) % 2 == 0) -1 else 0 }
        assertEquals(fallback, Volume.suggest(texture, 100, 100))
        assertEquals(fallback, Volume.suggest(IntArray(0), 0, 0))
        assertEquals(fallback, Volume.suggest(IntArray(16), 4, 4))
        assertEquals(fallback, Volume.suggest(IntArray(10), Int.MAX_VALUE, Int.MAX_VALUE))
        assertEquals(fallback, Volume.suggest(IntArray(300), 200, 200))
        check(estimate(fallback) != null)
    }

    @Test fun transparentBackgroundWithNoHandKeepsHandDefaults() {
        val image = IntArray(100 * 100)
        val fallback = Volume.suggest(image, 100, 100)
        for (y in 20 until 70) image.fill(0xff000000.toInt(), y * 100 + 12, y * 100 + 33)
        val suggestion = Volume.suggest(image, 100, 100)
        assertEquals(.12f, suggestion.left, .01f)
        assertEquals(.33f, suggestion.right, .01f)
        assertEquals(.20f, suggestion.top, .01f)
        assertEquals(.70f, suggestion.bottom, .01f)
        assertEquals(fallback.handLeft, suggestion.handLeft)
        assertEquals(fallback.handRight, suggestion.handRight)
    }
}

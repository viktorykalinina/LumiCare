package app.lumicare

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt

enum class Vessel { GLASS, BOTTLE }

/** Fractions of the upright image, measured from the left and top edges. */
data class Markers(
    val handLeft: Float, val handRight: Float,
    val left: Float, val right: Float, val top: Float, val bottom: Float,
    val before: Float, val after: Float
)

object Volume {
    private val initial = Markers(.61f, .88f, .13f, .41f, .16f, .84f, .16f, .84f)

    /**
     * Place the vessel on the left, the palm on the right, against a plain background.
     * A single picture cannot show a change of level. Both levels require confirmation.
     */
    fun suggest(pixels: IntArray, width: Int, height: Int): Markers {
        if (width < 48 || height < 48 || width.toLong() * height != pixels.size.toLong()) {
            return initial
        }
        val hand = edges(width, .51f, .99f, .55f, .025f) { x, y ->
            pixels[(height * y).toInt() * width + x]
        }
        val body = edges(width, .01f, .49f, .55f, .09f) { x, y ->
            pixels[(height * y).toInt() * width + x]
        }
        val left = body?.first ?: initial.left
        val right = body?.second ?: initial.right
        // Stay inside the narrower neck of bottles when searching for the rim.
        val vertical = edges(height, .01f, .99f, (left + right) / 2, (right - left) * .10f) { y, x ->
            pixels[y * width + (width * x).toInt()]
        }
        val top = vertical?.first ?: initial.top
        val bottom = vertical?.second ?: initial.bottom
        return Markers(
            hand?.first ?: initial.handLeft, hand?.second ?: initial.handRight,
            left, right, top, bottom, top, bottom
        )
    }

    // Detect the outermost strong transitions on nearby parallel scan lines. The
    // median rejects isolated noise. Disagreeing scans leave the manual guides in place.
    private inline fun edges(
        size: Int, start: Float, end: Float, center: Float, spread: Float,
        pixel: (Int, Float) -> Int
    ): Pair<Float, Float>? {
        val first = (size * start).toInt()
        val last = (size * end).toInt()
        val stride = maxOf(1, size / 400)
        val positions = first..(last - stride) step stride
        val low = mutableListOf<Float>()
        val high = mutableListOf<Float>()
        val strengths = IntArray((last - first) / stride)
        for (line in -6..6) {
            val offset = center + spread * line / 6
            for ((i, pos) in positions.withIndex()) {
                val a = pixel(pos, offset)
                val b = pixel(pos + stride, offset)
                strengths[i] = maxOf(
                    abs((a and 255) - (b and 255)),
                    abs(((a shr 8) and 255) - ((b shr 8) and 255)),
                    abs(((a shr 16) and 255) - ((b shr 16) and 255)),
                    abs((a ushr 24) - (b ushr 24))
                )
            }
            val threshold = maxOf(22, strengths.max() / 4)
            // Texture or noise across the entire line gives no trustworthy silhouette.
            if (strengths.count { it >= threshold } > strengths.size / 3) continue
            val a = strengths.indexOfFirst { it >= threshold }
            val b = strengths.indexOfLast { it >= threshold }
            if (a < 0 || (b - a) * stride < size * .06f) continue
            low += (first + (a + .5f) * stride + .5f) / size
            high += (first + (b + .5f) * stride + .5f) / size
        }
        if (low.size < 7) return null
        val lower = low.sorted()[low.size / 2]
        val upper = high.sorted()[high.size / 2]
        val consistent = low.indices.count {
            abs(low[it] - lower) < .025f && abs(high[it] - upper) < .025f
        }
        return if (consistent >= 7) lower to upper else null
    }

    /** Approximate volume consumed in 10 ml steps, assuming a round vessel and a common depth. */
    fun estimateMl(
        markers: Markers, handWidthCm: Double, width: Int, height: Int, vessel: Vessel
    ): Int? = with(markers) {
        if (width <= 0 || height <= 0 || !handWidthCm.isFinite() || handWidthCm <= 0) return null
        val points = floatArrayOf(handLeft, handRight, left, right, top, bottom, before, after)
        if (points.any { it !in 0f..1f }) return null
        val handPixels = (handRight - handLeft) * width
        if (handPixels < 1 || (right - left) * width < 1 || right > handLeft ||
            (bottom - top) * height < 1 || before < top || before > after || after > bottom
        ) return null

        val cmPerPixel = handWidthCm / handPixels
        val radius = (right - left) * width * cmPerPixel / 2
        val fullHeight = (bottom - top) * height * cmPerPixel
        fun capacityFraction(level: Float): Double {
            val depth = (level - top).toDouble() / (bottom - top)
            if (vessel == Vessel.GLASS) return depth
            // Approximation: 10% neck at 40% diameter, 15% conical frustum, 75% cylinder.
            // Integrate the squared radius ratio from the rim to this level.
            val neck = minOf(depth, .10) * .40 * .40
            val shoulderHeight = (depth - .10).coerceIn(0.0, .15)
            val r = .40 + .60 * shoulderHeight / .15
            val shoulder = shoulderHeight * (.40 * .40 + .40 * r + r * r) / 3
            return neck + shoulder + (depth - .25).coerceAtLeast(0.0)
        }
        val ml = PI * radius * radius * fullHeight * (capacityFraction(after) - capacityFraction(before))
        if (!ml.isFinite() || ml > Int.MAX_VALUE - 10) return null
        (ml / 10).roundToInt() * 10
    }
}

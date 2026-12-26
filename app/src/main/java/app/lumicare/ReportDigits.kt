package app.lumicare

import kotlin.math.abs

/**
 * Узкая задача для скриншотов. Целое число на сплошном фоне между двумя точками.
 * Никаких сохраненных снимков или сетевой модели. Нечеткие знаки отклоняются.
 */
internal object ReportDigits {
    private const val W = 16
    private const val H = 24
    class Glyph(val aspect: Float, val mask: BooleanArray)

    fun glyphs(pixels: IntArray, width: Int, height: Int): List<Glyph> {
        if (width < 3 || height < 7 || width.toLong() * height != pixels.size.toLong()) return emptyList()
        val gray = IntArray(pixels.size) { i ->
            val argb = pixels[i]
            ((argb shr 16 and 255) * 3 + (argb shr 8 and 255) * 6 + (argb and 255)) / 10
        }
        val edge = (gray.take(width) + gray.takeLast(width)).sorted()
        val background = edge[width]
        val contrast = gray.maxOf { abs(it - background) }
        if (contrast < 33) return emptyList()
        val minimum = contrast * 42 / 100
        val ink = BooleanArray(gray.size) { abs(gray[it] - background) >= minimum }
        val columns = BooleanArray(width) { x -> (0 until height).any { y -> ink[y * width + x] } }
        val result = mutableListOf<Glyph>()
        var left = 0
        var previousHeight = 0
        var previousTop = -1
        while (left < width) {
            if (!columns[left]) {
                left++
                continue
            }
            var right = left + 1
            while (right < width && columns[right]) right++
            var top = height
            var bottom = -1
            for (y in 0 until height) {
                if ((left until right).any { x -> ink[y * width + x] }) {
                    top = minOf(top, y)
                    bottom = y
                }
            }
            val w = right - left
            val h = bottom - top + 1
            val aspect = w.toFloat() / h
            if (aspect !in 0.12f..1.15f || h < 7 || result.size >= 6) return emptyList()
            if (previousHeight > 0 && (abs(previousHeight - h) > h * .28 || abs(previousTop - top) > h * .25))
                return emptyList()
            previousHeight = h
            previousTop = top
            val shape = BooleanArray(W * H) { i ->
                val x = left + ((i % W + .5) * w / W).toInt()
                val y = top + ((i / W + .5) * h / H).toInt()
                ink[y * width + x]
            }
            result += Glyph(aspect, shape)
            left = right
        }
        return result
    }

    fun amount(input: List<Glyph>, samples: Map<Int, List<Glyph>>, steps: Boolean = false): Int? {
        if (input.size !in 1..(if (steps) 6 else 5) || samples.size != 10) return null
        var value = 0
        for (digit in input) {
            val ranked = samples.mapValues { (_, matches) ->
                matches.minOfOrNull { other ->
                    val miss = digit.mask.indices.count { digit.mask[it] != other.mask[it] }
                    miss.toFloat() / digit.mask.size + abs(digit.aspect - other.aspect) * .25f
                } ?: 1f
            }.entries.sortedBy { it.value }
            val first = ranked.first()
            if (first.value > .245f || ranked[1].value - first.value < .014f) return null
            if (value == 0 && first.key == 0 && !(steps && input.size == 1)) return null
            value = value * 10 + first.key
        }
        return value
    }
}

package app.lumicare

import org.junit.Assert.*
import org.junit.Test

class ReportDigitsTest {
    private val masks = listOf(
        "11111/10001/10001/10001/10001/10001/11111", "00100/01100/00100/00100/00100/00100/01110",
        "11111/00001/00001/11111/10000/10000/11111", "11111/00001/00001/11111/00001/00001/11111",
        "10001/10001/10001/11111/00001/00001/00001", "11111/10000/10000/11111/00001/00001/11111",
        "11111/10000/10000/11111/10001/10001/11111", "11111/00001/00001/00010/00100/00100/00100",
        "11111/10001/10001/11111/10001/10001/11111", "11111/10001/10001/11111/00001/00001/11111"
    )

    private fun render(digits: String, scale: Int = 2, dark: Boolean = false): List<ReportDigits.Glyph> {
        val width = (digits.length * 6 + 2) * scale
        val height = 9 * scale
        val data = IntArray(width * height) { if (dark) 0 else 0xffffff }
        for ((i, digit) in digits.withIndex()) {
            val rows = masks[digit - '0'].split('/')
            for (y in 0 until 7 * scale) for (x in 0 until 5 * scale) {
                if (rows[y / scale][x / scale] == '1')
                    data[(y + scale) * width + (i * 6 + 1) * scale + x] = if (dark) 0xffffff else 0
            }
        }
        return ReportDigits.glyphs(data, width, height)
    }

    private val samples = (0..9).associateWith { render(it.toString()) }

    @Test fun readsDarkAndLightDigitsAtDifferentSizes() {
        assertEquals(1850, ReportDigits.amount(render("1850", 3), samples))
        assertEquals(2479, ReportDigits.amount(render("2479", 4, dark = true), samples))
        assertEquals(635, ReportDigits.amount(render("635", 2), samples))
        assertEquals(123456, ReportDigits.amount(render("123456"), samples, steps = true))
        assertEquals(0, ReportDigits.amount(render("0"), samples, steps = true))
    }

    @Test fun rejectsEmptyInvalidAndAmbiguousSelection() {
        assertTrue(ReportDigits.glyphs(IntArray(60), 6, 10).isEmpty())
        assertTrue(ReportDigits.glyphs(IntArray(60), 10, 40).isEmpty())
        assertNull(ReportDigits.amount(render("012"), samples))
        assertNull(ReportDigits.amount(render("123456"), samples))
        assertNull(ReportDigits.amount(render("80"), samples + (5 to render("8"))))
        assertNull(ReportDigits.amount(render("809"), emptyMap()))
    }

    @Test fun clipboardRecognizesOnlyAnIsolatedPositiveIntegerWithoutUnit() {
        assertEquals(1980, reportOptions("  1\u00a0980 ").single().kcal)
        assertEquals(994, reportOptions("994").single().kcal)
        assertTrue(reportOptions("0").isEmpty())
        assertTrue(reportOptions("2026-12-01").isEmpty())
        assertTrue(reportOptions("Цель 2060").isEmpty())
        assertTrue(reportOptions("350 + 623").isEmpty())
    }
}

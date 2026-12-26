package app.lumicare

import java.math.BigDecimal
import org.junit.Assert.*
import org.junit.Test

class SafetyTest {
    private val d = IntakePlan("1", "D3", "D", 2000.0, "МЕ")
    private fun day(vararg plans: IntakePlan) = Day(intakes = plans.map { Intake(it) })

    @Test fun convertsAndCombinesDailyIntakesAcrossPlansButNeverCountsPlannedDoses() {
        val single = d.copy(times = 4)
        val first = day(single)
        assertEquals(50.0, Safety.total(first, "D")!!.toDouble(), 0.0)
        assertTrue(Safety.warnings(first).isEmpty())
        val all = day(single, d.copy(id = "2", dose = 0.05, unit = "мг"),
            d.copy(substance = "Zn", unit = "мг", dose = 12.0))
        assertEquals(100.0, Safety.total(all, "D")!!.toDouble(), 0.0)
        assertTrue(Safety.warnings(all).any { "достигнут" in it })
        assertTrue(Safety.URGENT in Safety.warnings(all))
        assertTrue(Safety.warnings(day(d, d, d)).any { "превышен" in it })
    }

    @Test fun rejectsWrongFormUnitsAndDoesNotGuessUnknownDrugs() {
        assertThrows(IllegalArgumentException::class.java) { d.copy(substance = "A") }
        assertThrows(IllegalArgumentException::class.java) { d.copy(substance = "Mg", unit = "табл.") }
        val pill = d.copy(substance = "", unit = "табл.")
        assertNull(Safety.amount(pill))
        assertNull(Safety.total(day(pill), ""))
        assertTrue(Safety.warnings(day(pill)).isEmpty())
    }

    @Test fun lowerEuropeanLevelsAndAgeSpecificCalciumLimit() {
        val calcium = Safety.nutrients.getValue("Ca")
        assertEquals(2500, calcium.limit(50))
        assertEquals(2000, calcium.limit(51))
        assertNull(Safety.warning("B6", BigDecimal("11.999"), null))
        assertTrue(Safety.warning("B6", BigDecimal("12"), null)!!.contains("EFSA"))
        assertNotNull(Safety.warning("Se", BigDecimal("256"), null))
        assertNotNull(Safety.warning("Fe", BigDecimal("45"), null))
    }

    @Test fun checksAdultUpperLimitTableOnlyAndRejectsUnexpectedUnits() {
        fun table(value: String) = """<table><tr><th>Ages</th><th>Upper Limit</th></tr>
            <tr><th>Teens</th><td>100 mcg</td></tr>
            <tr><th>Adults 19 years and older</th><td>$value</td></tr></table>"""
        val item = Safety.nutrients.getValue("D")
        val page = table("100&nbsp;mcg (4,000 IU)")
        assertEquals(Verification.MATCH, SafetyOnline.verify(item, page))
        assertEquals(Verification.CHANGED, SafetyOnline.verify(item, table("80 mcg")))
        assertEquals(Verification.CHANGED, SafetyOnline.verify(item, table("100 mg")))
        assertEquals(Verification.UNKNOWN, SafetyOnline.verify(item, page.replace("Upper Limit", "Recommended")))
        assertEquals(Verification.UNKNOWN, SafetyOnline.verify(item, "Access denied"))
    }

    @Test fun queryAllowsOnlyConfirmedNameAndFindsAnExactLabel() {
        assertFalse(SafetyOnline.validName("aspirin 100 mg"))
        assertFalse(SafetyOnline.validName("foo&search=bar"))
        val url = SafetyOnline.labelUrl("Aspirin")
        assertEquals("api.fda.gov", url.host)
        assertEquals(setOf("search", "sort", "limit"), url.queryParameterNames)
        val id = "abcdef12-3456-789a-bcde-f0123456789a"
        val json = """{"results":[{"openfda":{"generic_name":["ASPIRIN"]},"set_id":"$id","boxed_warning":["warning"]}]}"""
        assertTrue(SafetyOnline.parseLabel("aspirin", json)!!.message.contains("предупреждение"))
        assertNull(SafetyOnline.parseLabel("aspirin", json.replace("ASPIRIN", "ASPIRIN AND OTHER")))
        assertNull(SafetyOnline.parseLabel("aspirin", json.replace(id, "invalid")))
    }
}

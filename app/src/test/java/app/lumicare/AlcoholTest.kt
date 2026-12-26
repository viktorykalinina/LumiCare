package app.lumicare

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class AlcoholTest {
    private val date = LocalDate.of(2026, 12, 31)
    private val portion = Alcohol("Пиво", 350, 149, 5.0)

    @Test fun lookupUsesWholeNamesAndDoesNotMisclassifyAlcoholFreeDrinks() {
        assertEquals("Пиво", AlcoholGuide.lookup("  ПИВО  ")?.title)
        assertEquals(8.0, AlcoholGuide.lookup("джин-тоник")!!.abv, 0.0)
        assertEquals(40.0, AlcoholGuide.lookup("джин")!!.abv, 0.0)
        assertNull(AlcoholGuide.lookup("безалкогольное пиво"))
        assertNull(AlcoholGuide.lookup("неизвестный сорт"))
        for (entry in AlcoholGuide.entries) {
            assertEquals(entry, AlcoholGuide.lookup(entry.title))
            assertNotNull(AlcoholGuide.record(entry.title, 100, entry.abv, entry.energy))
        }
    }

    @Test fun derivesAmountsAndUsesEthanolOnlyWhenEnergyIsMissing() {
        val beer = AlcoholGuide.record("Пиво", 350, 5.0, 42.5)!!
        assertEquals(14.0, beer.grams, 0.001)
        assertEquals(149, beer.kcal)
        assertEquals(98, AlcoholGuide.record("Пиво", 350, 5.0, null)!!.kcal)
        val day = Day(meals = listOf(500), alcohol = listOf(beer))
        assertEquals(649, day.kcal)
        assertEquals(150.0, day.water, 0.001)
        val imported = day.withImport(800)
        assertEquals(800, imported.kcal)
        assertEquals((800 - 149) * 0.3, imported.water, 0.001)
        assertEquals(0.0, day.withImport(50).water, 0.001)
    }

    @Test fun rejectsInvalidOrInconsistentInputs() {
        for (abv in listOf(-1.0, 0.0, 101.0, Double.NaN, Double.POSITIVE_INFINITY)) {
            assertNull(AlcoholGuide.record("Тест", 250, abv, null))
        }
        assertNull(AlcoholGuide.record("Тест", 250, 40.0, 5.0))
        assertNull(AlcoholGuide.record("Тест", 250, 40.0, Double.NaN))
        assertNull(AlcoholGuide.record("  ", 250, 12.0, null))
        assertNull(AlcoholGuide.record("Тест", 5001, 12.0, null))
        assertNull(AlcoholGuide.record("Тест", 0, 12.0, null))
    }

    @Test fun animationHasFixedIntervalAndRejectsFutureEntries() {
        assertTrue(portion.recentAt(portion.time))
        assertTrue(portion.recentAt(portion.time + 3_599_999))
        assertFalse(portion.recentAt(portion.time + 3_600_000))
        assertFalse(portion.recentAt(portion.time - 1))
    }

    @Test fun recoveryFollowsOnlyPreviousCalendarDayAndReactsToUndo() {
        val journal = Journal().update(date) { it.copy(alcohol = List(4) { portion }) }
        assertFalse(journal.hangover(date))
        assertTrue(journal.hangover(date.plusDays(1)))
        assertFalse(journal.hangover(date.plusDays(2)))
        assertTrue(ALCOHOL_URGENT in journal.alcoholWarnings(date))
        val corrected = journal.update(date) { it.copy(alcohol = it.alcohol.dropLast(1)) }
        assertFalse(corrected.hangover(date.plusDays(1)))
        assertTrue(recoveryAdvice().any { "экстренную" in it })
    }

    @Test fun pregnancyAndMedicationAlertsDoNotDependOnQuantity() {
        val person = Profile(30, Sex.FEMALE, 170, 65.0, null, Aim.MAINTAIN,
            Lifestyle.LIGHT, 1, 50, "", pregnant = true)
        val medicine = IntakePlan("id", "План", "", 5.0, "мг", start = date.toString())
        val journal = Journal(profile = person, plans = listOf(medicine))
        assertTrue(journal.alcoholWarnings(date).isEmpty())
        val warnings = journal.update(date) { it.copy(alcohol = listOf(portion)) }.alcoholWarnings(date)
        assertTrue(warnings.any { "акушер" in it })
        assertTrue(warnings.any { "лекарств" in it })
    }

    @Test fun openFoodFactsRequiresNamedDrinkAndPlausibleStrength() {
        val json = """{"products":[
            {"product_name":"One","nutriments":{"alcohol_100g":5,"alcohol_unit":"% vol","energy-kcal_100g":42}},
            {"product_name":"Two","nutriments":{"alcohol_100g":0,"alcohol_unit":"% vol"}},
            {"product_name":"Three","nutriments":{"alcohol_100g":80,"alcohol_unit":"mg"}},
            {"product_name":"Four","nutriments":{"alcohol_100g":6,"alcohol_unit":"% vol","energy-kcal_100g":1}}
        ]}"""
        val list = AlcoholSearch.parse(json)
        assertEquals(listOf("One", "Four"), list.map { it.title })
        assertEquals(42.0, list.first().energy!!, 0.0)
        assertNull(list.last().energy)
        val url = AlcoholSearch.url("Красное вино")
        assertEquals("world.openfoodfacts.org", url.host)
        assertEquals("Красное вино", url.queryParameter("search_terms"))
        assertFalse(AlcoholSearch.valid("name&x=1"))
    }
}

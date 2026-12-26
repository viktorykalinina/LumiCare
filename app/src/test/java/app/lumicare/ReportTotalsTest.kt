package app.lumicare

import org.junit.Assert.*
import org.junit.Test

class ReportTotalsTest {
    private fun amounts(text: String) = reportOptions(text).map { it.kcal }

    @Test fun handlesSpacesFractionsAndSplitLines() {
        assertEquals(listOf(1784, 2126, 1475, 1928, 900), amounts(
            "Съедено 1\u202f783,5 ккал\n2\u00a0125.8 kcal\nИтого\n1475\n1,928.4 kcal\n900\nккал"
        ))
        assertEquals(listOf(1459), amounts("1.458,99 ККАЛ"))
        assertEquals(listOf(1948), amounts("Калории: 1 948"))
    }

    @Test fun excludesGoalRemainderAndBurnedEnergyOnSameLine() {
        assertEquals(listOf(1540), amounts("Цель 2 000 ккал | Съедено 1 540 ккал | Осталось 460 ккал"))
        assertEquals(listOf(1580), amounts("Потреблено 1580 из 2100 ккал"))
        assertEquals(listOf(1580), amounts("Потреблено 1580 ккал из 2100 ккал"))
        assertEquals(listOf(1610), amounts("Съедено 1610 / 2000 kcal"))
        assertTrue(amounts("Тренировка 300 ккал\nСожжено 310 ккал\nНорма калорий 2050\nОстаток\n500 ккал").isEmpty())
    }

    @Test fun calorieColumnBeforeAndAfterMacrosWithDates() {
        val rows = reportOptions(
            "Дата Калории Белки Жиры Углеводы\n25.12.2026 1 681,3 98 52 201\n2026-12-26 2014 116 56 180"
        )
        assertEquals(listOf(1681, 2014), rows.map { it.kcal })
        assertTrue(rows.first().excerpt.contains("25.12.2026"))
        assertTrue(rows.last().excerpt.contains("Калории"))
        assertEquals(listOf(1789), amounts("Б Ж У Ккал\nИтого 85 64 210 1 789"))
        assertEquals(listOf(1845), amounts("Цель Съедено Осталось\n2 000 1 845 155"))
    }

    @Test fun skipsDatesTimesAmountsInOtherUnitsAndMealSubtotals() {
        val unrelated = """
            Сегодня 26.12.2026
            12:45
            Сегодня 26.12
            Итого 2200 мл
            Белки 175 г
            Итого 100%
            Энергия 321 кДж
            Обед 645 ккал
            Перекус 97 ккал
            -120 ккал
            100000 ккал
            0 ккал
        """.trimIndent()
        assertTrue(amounts(unrelated).isEmpty())
        assertTrue(amounts("Без данных").isEmpty())
    }

    @Test fun boundsInputResultsAndContextAndKeepsDifferentDates() {
        val lines = (1..60).joinToString("\n") { "Съедено " + " ".repeat(20) + (1000 + it) + " ккал" }
        assertEquals(40, reportOptions(lines).size)
        assertTrue(reportOptions(" ".repeat(80_000) + "1555 ккал").isEmpty())
        val long = reportOptions("дневник ".repeat(150) + "1750 ккал " + "текст ".repeat(70)).single()
        assertTrue(long.excerpt.length <= 160)
        assertTrue(long.excerpt.contains("1750"))
        assertEquals(1, reportOptions("1500 kcal\n1500 kcal").size)
        assertEquals(2, reportOptions("25.12.2026 1500 kcal\n26.12.2026 1500 kcal").size)
    }
}

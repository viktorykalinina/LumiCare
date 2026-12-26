package app.lumicare

import app.lumicare.HvNutrition.Meal
import app.lumicare.HvNutrition.Page
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class HvNutritionTest {
    private val date = LocalDate.of(2026, 3, 29)
    private val zone = ZoneId.of("Europe/Berlin")
    private val first = Instant.parse("2026-03-28T23:00:00Z")
    private val meal = Meal("a", "ru.hudeem.adg", first, 100.4)

    private fun total(fetch: suspend (Instant, Instant, String?) -> Page) = runBlocking {
        HvNutrition.totalForDay(date, zone, fetch)
    }

    @Test fun includesOnlyRequestedSourceAndLocalDayEvenAtDstBoundary() {
        val result = total { start, end, _ ->
            assertEquals(first, start)
            assertEquals(23L, Duration.between(start, end).toHours())
            Page(listOf(
                meal.copy(id = "before", start = start.minusNanos(1)),
                meal,
                meal.copy(id = "last", start = end.minusNanos(1), kcal = 120.0),
                meal.copy(id = "after", start = end),
                meal.copy(id = "other", source = "other.app")
            ), null)
        }
        assertEquals(220, result)
    }

    @Test fun countsDistinctIdsRoundsOnceAndStopsOnEmptyToken() {
        val tokens = mutableListOf<String?>()
        val result = total { _, _, token ->
            tokens.add(token)
            when (token) {
                null -> Page(listOf(meal), "2")
                "2" -> Page(listOf(meal, meal.copy(id = "b")), "")
                else -> error("Лишний запрос")
            }
        }
        assertEquals(listOf(null, "2"), tokens)
        assertEquals(201, result)
    }

    @Test fun missingEnergyIsDifferentFromExplicitZero() {
        assertNull(total { _, _, _ -> Page(emptyList(), null) })
        assertNull(total { _, _, _ -> Page(listOf(meal.copy(kcal = null)), null) })
        assertEquals(0, total { _, _, _ -> Page(listOf(meal.copy(kcal = 0.0)), null) })
    }

    @Test fun revokedPermissionDoesNotReturnPartialSum() {
        assertThrows(SecurityException::class.java) {
            total { _, _, token ->
                if (token != null) throw SecurityException()
                Page(listOf(meal), "next")
            }
        }
    }

    @Test fun detectsRepeatedPageAndConflictingRecord() {
        assertThrows(IllegalStateException::class.java) {
            total { _, _, _ -> Page(listOf(meal), "loop") }
        }
        assertThrows(IllegalStateException::class.java) {
            total { _, _, _ -> Page(listOf(meal, meal.copy(kcal = 50.0)), null) }
        }
    }

    @Test fun rejectsInvalidEnergy() {
        for (value in listOf(-1.0, Double.NaN, Double.POSITIVE_INFINITY, Int.MAX_VALUE + 1.0)) {
            assertThrows(IllegalStateException::class.java) {
                total { _, _, _ -> Page(listOf(meal.copy(kcal = value)), null) }
            }
        }
    }
}

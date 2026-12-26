package app.lumicare

import java.time.LocalDate
import java.time.ZonedDateTime
import javax.crypto.KeyGenerator
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class KidsTest {
    @get:Rule val folder = TemporaryFolder()
    private val date = LocalDate.of(2026, 12, 26)

    @Test fun twoIndependentBrushesGiveTwoStarsAndResetAtMidnight() {
        val evening=KidsDay().brush(Brushing.EVENING)
        assertEquals(setOf(Brushing.EVENING), evening.brushes)
        val both=evening.brush(Brushing.MORNING)
        assertEquals(2,both.brushes.size)
        assertEquals(2,both.stars.size)
        assertEquals(both,both.brush(Brushing.MORNING).brush(Brushing.MORNING))
        assertEquals(evening.brushes,both.brush(Brushing.MORNING).brushes)
        assertTrue(KidsBook().change(date) { both }.day(date.plusDays(1)).brushes.isEmpty())
    }

    @Test fun pictureOnlySleepDoesNotInventHoursOrRemoveMeasuredTime() {
        val day = KidsDay().markSleep()
        assertNull(day.sleep)
        assertTrue("SLEEP" in day.checked)
        assertEquals(day, day.markSleep())
        assertEquals(540, day.slept(540).markSleep().sleep)
        assertFalse("SLEEP" in day.slept(null).checked)
        assertEquals(day.stars, day.slept(null).stars)
    }

    @Test fun eachFoodOrDrinkStickerRecordsItsLabel() {
        val day = kidFood.keys.fold(KidsDay()) { value, title -> value.add(KidTask.FOOD, title) }
        val full = kidDrinks.keys.fold(day) { value, title -> value.add(KidTask.DRINK, title) }
        assertTrue((kidFood.values + kidDrinks.values).all { it.isNotBlank() })
        assertEquals(kidFood.keys.toList(), full.meals)
        assertEquals(kidDrinks.keys.toList(), full.drinks)
        assertEquals(2, full.stars.size)
    }

    @Test fun sleepIsMeasuredInMinutesWithoutTargetOrPenalty() {
        val short = KidsDay().slept(1)
        assertEquals(short.stars, short.slept(1440).stars)
        assertEquals(short.stars, short.slept(null).stars)
        assertThrows(IllegalArgumentException::class.java) { short.slept(-1) }
        assertThrows(IllegalArgumentException::class.java) { short.slept(1441) }
    }

    @Test fun oneStarPerActivityNoMatterHowOftenRecordedOrCorrected() {
        val day = KidsDay().add(KidTask.FOOD, " Каша ").add(KidTask.FOOD, "Каша")
            .add(KidTask.DRINK, "Вода").toggle("TEETH").toggle("TEETH")
        assertEquals(3, day.stars.size)
        assertEquals(listOf("Каша"), day.remove(KidTask.FOOD, 0).meals)
        assertTrue(day.checked.isEmpty())
        assertThrows(IllegalArgumentException::class.java) { day.add(KidTask.DRINK, "  ") }
    }

    @Test fun customTasksPersistWhileStarsAndEntriesBelongToTheChosenDate() {
        val book = KidsBook().withTask(" Чтение ").change(date) { it.toggle(taskId("чтение")) }
        assertEquals(listOf("Чтение"), book.tasks)
        assertTrue(taskId("Чтение") in book.day(date).checked)
        assertEquals(KidsDay(), book.day(date.plusDays(1)))
        assertThrows(IllegalArgumentException::class.java) { book.withTask("ЧТЕНИЕ") }
        assertThrows(IllegalArgumentException::class.java) { book.withTask(" ") }
    }

    @Test fun kidsBookSurvivesRestartInItsOwnEncryptedFile() {
        val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        val file = folder.root.resolve("kids.bin")
        fun open() = PrivateFile(file, { key }, KidsBook.serializer()) { KidsBook() }
        val book = open().update { current ->
            current.withTask("Чтение", "📚").change(date) { it.add(KidTask.DRINK, "Яблочный сок").slept(530) }
        }
        assertEquals(book, open().read())
        assertEquals("📚", open().read().taskPictures[taskId("чтение")])
        assertFalse(file.readBytes().decodeToString().contains("Яблочный сок"))
        assertFalse(folder.root.resolve("journal.bin").exists())
    }

    @Test fun supportNotificationHasItsOwnSevenDayLimit() {
        assertEquals(526, tipIds["support"])
        assertEquals(TipAction.SKIP, tipAction("support", 16, 10, visible = false))
        assertEquals(TipAction.REFRESH, tipAction("support", 16, 10, visible = true))
        assertEquals(TipAction.POST, tipAction("support", 17, 10, visible = false))
    }

    @Test fun morningCheckOnlyRunsOncePerLocalMorning() {
        val start = ZonedDateTime.parse("2026-12-26T08:00:00+07:00[Asia/Ho_Chi_Minh]")
        val plan = ReminderPlan(tips = true)
        assertEquals(start.withHour(9), plan.morning(start))
        assertEquals(start.withHour(9), plan.morning(start.withHour(11)))
        val tomorrow = start.plusDays(1).withHour(9)
        assertEquals(tomorrow, plan.morning(start.withHour(12)))
        assertEquals(tomorrow, plan.copy(morningChecked = date.toEpochDay()).morning(start))
    }
}

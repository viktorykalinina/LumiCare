package app.lumicare

import java.time.LocalDate
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class KidsGamesTest {
    private val date = LocalDate.of(2026, 12, 26)

    @Test fun iconsHaveReadableNamesAndIncludeOldStickers() {
        assertEquals(96, goalIcons.size)
        assertTrue(goalIcons.values.all { it.isNotBlank() })
        for (image in listOf("🎨", "📚", "⚽", "🎵", "🛁", "🌻", "🐶", "👕")) {
            assertTrue(image in goalIcons)
            assertEquals(goalIcons[image], goalIconTitle(image))
        }
    }

    @Test fun anonymousTasksKeepTheirOwnHistoryAndDoNotRenameOldTasks() {
        val old = """{"tasks":["Чтение"],"taskPictures":{"task/чтение":"📚"},"days":{"2026-12-26":{"stars":["PLAY"]}}}"""
        val original = Json.decodeFromString(KidsBook.serializer(), old)
        val book = original.withTask("", "📚").withTask("  ", "🐻")
            .change(date) { it.toggle(taskId("📚")) }
        assertEquals(listOf("Чтение", "📚", "🐻"), book.tasks)
        assertEquals(setOf(taskId("📚")), book.day(date).checked)
        assertEquals(setOf("PLAY", taskId("📚")), book.day(date).stars)
        assertTrue(book.day(date).completedGames.isEmpty())
        assertThrows(IllegalArgumentException::class.java) { book.withTask("", "📚") }
        assertThrows(IllegalArgumentException::class.java) { book.withTask("", "не картинка") }
        assertEquals(book, Json.decodeFromString(KidsBook.serializer(), Json.encodeToString(KidsBook.serializer(), book)))
    }

    @Test fun everyPicturePuzzleHasOneAnswerAndNoEndlessRounds() {
        for (game in KidsGame.entries) {
            for (day in listOf(date, date.plusDays(1), LocalDate.of(1960, 1, 1))) {
                for (step in 0 until KID_ROUNDS) {
                    val puzzle = kidsPuzzle(game, day, step)
                    assertEquals(puzzle, kidsPuzzle(game, day, step))
                    assertTrue((puzzle.sample + puzzle.choices.flatten()).all { it in goalIcons })
                    val correct = puzzle.choices.indices.filter { index ->
                        val card = puzzle.choices[index]
                        when (game) {
                            KidsGame.STAR, KidsGame.MATCH -> card == puzzle.sample
                            KidsGame.COUNT -> card.size == puzzle.sample.size
                            KidsGame.SEQUENCE -> card.single() == puzzle.sample.run {
                                get(size - if (step == 2) 3 else 2)
                            }
                        }
                    }
                    assertEquals(listOf(puzzle.answer), correct)
                }
                assertThrows(IllegalArgumentException::class.java) { kidsPuzzle(game, day, KID_ROUNDS) }
                assertThrows(IllegalArgumentException::class.java) { kidsPuzzle(game, day, -1) }
            }
        }
    }

    @Test fun gamesHaveOneSharedStarAndResetOnAnotherDate() {
        val day = KidsGame.entries.fold(KidsDay()) { current, game -> current.finishGame(game) }
        assertEquals(setOf(KidTask.PLAY.name), day.stars)
        assertEquals(setOf(KidTask.PLAY.name), day.checked)
        assertEquals(KidsGame.entries.size, day.completedGames.size)
        assertEquals(day, day.finishGame(KidsGame.MATCH))
        val book = KidsBook().change(date) { day }
        val reopened = Json.decodeFromString(KidsBook.serializer(), Json.encodeToString(KidsBook.serializer(), book))
        assertEquals(day, reopened.day(date))
        assertEquals(KidsDay(), reopened.day(date.plusDays(1)))
    }
}

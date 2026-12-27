package app.lumicare

import kotlinx.serialization.json.Json
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class PersonalTest {
    private val date = LocalDate.of(2026,12,26)
    private val empty = Journal()

    @Test fun adultGoalsPreserveIconsAcrossDaysAndStyleChanges() {
        val g = Goals(habits=listOf("Чтение"), habitIcons=mapOf("Чтение" to "📚"))
        val j = empty.configure(date,g).update(date) { it.toggle("Чтение") }
        assertEquals("📚",j.day(date.plusDays(1)).goals.habitIcons["Чтение"])
        assertTrue("Чтение" in j.day(date).done)
        val look = Look(cane=true, headphones=true, sensor=true, communication=true)
        assertEquals(look, look.dress(Look()))
    }

    @Test fun ratingsAreIndependentAndRespectSymptoms() {
        assertThrows(IllegalArgumentException::class.java) { Day(energy=6) }
        assertThrows(IllegalArgumentException::class.java) { Day(spirits=0) }
        val low = empty.update(date) { it.copy(spirits=1,energy=5) }
        assertEquals(Mood.HUG, low.mood(date))
        val sick=low.update(date) { it.copy(symptoms=setOf(Symptom.SICK)) }
        assertEquals(Mood.SICK, sick.mood(date))
        val power = empty.update(date) { it.copy(energy=5) }
        assertEquals(5,power.markChanges(empty,4).merge(low.markChanges(empty,3)).day(date).energy)
        assertEquals(1,power.markChanges(empty,4).merge(low.markChanges(empty,3)).day(date).spirits)
    }

    @Test fun localDetailsStayOnDeviceDuringCloudMerge() {
        val private = empty.copy(stepsLinked=true, quit=Quit(Use.VAPE, 1000L))
            .appendMemo(date, "  Привет  ", 2000L).update(date) { it.copy(steps=5678) }
        val exported=cloudUnpack("owner",cloudPack("owner", private))
        assertTrue(exported.notes.isEmpty())
        assertNull(exported.quit)
        assertNull(exported.day(date).steps)
        assertFalse(exported.stepsLinked)
        val after = private.merge(empty.update(date){it.drink(250)}.markChanges(empty,10))
        assertEquals(5678,after.day(date).steps)
        assertEquals("Привет",after.notes.getValue(date.toString()).single().text)
        assertEquals(Use.VAPE,after.quit?.kind)
        assertEquals(250.0,after.day(date).water,0.0)
        assertThrows(IllegalArgumentException::class.java) { empty.appendMemo(date, " ", 123) }
    }

    @Test fun timerSurvivesRestartAndCorrection() {
        val q = Quit(Use.CIGARETTE, 10_000L)
        assertEquals("1 дн. 01:02:03",q.elapsed(90_133_000L))
        val slip = q.record(Use.VAPE,90_133_000L)
        assertEquals("00:00:02",slip.elapsed(90_135_650L))
        assertEquals(q,slip.undo())
        assertEquals("00:00:00",q.elapsed(9_000L))
        val stored = Json.encodeToString(Quit.serializer(),slip)
        assertEquals(slip,Json.decodeFromString(Quit.serializer(),stored))
    }

    @Test fun differentRecordsHaveDistinctVisibleEffects() {
        fun react(d:Day) = empty.update(date){d}.mood(date)
        assertEquals(Mood.SPARKLE,react(Day().brush(Brushing.MORNING).brush(Brushing.EVENING)))
        assertEquals(Mood.FRESH,react(Day().drink(250)))
        assertEquals(Mood.PROUD,react(Day(steps=6000)))
        assertEquals(Mood.LISTEN,empty.appendMemo(date,"Сегодня солнечно",100L).mood(date))
        assertEquals(Mood.EAGER,react(Day(energy=5)))
        assertEquals(Mood.COZY,react(Day(energy=2)))
        val course = IntakePlan("1","А","",1.0,"мг",start=date.toString())
        assertEquals(Mood.CARED,react(Day(intakes=listOf(Intake(course)))))
        val future = course.copy(start=date.plusDays(1).toString())
        assertEquals(Mood.TOO_MUCH,react(Day(intakes=listOf(Intake(future)))))
        val mix = empty.update(date){Day(steps=200,drinks=listOf(250),energy=2,spirits=4,brushes=Brushing.entries.toSet())}
        val list = mix.reactions(date).map { it.mood }
        assertTrue(list.containsAll(listOf(Mood.SPARKLE,Mood.FRESH,Mood.COZY,Mood.WALK)))
    }

    @Test fun cancellingOrEditingOneMemoPreservesOtherEntries() {
        val j = empty.appendMemo(date,"Текст",111).appendMemo(date,"Еще",222)
        val first = j.notes.getValue(date.toString()).first()
        val edited = j.editMemo(date.toString(), first, "Новый текст")
        val updated = edited.notes.getValue(date.toString()).first()
        assertEquals(first.time,updated.time)
        assertEquals(first.id,updated.id)
        assertEquals("Новый текст",updated.text)
        val removed = edited.editMemo(date.toString(),updated,null)
        assertEquals("Еще",removed.notes.getValue(date.toString()).single().text)
        assertThrows(IllegalArgumentException::class.java) { edited.editMemo(date.toString(),first,null) }
    }

    @Test fun smokePropOnlyInAdultJournalWhileTrackingOrRecent() {
        val q = Quit(Use.VAPE, 1_000L, regular=true)
        assertEquals(Use.VAPE,q.held(3_600_000L))
        assertEquals(Mood.THOUGHT,empty.copy(quit=q).mood(date,3_600_000L))
        val now = q.copy(regular=false).record(Use.CIGARETTE,4000L)
        assertEquals(Use.CIGARETTE,now.held(5000L))
        assertNull(now.held(904_000L))
        assertEquals(Mood.PEACE,empty.copy(quit=now).mood(date,904_000L))
    }

    @Test fun moodDoesNotInventIllnessOrOverruleThePersonsLowRating() {
        val day = Day(spirits=1, energy=3, checkedIn=true)
        assertTrue(day.guidance.isNotEmpty())
        assertTrue(day.symptoms.isEmpty())
        assertEquals(Mood.HUG,empty.update(date){day}.mood(date))
    }

    @Test fun localJournalFromFirstVersionHasSafeDefaults() {
        val j=Json.decodeFromString(Journal.serializer(), """{"goals":{"habits":["Дело"]},"days":{"2026-12-26":{"drinks":[250]}}}""")
        assertTrue(j.goals.habitIcons.isEmpty())
        assertNull(j.day(date).energy)
        assertNull(j.quit)
        assertEquals(250.0,j.day(date).water,0.0)
    }
}

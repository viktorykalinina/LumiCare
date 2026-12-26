package app.lumicare

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class VoiceCommandsTest {
    private val today = LocalDate.of(2026, 4, 6)
    private fun record(text: String) = VoiceCommands.parse(text) as VoiceAction.Record

    @Test fun numbersCanBeSpokenOrTyped() {
        assertEquals(listOf(500), record("Я выпила два стакана воды.").applyTo(Day(), 1).drinks)
        assertEquals(125, record("ПОЛСТАКАНА воды").amount)
        assertEquals(375, record("добавь 1,5 стакана").amount)
        assertEquals(750, record("Вода   3").amount)
        assertEquals(listOf(235), record("Съела двести тридцать пять калорий").applyTo(Day(), 1).meals)
        assertEquals(99999, record("Еда 99999").amount)
        assertEquals(35, record("Запиши 35 минут ходьбы").applyTo(Day(), 1).minutes)
        assertEquals(15, record("прогулка пятнадцать минут").amount)
        assertEquals(1440, record("движение 1440").amount)
    }

    @Test fun rejectsNegationsAmbiguityUnsupportedUnitsAndOverflow() {
        listOf(
            "не записывай душ", "я не выпил два стакана воды", "открой еду 500 ккал",
            "добавь 2 стакана и 50 ккал", "500 мл", "100", "вода -1", "вода 21",
            "вода 0", "еда 100000", "еда 2.5", "движение 1441", "минус 10 минут",
            "выпил 2 стакана вина", "запиши 1 таблетку", "два три стакана", "удалить дневник",
            "одиннадцать два калорий", "вода 2 3", "добавь 30 минут?".repeat(20)
        ).forEach { assertNull(it, VoiceCommands.parse(it)) }
    }

    @Test fun foodChecksBothImportAndGentleMode() {
        val meal = record("еда 250 ккал")
        val profile = Profile(30, Sex.FEMALE, 162, 65.0, null, Aim.WELLBEING,
            Lifestyle.LIGHT, 1, 20, "", hideNumbers = true)
        assertNull(meal.blocked(Journal(), today))
        assertNotNull(meal.blocked(Journal(linked = true), today))
        assertNotNull(meal.blocked(Journal().update(today) { it.withImport(0) }, today))
        assertNotNull(meal.blocked(Journal(profile = profile), today))
        assertFalse(meal.applyTo(Day(confirmed = true), 100).confirmed)
        assertNull(record("стакан воды").blocked(Journal(profile = profile), today))
    }

    @Test fun activityCannotOverflowTheDay() {
        val history = Journal().update(today) { it.exercise(1400) }
        assertNotNull(record("движение 41").blocked(history, today))
        assertNull(record("движение 40").blocked(history, today))
        assertTrue(record("сегодня отдыхаю").applyTo(history.day(today), 0).rest)
    }

    @Test fun recordsCareAndPreservesUnrelatedSymptoms() {
        val shower = record("приняла душ").applyTo(Day(), 300)
        val clean = record("отметь уборку").applyTo(shower, 400)
        assertEquals(300L, clean.washedAt)
        assertEquals(400L, clean.tidiedAt)
        val pain = record("Болезненные месячные").applyTo(clean, 401)
        val worried = record("Мне тревожно").applyTo(pain, 402)
        assertTrue(worried.checkedIn)
        assertEquals(setOf(Symptom.PERIOD, Symptom.STRESS), worried.symptoms)
        assertTrue(record("все хорошо").applyTo(worried, 403).symptoms.isEmpty())
    }

    @Test fun navigationAndMedicationNeverCreateRecords() {
        val destinations = mapOf(
            "сон" to Page.SLEEP, "витамины" to Page.COURSES, "анкету" to Page.PROFILE,
            "гардероб" to Page.CLOSET, "алкоголь" to Page.ALCOHOL, "настройки" to Page.OPTIONS
        )
        for ((section, page) in destinations) {
            val action = VoiceCommands.parse("открой $section") as VoiceAction.Open
            assertEquals(page, action.page)
        }
        assertEquals(DialogId.FEEL, (VoiceCommands.parse("самочувствие") as VoiceAction.Form).dialog)
        assertEquals(DialogId.MEAL, (VoiceCommands.parse("питание") as VoiceAction.Form).dialog)
    }
}

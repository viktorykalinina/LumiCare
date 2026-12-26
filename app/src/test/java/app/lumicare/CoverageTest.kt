package app.lumicare

import org.junit.Assert.*
import org.junit.Test

class CoverageTest {
    private val adult = Profile(30, Sex.FEMALE, 166, 65.0, null, Aim.WELLBEING, Lifestyle.LIGHT, 1, 20, "")
    private val ibuprofen = IntakePlan("one", "Ибупрофен", "", 1.0, "табл.", days = 10)
    private val paracetamol = ibuprofen.copy(name = "Paracetamol", unit = "капс.", days = 3)

    @Test fun adultAdviceStartsStrictlyBeyondTheNhsPeriod() {
        assertNull(durationNote(ibuprofen, adult))
        assertNull(durationNote(paracetamol, adult))
        val ibu = durationNote(ibuprofen.copy(name = " IBUPROFEN ", days = 11), adult.copy(age = 18))!!
        assertTrue("10 дней" in ibu.text && "Без назначения" in ibu.text)
        assertTrue("ibuprofen-for-adults" in ibu.source)
        val para = durationNote(paracetamol.copy(name = "ПАРАЦЕТАМОЛ", days = 4), adult)!!
        assertTrue("3 дней" in para.text && "срочно" !in para.text)
        assertTrue("paracetamol-for-adults" in para.source)
    }

    @Test fun noGuessingAboutNamesFormsOrRoutes() {
        val long = ibuprofen.copy(days = 14)
        for (name in listOf("Ибупрофен гель", "Парацетамол и кофеин", "ибупрофен 200", "Нурофен", "IBUPROFEN PLUS")) {
            assertNull(durationNote(long.copy(name = name), adult, true))
        }
        assertNull(durationNote(long.copy(unit = "мл"), adult, true))
        val mass = long.copy(unit = "мг", dose = 200.0)
        val question = durationNote(mass, adult)!!
        assertNotNull(question.confirmForm)
        assertFalse("10 дней" in question.text)
        assertTrue("10 дней" in durationNote(mass, adult, true)!!.text)
        val liquid = paracetamol.copy(unit = "мл", days = 5)
        assertNotNull(durationNote(liquid, adult)?.confirmForm)
        assertTrue("3 дней" in durationNote(liquid, adult, true)!!.text)
        assertNull(durationNote(long.copy(substance = "C", unit = "мг"), adult, true))
    }

    @Test fun childrenPregnancyAndUnknownAgeDoNotUseAdultLimits() {
        val plan = ibuprofen.copy(days = 20)
        for (profile in listOf(null, adult.copy(age = 17), adult.copy(pregnant = true), adult.copy(nursing = true))) {
            val note = durationNote(plan, profile)!!
            assertFalse("10 дней" in note.text)
        }
        assertTrue("педиатр" in durationNote(plan, adult.copy(age = 16))!!.text)
        assertTrue("беременности" in durationNote(ibuprofen, adult.copy(pregnant = true))!!.text)
    }

    @Test fun openAndIntermittentSchedulesDoNotAssertActualDailyUse() {
        val open = paracetamol.copy(days = null)
        assertTrue("Дата окончания не указана" in durationNote(open, adult)!!.text)
        val weekly = paracetamol.copy(weekly = true, days = 15)
        assertTrue("дни приема неизвестны" in durationNote(weekly, adult)!!.text)
        assertNull(durationNote(open.copy(stopped = open.start), adult))
    }

    @Test fun vitaminsUseSubstanceAndContextWithoutAssumingACourseLimit() {
        val b6 = IntakePlan("b6", "B6", "B6", 5500.0, "мкг", times = 2)
        val note = durationNote(b6, adult)!!
        assertTrue("не установлена" in note.text)
        assertEquals(note, durationNote(b6.copy(days = 120), adult))
        assertNull(durationNote(b6.copy(weekly = true), adult))
        assertNull(durationNote(b6.copy(times = 1), adult))
        assertNull(durationNote(b6.copy(dose = 5000.0), adult))
        assertNull(durationNote(b6.copy(dose = 100000.0), adult))
        val folate = b6.copy(substance = "B9", dose = 400.0, times = 1)
        assertNull(durationNote(folate, adult))
        assertTrue("12 недель беременности" in durationNote(folate, adult.copy(pregnant = true))!!.text)
    }
}

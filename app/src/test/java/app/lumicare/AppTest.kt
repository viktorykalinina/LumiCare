package app.lumicare

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class AppTest {
    private val date=LocalDate.of(2026,6,5)
    private val empty=Journal()

    @Test fun brushingOnTwoDevicesKeepsBothTimes() {
        val am=empty.update(date) { it.brush(Brushing.MORNING) }.markChanges(empty,20)
        val pm=empty.update(date) { it.brush(Brushing.EVENING) }.markChanges(empty,25)
        assertEquals(2,am.merge(pm).day(date).brushes.size)
        assertEquals(am.merge(pm),pm.merge(am))
    }

    @Test fun differentSectionsSurviveConcurrentFirstEdit() {
        val water=empty.update(date) { it.drink(250) }.markChanges(empty,20)
        val meal=empty.update(date) { it.addMeal(400) }.markChanges(empty,25)
        val merged=water.merge(meal)
        assertEquals(merged,meal.merge(water))
        assertEquals(370.0,merged.day(date).water,0.001)
        assertEquals(merged,merged.merge(merged))
        assertEquals(merged,merged.merge(water))
    }

    @Test fun removedDayIsNotRestoredFromAnOldDevice() {
        val a=empty.update(date) {it.drink(250)}.markChanges(empty,100)
        val b=a.copy(days=emptyMap()).markChanges(a,200)
        assertEquals(emptyMap<String,Day>(),b.merge(a).days)
        assertEquals(b,a.merge(b))
        val c=b.update(date) {it.addMeal(560)}.markChanges(b,300)
        assertTrue(c.merge(a).day(date).drinks.isEmpty())
        assertEquals(560,c.merge(a).day(date).kcal)
    }

    @Test fun deviceOnlySwitchIsNotShared() {
        val a=empty.copy(linked=true, handWidth=7.0).markChanges(empty,10)
        assertFalse(a.forCloud().linked)
        assertTrue(a.merge(empty).linked)
        assertEquals(7.0,empty.merge(a.forCloud()).handWidth)
    }

    @Test fun onlyRepeatedExplicitEventsEnableOptInSupport() {
        val first=InjuryLog(line=Line.RUSSIA,allowTip=true).record(date,Hurt.VIOLENCE)
        assertNull(first.message(date))
        assertNull(first.record(date,Hurt.VIOLENCE).message(date))
        val tomorrow=date.plusDays(1)
        assertNull(first.record(tomorrow,Hurt.BRUISE).message(tomorrow))
        val twice=first.record(tomorrow,Hurt.VIOLENCE)
        assertNotNull(twice.message(tomorrow))
        assertNull(twice.copy(allowTip=false).message(tomorrow))
        assertNull(twice.copy(line=null).message(tomorrow))
        assertNull(first.record(date.plusDays(30),Hurt.VIOLENCE).message(date.plusDays(30)))
    }

    @Test fun careIsEncouragingWithoutPunishingMissingLogs() {
        assertEquals(Mood.CALM,empty.mood(date))
        val clean=empty.update(date) {it.copy(washedAt=1000L)}
        assertEquals(Mood.DELIGHT,clean.mood(date,1000L))
        assertEquals(Mood.DUSTY,clean.mood(date.plusDays(4)))
        assertEquals(Mood.DELIGHT,clean.update(date.plusDays(4)) { it.copy(tidiedAt=2000L) }.mood(date.plusDays(4),2000L))
        assertEquals(Mood.HURT,clean.update(date) { it.copy(symptoms=setOf(Symptom.PERIOD)) }.mood(date,80000L))
    }

    @Test fun drinkingIsNotAnAwardAndAddsNoWater() {
        val d=Day(meals=listOf(500),alcohol=listOf(Alcohol("Вино",150,120,12.0)))
        assertEquals(620,d.kcal)
        assertEquals(150.0,d.water,0.001)
        assertEquals(620,d.withImport(620).kcal)
        assertEquals(150.0,d.withImport(620).water,0.001)
        assertEquals(Mood.DIZZY,empty.update(date){d}.mood(date))
    }

    @Test fun noDeficitPlanNoSpamWhenOverPersonalEstimate() {
        val profile=Profile(30,Sex.FEMALE,165,120.0,null,Aim.LOSE,Lifestyle.LIGHT,1,15,"")
        val j=empty.withProfile(date,profile).update(date){it.addMeal(5000).copy(confirmed=true)}
        assertTrue(j.foodAdvice(date).any{it.contains("постепенно")})
        assertTrue(j.foodAdvice(date).any{it.contains("врачом")})
        assertEquals(TipAction.SKIP,tipAction("food",103,100L,false))
        assertEquals(TipAction.SKIP,tipAction("support",106,100L,false))
    }
}

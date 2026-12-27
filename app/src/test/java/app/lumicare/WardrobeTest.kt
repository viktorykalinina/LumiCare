package app.lumicare

import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class WardrobeTest {
    private val original = Look(user="Ира", pet="Яша", wheelchair=true, hearingAid=true,
        stoma=true, cane=true, headphones=true, sensor=true, communication=true, patch=Patch.LEFT,
        upperLeft=Limb.ABSENT, upperRight=Limb.CYAN, lowerLeft=Limb.STEEL, lowerRight=Limb.BERRY)

    @Test fun collectionHasAVisiblePresetForEveryAnimal() {
        assertEquals(wardrobe.animals.keys, wardrobe.presets.values.map { it.animal }.toSet())
        wardrobe.presets.values.forEach { preset ->
            assertEquals(preset, preset.visibleLook())
            assertTrue(preset.animal.title.isNotBlank())
            assertEquals(original, original.dress(preset).dress(Look()))
        }
    }

    @Test fun savedAppearanceSurvivesPreviewAndCloudRoundTrip() {
        val raw = """{"animal":"FOX","coat":"LILAC","room":"SCHOOL","lips":"CHERRY","hair":"CURLS",
            "collar":"LEAF","frame":"HEART","tinted":true,"wheelchair":true,"pet":"Рыжик"}"""
        val look = Json.decodeFromString(Look.serializer(),raw)
        val saved = Journal(look=look)
        val shown = saved.look.visibleLook()
        assertEquals(shown,shown.visibleLook())
        assertTrue(shown.wheelchair && shown.tinted)
        assertEquals(Frame.HEART, shown.frame)
        assertEquals("Рыжик", shown.pet)
        val renamed = saved.copy(look=look.copy(user="Ира")).markChanges(saved,42)
        val cloud = Json.encodeToString(Journal.serializer(),renamed.forCloud())
        assertEquals(look.copy(user="Ира"),saved.merge(Json.decodeFromString(Journal.serializer(),cloud)).look)
    }

    @Test fun allGlassesAndAccessibilityOptionsStayAvailable() {
        for (frame in Frame.entries) {
            val chosen = original.copy(frame=frame, tinted=frame!=Frame.NONE)
            assertEquals(chosen, chosen.visibleLook())
        }
    }
}

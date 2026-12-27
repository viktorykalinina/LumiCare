package app.lumicare

import org.junit.Assert.*
import org.junit.Test

class FreeWardrobeTest {
    @Test fun standaloneCollectionHasOnlyBaseOptions() {
        assertNull(editionArt)
        assertEquals(setOf(Animal.CAT,Animal.SQUIRREL,Animal.SIAMESE,Animal.SPHYNX),wardrobe.animals.keys)
        assertEquals(setOf(Room.MEADOW),wardrobe.rooms.keys)
        assertEquals(4,wardrobe.coats.size)
        assertEquals(setOf(Hair.BARE,Hair.SPROUT),wardrobe.hair.keys)
        assertEquals(setOf(Collar.SCARF,Collar.NONE),wardrobe.collars.keys)
        assertEquals(setOf(LipColor.NONE),wardrobe.lips.keys)
    }

    @Test fun onlyUnavailableFieldsAreSubstitutedForDisplay() {
        val base=Look(user="Юля",coat=Coat.LATTE,hearingAid=true,frame=Frame.CAT)
        val old=base.copy(room=Room.HOME,animal=Animal.PANDA,lips=LipColor.ROSE,hair=Hair.DAISIES,collar=Collar.BOW)
        assertEquals(base,old.visibleLook())
        assertEquals(base.copy(animal=Animal.SQUIRREL),old.copy(animal=Animal.SQUIRREL).visibleLook())
        assertEquals(Room.HOME,old.dress(Look()).room)
        assertEquals(Coat.VANILLA,old.copy(coat=Coat.PINK).visibleLook().coat)
    }
}

package app.lumicare

// Идентификаторы в Look одинаковы в обеих сборках. Каталог задает только доступные варианты.
internal data class Fur(val name: String, val color: Long, val shadow: Long)
internal data class Wardrobe(
    val animals: Map<Animal,String> = mapOf(
        Animal.CAT to "Котик", Animal.SQUIRREL to "Белочка",
        Animal.SIAMESE to "Сиамский кот", Animal.SPHYNX to "Сфинкс"
    ),
    val rooms: Map<Room,String> = mapOf(Room.MEADOW to "Луг"),
    val coats: Map<Coat,Fur> = mapOf(
        Coat.VANILLA to Fur("Ваниль", 0xFFFFF9E8, 0xFFFFE7BC),
        Coat.APRICOT to Fur("Абрикос", 0xFFFFBE76, 0xFFE68951),
        Coat.CINNAMON to Fur("Корица", 0xFFE39872, 0xFFBA6751),
        Coat.LATTE to Fur("Латте", 0xFFD9AD8B, 0xFFAA7657)
    ),
    val hair: Map<Hair,String> = mapOf(Hair.BARE to "Без прически", Hair.SPROUT to "Росток"),
    val lips: Map<LipColor,String> = mapOf(LipColor.NONE to "Без помады"),
    val collars: Map<Collar,String> = mapOf(Collar.SCARF to "Косынка", Collar.NONE to "Без украшений"),
    val presets: Map<String,Look> = mapOf(
        "Лесное утро" to Look(),
        "Орешек" to Look(animal=Animal.SQUIRREL, coat=Coat.APRICOT, hair=Hair.BARE, frame=Frame.ROUND),
        "Небо" to Look(animal=Animal.SIAMESE, hair=Hair.BARE, collar=Collar.NONE),
        "Какао" to Look(animal=Animal.SPHYNX, coat=Coat.LATTE, hair=Hair.BARE)
    )
)

internal val Animal.title get() = wardrobe.animals.getValue(this)
internal val Coat.title get() = wardrobe.coats.getValue(this).name
internal val Coat.fur get() = wardrobe.coats.getValue(this).color
internal val Coat.shade get() = wardrobe.coats.getValue(this).shadow

// Подстановка только для экрана. В хранилище и Google Диск отправляется исходный Look.
internal fun Look.visibleLook(): Look {
    val w = wardrobe
    if (animal in w.animals && room in w.rooms && coat in w.coats && hair in w.hair &&
        lips in w.lips && collar in w.collars) return this
    return copy(
        animal = animal.takeIf { it in w.animals } ?: Animal.CAT,
        room = room.takeIf { it in w.rooms } ?: Room.MEADOW,
        coat = coat.takeIf { it in w.coats } ?: Coat.VANILLA,
        hair = hair.takeIf { it in w.hair } ?: Hair.SPROUT,
        lips = lips.takeIf { it in w.lips } ?: LipColor.NONE,
        collar = collar.takeIf { it in w.collars } ?: Collar.SCARF
    )
}

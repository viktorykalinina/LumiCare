package app.lumicare

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate

private val edge = Color(0xFF51463D)
private val ivory = Color(0xFFFFFAEE)
private val sea = Color(0xFF3B8589)

internal fun DrawScope.drawInclusive(look: Look) {
    if (look.headphones) earDefenders(look.hearingAid)
    if (look.sensor) glucoseSensor(look)
    if (look.cane) whiteCane(look)
    if (look.communication) {
        // У белочки и лисы хвост длиннее. Доска стоит рядом с питомцем на подставке.
        val left = when (look.animal) {
            Animal.SQUIRREL -> 105f
            Animal.FOX -> 96f
            else -> 83f
        }
        translate(left, -52f) { pictureBoard() }
    }
}

private fun DrawScope.earDefenders(withAid: Boolean) {
    // Оставляем справа место под слуховой аппарат.
    val right = if (withAid) 77f else 57f
    val bridge = Path().apply {
        moveTo(-57f, -79f)
        cubicTo(-67f, -165f, right + 5f, -165f, right, -79f)
    }
    drawPath(bridge, edge, style = Stroke(9f, cap = StrokeCap.Round))
    drawPath(bridge, Color(0xFFBAA4ED), style = Stroke(4.6f, cap = StrokeCap.Round))
    for (x in listOf(-57f, right)) {
        val side = if (x < 0) -1f else 1f
        drawRoundRect(edge, Offset(x - 10f, -94f), Size(20f, 34f), CornerRadius(9f))
        drawRoundRect(Color(0xFF947ACC), Offset(x - 7.8f, -91.7f), Size(15.6f, 29.4f), CornerRadius(7f))
        drawRoundRect(Color(0xFFDECDFF), Offset(x - 4f + 2f * side, -89f), Size(8f, 24f), CornerRadius(5f))
        drawCircle(ivory, 2.4f, Offset(x + 2f * side, -84f))
    }
}

private fun DrawScope.glucoseSensor(look: Look) {
    // Сенсор остается на теле и при выборе протезов.
    val point = when {
        look.upperLeft == Limb.PAW -> Offset(-32f, -26f)
        look.upperRight == Limb.PAW -> Offset(32f, -26f)
        else -> Offset(-12f, -15f)
    }
    drawCircle(edge, 7.1f, point)
    drawCircle(Color(0xFFACE3DA), 5.7f, point)
    drawCircle(Color.White, 4.3f, point)
    drawCircle(sea, 1.5f, point)
}

private fun DrawScope.whiteCane(look: Look) {
    val start = when {
        look.wheelchair -> Offset(-59f, -41f)
        look.upperLeft == Limb.ABSENT -> Offset(-42f, -35f)
        look.upperRight == Limb.ABSENT -> Offset(-35f, -15f)
        else -> Offset(-36f, -25f)
    }
    val end = Offset(if (look.wheelchair) -127f else -111f, 6f)
    val grip = start + (end - start) * .19f
    drawOval(edge, Offset(end.x - 9f, end.y + .6f), Size(19f, 3.7f), alpha = .18f)
    drawCircle(edge, 5.6f, start - Offset(2f, 4f), style = Stroke(2f))
    drawLine(edge, start, end, 6.4f, StrokeCap.Round)
    drawLine(Color.White, grip, end, 3.6f, StrokeCap.Round)
    drawLine(edge, start, grip, 8f, StrokeCap.Round)
    drawLine(sea, start, grip, 4.1f, StrokeCap.Round)
    drawLine(Color(0xFFE65055), start + (end - start) * .77f, end, 3.8f, StrokeCap.Round)
    drawCircle(edge, 4.4f, end)
    drawCircle(ivory, 2.4f, end)
}

private fun DrawScope.pictureBoard() {
    for (x in listOf(10f, 45f)) {
        drawLine(edge, Offset(x, 48f), Offset(x, 58f), 6.5f, StrokeCap.Round)
        drawLine(sea, Offset(x, 49f), Offset(x, 57f), 3f, StrokeCap.Round)
    }
    drawRoundRect(edge, size = Size(55f, 54f), cornerRadius = CornerRadius(9f))
    drawRoundRect(Color(0xFF72BBB7), Offset(2.4f, 2.4f), Size(50.2f, 49.2f), CornerRadius(7f))
    for (x in listOf(5f, 29f)) for (y in listOf(5f, 28f)) {
        drawRoundRect(ivory, Offset(x, y), Size(21f, 20.5f), CornerRadius(4f))
    }
    drawPath(Path().apply {
        moveTo(15.5f, 22f)
        cubicTo(-1f, 10f, 13f, 6f, 15.5f, 12f)
        cubicTo(18f, 6f, 32f, 10f, 15.5f, 22f)
        close()
    }, Color(0xFFCF5069))
    drawPath(Path().apply {
        moveTo(39.5f, 8f)
        cubicTo(29f, 20f, 37f, 22f, 39.5f, 22f)
        cubicTo(42f, 22f, 50f, 20f, 39.5f, 8f)
        close()
    }, Color(0xFF419DDB))
    drawCircle(Color.White, 1.3f, Offset(38f, 18f))
    drawCircle(Color(0xFFFDCA58), 7.7f, Offset(15.5f, 38.1f))
    for (x in listOf(13f, 18f)) drawCircle(edge, 1.1f, Offset(x, 36f))
    drawPath(Path().apply {
        moveTo(12f, 39.3f)
        quadraticTo(15.5f, 44f, 19f, 39.3f)
    }, edge, style = Stroke(1.6f, cap = StrokeCap.Round))
    drawRect(Color(0xFF8B78CB), Offset(34f, 37f), Size(11f, 8f))
    drawPath(Path().apply {
        moveTo(31f, 38f)
        lineTo(39.5f, 30.5f)
        lineTo(48f, 38f)
        close()
    }, edge)
    drawRect(ivory, Offset(38f, 40f), Size(3f, 5f))
}

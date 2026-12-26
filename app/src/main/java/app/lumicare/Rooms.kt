package app.lumicare

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp

internal fun DrawScope.drawRoom(room: Room, light: Lighting) {
    if (room == Room.MEADOW) return
    with(Interior(this, light)) {
        when (room) {
            Room.PENTHOUSE -> penthouse()
            Room.HOSPITAL -> hospital()
            Room.SCHOOL -> school()
            Room.HOME -> home()
            Room.MEADOW -> return
        }
        // Мягкая контактная тень под лапами.
        drawShadow()
    }
}

private fun rgb(value: Int) = Color(value or 0xFF000000.toInt())
private fun xy(x: Int, y: Int) = Offset(x.toFloat(), y.toFloat())

/** Координаты сцены 360 × 222. Свет за окном и локальные источники независимы. */
private class Interior(scope: DrawScope, light: Lighting) : DrawScope by scope {
    fun drawShadow() = ellipse(180, 168, 68, 10, shadow)
    private inline fun rotated(degrees:Float, pivot:Offset, body:()->Unit) {
        rotate(degrees, pivot) { body() }
    }
    private inline fun clipped(left:Float,top:Float,right:Float,bottom:Float,body:()->Unit) {
        clipRect(left,top,right,bottom) { body() }
    }
    private val day = light.daylight.coerceIn(0f, 1f)
    private val dusk = light.twilight.coerceIn(0f, 1f)
    private val night = 1f - day
    private fun tone(dark: Int, bright: Int) = lerp(rgb(dark), rgb(bright), day)
    private val warm = rgb(0xFFD888)
    private val brass = tone(0xD89B57, 0xCE9354)
    private val milk = tone(0xE2C4A4, 0xFFFAE7)
    private val shadow = rgb(0x3A2941).copy(alpha = .16f)
    private val wood = tone(0x7F5052, 0xB36D4A)
    private val oak = tone(0xB27053, 0xEBAA67)
    private val green = tone(0x34535A, 0x40866B)
    private val leaf = tone(0x54846F, 0x86B870)
    private val skyTop = lerp(tone(0x202954, 0x82CEEB), rgb(0xAB759D), dusk)
    private val horizon = lerp(tone(0x796294, 0xFFF1C9), rgb(0xFFAD77), dusk)

    private fun box(x: Int, y: Int, w: Int, h: Int, c: Color, r: Int = 0) =
        drawRoundRect(c, xy(x, y), Size(w.toFloat(), h.toFloat()), CornerRadius(r.toFloat()))
    private fun oval(x: Int, y: Int, r: Int, c: Color) = drawCircle(c, r.toFloat(), xy(x, y))
    private fun ellipse(x: Int, y: Int, rx: Int, ry: Int, c: Color) =
        drawOval(c, xy(x - rx, y - ry), Size(rx * 2f, ry * 2f))
    private fun bar(x: Int, y: Int, a: Int, b: Int, c: Color, width: Float = 2f) =
        drawLine(c, xy(x, y), xy(a, b), width, StrokeCap.Round)
    private fun gradient(y: Int, end: Int, top: Color, bottom: Color) {
        drawRect(Brush.verticalGradient(listOf(top, bottom), y.toFloat(), end.toFloat()),
            xy(0, y), Size(360f, (end - y).toFloat()))
    }
    private fun lightAt(x: Int, y: Int, radius: Int, alpha: Float) {
        val color = warm.copy(alpha = alpha)
        drawCircle(Brush.radialGradient(listOf(color, color.copy(alpha = 0f)), xy(x, y), radius.toFloat()),
            radius.toFloat(), xy(x, y))
    }
    private fun polygon(c: Color, vararg p: Int) {
        val path = Path().apply {
            moveTo(p[0].toFloat(), p[1].toFloat())
            for (i in 2 until p.size step 2) lineTo(p[i].toFloat(), p[i + 1].toFloat())
            close()
        }
        drawPath(path, c)
    }

    private fun sky(left: Int, right: Int, y: Int, bottom: Int, sun: Int) {
        gradient(y, bottom, skyTop, horizon)
        val stars = Color.White.copy(alpha = night * .8f)
        repeat(23) { i ->
            val x = left + (i * 67 % (right - left))
            oval(x, y + 3 + (i * 19 % 42), 1, stars)
        }
        val cy = y + 23 + (dusk * 27).toInt()
        lightAt(sun, cy, 32, .4f)
        oval(sun, cy, 11, tone(0xFFF4D8, 0xFFF0A4))
        oval(sun - 3, cy - 4, 3, rgb(0xCEC9BF).copy(alpha = night * .6f))
        oval(sun + 4, cy + 3, 2, rgb(0xCEC9BF).copy(alpha = night * .6f))
        val cloud = Color.White.copy(alpha = .13f + .64f * day)
        for (x in left + 12..right step 91) {
            val h = y + 42 + x % 15
            ellipse(x, h, 20, 4, cloud)
            ellipse(x - 2, h - 3, 11, 5, cloud)
        }
    }

    private fun window(left: Int, width: Int, top: Int = 15, bottom: Int = 114) {
        val right = left + width
        val frame = tone(0xB89181, 0xFFF8DA)
        box(left - 7, top - 6, width + 14, bottom - top + 15, shadow, 6)
        box(left - 5, top - 5, width + 10, bottom - top + 10, frame, 5)
        clipped(left.toFloat(), top.toFloat(), right.toFloat(), bottom.toFloat()) {
            sky(left, right, top, bottom, left + width * 3 / 4)
            ellipse(left + 6, bottom + 1, width, 45, tone(0x464C78, 0xA9CF9A))
            ellipse(right, bottom + 7, width, 43, tone(0x304863, 0x76AF88))
            repeat(6) { i ->
                val x = left + 3 + i * width / 5
                val y = bottom - 17 - i * 11 % 27
                box(x, y, 2, 50, green)
                ellipse(x, y, 8, 16, if (i % 2 == 0) green else leaf)
            }
            bar(left + 4, top + 55, left + 40, top, Color.White.copy(.18f), 6f)
        }
        box(left + width / 2 - 2, top, 4, bottom - top, frame)
        box(left, top + 37, width, 4, frame)
        box(left - 10, bottom, width + 20, 7, milk, 3)
    }

    private fun floor(wall: Color, ground: Color, rug: Color) {
        gradient(0, 151, wall, lerp(wall, milk, .21f))
        box(0, 140, 360, 12, milk)
        gradient(151, 222, ground, lerp(ground, milk, .36f))
        box(0, 151, 360, 4, shadow)
        for (x in -100..500 step 65) bar(180 + (x - 180) * 2 / 3, 152, x, 222, shadow, 1f)
        for (y in listOf(169, 195)) bar(0, y, 360, y, shadow, 1.2f)
        ellipse(180, 187, 136, 33, shadow)
        ellipse(180, 183, 136, 33, rug)
        ellipse(180, 183, 126, 29, milk.copy(alpha = .58f))
        ellipse(180, 183, 121, 27, rug)
    }

    private fun plant(x: Int, y: Int) {
        ellipse(x, y + 1, 17, 4, shadow)
        bar(x, y - 15, x, y - 48, green, 2.5f)
        for (i in -2..2) {
            val cx = x + i * 8
            val cy = y - 48 + i * i * 4
            bar(cx, cy, x, y - 19, green)
            rotated(i * 28f, xy(cx, cy)) {
                ellipse(cx, cy, 6, 13, if (i % 2 == 0) green else leaf)
                bar(cx, cy + 11, cx, cy, milk.copy(.28f), 1.1f)
            }
        }
        polygon(oak, x - 14, y - 20, x + 14, y - 20, x + 10, y, x - 10, y)
        box(x - 16, y - 22, 32, 6, milk, 3)
        box(x - 11, y - 11, 22, 3, milk.copy(.55f))
    }

    private fun pendant(x: Int, y: Int) {
        bar(x, -3, x, y, wood)
        lightAt(x, y + 8, 54, .12f + .60f * night)
        oval(x, y + 6, 7, tone(0xFFFADA, 0xFFF1C7))
        polygon(brass, x - 7, y - 9, x + 7, y - 9, x + 17, y + 6, x - 17, y + 6)
        bar(x - 16, y + 6, x + 16, y + 6, warm, 3f)
    }

    fun penthouse() {
        sky(0, 360, 0, 124, 283)
        val far = tone(0x554678, 0xAAC5CF)
        repeat(23) { i ->
            val h = 28 + i * 23 % 48
            box(i * 16, 145 - h, 17, h, far)
        }
        val glass = tone(0x303359, 0x6F95AE)
        val side = tone(0x474875, 0x8CAFC2)
        val lit = tone(0xFFD790, 0xD3EAF2)
        val heights = listOf(68, 91, 58, 80, 44, 69, 59, 40, 56, 76, 53, 68, 94, 63, 82)
        heights.forEachIndexed { i, h ->
            val x = i * 25 - 4
            val y = 145 - h
            box(x, y, 26, h, glass)
            box(x + 18, y, 8, h, side)
            if (h >= 80) {
                box(x + 5, y - 6, 14, 6, glass)
                bar(x + 12, y - 21, x + 12, y, glass, 1.6f)
                oval(x + 12, y - 21, 1, lit)
            }
            for (j in 0 until (h - 5) / 8) {
                if ((j + i) % 3 != 0) box(x + 4, y + 5 + 8 * j, 4, 3, lit)
                if ((j * 3 + i) % 4 != 0) box(x + 11, y + 5 + 8 * j, 4, 3, lit)
            }
        }
        val trim = tone(0x272641, 0x3C5264)
        for (x in listOf(3, 98, 254, 350)) {
            box(x, 0, 7, 146, trim)
            box(x + 6, 0, 1, 146, brass)
            bar(x + 12, 82, x + 58, 3, Color.White.copy(.11f), 8f)
        }
        box(0, 139, 360, 7, trim)
        box(0, 146, 360, 3, brass)
        gradient(149, 222, tone(0x87707D, 0xD5CBD0), tone(0xC6AFA2, 0xFFF4DC))
        for (x in -70..430 step 85) {
            bar(180 + (x - 180) / 2, 150, x, 222, shadow, 1f)
            bar(x, 174, x + 25, 188, Color.White.copy(.4f), 1.5f)
            bar(x + 25, 188, x + 57, 191, Color.White.copy(.4f), 1.5f)
        }
        ellipse(181, 180, 120, 27, milk)
        ellipse(181, 180, 115, 24, brass)
        ellipse(181, 180, 112, 23, milk)
        // Подвесная люстра с гранеными каплями.
        bar(53, 0, 53, 17, brass)
        for (i in -2..2) {
            val x = 53 + i * 13
            val y = 45 - 4 * kotlin.math.abs(i)
            bar(53, 11, x, 23, warm, 1.5f)
            bar(x, 23, x, y, brass, 1.4f)
            lightAt(x, y, 21, .23f + .36f * night)
            polygon(milk, x, y - 7, x + 4, y + 1, x, y + 9, x - 4, y + 1)
            polygon(warm, x, y - 7, x + 4, y + 1, x, y + 9)
        }
        bar(24, 23, 82, 23, brass, 4f)
        bar(25, 22, 81, 22, warm, 1f)
        // Консоль с позолоченными ножками и мягкий бархатный диван.
        bar(17, 127, 26, 166, brass, 4f)
        bar(79, 127, 70, 166, brass, 4f)
        bar(25, 159, 71, 159, brass)
        box(8, 120, 80, 7, milk, 4)
        box(11, 126, 74, 3, brass)
        plant(47, 120)
        val velvet = tone(0x325563, 0x3F8380)
        val seat = tone(0x53717E, 0x68A49A)
        ellipse(327, 166, 59, 9, shadow)
        box(288, 153, 6, 14, brass, 2)
        box(279, 100, 91, 57, velvet, 15)
        for (x in 291..358 step 10) bar(x, 110, x, 140, seat, 2f)
        box(276, 135, 95, 18, seat, 8)
        box(267, 122, 19, 37, velvet, 9)
        rotated(16f, xy(306, 123)) { box(293, 110, 26, 26, brass, 6) }
        rotated(-13f, xy(334, 123)) { box(320, 109, 28, 28, milk, 6) }
    }

    fun hospital() {
        val white = tone(0xBECADF, 0xFFFFFF)
        val aqua = tone(0x7296A7, 0x9EDBD3)
        val teal = tone(0x4B667C, 0x549BA5)
        floor(tone(0x567795, 0xD5EEEF), tone(0x7E94AC, 0xCEE4E2), aqua)
        window(259, 86)
        box(246, 6, 111, 9, teal, 4)
        repeat(4) { box(249, 12 + it * 5, 107, 4, white, 2) }
        // Мягкий свет настенной панели и монитор.
        box(12, 17, 92, 10, white, 5)
        box(16, 23, 84, 6, tone(0xFFF3C4, 0xF8F8E8), 3)
        lightAt(59, 36, 63, night * .45f)
        box(4, 107, 95, 7, teal, 3)
        box(41, 85, 8, 21, teal)
        box(29, 102, 32, 5, white, 2)
        box(10, 43, 71, 50, teal, 7)
        box(12, 42, 67, 48, white, 6)
        box(17, 47, 57, 33, rgb(0x30536A), 4)
        val pulse = rgb(0x86E6BA)
        val points = listOf(21 to 65, 30 to 65, 34 to 60, 38 to 70, 42 to 54, 47 to 73, 52 to 62, 57 to 65, 69 to 65)
        points.zipWithNext().forEach { (a, b) -> bar(a.first, a.second, b.first, b.second, pulse, 1.7f) }
        oval(66, 85, 2, teal)
        box(20, 84, 14, 2, aqua)
        // Кровать у левого края.
        ellipse(48, 169, 60, 8, shadow)
        for (x in listOf(10, 83)) {
            box(x, 150, 5, 17, teal)
            oval(x + 2, 168, 5, teal)
        }
        box(-4, 119, 109, 32, white, 8)
        rotated(-8f, xy(23, 118)) { box(2, 106, 42, 19, white, 8) }
        box(37, 118, 66, 30, aqua, 8)
        box(39, 119, 10, 29, teal.copy(.47f), 4)
        box(-6, 145, 109, 9, teal, 4)
        box(89, 111, 16, 42, white, 6)
        // Передвижная тумба с аптечкой.
        ellipse(315, 174, 42, 7, shadow)
        for (x in listOf(291, 337)) oval(x, 173, 5, teal)
        box(282, 123, 66, 47, aqua, 8)
        box(286, 128, 58, 16, white, 4)
        box(286, 147, 58, 17, white, 4)
        for (y in listOf(134, 153)) box(307, y, 16, 4, teal, 2)
        box(278, 118, 74, 8, white, 4)
        val coral = tone(0xBB6167, 0xEB7972)
        box(306, 82, 18, 13, coral, 5)
        box(310, 85, 10, 7, white, 3)
        box(293, 90, 44, 28, coral, 6)
        box(306, 101, 18, 6, white, 1)
        box(312, 95, 6, 18, white, 1)
    }

    fun school() {
        floor(tone(0x805C5C, 0xF4CF8D), wood, tone(0x63768A, 0x9CC4BE))
        window(12, 75, 15, 110)
        box(98, 18, 250, 96, wood, 6)
        box(103, 23, 240, 86, tone(0x25464A, 0x377465), 3)
        box(94, 107, 259, 7, oak, 3)
        box(275, 104, 11, 3, milk, 1)
        box(297, 101, 23, 6, wood, 2)
        lightAt(235, 42, 103, night * .26f)
        // Мел, звездочка и геометрия на доске.
        val chalk = milk.copy(.84f)
        bar(269, 49, 286, 49, chalk)
        bar(278, 40, 278, 58, chalk)
        for (y in listOf(46, 52)) bar(295, y, 305, y, chalk)
        drawCircle(chalk, 8f, xy(322, 49), style = Stroke(2f))
        bar(270, 89, 283, 68, warm)
        bar(283, 68, 296, 89, warm)
        bar(296, 89, 270, 89, warm)
        polygon(warm, 319, 67, 322, 75, 331, 76, 324, 82, 326, 91, 319, 86, 311, 91, 313, 82, 307, 76, 316, 75)
        pendant(108, 20)
        // Письменный стол и глобус.
        for (x in listOf(9, 84)) box(x, 134, 9, 40, wood, 3)
        box(6, 129, 89, 21, oak, 5)
        box(-6, 122, 111, 11, wood, 4)
        box(-4, 121, 108, 5, oak, 2)
        box(34, 87, 4, 33, brass)
        box(22, 117, 28, 5, wood, 3)
        drawCircle(brass, 25f, xy(35, 90), style = Stroke(2f))
        oval(35, 90, 21, tone(0x4D74A0, 0x60AADA))
        polygon(leaf, 21, 76, 34, 70, 45, 76, 42, 84, 33, 85, 32, 95, 24, 91)
        polygon(leaf, 37, 96, 49, 89, 54, 96, 44, 107, 37, 108)
        bar(24, 64, 46, 115, brass, 1.6f)
        for (i in -1..1) bar(80, 113, 80 + i * 8, 93 + i * 4, if (i == 0) warm else green, 3f)
        box(70, 103, 20, 18, tone(0xAF5657, 0xDE7257), 4)
        // Книжный стеллаж.
        box(266, 123, 102, 47, wood, 6)
        box(272, 123, 95, 38, shadow, 5)
        val colors = listOf(green, brass, milk, tone(0xA04856, 0xC86151), tone(0x507793, 0x5D9CB9))
        repeat(7) { i ->
            val x = 275 + 10 * i
            val y = 129 + i * 7 % 11
            box(x, y, 9, 32 - (y - 129), colors[i % colors.size], 2)
            box(x + 1, y + 4, 7, 2, milk.copy(.6f))
        }
        box(262, 118, 105, 9, oak, 4)
    }

    fun home() {
        val rose = tone(0xA14C52, 0xD87763)
        val peach = tone(0xCC745C, 0xF29E74)
        floor(tone(0x845961, 0xF6CEA0), oak, tone(0xA65B63, 0xDC8873))
        for (x in 3..360 step 18) box(x, 0, 3, 140, milk.copy(.17f))
        window(16, 81, 20, 110)
        bar(5, 13, 108, 13, wood, 4f)
        for (x in listOf(11, 95)) {
            box(x - 5, 13, 19, 102, rose, 7)
            box(x + 1, 14, 5, 99, peach, 2)
            box(x - 5, 77, 19, 6, warm, 3)
        }
        // Мягкое кресло с узорной подушкой.
        ellipse(44, 172, 54, 9, shadow)
        for (x in listOf(11, 69)) box(x, 151, 8, 22, wood, 3)
        box(4, 91, 76, 65, rose, 20)
        box(10, 95, 64, 46, peach, 17)
        box(9, 135, 72, 24, rose, 8)
        box(10, 132, 68, 13, peach, 6)
        for (x in listOf(-4, 67)) box(x, 118, 21, 41, rose, 10)
        rotated(-12f, xy(37, 120)) {
            box(21, 106, 32, 26, milk, 6)
            polygon(brass, 37, 109, 47, 119, 37, 129, 27, 119)
            oval(37, 119, 4, milk)
        }
        pendant(273, 24)
        // Часы и камин.
        oval(321, 38, 21, wood)
        oval(321, 38, 17, milk)
        bar(321, 38, 321, 26, wood, 2.5f)
        bar(321, 38, 331, 40, wood, 2.5f)
        oval(321, 38, 3, brass)
        box(271, 93, 95, 68, milk, 4)
        box(282, 100, 60, 58, wood, 23)
        box(282, 128, 60, 33, wood)
        box(288, 106, 48, 51, tone(0x442D3C, 0x774C46), 20)
        box(288, 128, 48, 30, tone(0x442D3C, 0x774C46))
        box(263, 86, 103, 10, wood, 4)
        box(266, 86, 102, 4, oak, 2)
        box(264, 157, 101, 9, wood, 3)
        lightAt(312, 141, 66, .32f + .45f * night)
        val fire = Path().apply {
            moveTo(308f, 151f)
            cubicTo(281f, 144f, 306f, 129f, 308f, 113f)
            quadraticTo(320f, 122f, 317f, 136f)
            quadraticTo(323f, 133f, 325f, 126f)
            quadraticTo(339f, 150f, 308f, 151f)
        }
        drawPath(fire, rgb(0xFF9657))
        ellipse(311, 143, 8, 11, rgb(0xFFE991))
        bar(297, 152, 324, 148, wood, 6f)
        bar(301, 148, 328, 153, wood, 6f)
        box(282, 75, 14, 11, milk, 4)
        ellipse(289, 70, 3, 6, warm)
        lightAt(289, 70, 26, .22f + .40f * night)
        plant(353, 86)
    }
}

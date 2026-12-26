package app.lumicare

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate

@Composable
internal fun KidPicture(name: String, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val factor = size.minDimension / 72f
        translate(center.x - 36f * factor, center.y - 36f * factor) {
            scale(factor, factor, Offset.Zero) {
                with(PictureBook(this)) {
                    when (name) {
                        "SLEEP" -> kitten()
                        "FOOD" -> lunch()
                        "DRINK" -> cup()
                        "TEETH" -> tooth()
                        "HELP" -> sweep()
                        "PLAY" -> star()
                        "MORNING" -> sun()
                        "EVENING" -> moon()
                    }
                }
            }
        }
    }
}

private class PictureBook(scope: DrawScope) : DrawScope by scope {
    private val outline = Color(0xFF504040)
    private val vanilla = Color(0xFFFFFAE8)
    private val gold = Color(0xFFFFD465)
    private val orange = Color(0xFFFFA149)
    private val peach = Color(0xFFFF9487)
    private val jade = Color(0xFF58C5A0)
    private val sea = Color(0xFF469FDB)
    private val lilac = Color(0xFFBCA3EC)
    private val edge = Stroke(2.5f, cap = StrokeCap.Round, join = StrokeJoin.Round)

    private inline fun turned(degrees: Float, pivot: Offset, paint: () -> Unit) =
        rotate(degrees, pivot) { paint() }

    private inline fun shifted(x: Float, y: Float, paint: () -> Unit) =
        translate(x, y) { paint() }

    private fun solid(color: Color, rim: Boolean = true, draw: Path.() -> Unit) {
        val p = Path().apply(draw).apply { close() }
        drawPath(p, color)
        if (rim) drawPath(p, outline, style = edge)
    }

    private fun line(x: Float, y: Float, u: Float, v: Float, width: Float = 2.5f, c: Color = outline) =
        drawLine(c, Offset(x,y), Offset(u,v), width, StrokeCap.Round)

    private fun disc(x: Float, y: Float, radius: Float, c: Color, rim: Boolean = false) {
        drawCircle(c, radius, Offset(x, y))
        if (rim) drawCircle(outline, radius, Offset(x, y), style = edge)
    }

    private fun box(x: Float, y: Float, w: Float, h: Float, r: Float, c: Color) {
        drawRoundRect(c, Offset(x,y), Size(w,h), CornerRadius(r))
        drawRoundRect(outline, Offset(x,y), Size(w,h), CornerRadius(r), style = edge)
    }

    private fun face(x: Float, y: Float, asleep: Boolean = false) = shifted(x,y) {
        for (i in listOf(-1f, 1f)) {
            val a = i * 8f
            if (asleep) {
                drawPath(Path().apply { moveTo(a-3f,0f); quadraticTo(a,4f,a+3f,0f) },outline,style=edge)
            } else {
                disc(a,0f,2.5f,outline)
                disc(a-.6f,-.8f,.8f,Color.White)
            }
            disc(i*11.5f,5f,2.5f,peach)
        }
        drawPath(Path().apply { moveTo(-3f,4f); quadraticTo(0f,8f,3f,4f) },outline,style=edge)
    }

    private fun glint(x: Float, y: Float, r: Float, c: Color = orange) = shifted(x,y) {
        solid(c,false) {
            moveTo(0f,-r); quadraticTo(r*.15f,-r*.15f,r*.84f,0f)
            quadraticTo(r*.15f,r*.15f,0f,r); quadraticTo(-r*.15f,r*.15f,-r*.84f,0f)
            quadraticTo(-r*.15f,-r*.15f,0f,-r)
        }
    }

    fun kitten() {
        box(6f,19f,60f,42f,10f,lilac)
        box(10f,23f,52f,29f,9f,Color.White)
        solid(vanilla) {
            moveTo(16f,30f); quadraticTo(13f,6f,27f,21f)
            quadraticTo(36f,18f,45f,21f); quadraticTo(59f,6f,56f,30f)
            cubicTo(63f,55f,9f,55f,16f,30f)
        }
        line(20f,21f,23f,24f,3f,peach); line(52f,21f,49f,24f,3f,peach)
        face(36f,31f,true)
        solid(lilac) {
            moveTo(6f,43f); quadraticTo(37f,48f,66f,42f)
            lineTo(66f,56f); quadraticTo(66f,64f,57f,64f)
            lineTo(15f,64f); quadraticTo(6f,64f,6f,56f)
        }
        disc(22f,45f,5f,vanilla,true); disc(50f,45f,5f,vanilla,true)
        glint(36f,55f,7f,vanilla)
        glint(9f,12f,6f); glint(45f,9f,5f)
    }

    fun lunch() {
        disc(36f,36f,24f,jade,true)
        disc(36f,36f,19.5f,vanilla)
        solid(Color.White) {
            moveTo(24f,35f); cubicTo(14f,28f,26f,19f,34f,22f)
            cubicTo(44f,22f,46f,35f,38f,38f); quadraticTo(32f,46f,24f,35f)
        }
        disc(31f,30f,6f,orange); disc(30f,28f,1.7f,vanilla)
        disc(45f,41f,7f,Color(0xFFFF7862),true)
        line(41f,35f,46f,37f,3.5f,Color(0xFF459D64))
        line(46f,37f,49f,33f,3.5f,Color(0xFF459D64))
        for (x in listOf(26f,32f,38f)) disc(x,if (x==32f) 49f else 46f,3.3f,Color(0xFF86BE53))
        line(7f,28f,7f,57f,5.7f); line(7f,33f,7f,56f,2.2f,peach)
        for (x in listOf(3f,7f,11f)) line(x,16f,x,25f,2.2f)
        drawPath(Path().apply { moveTo(3f,25f); quadraticTo(7f,33f,11f,25f) },outline,style=edge)
        line(65f,31f,65f,57f,5.7f); line(65f,35f,65f,56f,2.2f,peach)
        drawOval(vanilla,Offset(60f,14f),Size(10f,17f))
        drawOval(outline,Offset(60f,14f),Size(10f,17f),style=edge)
    }

    fun cup() {
        disc(53f,40f,13f,vanilla,true)
        disc(53f,40f,6.5f,Color(0xFFDAEDFA),true)
        solid(Color(0xFFEBFCFF)) {
            moveTo(8f,20f); lineTo(55f,20f); lineTo(51f,54f)
            quadraticTo(49f,64f,33f,64f); quadraticTo(14f,64f,12f,54f)
        }
        solid(Color(0xFF74CFF0),false) {
            moveTo(11f,31f); cubicTo(22f,24f,39f,36f,52f,28f)
            lineTo(49.5f,54f); quadraticTo(47f,62f,33f,62f)
            quadraticTo(16f,62f,13.5f,54f)
        }
        drawOval(sea,Offset(8f,14f),Size(47f,12f))
        drawOval(outline,Offset(8f,14f),Size(47f,12f),style=edge)
        line(18f,17.5f,30f,17.5f,2f,Color.White)
        line(15f,31f,16f,38f,2.7f,Color.White)
        face(32f,43f)
        disc(58f,11f,4f,Color(0xFF8BDAFC),true)
        disc(44f,6f,2.8f,sea)
    }

    fun tooth() {
        solid(Color.White) {
            moveTo(30f,16f); cubicTo(9f,4f,1f,24f,11f,39f)
            cubicTo(15f,54f,15f,63f,21f,62f)
            cubicTo(26f,62f,24f,46f,30f,46f)
            cubicTo(36f,46f,34f,62f,39f,62f)
            cubicTo(46f,62f,45f,49f,50f,37f)
            cubicTo(57f,16f,43f,8f,30f,16f)
        }
        face(29f,30f)
        glint(13f,11f,7f); glint(42f,6f,4.5f)
        turned(12f, Offset(56f,39f)) {
            box(52f,16f,8f,49f,4f,peach)
            box(42f,16f,13f,19f,3f,vanilla)
            line(43f,22f,50f,22f,2f,sea); line(43f,29f,50f,29f,2f,sea)
            line(56f,49f,56f,58f,2.6f,vanilla)
            disc(44f,15f,4f,Color(0xFF8ADDFF))
            disc(49f,11f,3f,Color(0xFF8ADDFF))
        }
    }

    fun sweep() {
        turned(14f, Offset(53f,36f)) {
            box(49f,16f,7f,36f,3.5f,jade)
            solid(jade) {
                moveTo(43f,38f); lineTo(62f,38f); lineTo(72f,60f)
                quadraticTo(53f,65f,33f,60f)
            }
            line(41f,56f,64f,56f,3f,vanilla)
        }
        turned(24f,Offset(26f,41f)) {
            box(23f,2f,7f,41f,3.5f,Color(0xFFDE9664))
            solid(gold) {
                moveTo(17f,38f); lineTo(35f,38f); lineTo(44f,61f)
                quadraticTo(25f,67f,10f,61f)
            }
            line(21f,50f,19f,61f,2.6f,orange)
            line(27f,52f,27f,63f,2.6f,orange)
            line(33f,50f,35f,62f,2.6f,orange)
            box(15f,35f,22f,10f,4f,peach)
        }
        glint(11f,18f,7f); glint(46f,21f,6f)
    }

    fun star() {
        solid(gold) {
            moveTo(31f,10f); quadraticTo(36f,1f,41f,10f)
            lineTo(48f,23f); lineTo(63f,26f); quadraticTo(72f,28f,65f,35f)
            lineTo(54f,45f); lineTo(56f,60f); quadraticTo(56f,69f,48f,64f)
            lineTo(36f,57f); lineTo(23f,64f); quadraticTo(15f,68f,16f,60f)
            lineTo(18f,45f); lineTo(7f,35f); quadraticTo(0f,28f,9f,26f)
            lineTo(24f,23f)
        }
        line(29f,24f,34f,14f,3.3f,vanilla)
        face(36f,35f)
        glint(11f,12f,6f,peach); glint(59f,11f,7f,sea)
    }

    fun sun() {
        repeat(12) {
            turned(30f * it,Offset(36f,36f)) {
                line(36f,4f,36f,10f,5f,orange)
            }
        }
        disc(36f,36f,21f,gold,true)
        face(36f,35f)
        line(23f,27f,28f,23f,3f,vanilla)
    }

    fun moon() {
        solid(gold) {
            moveTo(39f,8f)
            cubicTo(4f,3f,-7f,55f,29f,64f)
            cubicTo(45f,68f,60f,58f,64f,45f)
            cubicTo(33f,56f,23f,27f,39f,8f)
        }
        turned(32f,Offset(26f,43f)) { face(26f,43f,true) }
        glint(54f,15f,10f,lilac); glint(45f,32f,5f,orange); glint(63f,31f,6f,sea)
    }
}

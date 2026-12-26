package app.lumicare

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.*

@Composable
fun Meadow(day: Day, look: Look = Look(), mood: Mood = day.mood, hurt:Hurt?=null, held:Use?=null) {
    val light = LocalLight.current
    val still = LocalStill.current
    var touch by remember { mutableIntStateOf(0) }
    var pet by remember { mutableStateOf(false) }
    LaunchedEffect(touch) {
        if (touch > 0) { pet = true; delay(2000); pet = false }
    }
    val cycle = rememberInfiniteTransition(label = "Люми")
    val phase by cycle.animateFloat(0f, 1f, infiniteRepeatable(tween(5400, easing = LinearEasing)), label = "Дыхание")
    val calm = mood in setOf(Mood.SLEEPY,Mood.HEADACHE,Mood.DUSTY,Mood.DIZZY,Mood.RECOVERY,Mood.TOO_MUCH,Mood.REST,Mood.HURT,Mood.SICK,Mood.SAD,Mood.QUIET,Mood.FULL,Mood.COZY,Mood.HUG)
    val fragile = mood == Mood.DIZZY || mood == Mood.RECOVERY || mood == Mood.TOO_MUCH
    val caption = mood.caption.replace("Люми", look.pet)
    val label = when {
        !pet || fragile -> caption
        look.animal == Animal.CAT -> "Мур-мур, я с тобой"
        else -> "Как хорошо, что ты рядом"
    }
    Box(Modifier.fillMaxWidth().aspectRatio(1.62f).clip(RoundedCornerShape(30.dp))
        .clickable(onClickLabel = "Погладить питомца") { touch++ }) {
        Canvas(Modifier.fillMaxSize().semantics { contentDescription = "${look.animal.title}. $caption" }) {
            val t = if(still) 0f else phase
            val wave = sin(2f * PI.toFloat() * t)
            scale(size.width / 360, size.height / 222, Offset.Zero) {
                if (look.room == Room.MEADOW) drawLandscape(light, calm, wave) else drawRoom(look.room,light)
                val rise = when {
                    mood == Mood.DELIGHT -> abs(sin(4f * PI.toFloat() * t)) * 10f
                    !calm && (pet || mood == Mood.PLAY) -> abs(wave) * 6f
                    else -> 0f
                }
                val compact = label.length > 26
                val fit = if (compact) .91f else 1f
                translate(180f, (if (compact) 154f else 166f) - rise) {
                    scale(fit,fit,Offset.Zero) {
                        drawLumi(look, mood, calm, wave, t in .83f.. .86f, pet && !fragile, t, hurt,held)
                    }
                }
                moodDecoration(mood,t,wave)
                if (mood == Mood.DELIGHT) {
                    celebration(t, wave)
                } else if ((pet && !fragile) || mood == Mood.PLAY || mood == Mood.BRIGHT) {
                    heart(96f,73f + wave * 3, .68f)
                    heart(257f,48f - wave * 4, 1f)
                } else if (mood == Mood.SLEEPY) {
                    for (i in 0..2) {
                        val x = 91f + 13f * i
                        val y = 73f - i * 17f + wave * 3f
                        val span = 7f + i * 2f
                        curve(0xFF524967,3f) {
                            moveTo(x,y); lineTo(x+span,y); lineTo(x,y+span); lineTo(x+span,y+span)
                        }
                    }
                } else if (mood == Mood.HEADACHE) {
                    translate(107f,71f + 2f * wave) {
                        shape(0xFFFFCB6B,true) {
                            moveTo(-15f,-17f); lineTo(-3f,-17f); lineTo(-4f,-6f)
                            lineTo(5f,-8f); lineTo(9f,15f); lineTo(-11f,-1f); lineTo(-5f,-2f)
                        }
                    }
                }
                drawRect(Color(0xFF243A7E).copy(alpha = .19f * (1f - light.daylight)), size=Size(360f,222f))
            }
        }
        Surface(Modifier.align(Alignment.BottomCenter).padding(horizontal=10.dp).padding(bottom=8.dp), color = Color(0xF9FFFEF5), shape = RoundedCornerShape(40.dp)) {
            Row(Modifier.padding(horizontal=14.dp, vertical=6.dp), verticalAlignment=Alignment.CenterVertically) {
                if (!fragile) {
                    Icon(Icons.Rounded.Favorite,null,Modifier.size(16.dp),tint=Color(0xFFE9816D))
                    Spacer(Modifier.width(7.dp))
                }
                Text(label, fontSize=if (label.length > 26) 12.sp else 14.sp,
                    lineHeight=16.sp, maxLines=2, overflow=TextOverflow.Ellipsis,
                    textAlign=TextAlign.Center, color=Color(0xFF303D37), style=MaterialTheme.typography.titleSmall)
            }
        }
    }
}

@Composable
internal fun Portrait(look: Look, modifier: Modifier) {
    Canvas(modifier) {
        val factor = min(size.width / (if(look.communication) 310f else 188f), size.height / 166f)
        translate(size.width / 2 - (if (look.communication) 22f else if (look.animal == Animal.SQUIRREL) 12f else 0f) * factor,
            size.height / 2 + 68f * factor) {
            scale(factor, factor, Offset.Zero) {
                drawLumi(look, Mood.CALM, false, 0f, false, false, 0f)
            }
        }
    }
}

private fun DrawScope.drawLandscape(light: Lighting, calm: Boolean, wave: Float) {
    val day = light.daylight
    val twilight = light.twilight
    val sky = lerp(lerp(Color(0xFF253364), Color(if (calm) 0xFFCECEE9 else 0xFFACE4E4), day),
        Color(0xFFFFA178), twilight)
    val horizon = lerp(lerp(Color(0xFF685E9E), Color(0xFFFFF6CE), day), Color(0xFFFFDC89), twilight)
    drawRect(Brush.verticalGradient(listOf(sky,horizon), 0f,150f), size=Size(360f,222f))
    if (day < .6f) {
        for (i in 0..24) {
            val x = ((i * 41 + 12) % 355).toFloat()
            val y = ((i * 23 + 10) % 89).toFloat()
            drawCircle(Color(0xFFFFF6D9).copy(alpha = (.6f - day) * 1.5f), 1f + (i % 3) * .34f, Offset(x,y))
        }
    }
    if (day < .25f && twilight < .5f) {
        dot(291f,40f,29f,0x33FFFBE6)
        dot(291f,40f,20f,0xFFFFFBE6)
        drawCircle(lerp(sky,horizon,.23f),17f,Offset(299f,34f))
    } else {
        val y = 42f + twilight * 42f
        dot(289f,y,32f,0x44FFFFDE); dot(289f,y,23f,0xFFFFDA7C); dot(289f,y,19f,0xFFFFEB96)
    }
    if (day > .2f || twilight > .5f) {
        cloud(59f + wave * 3, 46f, 1f)
        cloud(313f - wave * 4, 61f, .72f)
        cloud(114f - wave * 4, 79f, .43f)
    }
    shape(0xFF99D3AD) {
        moveTo(-5f,93f); quadraticTo(41f,68f,126f,118f)
        quadraticTo(195f,165f,269f,108f); quadraticTo(325f,72f,368f,86f)
        lineTo(368f,224f); lineTo(-5f,224f)
    }
    for (i in listOf(6,24,45,67,289,312,337,357)) {
        val y = 97f + (i % 11) * 3
        val x = i.toFloat()
        oval(x,y,14f,24f,0xFF6FBA94)
        line(x,y-9,x,y+30,0xFF418D70,2.5f)
        line(x,y+7,x+6,y,0xFF418D70,2f)
    }
    shape(0xFFB7DE8C) {
        moveTo(-2f,130f); quadraticTo(60f,96f,168f,130f)
        quadraticTo(270f,160f,365f,112f); lineTo(365f,224f); lineTo(-2f,224f)
    }
    shape(0xFFD4ECA1) {
        moveTo(-2f,169f); quadraticTo(182f,100f,365f,169f)
        lineTo(365f,224f); lineTo(-2f,224f)
    }
    oval(177f,169f,92f,12f,0x7784B766)
    for ((x,y) in listOf(20 to 152,53 to 178,89 to 137,271 to 155,313 to 142,343 to 174,66 to 122)) {
        flower(x.toFloat(),y.toFloat(), if (x % 3 == 0) 0xFFFFAC93 else 0xFFFFFCE2)
    }
    for (i in 0..15) {
        val x = (i * 53 % 358).toFloat()
        val y = 190f + i * 11 % 39
        rotate(-25f,Offset(x,y)) { oval(x,y,9f,23f,0xFF7ABF85) }
        rotate(32f,Offset(x,y)) { oval(x+8,y,8f,19f,0xFF95CA77) }
    }
    for (i in 0..8) flower((i * 77 % 352).toFloat(),202f + i * 7 % 18, if(i%2==0) 0xFFFFC887 else 0xFFFFFADE)
    drawRect(Color(0xFF1B2455).copy(alpha=.38f * (1f-day)), size=Size(360f,222f))
    drawRect(Color(0xFFFF8D42).copy(alpha=.18f * twilight), size=Size(360f,222f))
}

private val ink = 0xFF51463D
private val cream = 0xFFFFF9E8
private fun DrawScope.dot(x:Float, y:Float, r:Float, c:Long) = drawCircle(Color(c),r,Offset(x,y))
private fun DrawScope.oval(x:Float, y:Float, rx:Float, ry:Float, c:Long) =
    drawOval(Color(c),Offset(x-rx,y-ry),Size(2*rx,2*ry))
private fun DrawScope.line(x:Float,y:Float,u:Float,v:Float,c:Long,w:Float) =
    drawLine(Color(c),Offset(x,y),Offset(u,v),w,StrokeCap.Round)
private fun DrawScope.shape(c:Long, outline:Boolean=false, path:Path.()->Unit) {
    val p = Path().apply(path).apply { close() }
    drawPath(p,Color(c))
    if (outline) drawPath(p,Color(ink),style=Stroke(width=2.6f,join=StrokeJoin.Round))
}
private fun DrawScope.curve(c:Long,w:Float,path:Path.()->Unit) =
    drawPath(Path().apply(path),Color(c),style=Stroke(width=w,cap=StrokeCap.Round))
private fun DrawScope.cloud(x:Float,y:Float,s:Float) = translate(x,y) {
    scale(s,s,Offset.Zero) {
        val c = 0xFFFFFEF3
        dot(-17f,-4f,10f,c); dot(-2f,-10f,16f,c); dot(15f,-4f,10f,c); oval(0f,1f,33f,6f,c)
    }
}
private fun DrawScope.flower(x:Float,y:Float,c:Long) {
    line(x,y,x,y+11f,0xFF61A76F,2f)
    repeat(5) { rotate(72f * it,Offset(x,y)) { oval(x,y-4,2.6f,3.7f,c) } }
    dot(x,y,2.7f,0xFFEBA54A)
}
private fun DrawScope.heart(x:Float,y:Float,s:Float) = translate(x,y) {
    scale(s,s,Offset.Zero) {
        shape(0xFFF48D73) {
            moveTo(0f,10f); cubicTo(-23f,-3f,-7f,-16f,0f,-6f)
            cubicTo(7f,-16f,23f,-3f,0f,10f)
        }
    }
}

private fun DrawScope.celebration(phase: Float, wave: Float) {
    repeat(14) { index ->
        val side = if (index % 2 == 0) -1f else 1f
        val t = (phase + index * .37f) % 1f
        val x = 180f + side * (75f + index * 11 % 76 + 6f*sin(10f*t))
        val y = 174f - t * 162f
        val r = (6f + index % 5) * sin(PI.toFloat()*t)
        if (index % 3 == 0) {
            shape(0xFFFFEE92) {
                moveTo(x,y-1.6f*r); quadraticTo(x+.2f*r,y-.2f*r,x+r,y)
                quadraticTo(x+.2f*r,y+.2f*r,x,y+1.6f*r)
                quadraticTo(x-.2f*r,y+.2f*r,x-r,y)
                quadraticTo(x-.2f*r,y-.2f*r,x,y-1.6f*r)
            }
        } else {
            drawCircle(Color(0x758BE1EC),r,Offset(x,y))
            drawCircle(Color(0xEAFFF9F0),r,Offset(x,y),style=Stroke(1.5f))
            dot(x-r*.32f,y-r*.4f,r*.23f,0xFFFFFFFF)
        }
    }
    heart(99f,79f + 7f*wave,.8f)
    heart(254f,43f - wave*6f,1.15f)
    heart(78f,51f - wave*4f,.56f)
}

private fun DrawScope.drawLumi(
    look: Look, mood: Mood, calm: Boolean, wave: Float, blink: Boolean, pet: Boolean, phase: Float, hurt:Hurt?=null, held:Use?=null
) {
    val fur = look.coat.fur
    val dizzy = mood == Mood.DIZZY
    val sway = when (mood) {
        Mood.DIZZY -> wave * 4f
        Mood.SLEEPY -> wave * 2.5f
        Mood.DELIGHT -> wave * 3f
        else -> 0f
    }
    if (look.wheelchair) chairBack()
    rotate(sway, Offset(0f,-12f)) {
        scale(1f - wave * .012f, 1f + wave * .018f, Offset.Zero) {
            tail(look, wave)
            shape(fur, true) {
                moveTo(-33f,-52f); cubicTo(-57f,2f,-31f,0f,0f,0f)
                cubicTo(31f,0f,57f,2f,33f,-52f)
            }
            oval(0f,-21f,22f,18f,cream)
            for(i in listOf(-1,1)) {
                val x=i*23f
                val limb = if (i == -1) look.lowerLeft else look.lowerRight
                if (limb == Limb.ABSENT) continue
                oval(x,-3f,13f,8f,ink)
                oval(x,-3f,10.5f,5.8f,pawColor(look,limb))
                if (limb != Limb.PAW) {
                    line(x-8f,1f,x+8f,1f,ink,2f)
                    line(x-4f,-6f,x+3f,-6f,cream,1.9f)
                }
            }
            collar(look, calm)
            if (mood == Mood.HURT) {
                val shift = if (look.stoma) -9f else 0f
                translate(shift,0f) {
                    drawRoundRect(Color(0xFFDA7867),Offset(-14f,-33f),Size(28f,28f),CornerRadius(9f))
                    line(-5f,-35f,5f,-35f,ink,5f)
                    line(-8f,-25f,-8f,-15f,0xFFFFAC8F,2.2f)
                }
            }
            for (i in listOf(-1,1)) {
                val x=i*30f
                val limb = if (i == -1) look.upperLeft else look.upperRight
                if (limb == Limb.ABSENT) continue
                rotate((if (mood == Mood.DELIGHT) 77f else 25f)*i,Offset(x,-24f)) {
                    oval(x,-24f,10f,15f,ink)
                    oval(x,-24f,7.5f,12.5f,pawColor(look,limb))
                    if (limb != Limb.PAW) {
                        line(x-7f,-30f,x+7f,-30f,ink,3f)
                        line(x-7f,-20f,x+7f,-20f,ink,2f)
                        dot(x,-25f,3.4f,0xFF2D6A75); dot(x,-25f,1.8f,cream)
                        line(x-2f,-16f,x-2f,-12f,0xFF337981,1.5f)
                        line(x+2f,-16f,x+2f,-12f,0xFF337981,1.5f)
                    }
                }
            }
            if (look.stoma) pouch()
            translate(0f, if (calm) 5f else 0f) {
                val tilt = when {
                    mood == Mood.LISTEN -> -9f + wave * 3f
                    mood == Mood.THOUGHT -> 7f
                    mood == Mood.WINK -> 5f
                    dizzy -> 3f * wave
                    mood == Mood.SLEEPY -> 7f + 4f*wave
                    mood == Mood.HEADACHE -> -6f
                    else -> 0f
                }
                rotate(tilt, Offset(0f,-70f)) {
                    head(look, wave)
                    rotate(if (mood == Mood.DUSTY) -11f else 0f,Offset(0f,-104f)) {
                        hairstyle(look.hair, wave)
                    }
                    if (mood == Mood.DUSTY) {
                        oval(-37f,-55f,5.4f,3.3f,0xAA9A6950)
                        dot(-30f,-52f,2.3f,0xAA9A6950)
                        dot(24f,-92f,3.7f,0x889A6950)
                        dot(30f,-95f,2f,0x889A6950)
                    }
                    expression(look,mood,calm,blink,pet,phase)
                    if(hurt!=null) {
                        if(hurt==Hurt.WOUND) rotate(-24f,Offset(-32f,-52f)) {
                            drawRoundRect(Color(0xFFCE825F),Offset(-42f,-56f),Size(20f,8f),CornerRadius(3f))
                            drawRoundRect(Color(0xFFFFDEC3),Offset(-36f,-55f),Size(8f,6f),CornerRadius(2f))
                        } else {
                            oval(-30f,-55f,9f,5f,0xCC90699E)
                            oval(-34f,-56f,5f,4f,0x887C5091)
                        }
                    }
                    if (look.hearingAid) hearingAid()
                    if (mood == Mood.SICK || mood == Mood.HURT || mood == Mood.RECOVERY) {
                        drawRoundRect(Color(0xFF90C5DD),Offset(-18f,-100f),Size(36f,13f),CornerRadius(4f))
                        line(-12f,-96f,11f,-96f,0xFFE0F0FF,2f)
                    }
                }
            }
        }
    }
    if (look.wheelchair) chairWheels()
    drawInclusive(look)
    if (held != null) smokingItem(held,look)
}

private const val pandaFur = 0xFF575566
private const val sealPoint = 0xFF725044
private const val peach = 0xFFFFAE9E

private fun pawColor(look: Look, limb: Limb): Long = when (limb) {
    Limb.STEEL -> 0xFF99ABB9
    Limb.CYAN -> 0xFF8FD2D0
    Limb.BERRY -> 0xFFDA82B1
    else -> when (look.animal) {
        Animal.PANDA -> pandaFur
        Animal.SIAMESE -> sealPoint
        else -> look.coat.fur
    }
}

private fun DrawScope.tail(look: Look, wave: Float) {
    val color = if (look.animal == Animal.SIAMESE) sealPoint else look.coat.shade
    rotate(4f * wave, Offset(35f,-5f)) {
        when (look.animal) {
            Animal.CAT, Animal.SIAMESE, Animal.SPHYNX -> for ((c,w) in listOf(ink to 19f, color to 14f)) curve(c,w) {
                moveTo(26f,-6f); quadraticTo(68f,1f,67f,-22f+wave*4)
            }
            Animal.SQUIRREL -> {
                shape(color,true) {
                    moveTo(20f,-5f); cubicTo(100f,13f,126f,-80f,81f,-99f)
                    cubicTo(65f,-107f,57f,-100f,51f,-106f)
                    quadraticTo(52f,-99f,59f,-97f); cubicTo(39f,-93f,40f,-63f,63f,-67f)
                    cubicTo(80f,-50f,55f,-28f,31f,-31f)
                }
                curve(look.coat.fur,8f) {
                    moveTo(56f,-16f); cubicTo(99f,-32f,102f,-95f,65f,-86f)
                    quadraticTo(53f,-81f,65f,-77f)
                }
            }
            Animal.FOX -> {
                shape(color,true) {
                    moveTo(22f,-11f); cubicTo(41f,2f,88f,0f,90f,-59f)
                    quadraticTo(84f,-54f,79f,-54f); lineTo(79f,-66f)
                    cubicTo(66f,-39f,36f,-56f,22f,-11f)
                }
                shape(cream) {
                    moveTo(61f,-43f); quadraticTo(74f,-47f,77f,-56f)
                    lineTo(77f,-51f); lineTo(88f,-56f); quadraticTo(88f,-38f,78f,-28f)
                    lineTo(73f,-38f); lineTo(66f,-34f)
                }
            }
            else -> {
                dot(41f,-19f,16f,ink)
                dot(41f,-19f,13.5f,if (look.animal == Animal.BUNNY) cream else color)
            }
        }
    }
}

private fun DrawScope.head(look: Look, wave: Float) {
    val fur = look.coat.fur
    val animal = look.animal
    val pointed = animal == Animal.CAT || animal == Animal.FOX || animal == Animal.SIAMESE || animal == Animal.SPHYNX
    for (side in listOf(-1f,1f)) scale(side,1f,Offset.Zero) {
        when (animal) {
            Animal.BUNNY -> rotate(16f + side * wave * 5f,Offset(26f,-97f)) {
                oval(26f,-118f,15f,33f,ink); oval(26f,-118f,12.6f,30.6f,fur)
                oval(26f,-118f,7.5f,23f,peach)
            }
            Animal.PANDA, Animal.BEAR -> {
                dot(40f,-101f,20f,ink)
                dot(40f,-101f,17.5f,if (animal == Animal.PANDA) pandaFur else fur)
                dot(40f,-101f,11f,if (animal == Animal.PANDA) 0xFF8D8091 else peach)
            }
            Animal.SQUIRREL -> {
                shape(fur,true) {
                    moveTo(25f,-97f); quadraticTo(24f,-124f,42f,-135f)
                    lineTo(41f,-125f); lineTo(49f,-130f); quadraticTo(55f,-106f,47f,-85f)
                }
                oval(39f,-105f,7f,14f,look.coat.shade)
            }
            else -> Unit
        }
    }
    shape(fur,true) {
        moveTo(-52f,-85f)
        if (pointed) {
            val tip = if (animal == Animal.FOX || animal == Animal.SPHYNX) -147f else -127f
            val spread = if (animal == Animal.SPHYNX) 84f else 64f
            cubicTo(-spread,tip,-46f,tip,-26f,-106f)
            quadraticTo(0f,-112f,26f,-106f)
            cubicTo(46f,tip,spread,tip,52f,-85f)
        } else {
            cubicTo(-40f,-119f,40f,-119f,52f,-85f)
        }
        cubicTo(78f,-19f,-78f,-19f,-52f,-85f)
    }
    if (animal == Animal.SIAMESE) {
        drawOval(Brush.radialGradient(listOf(Color(0xFF795345), Color(0xFF966F5B), Color(fur)),
            center = Offset(0f,-69f), radius = 49f), topLeft=Offset(-49f,-102f), size=Size(98f,62f))
    }
    if (animal == Animal.SPHYNX) {
        for (y in listOf(-98f,-93f,-88f)) curve(look.coat.shade,1.7f) {
            moveTo(-14f,y); quadraticTo(0f,y+4f,14f,y)
        }
    }
    for (side in listOf(-1f,1f)) scale(side,1f,Offset.Zero) {
        if (animal == Animal.SIAMESE) shape(sealPoint) {
            moveTo(28f,-106f); cubicTo(47f,-125f,61f,-125f,51f,-86f)
        } else if (animal == Animal.SPHYNX) shape(0xFFEA9292) {
            moveTo(34f,-103f); cubicTo(51f,-134f,75f,-138f,51f,-91f)
        } else if (pointed) shape(0xFFFFBAA6) {
            moveTo(34f,-103f); quadraticTo(53f,if (animal == Animal.FOX) -138f else -122f,47f,-93f)
        }
        when (animal) {
            Animal.SQUIRREL, Animal.FOX -> shape(cream) {
                moveTo(0f,-59f); quadraticTo(22f,-55f,52f,-74f)
                cubicTo(49f,-51f,20f,-39f,0f,-37f)
            }
            Animal.PANDA -> rotate(-28f,Offset(22f,-71f)) { oval(22f,-71f,13f,16f,pandaFur) }
            Animal.CAT, Animal.SIAMESE -> {
                line(46f,-62f,59f,-65f,ink,1.4f); line(45f,-58f,57f,-56f,ink,1.4f)
            }
            else -> Unit
        }
        oval(36f,-59f,8f,4.5f,peach)
    }
    if (animal == Animal.BEAR) oval(0f,-59f,17f,12f,cream)
}

private fun DrawScope.collar(look: Look, calm: Boolean) {
    when (look.collar) {
        Collar.SCARF -> {
            shape(if(calm) 0xFFA798D2 else 0xFFFF9869,true) {
                moveTo(-38f,-48f); lineTo(39f,-49f); quadraticTo(38f,-29f,0f,-17f)
                quadraticTo(-39f,-28f,-38f,-48f)
            }
            dot(0f,-29f,5f,0xFFFFE580)
        }
        Collar.BOW -> translate(0f,-30f) { bow(0xFF669CCC,.84f) }
        Collar.LEAF -> {
            curve(ink,2.4f) { moveTo(-25f,-43f); quadraticTo(0f,-16f,25f,-43f) }
            rotate(30f,Offset(0f,-25f)) {
                oval(0f,-25f,7f,11f,ink); oval(0f,-25f,5f,9f,0xFF73C392)
                line(0f,-28f,0f,-19f,0xFF2B7357,1.8f)
            }
        }
        Collar.NONE -> Unit
    }
}

private fun DrawScope.bow(color: Long, factor: Float) = scale(factor, factor, Offset.Zero) {
    for (side in listOf(-1f,1f)) scale(side,1f,Offset.Zero) {
        shape(color,true) {
            moveTo(2f,-4f); cubicTo(21f,-19f,25f,-11f,20f,9f)
            quadraticTo(18f,15f,2f,3f)
        }
        line(7f,0f,12f,-2f,ink,1.8f)
    }
    dot(0f,0f,7f,ink); dot(0f,0f,4.8f,0xFFFFD581)
}

private fun DrawScope.hairstyle(style: Hair, wave: Float) {
    when (style) {
        Hair.BARE -> Unit
        Hair.SPROUT -> rotate(8*wave, Offset(0f,-108f)) {
            line(0f,-109f,0f,-122f,0xFF3C7860,4f)
            shape(0xFF83C967,true) { moveTo(0f,-120f); quadraticTo(-18f,-115f,-23f,-132f); quadraticTo(-2f,-136f,0f,-120f) }
            shape(0xFF55AE7F,true) { moveTo(0f,-119f); quadraticTo(22f,-114f,25f,-136f); quadraticTo(3f,-138f,0f,-119f) }
        }
        Hair.BOW -> translate(-27f,-106f) {
            rotate(-15f + 3f*wave,Offset.Zero) { bow(0xFFF289A0,.93f) }
        }
        Hair.DAISIES -> for (i in -2..2) {
            val x = i * 17f
            val y = -109f + i * i * 2f
            repeat(6) { rotate(60f*it,Offset(x,y)) { oval(x,y-6f,4f,5f,if (i%2==0) 0xFFFFF5DA else peach) } }
            dot(x,y,5f,0xFFE8AA40)
        }
        Hair.WAVE -> rotate(wave * 3,Offset(0f,-106f)) {
            shape(0xFFAA6344,true) {
                moveTo(-29f,-105f); cubicTo(-13f,-136f,14f,-117f,24f,-128f)
                cubicTo(34f,-113f,17f,-94f,-6f,-95f); lineTo(-2f,-101f)
                quadraticTo(-15f,-96f,-29f,-105f)
            }
            curve(0xFFF5B25E,3.2f) { moveTo(-17f,-109f); quadraticTo(-13f,-115f,8f,-113f) }
        }
        Hair.CURLS -> {
            val curls = listOf(-29 to -104,-18 to -118,0 to -124,18 to -118,29 to -104,0 to -108)
            for (border in listOf(true,false)) for ((x,y) in curls) {
                dot(x.toFloat(),y.toFloat(), if (border) 15f else 12.8f, if (border) ink else 0xFFA083DD)
            }
            curve(0xFFDCCBFF,4f) {
                moveTo(-22f,-117f); quadraticTo(-25f,-123f,-17f,-124f)
                moveTo(-5f,-126f); quadraticTo(0f,-133f,7f,-127f)
                moveTo(16f,-112f); quadraticTo(24f,-112f,21f,-118f)
            }
        }
    }
}

private fun DrawScope.expression(look: Look, mood: Mood, calm: Boolean, blink: Boolean, pet: Boolean, phase: Float) {
    val marked = look.animal == Animal.PANDA || look.animal == Animal.SIAMESE
    val pigment = if (marked) cream else ink
    val anxious = calm && !pet && mood != Mood.REST && mood != Mood.SLEEPY && mood != Mood.DUSTY
    val shades = look.frame != Frame.NONE && look.tinted
    val eyeInk = if (shades || marked) cream else ink
    if (look.frame != Frame.NONE) {
        curve(0xFF3C394B,3f) { moveTo(-8f,-71f); quadraticTo(0f,-78f,8f,-71f) }
    }
    for (side in listOf(-1f,1f)) scale(side,1f,Offset.Zero) {
        val covered = if (side == -1f) look.patch == Patch.LEFT else look.patch == Patch.RIGHT
        if (covered) {
            curve(ink,3.5f) { moveTo(2f,-81f); lineTo(24f,-71f); lineTo(49f,-91f) }
            shape(0xFF464559,true) {
                moveTo(10f,-80f); quadraticTo(20f,-85f,34f,-80f)
                cubicTo(43f,-53f,6f,-53f,10f,-80f)
            }
            line(15f,-77f,25f,-78f,0xFF888399,2.4f)
        }
        if (look.frame != Frame.NONE) lens(look.frame, shades && !covered)
        if (!covered) {
            if (anxious) line(13f,-88f,23f,-85f,pigment,2.5f)
            when {
                mood == Mood.DIZZY -> rotate(phase*720f,Offset(22f,-71f)) {
                    curve(eyeInk,2.4f) {
                        moveTo(22f,-71f)
                        for (k in 1..46) {
                            val angle = .245f*k
                            lineTo(22f + .185f*k*cos(angle), -71f + .185f*k*sin(angle))
                        }
                    }
                }
                mood == Mood.EAGER || mood == Mood.PROUD -> {
                    dot(22f,-71f,8f,ink)
                    repeat(4) { rotate(it*90f,Offset(22f,-71f)) {
                        shape(0xFFFFE391) { moveTo(22f,-79f);lineTo(19f,-71f);lineTo(25f,-71f) }
                    } }
                }
                mood == Mood.PEACE || mood == Mood.DREAM -> curve(eyeInk,3f) {
                    moveTo(15f,-72f); quadraticTo(22f,-65f,29f,-72f)
                }
                (mood == Mood.WINK && side<0f) || mood == Mood.GLEE || mood == Mood.TASTY ||
                pet || mood == Mood.PLAY || mood == Mood.DELIGHT -> curve(eyeInk,3.8f) {
                    moveTo(15f,-70f); quadraticTo(22f,-80f,29f,-70f)
                }
                mood == Mood.TOO_MUCH || mood == Mood.HURT || (mood == Mood.HEADACHE && side == -1f) -> curve(eyeInk,3.4f) {
                    moveTo(27f,-76f); lineTo(17f,-71f); lineTo(27f,-66f)
                }
                mood == Mood.RECOVERY || mood == Mood.FULL -> {
                    line(15f,-72f,28f,-72f,eyeInk,3.2f)
                    line(18f,-67f,25f,-67f,eyeInk,1.4f)
                }
                blink || (calm && mood != Mood.DUSTY) -> curve(eyeInk,3.4f) {
                    moveTo(15f,-69f); quadraticTo(21f,-63f,28f,-69f)
                }
                !shades -> {
                    if (marked) oval(22f,-71f,7.4f,9f,if (look.animal==Animal.SIAMESE) 0xFF77D3FF else cream)
                    oval(22f,-71f,if (marked) 4.8f else 5.6f,if (marked) 6.4f else 7.7f,0xFF413941)
                    dot(20f,-74f,2.1f,0xFFFFFFFF)
                }
            }
            if (side == 1f && anxious && (mood == Mood.SAD || mood == Mood.TOO_MUCH || mood == Mood.RECOVERY)) {
                translate(0f, 2f * sin(phase * 2f * PI.toFloat())) {
                    shape(0xFF77CBE5) { moveTo(30f,-59f); cubicTo(16f,-44f,44f,-44f,30f,-59f) }
                    dot(29f,-53f,1.5f,cream)
                }
            }
        }
    }
    if (look.animal == Animal.SQUIRREL && !anxious && look.lips == LipColor.NONE) {
        drawRoundRect(Color.White,Offset(-4f,-60f), Size(8f,7f), CornerRadius(2f))
        line(0f,-59f,0f,-54f,0xFFBA8D74,1.1f)
    }
    if (mood == Mood.SPARKLE) {
        drawRoundRect(Color(ink),Offset(-13f,-60f),Size(26f,11f),CornerRadius(6f))
        drawRoundRect(Color.White,Offset(-11f,-58f),Size(22f,7f),CornerRadius(4f))
        line(-8f,-55f,8f,-55f,0xFFDCD9EC,1f)
    } else if (mood == Mood.DELIGHT || mood == Mood.GLEE || mood == Mood.EAGER) {
        val lip = if (look.lips == LipColor.NONE) ink else look.lips.paint
        shape(lip) {
            moveTo(-13f,-59f); quadraticTo(0f,-56f,13f,-59f)
            cubicTo(12f,-38f,-12f,-38f,-13f,-59f)
        }
        oval(0f,-49f,6.8f,3.8f,peach)
    } else if (mood == Mood.SLEEPY && !pet) {
        oval(0f,-55f,4f,5.5f,if (look.lips == LipColor.NONE) ink else look.lips.paint)
    } else if (look.lips != LipColor.NONE) {
        shape(look.lips.paint) {
            moveTo(-10f,-56f); quadraticTo(-4f,-65f,0f,-60f)
            quadraticTo(4f,-65f,10f,-56f); quadraticTo(0f,-45f,-10f,-56f)
        }
        curve(0xFF85334C,1.7f) {
            moveTo(-8f,-56f); quadraticTo(0f,if (anxious) -61f else -53f,8f,-56f)
        }
        line(-3f,-54f,1f,-53f,0xFFFFB7AD,1.4f)
    } else if (anxious) {
        curve(pigment,2.8f) { moveTo(-6f,-55f); quadraticTo(0f,-61f,6f,-55f) }
    } else {
        curve(pigment,2.6f) {
            moveTo(-8f,-62f); quadraticTo(-4f,-55f,0f,-62f); quadraticTo(4f,-55f,8f,-62f)
        }
    }
    oval(0f,-64f,3.6f,2.6f,if (marked) peach else ink)
}

private fun DrawScope.lens(frame: Frame, shades: Boolean) {
    val rim = if (frame == Frame.HEART) 0xFFE37295 else 0xFF423C54
    val glass = if (shades) 0xFF363A56 else 0x25F3FFFF
    line(36f,-76f,51f,-80f,rim,3f)
    val p = Path().apply {
        when (frame) {
            Frame.ROUND -> addOval(Rect(7f,-86f,37f,-56f))
            Frame.SQUARE -> addRoundRect(RoundRect(Rect(6f,-83f,40f,-59f),CornerRadius(6f)))
            Frame.HEART -> {
                moveTo(22f,-55f)
                cubicTo(-9f,-76f,11f,-92f,22f,-80f)
                cubicTo(33f,-92f,53f,-76f,22f,-55f)
            }
            Frame.CAT -> {
                moveTo(7f,-78f); quadraticTo(20f,-85f,42f,-85f)
                cubicTo(41f,-49f,5f,-51f,7f,-78f)
            }
            Frame.NONE -> Unit
        }
        close()
    }
    drawPath(p,Color(glass))
    drawPath(p,Color(rim), style=Stroke(width=3.2f,join=StrokeJoin.Round))
    line(29f,-78f,33f,-73f,0xA9FFFFFF,1.9f)
}

private fun DrawScope.chairBack() {
    for (s in listOf(-1f,1f)) scale(s,1f,Offset.Zero) {
        line(42f,-8f,49f,-61f,ink,9f); line(42f,-8f,49f,-61f,0xFF7DBCC7,4f)
        line(49f,-61f,61f,-61f,ink,7f)
    }
    drawRoundRect(Color(ink), Offset(-46f,-21f),Size(92f,21f),CornerRadius(7f))
    drawRoundRect(Color(0xFF54858D), Offset(-43f,-19f),Size(86f,16f),CornerRadius(6f))
}

private fun DrawScope.chairWheels() {
    for (s in listOf(-1f,1f)) scale(s,1f,Offset.Zero) {
        rotate(10f,Offset(51f,-17f)) {
            oval(51f,-17f,12.5f,26f,ink); oval(51f,-17f,9f,22.5f,0xFF87CBD0)
            oval(51f,-17f,6f,19f,0xFFE5F0ED)
            line(51f,-35f,51f,1f,0xFF6496A6,1.8f)
            line(45f,-25f,57f,-9f,0xFF6496A6,1.8f)
            line(57f,-25f,45f,-9f,0xFF6496A6,1.8f)
            dot(51f,-17f,4f,ink); dot(51f,-17f,2f,cream)
        }
        line(41f,-12f,33f,6f,ink,4f)
        dot(33f,6f,5f,ink); dot(33f,6f,2.3f,0xFF9CD1DA)
        line(11f,6f,29f,6f,ink,3f)
    }
}

private fun DrawScope.pouch() {
    translate(11f,-24f) {
        shape(0xFFFFDAAB,true) {
            moveTo(-7f,0f); quadraticTo(0f,-9f,7f,0f); lineTo(9f,14f)
            cubicTo(11f,25f,-11f,25f,-9f,14f)
        }
        dot(0f,2f,6f,0xFFFFF4DD); dot(0f,2f,3.3f,0xFFCB7B64)
        line(-4f,16f,4f,16f,0xFFB98064,1.9f)
    }
}

private fun DrawScope.hearingAid() {
    curve(ink,8f) { moveTo(49f,-98f); cubicTo(66f,-103f,65f,-82f,59f,-82f) }
    curve(0xFF8DE7DB,4.5f) { moveTo(49f,-98f); cubicTo(66f,-103f,65f,-82f,59f,-82f) }
    oval(58f,-83f,7f,10f,ink); oval(58f,-83f,4.8f,7.8f,0xFF52B5B9)
    dot(58f,-85f,2.6f,cream); dot(58f,-80f,1.4f,0xFF215F6C)
    dot(48f,-98f,3.4f,0xFFC1F3E1)
}
private fun DrawScope.smokingItem(item: Use, look: Look) {
    val right = look.upperRight != Limb.ABSENT
    val base = if (right || look.upperLeft!=Limb.ABSENT) 32f else 75f
    val y = if(base==75f) 3f else -22f
    scale(if(right) 1f else -1f,1f,Offset.Zero) {
        rotate(if(base==75f) 0f else -16f,Offset(base,y)) {
            if(item==Use.CIGARETTE) {
                line(base,y,base+34,y,ink,7f)
                line(base,y,base+33,y,0xFFFFF9ED,4f)
                line(base,y,base+9,y,0xFFBA845C,4f)
                line(base+31,y,base+34,y,0xFF8C8581,4f)
            } else {
                line(base+1,y,base+34,y,ink,8f)
                drawRoundRect(Color(ink),Offset(base+6,y-6),Size(25f,12f),CornerRadius(3f))
                drawRoundRect(Color(0xFF8B9DA5),Offset(base+8,y-4),Size(21f,8f),CornerRadius(2f))
                line(base+15,y-3,base+15,y+3,ink,2f)
            }
        }
    }
}

private fun DrawScope.moodDecoration(mood: Mood,t:Float,wave:Float) {
    val y=70f+wave*3f
    fun star(x:Float,sy:Float,r:Float) {
        shape(0xFFFFCF56,true) {
            moveTo(x,sy-r);lineTo(x+r*.28f,sy-r*.25f);lineTo(x+r,sy)
            lineTo(x+r*.28f,sy+r*.25f);lineTo(x,sy+r)
            lineTo(x-r*.28f,sy+r*.25f);lineTo(x-r,sy);lineTo(x-r*.28f,sy-r*.25f)
        }
    }
    when(mood) {
        Mood.SPARKLE,Mood.WINK,Mood.PROUD -> {
            star(105f,y-2,11f); star(257f,y+6,8f)
            if (mood==Mood.PROUD) {
                shape(0xFFFFCA68,true) {moveTo(158f,37f);lineTo(153f,17f);lineTo(171f,26f);lineTo(180f,10f)
                    lineTo(190f,26f);lineTo(207f,17f);lineTo(202f,37f)}
                dot(180f,28f,3.5f,0xFFF38368)
            } else if(mood==Mood.SPARKLE) star(88f,y-19,6f)
        }
        Mood.FRESH -> repeat(5) {
            val x=if(it%2==0) 91f+it*6f else 262f-it*5f
            val cy=y+28-it*10f+4*cos(t*6.28f+it)
            dot(x,cy,7f,0xFF66BDE4); dot(x-1,cy-1,5f,0xFFA8E6F7);dot(x-2,cy-2,1.8f,cream)
        }
        Mood.WALK, Mood.EAGER -> for(i in 0..2) {
            val x=92f+13*i
            val cy=y+16-i*14
            if(mood==Mood.WALK) {
                oval(x,cy,4f,4f,ink)
                repeat(3){ k -> dot(x-5+5*k,cy-6+(if(k==1) -2 else 0),1.9f,ink) }
            } else line(x-17,cy-8,x-9,cy-2,0xFFE69738,4f)
        }
        Mood.HUG, Mood.CARED, Mood.GLEE -> {
            heart(102f,y,1.1f);heart(257f,y-13f,.72f)
            if (mood==Mood.GLEE) celebration(t,wave)
            if (mood==Mood.CARED) {
                line(102f,y-5f,102f,y+4f,cream,3f);line(97f,y,107f,y,cream,3f)
            }
        }
        Mood.DREAM, Mood.PEACE, Mood.THOUGHT -> {
            dot(112f,y,3f,cream);dot(105f,y-10,5f,cream)
            cloud(86f,y-25,.85f)
            if(mood==Mood.DREAM) star(86f,y-30,8f)
            if(mood==Mood.PEACE) flower(85f,y-33,0xFF79C779)
            if(mood==Mood.THOUGHT) repeat(3) {dot(78f+it*8,y-28,1.9f,ink)}
        }
        Mood.COZY -> {
            drawRoundRect(Color(0xFFA497CC),Offset(139f,133f),Size(82f,34f),CornerRadius(14f))
            repeat(3){line(149f+it*22,161f,155f+it*22,139f,0xFFCABAEB,4f)}
            heart(182f,149f,.8f)
        }
        Mood.LISTEN -> repeat(3) { i ->
            val x=107f-i*8f
            curve(0xFF576B88,3f) {moveTo(x,y-6-i*4);quadraticTo(x-9-i*3,y,x,y+6+i*4)}
        }
        Mood.TASTY -> {
            oval(99f,y,12f,14f,0xFFDE6257);oval(111f,y,12f,14f,0xFFDE6257)
            line(105f,y-10,108f,y-20,ink,3f)
            oval(115f,y-20,7f,4f,0xFF4F9D62)
            dot(97f,y-6,3f,cream)
        }
        else -> Unit
    }
}

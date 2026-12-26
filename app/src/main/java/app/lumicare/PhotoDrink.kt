package app.lumicare

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import java.io.File
import kotlinx.coroutines.*
import kotlin.math.roundToInt

private val photoGreen = Color(0xFF246955)
private val photoMint = Color(0xFFE0F2E7)
private val photoShape = RoundedCornerShape(22.dp)

// Храним только уменьшенную копию в памяти на время проверки, в том числе при повороте.
internal class PhotoSession : ViewModel() {
    var image by mutableStateOf<Bitmap?>(null)
    var marks by mutableStateOf<Markers?>(null)
    var busy by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    private var loading: Job? = null

    fun clearPhoto() {
        loading?.cancel()
        image = null
        marks = null
        busy = false
        error = null
    }

    fun load(context: Context, uri: Uri, temporary: File? = null) {
        clearPhoto()
        busy = true
        loading = viewModelScope.launch {
            try {
                val (bitmap, suggestion) = withContext(Dispatchers.IO) {
                    // ImageDecoder применяет ориентацию EXIF. Для getPixels нужна программная копия.
                    val source = ImageDecoder.createSource(context.contentResolver, uri)
                    val decoded = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                        val w = info.size.width
                        val h = info.size.height
                        require(minOf(w, h) >= 96 && w.toFloat() / h in 0.33f..3f)
                        val factor = minOf(1f, 1200f / maxOf(w, h))
                        decoder.setTargetSize((w * factor).roundToInt(), (h * factor).roundToInt())
                        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    }
                    val w = decoded.width
                    val h = decoded.height
                    val pixels = IntArray(w * h)
                    decoded.getPixels(pixels, 0, w, 0, 0, w, h)
                    decoded to Volume.suggest(pixels, w, h)
                }
                marks = suggestion
                image = bitmap
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                error = "Не удалось прочитать снимок. Попробуйте другое фото без панорамы."
            } finally {
                if (isActive) busy = false
                if (temporary != null) withContext(NonCancellable + Dispatchers.IO) { temporary.delete() }
            }
        }
    }
}

@Composable
fun PhotoDrink(
    initialWidth: Double?,
    onCalibrate: (Double) -> Unit,
    onSave: (Int) -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val session: PhotoSession = viewModel()
    var width by rememberSaveable { mutableStateOf(initialWidth?.takeIf { it in 2.0..20.0 }) }
    var calibrating by rememberSaveable { mutableStateOf(width == null) }
    var cameraPath by rememberSaveable { mutableStateOf<String?>(null) }
    val folder = remember(context) { File(context.cacheDir, "photos") }

    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val file = cameraPath?.let { File(folder, it) }
        cameraPath = null
        if (ok && file != null) session.load(context.applicationContext, Uri.fromFile(file), file)
        else {
            file?.delete()
            if (ok) session.error = "Снимок недоступен. Попробуйте еще раз."
        }
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) session.load(context.applicationContext, uri)
    }
    fun takePhoto() {
        session.error = null
        try {
            folder.mkdirs()
            // Убираем незавершенные снимки, если процесс был остановлен во время съемки.
            folder.listFiles()?.filter { it.name.startsWith("drink-") }?.forEach { it.delete() }
            val file = File.createTempFile("drink-", ".jpg", folder)
            cameraPath = file.name
            camera.launch(FileProvider.getUriForFile(context, "app.lumicare.photos", file))
        } catch (_: Exception) {
            cameraPath?.let { File(folder, it).delete() }
            cameraPath = null
            session.error = "Камера недоступна. Можно выбрать готовое фото."
        }
    }
    fun close() {
        session.clearPhoto()
        onClose()
    }
    BackHandler {
        if (calibrating && width != null) calibrating = false
        else if (session.image != null) session.clearPhoto()
        else close()
    }
    BoxWithConstraints(Modifier.fillMaxSize().background(Color(0xFFF8F8F0)).safeDrawingPadding().imePadding()) {
        val previewHeight = (maxHeight * 0.42f).coerceIn(210.dp, 410.dp)
        Column(
            Modifier.align(Alignment.TopCenter).widthIn(max = 560.dp).fillMaxWidth()
                .verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Напиток по фото", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold)
                IconButton(onClick = ::close) { Icon(Icons.Rounded.Close, "Закрыть") }
            }
            val bitmap = session.image
            val marks = session.marks
            val palm = width
            when {
                calibrating || palm == null -> CalibrationCard(palm) { cm ->
                    focus.clearFocus()
                    width = cm
                    calibrating = false
                    onCalibrate(cm)
                }
                session.busy -> Row(
                    Modifier.fillMaxWidth().padding(24.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(Modifier.size(24.dp))
                    Text("Ищем контуры на фото")
                }
                else -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Ладонь · ${palm.toString().replace('.', ',')} см", Modifier.weight(1f),
                            style = MaterialTheme.typography.titleSmall)
                        TextButton(onClick = { calibrating = true }) { Text("Изменить") }
                    }
                    if (bitmap != null && marks != null) {
                        PhotoEditor(bitmap, marks, palm, previewHeight, { session.marks = it }) {
                            focus.clearFocus()
                            onSave(it)
                            session.clearPhoto()
                        }
                        TextButton(onClick = session::clearPhoto, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                            Text("Выбрать другое фото")
                        }
                    } else {
                        ShotGuide()
                        session.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                        Button(onClick = ::takePhoto, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                            Icon(Icons.Rounded.PhotoCamera, null)
                            Spacer(Modifier.width(10.dp))
                            Text("Сделать фото")
                        }
                        OutlinedButton(onClick = {
                            session.error = null
                            try {
                                gallery.launch("image/*")
                            } catch (_: Exception) {
                                session.error = "Не удалось открыть галерею. Попробуйте камеру."
                            }
                        }, modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp)) {
                            Icon(Icons.Rounded.PhotoLibrary, null)
                            Spacer(Modifier.width(10.dp))
                            Text("Выбрать из галереи")
                        }
                        Text("Фото обрабатывается на устройстве. В дневнике останется только объем напитка.",
                            style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

@Composable
private fun CalibrationCard(width: Double?, save: (Double) -> Unit) {
    var value by rememberSaveable { mutableStateOf(width?.toString()?.replace('.', ',').orEmpty()) }
    val cm = value.replace(',', '.').toDoubleOrNull()?.takeIf { it in 2.0..20.0 }
    Column(Modifier.fillMaxWidth().background(Color.White, photoShape).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("Сначала измерьте ладонь", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        HandIllustration(withGlass = false)
        Text("Сведите пальцы вместе. Линейкой измерьте ширину ладони у основания пальцев без большого пальца. По этой мерке определим масштаб на фото.")
        OutlinedTextField(
            value, { if (it.matches(Regex("""[0-9]{0,2}([.,][0-9]{0,2})?"""))) value = it },
            Modifier.fillMaxWidth(), label = { Text("Ширина ладони") }, suffix = { Text("см") },
            singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            isError = value.isNotBlank() && cm == null, supportingText = { Text("От 2 до 20 см") },
            shape = RoundedCornerShape(16.dp)
        )
        Button(onClick = { cm?.let(save) }, enabled = cm != null,
            modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp)) {
            Text(if (width == null) "Продолжить" else "Сохранить мерку")
        }
    }
}

@Composable
private fun ShotGuide() {
    Column(Modifier.fillMaxWidth().background(Color.White, photoShape).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        HandIllustration(withGlass = true)
        Text("Как сделать снимок", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text("Слева поставьте прозрачный стакан или бутылку. Справа держите ладонь пальцами вверх на том же расстоянии от камеры, что и сосуд. Так масштаб будет точнее.")
        Text("Снимайте прямо сбоку. Основания пальцев должны быть чуть ниже середины кадра, на уровне 55% его высоты. Оставьте в кадре дно и верх сосуда.")
    }
}

@Composable
private fun HandIllustration(withGlass: Boolean) {
    Canvas(
        Modifier.fillMaxWidth().height(150.dp).background(photoMint, RoundedCornerShape(16.dp))
            .semantics { contentDescription = if (withGlass) "Стакан слева, ладонь справа" else "Ширина ладони без большого пальца" }
    ) {
        val s = minOf(size.height / 150f, size.width / if (withGlass) 270f else 150f)
        scale(s, s, pivot = center) {
            val hand = center + Offset(if (withGlass) 68f else 0f, 7f)
            if (withGlass) {
                val glass = center - Offset(68f, 0f)
                drawRoundRect(Color(0xFF8EC4C5), glass - Offset(43f, 51f), Size(86f, 111f), CornerRadius(12f))
                drawRoundRect(Color.White, glass - Offset(40f, 48f), Size(80f, 105f), CornerRadius(10f))
                drawRoundRect(Color(0xFF81D7DE), glass - Offset(37f, 16f), Size(74f, 70f), CornerRadius(8f))
                drawOval(Color(0xFFB2F4EC), glass - Offset(37f, 18f), Size(74f, 11f))
                drawCircle(Color.White, 5f, glass + Offset(13f, 24f))
                drawCircle(Color.White, 3f, glass + Offset(20f, 11f))
                drawLine(photoGreen, glass + Offset(44f, 7f), hand - Offset(47f, 0f), 1.6f,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f, 5f)))
            }
            val skin = Color(0xFFFFB995)
            drawRoundRect(skin, hand + Offset(-23f, 34f), Size(47f, 31f), CornerRadius(7f))
            val thumb = Path().apply {
                moveTo(hand.x - 29f, hand.y + 25f)
                lineTo(hand.x - 53f, hand.y + 12f)
                cubicTo(hand.x - 69f, hand.y + 7f, hand.x - 67f, hand.y + 24f, hand.x - 56f, hand.y + 30f)
                lineTo(hand.x - 23f, hand.y + 54f)
                close()
            }
            drawPath(thumb, skin)
            listOf(60f, 74f, 66f, 47f).forEachIndexed { index, height ->
                drawRoundRect(skin, hand + Offset(-37f + index * 18.8f, -height), Size(18f, height + 14f), CornerRadius(9f))
            }
            drawRoundRect(skin, hand - Offset(37f, 11f), Size(74f, 67f), CornerRadius(25f))
            drawLine(photoGreen, hand - Offset(37f, 0f), hand + Offset(37f, 0f), 2.5f)
            for (x in listOf(-37f, 37f)) {
                drawCircle(Color.White, 6f, hand + Offset(x, 0f))
                drawCircle(photoGreen, 4f, hand + Offset(x, 0f))
            }
        }
    }
}

@Composable
private fun ColumnScope.PhotoEditor(
    image: Bitmap, marks: Markers, palm: Double, previewHeight: Dp,
    onChange: (Markers) -> Unit, onSave: (Int) -> Unit
) {
    var step by rememberSaveable { mutableIntStateOf(0) }
    var vessel by rememberSaveable { mutableStateOf(Vessel.GLASS) }
    var manual by rememberSaveable(marks, vessel) { mutableStateOf<String?>(null) }
    val estimate = Volume.estimateMl(marks, palm, image.width, image.height, vessel)
    val amount = manual ?: estimate?.takeIf { it in 1..5000 }?.toString().orEmpty()
    val result = amount.toIntOrNull()?.takeIf { it in 1..5000 }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf("Ладонь", "Сосуд", "Уровни").forEachIndexed { i, title ->
            FilterChip(selected = i == step, onClick = { step = i }, label = { Text(title) },
                modifier = Modifier.weight(1f))
        }
    }
    if (step == 1) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Vessel.entries.forEach { option ->
                FilterChip(selected = option == vessel, onClick = { vessel = option },
                    label = { Text(if (option == Vessel.GLASS) "Стакан" else "Бутылка") })
            }
        }
    }
    Text(when (step) {
        0 -> "Перетащите точки на края ладони без большого пальца. Проверьте автоматическую разметку."
        1 -> if (vessel == Vessel.GLASS) "Поставьте боковые точки по самой широкой части стакана. Верх и дно отметьте изнутри."
             else "Отметьте ширину бутылки у основания, верх горлышка и дно изнутри."
        else -> "Одно фото не показывает, сколько выпито. Укажите уровень до питья и остаток после. Если сосуд пуст, опустите вторую точку на дно."
    }, style = MaterialTheme.typography.bodyMedium)
    MarkedImage(image, marks, step, previewHeight, onChange)
    if (step < 2) {
        Button(onClick = { step++ }, modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp)) {
            Text(if (step == 0) "Проверить сосуд" else "Указать уровни")
        }
    } else {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            LevelKey(beforeColor, "До питья")
            LevelKey(afterColor, "После")
        }
        Column(Modifier.fillMaxWidth().background(Color.White, photoShape).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                when {
                    estimate == 0 -> "Уровни почти совпадают. Проверьте их или введите объем вручную."
                    estimate == null || estimate > 5000 -> "Проверьте разметку или введите объем вручную."
                    else -> "По фото примерно $estimate мл"
                }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold
            )
            Text("Форма сосуда и ракурс влияют на точность. Исправьте значение, если нужно.",
                style = MaterialTheme.typography.bodySmall)
            OutlinedTextField(amount, { if (it.length <= 4 && it.all(Char::isDigit)) manual = it },
                Modifier.fillMaxWidth(), label = { Text("Выпито") }, suffix = { Text("мл") },
                isError = amount.isNotBlank() && result == null, singleLine = true,
                supportingText = { Text("От 1 до 5000 мл") }, shape = RoundedCornerShape(16.dp),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            Button(onClick = { result?.let(onSave) }, enabled = result != null,
                modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp)) { Text("Записать напиток") }
        }
    }
}

private val beforeColor = Color(0xFFFFA32D)
private val afterColor = Color(0xFF29C4E5)

@Composable
private fun LevelKey(color: Color, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.size(14.dp)) { drawCircle(color) }
        Spacer(Modifier.width(6.dp))
        Text(text, style = MaterialTheme.typography.labelLarge)
    }
}

private fun Markers.positions(step: Int): List<Offset> = when (step) {
    0 -> listOf(Offset(handLeft, .55f), Offset(handRight, .55f))
    1 -> listOf(
        Offset(left, (top + bottom) / 2), Offset(right, (top + bottom) / 2),
        Offset((left + right) / 2, top), Offset((left + right) / 2, bottom)
    )
    else -> listOf(Offset(left + (right - left) * .25f, before),
        Offset(left + (right - left) * .75f, after))
}

private fun Markers.movePoint(step: Int, point: Int, p: Offset): Markers {
    val gap = .015f
    // При соприкосновении рамок округление Float может инвертировать границы.
    fun x(lower: Float, upper: Float, current: Float) =
        if (lower <= upper) p.x.coerceIn(lower, upper) else current
    return when (step) {
        0 -> if (point == 0) copy(handLeft = x(right, handRight - gap, handLeft))
            else copy(handRight = x(handLeft + gap, 1f, handRight))
        1 -> when (point) {
            0 -> copy(left = x(0f, right - gap, left))
            1 -> copy(right = x(left + gap, handLeft, right))
            2 -> {
                val y = p.y.coerceIn(0f, bottom - gap)
                copy(top = y, before = if (before == top) y else maxOf(before, y), after = maxOf(after, y))
            }
            else -> {
                val y = p.y.coerceIn(top + gap, 1f)
                copy(bottom = y, after = if (after == bottom) y else minOf(after, y), before = minOf(before, y))
            }
        }
        else -> if (point == 0) copy(before = p.y.coerceIn(top, after))
            else copy(after = p.y.coerceIn(before, bottom))
    }
}

@Composable
private fun ColumnScope.MarkedImage(
    image: Bitmap, marks: Markers, step: Int, maxHeight: Dp, onChange: (Markers) -> Unit
) {
    val bitmap = remember(image) { image.asImageBitmap() }
    val latest by rememberUpdatedState(marks)
    val update by rememberUpdatedState(onChange)
    Canvas(Modifier.align(Alignment.CenterHorizontally).heightIn(max = maxHeight)
        .aspectRatio(image.width.toFloat() / image.height)
        .semantics {
            contentDescription = "Снимок с подвижными точками разметки"
            val labels = when (step) {
                0 -> listOf("Левый край ладони", "Правый край ладони")
                1 -> listOf("Левая стенка", "Правая стенка", "Верх", "Дно")
                else -> listOf("До питья", "После питья")
            }
            customActions = labels.flatMapIndexed { i, title ->
                val horizontal = step != 2 && i < 2
                val directions = if (horizontal) listOf("левее", "правее") else listOf("выше", "ниже")
                directions.mapIndexed { j, direction ->
                    CustomAccessibilityAction("$title $direction") {
                        val increment = if (j == 0) -.01f else .01f
                        val point = latest.positions(step)[i] + Offset(increment, increment)
                        update(latest.movePoint(step, i, point))
                        true
                    }
                }
            }
        }
        .pointerInput(step, image) {
            awaitEachGesture {
                val down = awaitFirstDown()
                val points = latest.positions(step)
                val distances = points.map {
                    (Offset(it.x * size.width, it.y * size.height) - down.position).getDistance()
                }
                val index = distances.indices.minBy { distances[it] }
                if (distances[index] > 36.dp.toPx()) return@awaitEachGesture
                down.consume()
                var position = points[index]
                drag(down.id) { change ->
                    val delta = change.positionChange()
                    position += Offset(delta.x / size.width, delta.y / size.height)
                    change.consume()
                    update(latest.movePoint(step, index, position))
                }
            }
        }
    ) {
        val w = size.width
        val h = size.height
        val green = Color(0xFF63F7BF)
        drawImage(bitmap, dstSize = IntSize(w.roundToInt(), h.roundToInt()))
        fun line(x1: Float, y1: Float, x2: Float, y2: Float, color: Color) {
            val start = Offset(x1 * w, y1 * h)
            val end = Offset(x2 * w, y2 * h)
            drawLine(Color.Black.copy(alpha = .55f), start, end, 4.dp.toPx())
            drawLine(color, start, end, 2.dp.toPx())
        }
        with(marks) {
            when (step) {
                0 -> line(handLeft, .55f, handRight, .55f, green)
                1 -> {
                    line(left, top, right, top, green)
                    line(left, bottom, right, bottom, green)
                    line(left, top, left, bottom, green)
                    line(right, top, right, bottom, green)
                }
                else -> {
                    drawRect(afterColor.copy(alpha = .3f), Offset(left * w, before * h),
                        Size((right - left) * w, (after - before) * h))
                    line(left, before, right, before, beforeColor)
                    line(left, after, right, after, afterColor)
                }
            }
            positions(step).forEachIndexed { index, p ->
                val center = Offset(p.x * w, p.y * h)
                val color = if (step != 2) green else if (index == 0) beforeColor else afterColor
                drawCircle(Color.Black.copy(alpha = .65f), 10.dp.toPx(), center)
                drawCircle(Color.White, 8.dp.toPx(), center)
                drawCircle(color, 6.dp.toPx(), center)
            }
        }
    }
}

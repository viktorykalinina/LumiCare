package app.lumicare

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.ceil

@Composable
internal fun screenshotPicker(
    loading: (Boolean) -> Unit, issue: (String?) -> Unit, ready: (Bitmap) -> Unit
): () -> Unit {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val picture = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            issue(null)
            loading(true)
            try {
                ready(openReportImage(context, uri))
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                issue("Не удалось открыть изображение. Выбери другой скриншот или вставь число.")
            } finally { loading(false) }
        }
    }
    return {
        try { picture.launch(arrayOf("image/*")) }
        catch (_: RuntimeException) { issue("Не удалось открыть выбор файла. Можно вставить число.") }
    }
}

private suspend fun openReportImage(context: Context, uri: Uri) = withContext(Dispatchers.IO) {
    require(uri.scheme == "content")
    ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
        val w = info.size.width
        val h = info.size.height
        require(w in 1..20000 && h in 1..20000 && w.toLong() * h <= 60_000_000)
        val factor = minOf(1.0, 3200.0 / maxOf(w, h), kotlin.math.sqrt(5_000_000.0 / (w * h)))
        decoder.setTargetSize(maxOf(1, (w * factor).toInt()), maxOf(1, (h * factor).toInt()))
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
    }
}

// Набор образцов создается на самом телефоне, включая варианты толщины цифр.
private val numberSamples by lazy {
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.BLACK
        textSize = 64f
    }
    val image = androidx.core.graphics.createBitmap(90, 90)
    val canvas = android.graphics.Canvas(image)
    val raw = IntArray(90 * 90)
    val typefaces = listOf("sans-serif", "sans-serif-medium", "sans-serif-condensed", "monospace")
        .flatMap { name -> listOf(Typeface.NORMAL, Typeface.BOLD).map { Typeface.create(name, it) } }
    (0..9).associateWith { digit ->
        typefaces.mapNotNull { font ->
            canvas.drawColor(android.graphics.Color.WHITE)
            paint.typeface = font
            canvas.drawText(digit.toString(), 12f, 67f, paint)
            image.getPixels(raw, 0, 90, 0, 0, 90, 90)
            ReportDigits.glyphs(raw, 90, 90).singleOrNull()
        }
    }.also { image.recycle() }
}

private fun guessNumber(bitmap: Bitmap, area: Rect, steps: Boolean): Int? {
    val x = (area.left * bitmap.width).toInt()
    val y = (area.top * bitmap.height).toInt()
    val w = ceil(area.right * bitmap.width).toInt().coerceAtMost(bitmap.width) - x
    val h = ceil(area.bottom * bitmap.height).toInt().coerceAtMost(bitmap.height) - y
    if (w < 3 || h < 7 || w * h > 1_000_000) return null
    val pixels = IntArray(w * h)
    bitmap.getPixels(pixels, 0, w, x, y, w, h)
    return ReportDigits.amount(ReportDigits.glyphs(pixels, w, h), numberSamples, steps)
}

@Composable
internal fun ScreenshotNumber(original: Bitmap, cancel: () -> Unit, steps: Boolean = false, choose: (Int) -> Unit) {
    var magnify by remember(original) { mutableStateOf(false) }
    var bitmap by remember(original) { mutableStateOf(original) }
    var first by remember(bitmap) { mutableStateOf<Offset?>(null) }
    var region by remember(bitmap) { mutableStateOf<Rect?>(null) }
    var number by remember(bitmap) { mutableStateOf("") }
    var busy by remember(bitmap) { mutableStateOf(false) }
    var failed by remember(bitmap) { mutableStateOf(false) }
    val image = remember(bitmap) { bitmap.asImageBitmap() }
    val ratio = bitmap.width.toFloat() / bitmap.height
    LaunchedEffect(bitmap,region) {
        val area = region ?: return@LaunchedEffect
        busy = true
        val value = withContext(Dispatchers.Default) { guessNumber(bitmap, area, steps) }
        number = value?.toString().orEmpty()
        failed = value == null
        busy = false
    }
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        OutlinedButton({ magnify=!magnify },enabled=bitmap.width>=140 && bitmap.height>=120) {
            Text(if (magnify) "Отменить лупу" else "Увеличить")
        }
        if (bitmap!==original) TextButton({ bitmap=original; magnify=false }) { Text("Целиком") }
    }
    Small(when {
        magnify -> "Коснись числа, чтобы увеличить эту часть картинки."
        region != null -> "Проверь число. Чтобы выделить заново, коснись другого угла."
        first == null -> if (steps) "Коснись чуть выше и левее числа шагов. Оставь отступ от цифр."
            else "Коснись чуть выше и левее суммы ккал. Оставь отступ от цифр."
        else -> "Теперь коснись ниже и правее. Внутри рамки нужны только цифры."
    },Modifier.heightIn(min=65.dp))
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Image(image, "Скриншот. Можно ввести или вставить число в поле ниже.",
            modifier = Modifier.width(minOf(maxWidth, 380.dp * ratio)).aspectRatio(ratio)
                .pointerInput(bitmap,magnify) {
                    detectTapGestures { offset ->
                        val point = Offset((offset.x / size.width).coerceIn(0f, 1f),
                            (offset.y / size.height).coerceIn(0f, 1f))
                        if (magnify) {
                            val w = minOf(bitmap.width, maxOf(120,bitmap.width/3))
                            val h = minOf(bitmap.height, maxOf(90,minOf(w,bitmap.height/3)))
                            val x = (point.x*bitmap.width-w/2).toInt().coerceIn(0,bitmap.width-w)
                            val y = (point.y*bitmap.height-h/2).toInt().coerceIn(0,bitmap.height-h)
                            bitmap = Bitmap.createBitmap(bitmap,x,y,w,h)
                            magnify = false
                            return@detectTapGestures
                        }
                        val anchor = first
                        failed = false
                        busy = false
                        number = ""
                        if (anchor == null || region != null) {
                            region = null
                            first = point
                        } else {
                            region = Rect(minOf(point.x, anchor.x), minOf(point.y, anchor.y),
                                maxOf(point.x, anchor.x), maxOf(point.y, anchor.y))
                        }
                    }
                }.drawWithContent {
                    drawContent()
                    first?.let { point ->
                        val location = Offset(point.x * size.width, point.y * size.height)
                        drawCircle(Color.White, 6.dp.toPx(), location)
                        drawCircle(pine, 4.dp.toPx(), location)
                    }
                    region?.let { rect ->
                        val corner = Offset(rect.left * size.width, rect.top * size.height)
                        val frame = androidx.compose.ui.geometry.Size(rect.width * size.width, rect.height * size.height)
                        drawRect(Color.White, corner, frame, style = Stroke(4.dp.toPx()))
                        drawRect(pine, corner, frame, style = Stroke(2.dp.toPx()))
                    }
                })
    }
    when {
        busy -> Small("Читаем цифры на телефоне…")
        failed -> Small("Не удалось прочитать число. Попробуй еще раз на ровном фоне или введи сумму.")
    }
    OutlinedTextField(number, { input ->
        val clean = input.filterNot { it.isWhitespace() }
        if (clean.length <= (if (steps) 6 else 5) && clean.all { it in '0'..'9' }) number = clean
    }, enabled = !busy, label = { Text(if (steps) "Шагов за сегодня" else "Съедено за сегодня, ккал") }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
    val value = number.toIntOrNull() ?: -1
    Primary(if (steps) "Сохранить шаги за сегодня" else "Проверить сумму",
        (value > 0 || (steps && value == 0)) && !busy) { choose(value) }
    TextButton(cancel) { Text("Другой источник") }
}

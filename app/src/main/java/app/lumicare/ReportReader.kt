package app.lumicare

import android.app.Service
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.*
import androidx.core.os.BundleCompat
import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.roundToInt

private const val FILE = "file"
private const val TEXT = "text"
private const val COUNT = "pages"
private const val PREVIEW = "preview"
private const val PAGE = "page"
private const val LIMIT = 32L * 1024 * 1024

internal data class PdfReport(val text: String, val image: Bitmap?, val index: Int, val pages: Int)

// Сервис получает только дескриптор, без доступа к приложению и сети.
class ReportReader : Service() {
    private val worker = HandlerThread("ReportReader")
    override fun onCreate() {
        super.onCreate()
        worker.start()
    }

    private fun preview(document: PdfRenderer, index: Int): ByteArray {
        document.openPage(index).use { page ->
            require(page.width > 0 && page.height > 0)
            val factor = 2100.0 / maxOf(page.width, page.height)
            val image = androidx.core.graphics.createBitmap((factor*page.width).roundToInt(),(factor*page.height).roundToInt())
            try {
                image.eraseColor(android.graphics.Color.WHITE)
                page.render(image,null,null,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                for (quality in listOf(94,78,55,30)) {
                    val bytes = ByteArrayOutputStream()
                    if(image.compress(Bitmap.CompressFormat.JPEG,quality,bytes) && bytes.size()<=450_000)
                        return bytes.toByteArray()
                }
                error("Page too complex")
            } finally { image.recycle() }
        }
    }

    private fun extract(file: ParcelFileDescriptor, requested: Int): Bundle {
        require(file.statSize in 1..LIMIT)
        return PdfRenderer(file).use { document ->
            require(document.pageCount in 1..100 && requested in -1 until document.pageCount)
            val out = Bundle()
            out.putInt(COUNT,document.pageCount)
            val text = if (requested == -1 && Build.VERSION.SDK_INT >= 35 && document.pageCount <= 36) {
                runCatching {
                    buildString {
                        for (index in 0 until document.pageCount) {
                            document.openPage(index).use { page ->
                                for (block in page.textContents) {
                                    require(length + block.text.length + 1 <= 80_000)
                                    appendLine(block.text)
                                }
                            }
                        }
                    }
                }.getOrNull()
            } else null
            if (text.isNullOrBlank()) out.putByteArray(PREVIEW, preview(document, requested.coerceAtLeast(0)))
            else out.putString(TEXT,text)
            out
        }
    }

    override fun onBind(intent: Intent): IBinder = Messenger(Handler(worker.looper) { request ->
        val response = runCatching {
            val file = checkNotNull(BundleCompat.getParcelable(request.data, FILE, ParcelFileDescriptor::class.java))
            file.use { extract(it,request.data.getInt(PAGE)) }
        }.getOrNull()
        try {
            request.replyTo.send(Message.obtain().apply { data = response ?: Bundle() })
        } catch (_: RemoteException) {
            // Пользователь закрыл импорт.
        }
        true
    }).binder

    override fun onDestroy() {
        worker.quitSafely()
        super.onDestroy()
    }
}

// Некоторые поставщики документов возвращают поток без размера или произвольного доступа.
// Создаем дескриптор файла и сразу убираем его имя до записи приватного содержимого.
private fun seekable(context:Context, uri:Uri): ParcelFileDescriptor {
    val temp = File.createTempFile("report-", ".pdf", context.cacheDir)
    try {
        val file = ParcelFileDescriptor.open(temp, ParcelFileDescriptor.MODE_READ_ONLY)
        try {
            temp.outputStream().use { output ->
                check(temp.delete())
                checkNotNull(context.contentResolver.openInputStream(uri)).use { input ->
                    val buffer = ByteArray(32768)
                    var size=0L
                    while(true) {
                        val n=input.read(buffer)
                        if(n<0) break
                        size+=n
                        require(n>0 && size<=LIMIT)
                        output.write(buffer,0,n)
                    }
                }
            }
            return file
        } catch(e:Throwable) {
            file.close()
            throw e
        }
    } finally { temp.delete() }
}

internal suspend fun readReport(context: Context, uri: Uri, page: Int): PdfReport? = withContext(Dispatchers.IO) {
    require(uri.scheme == "content")
    val app = context.applicationContext
    seekable(app,uri).use { file ->
        val result = CompletableDeferred<Bundle?>()
        val receiver = Messenger(Handler(Looper.getMainLooper()) { reply ->
            result.complete(reply.data)
            true
        })
        val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName, binder: IBinder) {
                if (result.isCompleted) return
                try {
                    Messenger(binder).send(Message.obtain().apply {
                        replyTo = receiver
                        data = Bundle().apply { putParcelable(FILE, file); putInt(PAGE,page) }
                    })
                } catch (_: Exception) {
                    result.complete(null)
                }
            }
            override fun onServiceDisconnected(name: ComponentName) { result.complete(null) }
            override fun onBindingDied(name: ComponentName) { result.complete(null) }
            override fun onNullBinding(name: ComponentName) { result.complete(null) }
        }
        if (!app.bindService(Intent(app, ReportReader::class.java), connection, Context.BIND_AUTO_CREATE))
            return@withContext null
        val data = try {
            withTimeoutOrNull(15_000) { result.await() }
        } finally {
            result.cancel()
            app.unbindService(connection)
        }
        if(data == null || data.getInt(COUNT) == 0) return@withContext null
        val image = data.getByteArray(PREVIEW)?.let { BitmapFactory.decodeByteArray(it,0,it.size) }
        PdfReport(data.getString(TEXT).orEmpty(),image,page.coerceAtLeast(0),data.getInt(COUNT))
    }
}

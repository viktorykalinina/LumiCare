package app.lumicare

import android.app.Service
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.*
import androidx.annotation.RequiresApi
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

private const val FILE = "file"
private const val TEXT = "text"

// Сервис без доступа к дневнику и сети. Единственный вход - дескриптор выбранного PDF.
class ReportReader : Service() {
    private val worker = HandlerThread("ReportReader")
    override fun onCreate() {
        super.onCreate()
        worker.start()
    }

    override fun onBind(intent: Intent): IBinder? =
        if (Build.VERSION.SDK_INT >= 35) bindReader() else null

    @RequiresApi(35)
    private fun bindReader(): IBinder = Messenger(Handler(worker.looper) { request ->
        val result = runCatching {
            val descriptor = checkNotNull(request.data.getParcelable(FILE, ParcelFileDescriptor::class.java))
            descriptor.use {
                require(it.statSize in 1..16_777_216L)
                PdfRenderer(it).use { document ->
                    require(document.pageCount in 1..36)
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
                }
            }
        }.getOrNull()
        try {
            request.replyTo.send(Message.obtain().apply { data = Bundle().apply { putString(TEXT, result) } })
        } catch (_: RemoteException) {
            // Окно импорта закрыто.
        }
        true
    }).binder

    override fun onDestroy() {
        worker.quitSafely()
        super.onDestroy()
    }
}

@RequiresApi(35)
internal suspend fun readReport(context: Context, uri: Uri): String? = withContext(Dispatchers.IO) {
    require(uri.scheme == "content")
    val app = context.applicationContext
    val file = app.contentResolver.openFileDescriptor(uri, "r") ?: return@withContext null
    file.use {
        val result = CompletableDeferred<String?>()
        val receiver = Messenger(Handler(Looper.getMainLooper()) { reply ->
            result.complete(reply.data.getString(TEXT))
            true
        })
        val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName, binder: IBinder) {
                if (result.isCompleted) return
                try {
                    Messenger(binder).send(Message.obtain().apply {
                        replyTo = receiver
                        data = Bundle().apply { putParcelable(FILE, file) }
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
        try {
            withTimeoutOrNull(12_000) { result.await() }
        } finally {
            result.cancel()
            app.unbindService(connection)
        }
    }
}

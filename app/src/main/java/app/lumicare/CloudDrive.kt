package app.lumicare

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

internal const val DRIVE_SCOPE = "https://www.googleapis.com/auth/drive.appdata"
internal class CloudOffline : IOException()
internal class CloudHttp(val status: Int, val quota: Boolean = false) : IOException()
private class ChangedNetwork : CancellationException()

private fun NetworkCapabilities?.safeForCloud(): Boolean = this != null &&
    hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
    hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) &&
    hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_ROAMING)

internal fun cloudOnline(context: Context): Boolean {
    val manager = context.getSystemService(ConnectivityManager::class.java) ?: return false
    return manager.getNetworkCapabilities(manager.activeNetwork).safeForCloud()
}

// WorkManager проверяет тип сети при запуске. Дополнительно прерываем обмен при смене маршрута.
internal suspend fun <T> onCloudNetwork(context: Context, action: suspend (() -> Unit) -> T): T =
    supervisorScope {
        val manager = context.getSystemService(ConnectivityManager::class.java) ?: throw CloudOffline()
        val route = manager.activeNetwork ?: throw CloudOffline()
        fun checkRoute() {
            if (manager.activeNetwork != route || !manager.getNetworkCapabilities(route).safeForCloud()) {
                throw CloudOffline()
            }
        }
        checkRoute()
        val task = async(start = CoroutineStart.LAZY) { checkRoute(); action(::checkRoute) }
        val observer = object : ConnectivityManager.NetworkCallback() {
            override fun onLost(network: Network) {
                if (network == route) task.cancel(ChangedNetwork())
            }
            override fun onAvailable(network: Network) {
                if (network != route) task.cancel(ChangedNetwork())
            }
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                if (network == route && !caps.safeForCloud()) task.cancel(ChangedNetwork())
            }
            override fun onBlockedStatusChanged(network: Network, blocked: Boolean) {
                if (network == route && blocked) task.cancel(ChangedNetwork())
            }
        }
        manager.registerDefaultNetworkCallback(observer)
        try {
            task.await()
        } catch (_: ChangedNetwork) {
            throw CloudOffline()
        } finally {
            manager.unregisterNetworkCallback(observer)
        }
    }

internal class CloudDrive(private val token: String, private val guard: () -> Unit) : CloudFiles {
    private companion object {
        const val API = "https://www.googleapis.com/drive/v3"
        const val UPLOAD = "https://www.googleapis.com/upload/drive/v3/files"
        val client = OkHttpClient.Builder().followRedirects(false).retryOnConnectionFailure(false)
            .callTimeout(75, TimeUnit.SECONDS).build()
        val responseJson = Json { ignoreUnknownKeys = true }
    }

    @Serializable private data class Account(val user: CloudOwner)
    @Serializable private data class FilePage(
        val files: List<CloudFile> = emptyList(),
        val nextPageToken: String? = null,
        val incompleteSearch: Boolean = false
    )

    private suspend fun request(builder: Request.Builder, limit: Int = 256 * 1024): ByteArray {
        val request = builder.header("Authorization", "Bearer $token").build()
        guard()
        return suspendCancellableCoroutine { pending ->
            val call = client.newCall(request)
            pending.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    pending.resumeWith(Result.failure(e))
                }
                override fun onResponse(call: Call, response: Response) {
                    pending.resumeWith(runCatching {
                        response.use {
                            pending.context.ensureActive()
                            guard()
                            if (!it.isSuccessful) {
                                val quota = it.code == 403 &&
                                    it.peekBody(8192).string().contains("rateLimitExceeded", ignoreCase = true)
                                throw CloudHttp(it.code, quota)
                            }
                            (it.body ?: throw IOException()).byteStream().readBounded(limit)
                        }
                    })
                }
            })
        }
    }

    override suspend fun owner(): CloudOwner {
        val query = Request.Builder().url("$API/about?fields=user(permissionId,emailAddress)")
        return responseJson.decodeFromString<Account>(request(query).decodeToString()).user
    }

    override suspend fun list(): List<CloudFile> {
        val files = mutableListOf<CloudFile>()
        val cursors = mutableSetOf<String>()
        var cursor: String? = null
        do {
            val url = "$API/files".toHttpUrl().newBuilder()
                .addQueryParameter("spaces", "appDataFolder")
                .addQueryParameter("q", "name contains 'lumicare-v1-' and trashed = false")
                .addQueryParameter("fields", "nextPageToken,incompleteSearch,files(id,name,sha256Checksum)")
                .apply { cursor?.let { addQueryParameter("pageToken", it) } }.build()
            val page = responseJson.decodeFromString<FilePage>(request(Request.Builder().url(url)).decodeToString())
            if (page.incompleteSearch) throw IOException()
            files += page.files.filter { it.name.startsWith("lumicare-v1-") && it.name.endsWith(".json.gz") }
            cursor = page.nextPageToken
            if (cursor != null && !cursors.add(cursor)) throw IOException()
        } while (cursor != null)
        return files
    }

    override suspend fun download(file: CloudFile): ByteArray {
        val url = "$API/files".toHttpUrl().newBuilder().addPathSegment(file.id)
            .addQueryParameter("alt", "media").build()
        return request(Request.Builder().url(url), CLOUD_UPLOAD_LIMIT)
    }

    override suspend fun save(id: String?, filename: String, bytes: ByteArray) {
        val body = bytes.toRequestBody("application/gzip".toMediaType())
        val builder = Request.Builder()
        if (id == null) {
            val metadata = buildJsonObject {
                put("name", filename)
                put("parents", JsonArray(listOf(JsonPrimitive("appDataFolder"))))
                put("mimeType", "application/gzip")
            }
            val multipart = MultipartBody.Builder().setType("multipart/related".toMediaType())
                .addPart(metadata.toString().toRequestBody("application/json".toMediaType()))
                .addPart(body).build()
            builder.url("$UPLOAD?uploadType=multipart").post(multipart)
        } else {
            val url = UPLOAD.toHttpUrl().newBuilder().addPathSegment(id)
                .addQueryParameter("uploadType", "media").build()
            builder.url(url).patch(body)
        }
        request(builder)
    }
}

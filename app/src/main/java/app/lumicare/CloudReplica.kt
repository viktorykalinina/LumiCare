package app.lumicare

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
internal data class CloudOwner(val permissionId: String, val emailAddress: String) {
    init { require(permissionId.isNotBlank() && emailAddress.isNotBlank()) }
}

@Serializable
internal data class CloudFile(val id: String, val name: String, val sha256Checksum: String? = null)

internal interface CloudFiles {
    suspend fun owner(): CloudOwner
    suspend fun list(): List<CloudFile>
    suspend fun download(file: CloudFile): ByteArray
    suspend fun save(id: String?, filename: String, bytes: ByteArray)
}

internal class CloudOwnerMismatch : Exception()
internal class CloudBadCopy : Exception()
internal class CloudTooLarge : Exception()

// Загружаем через multipart. Лимит распакованных данных защищает память телефона.
internal const val CLOUD_UPLOAD_LIMIT = 4 * 1024 * 1024
private const val JSON_LIMIT = 16 * 1024 * 1024

@Serializable
private data class CloudCopy(val version: Int, val owner: String, val journal: Journal)
private val format = Json { encodeDefaults = true }

internal fun cloudPack(owner: String, journal: Journal): ByteArray {
    val envelope = CloudCopy(1, owner, journal.forCloud())
    val json = format.encodeToString(CloudCopy.serializer(), envelope).encodeToByteArray()
    if (json.size > JSON_LIMIT) throw CloudTooLarge()
    val bytes = ByteArrayOutputStream()
    GZIPOutputStream(bytes).use { it.write(json) }
    if (bytes.size() > CLOUD_UPLOAD_LIMIT) throw CloudTooLarge()
    return bytes.toByteArray()
}

internal fun InputStream.readBounded(limit: Int): ByteArray {
    val buffer = ByteArray(8192)
    val output = ByteArrayOutputStream()
    while (true) {
        val size = read(buffer)
        if (size == -1) return output.toByteArray()
        if (output.size() + size > limit) throw CloudTooLarge()
        output.write(buffer, 0, size)
    }
}

internal fun cloudUnpack(owner: String, bytes: ByteArray): Journal {
    if (bytes.size > CLOUD_UPLOAD_LIMIT) throw CloudTooLarge()
    try {
        val plain = GZIPInputStream(bytes.inputStream()).use { it.readBounded(JSON_LIMIT) }
        val copy = format.decodeFromString(CloudCopy.serializer(), plain.decodeToString(throwOnInvalidSequence = true))
        if (copy.version != 1 || copy.owner != owner) throw CloudBadCopy()
        return copy.journal.forCloud()
    } catch (_: IOException) {
        throw CloudBadCopy()
    } catch (_: IllegalArgumentException) {
        throw CloudBadCopy()
    }
}

internal fun cloudDigest(bytes: ByteArray): String =
    MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

/**
 * Весь сетевой ввод выполняется до записи дневника. Каждая установка обновляет
 * только свой файл. Если после обрыва появились дубли, читаем и их.
 */
internal suspend fun exchangeCloud(
    drive: CloudFiles,
    owner: String,
    filename: String,
    read: () -> Journal,
    integrate: (Journal) -> Journal
): Boolean {
    if (drive.owner().permissionId != owner) throw CloudOwnerMismatch()
    val files = drive.list().sortedBy { it.id }
    val own = files.firstOrNull { it.name == filename }
    val initial = read().forCloud()
    val packed = cloudPack(owner, initial)
    val seen = mutableSetOf(cloudDigest(packed))
    var aggregate: Journal? = null
    for (file in files) {
        currentCoroutineContext().ensureActive()
        if (file.sha256Checksum != null && file.sha256Checksum in seen) continue
        val bytes = drive.download(file)
        val checksum = cloudDigest(bytes)
        // Файл успел измениться после получения списка. Новый проход возьмет свежие версии.
        if (file.sha256Checksum != null && checksum != file.sha256Checksum) return false
        if (!seen.add(checksum)) continue
        val remote = cloudUnpack(owner, bytes)
        aggregate = aggregate?.merge(remote) ?: remote
    }
    currentCoroutineContext().ensureActive()
    val latest = (aggregate?.let(integrate) ?: read()).forCloud()
    val outgoing = if (latest == initial) packed else cloudPack(owner, latest)
    if (own?.sha256Checksum != cloudDigest(outgoing)) {
        currentCoroutineContext().ensureActive()
        drive.save(own?.id, filename, outgoing)
    }
    // Во время отправки дневник мог снова измениться.
    return latest == read().forCloud()
}

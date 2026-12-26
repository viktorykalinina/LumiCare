package app.lumicare

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.File
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json

/** Один экземпляр на сессию. Чтение и запись вызываются на IO-потоке. */
internal class JournalStore private constructor(private val data: PrivateFile<Journal>) {
    constructor(context: Context) : this(PrivateFile(context, "journal", Journal.serializer()) { Journal() })
    constructor(file: File, key: (Boolean) -> SecretKey) :
        this(PrivateFile(file, key, Journal.serializer()) { Journal() })

    fun read(): Journal = data.read()
    fun write(journal: Journal) = data.write(journal)
    fun update(edit: (Journal) -> Journal): Journal = data.update(edit)
}

internal class PrivateFile<T : Any>(
    private val file: File,
    private val key: (create: Boolean) -> SecretKey,
    private val serializer: KSerializer<T>,
    private val empty: () -> T
) {
    constructor(context: Context, name: String, serializer: KSerializer<T>, empty: () -> T) : this(
        context.noBackupFilesDir.resolve("$name.bin"),
        { create -> privateKey("lumicare.$name.v1", create) },
        serializer,
        empty
    )

    private var snapshot: ByteArray? = null

    fun read(): T = synchronized(lock) {
        val bytes = currentBytes()
        val decoded = if (bytes == null) {
            empty()
        } else {
            val plain = JournalCipher.decrypt(bytes, key(false))
            json.decodeFromString(serializer, plain.decodeToString(throwOnInvalidSequence = true))
        }
        snapshot = bytes
        decoded
    }

    // UI и фоновый обмен читают свежую версию и применяют правку за одну операцию.
    // Обработчику запрещены сетевые вызовы, пока удерживается блокировка.
    fun update(edit: (T) -> T): T = synchronized(lock) {
        val current = read()
        val next = edit(current)
        if (next != current) write(next)
        next
    }

    fun write(value: T) = synchronized(lock) {
        // Другой экземпляр мог обновить файл. При ошибке чтения снимок тоже не совпадет.
        check(currentBytes().contentEquals(snapshot)) { "Журнал изменился. Прочитайте его заново." }
        val plain = json.encodeToString(serializer, value).encodeToByteArray()
        val bytes = JournalCipher.encrypt(plain, key(snapshot == null))
        val temp = file.resolveSibling("${file.name}.tmp")
        try {
            temp.outputStream().use {
                it.write(bytes)
                it.fd.sync()
            }
            Files.move(temp.toPath(), file.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
            snapshot = bytes
        } finally {
            temp.delete()
        }
    }

    private fun currentBytes(): ByteArray? = try {
        Files.readAllBytes(file.toPath())
    } catch (_: NoSuchFileException) {
        null
    }

    private companion object {
        val lock = Any()
        val json = Json { encodeDefaults = true }
    }
}

private fun privateKey(alias: String, create: Boolean): SecretKey {
    val provider = "AndroidKeyStore"
    val store = KeyStore.getInstance(provider).apply { load(null) }
    store.getKey(alias, null)?.let { return it as SecretKey }
    check(create) { "Ключ журнала недоступен." }
    val spec = KeyGenParameterSpec.Builder(
        alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
    ).setKeySize(256)
        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
        .build()
    return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, provider)
        .apply { init(spec) }
        .generateKey()
}

internal object JournalCipher {
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val IV_BYTES = 12
    private const val TAG_BITS = 128
    private const val VERSION: Byte = 1

    fun encrypt(plain: ByteArray, key: SecretKey): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        check(cipher.iv.size == IV_BYTES)
        return byteArrayOf(VERSION) + cipher.iv + cipher.doFinal(plain)
    }

    fun decrypt(bytes: ByteArray, key: SecretKey): ByteArray {
        val offset = 1 + IV_BYTES
        require(bytes.size >= offset + TAG_BITS / 8 && bytes[0] == VERSION)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, bytes, 1, IV_BYTES))
        return cipher.doFinal(bytes, offset, bytes.size - offset)
    }
}

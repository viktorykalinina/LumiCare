package app.lumicare

import javax.crypto.AEADBadTagException
import javax.crypto.KeyGenerator
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class JournalStoreTest {
    @get:Rule val folder = TemporaryFolder()
    private val generator = KeyGenerator.getInstance("AES").apply { init(256) }
    private val key = generator.generateKey()
    private val plain = """{"note":"Сегодня лучше"}""".encodeToByteArray()

    @Test fun roundTripUsesFreshIv() {
        val first = JournalCipher.encrypt(plain, key)
        val second = JournalCipher.encrypt(plain, key)
        assertFalse(first.contentEquals(second))
        assertArrayEquals(plain, JournalCipher.decrypt(first, key))
        assertArrayEquals(plain, JournalCipher.decrypt(second, key))
    }

    @Test fun wrongKeyIsRejected() {
        val bytes = JournalCipher.encrypt(plain, key)
        assertThrows(AEADBadTagException::class.java) {
            JournalCipher.decrypt(bytes, generator.generateKey())
        }
    }

    @Test fun truncationAndUnsupportedVersionsAreRejected() {
        val bytes = JournalCipher.encrypt(plain, key)
        assertThrows(IllegalArgumentException::class.java) {
            JournalCipher.decrypt(bytes.copyOf(12), key)
        }
        bytes[0] = 2
        assertThrows(IllegalArgumentException::class.java) {
            JournalCipher.decrypt(bytes, key)
        }
    }

    @Test fun damagedJournalCannotBeOverwritten() {
        val file = folder.root.resolve("journal.bin")
        val store = JournalStore(file) { key }
        store.write(store.read())
        val damaged = file.readBytes().apply { this[lastIndex] = (last() + 1).toByte() }
        file.writeBytes(damaged)
        assertThrows(AEADBadTagException::class.java) { store.read() }
        assertThrows(IllegalStateException::class.java) { store.write(Journal()) }
        assertArrayEquals(damaged, file.readBytes())
    }

    @Test fun staleWriterMustReloadBeforeReplacingFile() {
        val file = folder.root.resolve("journal.bin")
        val first = JournalStore(file) { key }
        val second = JournalStore(file) { key }
        val stale = second.read()
        val original = first.read()
        first.write(original)
        assertThrows(IllegalStateException::class.java) { second.write(stale) }
        assertEquals(original, second.read())
        second.write(stale)
        assertEquals(stale, first.read())
    }

    @Test fun existingJournalNeverRequestsKeyCreation() {
        val file = folder.root.resolve("journal.bin")
        val first = JournalStore(file) { key }
        first.write(first.read())
        val original = file.readBytes()
        val locked = JournalStore(file) { create ->
            assertFalse(create)
            error("Ключ недоступен")
        }
        assertThrows(IllegalStateException::class.java) { locked.read() }
        assertThrows(IllegalStateException::class.java) { locked.write(Journal()) }
        assertArrayEquals(original, file.readBytes())
    }
}

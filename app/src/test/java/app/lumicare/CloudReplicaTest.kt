package app.lumicare

import java.time.LocalDate
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import javax.crypto.KeyGenerator
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CloudReplicaTest {
    @get:Rule val temp = TemporaryFolder()
    private val user = CloudOwner("user", "owner@example.org")
    private val own = "lumicare-v1-local.json.gz"
    private val first = LocalDate.of(2026, 2, 1)
    private val second = first.plusDays(1)
    private var journal = Journal()
    private var commits = 0

    private inner class Drive : CloudFiles {
        var account = user
        val data = mutableMapOf<CloudFile, ByteArray>()
        var lists = 0
        var downloads = 0
        var uploads = 0
        var savedId: String? = null
        var saved: Journal? = null
        var onRead: () -> Unit = {}
        var onWrite: () -> Unit = {}
        fun add(id: String, bytes: ByteArray, name: String = "other", hash: String = cloudDigest(bytes)) {
            data[CloudFile(id, name, hash)] = bytes
        }
        override suspend fun owner() = account
        override suspend fun list(): List<CloudFile> {
            lists++
            return data.keys.toList()
        }
        override suspend fun download(file: CloudFile): ByteArray {
            downloads++
            onRead()
            return data.getValue(file)
        }
        override suspend fun save(id: String?, filename: String, bytes: ByteArray) {
            assertEquals(own, filename)
            uploads++
            savedId = id
            saved = cloudUnpack(user.permissionId, bytes)
            onWrite()
        }
    }

    private val drive = Drive()
    private fun exchange(): Boolean = runBlocking {
        exchangeCloud(drive, user.permissionId, own, { journal }) {
            commits++
            journal = journal.merge(it)
            journal
        }
    }

    @Test fun accountCheckedBeforeListingAndBeforeAnyUpload() {
        drive.account = user.copy(permissionId = "another")
        assertThrows(CloudOwnerMismatch::class.java) { exchange() }
        assertEquals(0, drive.lists)
        assertEquals(0, drive.uploads)
    }

    @Test fun noNetworkTransferOfUnchangedCopiesOrHealthConnectPermission() {
        journal = journal.copy(linked = true)
        val bytes = cloudPack(user.permissionId, journal)
        assertFalse(cloudUnpack(user.permissionId, bytes).linked)
        drive.add("a", bytes, own)
        assertTrue(exchange())
        assertEquals(0, drive.downloads)
        assertEquals(0, drive.uploads)
        assertEquals(0, commits)
    }

    @Test fun invalidSecondCopyBlocksAllWrites() {
        drive.add("a", cloudPack(user.permissionId, Journal().update(first) { it.drink(150) }))
        drive.add("b", byteArrayOf(1, 2, 3))
        assertThrows(CloudBadCopy::class.java) { exchange() }
        assertEquals(0, commits)
        assertEquals(0, drive.uploads)
    }

    @Test fun anotherOwnersEnvelopeCannotBeMerged() {
        drive.add("a", cloudPack("other", journal))
        assertThrows(CloudBadCopy::class.java) { exchange() }
        assertEquals(0, commits)
        assertEquals(0, drive.uploads)
    }

    @Test fun localEditDuringDownloadAndDuplicateRemoteNamesAreReconciled() {
        val remote = Journal().update(first) { it.drink(150) }
        drive.add("b", cloudPack(user.permissionId, remote), own)
        drive.add("a", cloudPack(user.permissionId, journal), own)
        drive.onRead = { journal = journal.update(second) { it.drink(190) } }
        assertTrue(exchange())
        assertEquals("a", drive.savedId)
        assertEquals(listOf(150), drive.saved?.day(first)?.drinks)
        assertEquals(listOf(190), drive.saved?.day(second)?.drinks)
        assertEquals(1, drive.uploads)
        assertEquals(1, commits)
    }

    @Test fun retryWhenRemoteChangesAfterListing() {
        drive.add("a", cloudPack(user.permissionId, journal), hash = "outdated")
        assertFalse(exchange())
        assertEquals(0, commits)
        assertEquals(0, drive.uploads)
    }

    @Test fun retryWhenLocalChangesDuringUpload() {
        drive.onWrite = { journal = journal.update(first) { it.drink(125) } }
        assertFalse(exchange())
        assertEquals(listOf(125), journal.day(first).drinks)
    }

    @Test fun sizeBoundsEnforced() {
        val bytes = ByteArray(100)
        assertArrayEquals(bytes, bytes.inputStream().readBounded(100))
        assertThrows(CloudTooLarge::class.java) { bytes.inputStream().readBounded(99) }
        assertThrows(CloudTooLarge::class.java) { cloudUnpack("x", ByteArray(CLOUD_UPLOAD_LIMIT + 1)) }
    }

    @Test fun simultaneousBackgroundAndForegroundEditsReadFreshState() {
        val file = temp.root.resolve("journal.bin")
        val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        val ui = JournalStore(file) { key }
        val worker = JournalStore(file) { key }
        ui.read()
        worker.read()
        val threads = Executors.newFixedThreadPool(2)
        val start = CountDownLatch(1)
        try {
            val drink = threads.submit {
                start.await()
                ui.update { current -> current.update(first) { it.drink(200) } }
            }
            val remote = Journal().update(second) { it.drink(75) }
            val sync = threads.submit {
                start.await()
                worker.update { it.merge(remote) }
            }
            start.countDown()
            drink.get(5, TimeUnit.SECONDS)
            sync.get(5, TimeUnit.SECONDS)
            val current = ui.read()
            assertEquals(listOf(200), current.day(first).drinks)
            assertEquals(listOf(75), current.day(second).drinks)
        } finally {
            threads.shutdownNow()
        }
    }
}

package de.steppicrew.kladde.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import de.steppicrew.kladde.model.Tracker
import de.steppicrew.kladde.model.TrackerType
import net.zetetic.database.sqlcipher.SQLiteDatabase
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.Instant

/** Plain → SQLCipher on a device: SQLCipher's native part has no JVM build for Robolectric. */
@RunWith(AndroidJUnit4::class)
class DatabaseEncryptionTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val file get() = context.getDatabasePath(KladdeDatabase.NAME)
    private val encrypted get() = File(file.path + ".enc")
    private val key = ByteArray(32) { it.toByte() }

    @Before
    @After
    fun clean() {
        context.deleteDatabase(KladdeDatabase.NAME)
        context.deleteDatabase(encrypted.name)
    }

    private fun plainWithTrackers(count: Int) {
        val db = KladdeDatabase.open(context)
        val trackers = TrackerRepository(db)
        repeat(count) { trackers.save(Tracker("t$it", "Tracker $it", TrackerType.COUNTER, null, Instant.EPOCH)) }
        db.close()
    }

    @Test
    fun aPlainDatabaseIsEncryptedWithAllItsRows() {
        plainWithTrackers(3)
        assertTrue(DatabaseEncryption.isPlain(file))

        val db = KladdeDatabase.open(context, key)

        assertEquals(listOf("t0", "t1", "t2"), TrackerRepository(db).all().map { it.id }.sorted())
        db.close()
        assertFalse(DatabaseEncryption.isPlain(file))
        assertFalse(encrypted.exists())
    }

    @Test
    fun theEncryptedFileOpensOnlyWithItsKey() {
        plainWithTrackers(1)
        KladdeDatabase.open(context, key).close()
        DatabaseEncryption.loaded

        val wrong = DatabaseEncryption.rawKey(ByteArray(32))
        val failed = runCatching { SQLiteDatabase.openDatabase(file.path, wrong, null, SQLiteDatabase.OPEN_READONLY, null, null).version }
        assertTrue(failed.isFailure)
        val right = SQLiteDatabase.openDatabase(file.path, DatabaseEncryption.rawKey(key), null, SQLiteDatabase.OPEN_READONLY, null, null)
        assertEquals(16, right.version)
        right.close()
    }

    @Test
    fun anInterruptedCopyIsMadeAgain() {
        plainWithTrackers(2)
        encrypted.writeText("half a copy")

        val db = KladdeDatabase.open(context, key)

        assertEquals(2, TrackerRepository(db).all().size)
        db.close()
    }

    @Test
    fun aCopyLeftBeforeItsRenameIsTakenOver() {
        plainWithTrackers(2)
        KladdeDatabase.open(context, key).close()
        check(file.renameTo(encrypted))

        val db = KladdeDatabase.open(context, key)

        assertEquals(2, TrackerRepository(db).all().size)
        db.close()
    }

    @Test
    fun anEncryptedDatabaseIsLeftAlone() {
        plainWithTrackers(1)
        KladdeDatabase.open(context, key).close()
        val before = file.readBytes()

        KladdeDatabase.open(context, key).close()

        assertFalse(DatabaseEncryption.isPlain(file))
        assertTrue(before.size <= file.length())
    }
}

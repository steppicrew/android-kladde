package de.steppicrew.kladde.data

import android.content.Context
import net.zetetic.database.sqlcipher.SQLiteDatabase
import java.io.File

/**
 * Turns the plain database into an SQLCipher one keyed with the vault's database key
 * (docs/crypto.md, "Database"). Safe to interrupt anywhere: until the encrypted copy is complete
 * and checked, the plain file stays as it is, and the next start runs this again.
 */
object DatabaseEncryption {
    private val PLAIN_MAGIC = "SQLite format 3\u0000".toByteArray(Charsets.US_ASCII)
    private val SIDE_FILES = listOf("-wal", "-shm", "-journal")

    /** SQLCipher's native part; once per process, before any SQLCipher call. */
    val loaded by lazy { System.loadLibrary("sqlcipher") }

    /** True if [file] is an unencrypted SQLite file. */
    fun isPlain(file: File): Boolean =
        file.isFile &&
            file.inputStream().use { input ->
                val head = ByteArray(PLAIN_MAGIC.size)
                input.read(head) == head.size && head.contentEquals(PLAIN_MAGIC)
            }

    /**
     * Encrypts the database [name] with [key] if it is still plain, before Room opens it.
     * Must not run while anything has the database open.
     */
    fun migrate(
        context: Context,
        name: String,
        key: ByteArray,
    ) {
        val plain = context.getDatabasePath(name)
        val encrypted = File(plain.parentFile, "$name.enc")
        // Interrupted after the plain file was deleted: only the rename is left.
        if (!plain.exists() && encrypted.isFile) {
            check(encrypted.renameTo(plain)) { "rename failed" }
            return
        }
        if (!isPlain(plain)) return
        loaded
        delete(encrypted)
        val rawKey = rawKey(key)
        try {
            export(plain, encrypted, rawKey)
            verify(plain, encrypted, rawKey)
        } finally {
            rawKey.fill(0)
        }
        delete(plain)
        check(encrypted.renameTo(plain)) { "rename failed" }
    }

    /** SQLCipher's raw-key form `x'<hex>'`, so its own key derivation is skipped. */
    fun rawKey(key: ByteArray): ByteArray {
        // Byte by byte, so the key never sits in an immutable String.
        val digits = "0123456789abcdef"
        val out = ByteArray(RAW_KEY_FRAME.length + key.size * 2)
        out[0] = RAW_KEY_FRAME[0].code.toByte()
        out[1] = RAW_KEY_FRAME[1].code.toByte()
        key.forEachIndexed { i, b ->
            val unsigned = b.toInt() and BYTE_MASK
            out[2 + i * 2] = digits[unsigned / digits.length].code.toByte()
            out[2 + i * 2 + 1] = digits[unsigned % digits.length].code.toByte()
        }
        out[out.size - 1] = RAW_KEY_FRAME[2].code.toByte()
        return out
    }

    private const val RAW_KEY_FRAME = "x''"
    private const val BYTE_MASK = 0xff

    private fun export(
        plain: File,
        encrypted: File,
        rawKey: ByteArray,
    ) {
        // ATTACH creates the new file only if the connection may create files.
        val flags = SQLiteDatabase.OPEN_READWRITE or SQLiteDatabase.CREATE_IF_NECESSARY
        val db = SQLiteDatabase.openDatabase(plain.path, ByteArray(0), null, flags, null, null)
        try {
            val version = db.version
            // Everything still in the WAL goes into the file first, so the export sees it all.
            db.rawQuery("PRAGMA wal_checkpoint(TRUNCATE)", null).use { it.moveToFirst() }
            // The key goes in as a bound blob, never as SQL text.
            db.execSQL("ATTACH DATABASE ? AS enc KEY ?", arrayOf(encrypted.path, rawKey))
            db.rawQuery("SELECT sqlcipher_export('enc')", null).use { it.moveToFirst() }
            db.execSQL("PRAGMA enc.user_version = $version")
            db.execSQL("DETACH DATABASE enc")
        } finally {
            db.close()
        }
    }

    /** Every table has as many rows in the copy as in the original, and the schema version matches. */
    private fun verify(
        plain: File,
        encrypted: File,
        rawKey: ByteArray,
    ) {
        val from = SQLiteDatabase.openDatabase(plain.path, ByteArray(0), null, SQLiteDatabase.OPEN_READONLY, null, null)
        val to = SQLiteDatabase.openDatabase(encrypted.path, rawKey, null, SQLiteDatabase.OPEN_READONLY, null, null)
        try {
            check(from.version == to.version) { "schema version differs" }
            val tables = from.tables()
            check(tables == to.tables()) { "tables differ" }
            for (table in tables) check(from.count(table) == to.count(table)) { "row count differs" }
        } finally {
            from.close()
            to.close()
        }
    }

    private fun SQLiteDatabase.tables(): Set<String> =
        rawQuery("SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%'", null).use { c ->
            buildSet { while (c.moveToNext()) add(c.getString(0)) }
        }

    private fun SQLiteDatabase.count(table: String): Long =
        rawQuery("SELECT COUNT(*) FROM \"$table\"", null).use { c ->
            c.moveToFirst()
            c.getLong(0)
        }

    private fun delete(file: File) {
        file.delete()
        SIDE_FILES.forEach { File(file.path + it).delete() }
    }
}

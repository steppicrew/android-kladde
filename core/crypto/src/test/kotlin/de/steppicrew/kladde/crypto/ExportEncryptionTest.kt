package de.steppicrew.kladde.crypto

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExportEncryptionTest {
    private val sodium = JvmSodium()

    /** Small Argon2id cost, so the tests are quick; the app uses [KdfParams.DEFAULT]. */
    private val export = ExportEncryption(sodium, KdfParams(1, 8192))
    private val plain = """{"format":"kladde-export","version":1,"diary":"Ein schöner Tag"}""".toByteArray()

    /** libsodium with random bytes 0, 1, 2, …, so a sealed file repeats. */
    private class FixedSodium(
        private val sodium: Sodium = JvmSodium(),
    ) : Sodium by sodium {
        private var next = 0

        override fun random(size: Int) = ByteArray(size) { (next++).toByte() }
    }

    @Test
    fun `a sealed export opens with its password`() {
        val sealed = export.seal(plain, "lange Nacht".toCharArray())

        val opened = export.open(sealed, "lange Nacht".toCharArray())

        assertArrayEquals(plain, (opened as ExportOpen.Opened).plain)
    }

    @Test
    fun `the password is normalized, so a composed and a decomposed umlaut both open it`() {
        val sealed = export.seal(plain, "Schläfchen".toCharArray())

        assertArrayEquals(plain, (export.open(sealed, "Schläfchen".toCharArray()) as ExportOpen.Opened).plain)
    }

    @Test
    fun `a wrong password is an expected outcome`() {
        val sealed = export.seal(plain, "lange Nacht".toCharArray())

        assertEquals(ExportOpen.WrongPassword, export.open(sealed, "kurze Nacht".toCharArray()))
    }

    @Test
    fun `each seal has its own salt and nonce`() {
        val password = "lange Nacht".toCharArray()

        assertNotEquals(export.seal(plain, password), export.seal(plain, password))
    }

    @Test
    fun `any changed field fails`() {
        val sealed = Json.parseToJsonElement(export.seal(plain, "lange Nacht".toCharArray())).jsonObject
        for (field in listOf("salt", "nonce", "cipher")) {
            val original = sealed.getValue(field).jsonPrimitive.content
            val changed = original.replaceRange(4, 5, if (original[4] == 'A') "B" else "A")
            val text = JsonObject(sealed + (field to JsonPrimitive(changed))).toString()

            assertEquals(field, ExportOpen.WrongPassword, export.open(text, "lange Nacht".toCharArray()))
        }
        val otherCost = JsonObject(sealed + ("ops" to JsonPrimitive(2))).toString()
        assertEquals(ExportOpen.WrongPassword, export.open(otherCost, "lange Nacht".toCharArray()))
    }

    @Test
    fun `other files are not exports`() {
        val password = "x".toCharArray()

        assertEquals(ExportOpen.NotAnExport, export.open("""{"format":"kladde-export","version":1}""", password))
        assertEquals(ExportOpen.NotAnExport, export.open("no json", password))
        val future = export.seal(plain, password).replace("\"version\":1", "\"version\":2")
        assertEquals(ExportOpen.NotAnExport, export.open(future, password))
    }

    /**
     * Format 1 frozen. Checked independently: `scripts/decrypt-export.py` (PyNaCl) opens [SEALED]
     * with the password "Tageslauf im Dezember" to [PLAIN]. A change here is a format change.
     */
    @Test
    fun `export format 1 is unchanged`() {
        val sealed = ExportEncryption(FixedSodium(), KdfParams(1, 8192)).seal(PLAIN.toByteArray(), "Tageslauf im Dezember".toCharArray())

        assertEquals(SEALED, sealed)
    }

    private companion object {
        const val PLAIN = """{"format":"kladde-export","version":1}"""
        const val SEALED =
            "{\"format\":\"kladde-export-encrypted\",\"version\":1,\"kdf\":\"argon2id13\"," +
                "\"salt\":\"AAECAwQFBgcICQoLDA0ODw\",\"ops\":1,\"mem\":8192," +
                "\"nonce\":\"EBESExQVFhcYGRobHB0eHyAhIiMkJSYn\"," +
                "\"cipher\":\"LfZesZy_xHQYV2SUzc9IYhXQqc_KT5bFLsinM6Uh922QUQcGKni2RzL9nPXZy1gpvJI2gKfF\"}"
    }

    @Test
    fun `a sealed file is told apart from a plain export`() {
        assertTrue(ExportEncryption.isSealed(SEALED))
        assertFalse(ExportEncryption.isSealed("""{"format":"kladde-export","version":1}"""))
        assertFalse(ExportEncryption.isSealed("not json"))
    }
}

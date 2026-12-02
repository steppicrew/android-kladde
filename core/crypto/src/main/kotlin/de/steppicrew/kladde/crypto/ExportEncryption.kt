package de.steppicrew.kladde.crypto

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.text.Normalizer

/**
 * An export file locked with a password of its own (docs/crypto.md, "Export file"): Argon2id turns
 * the password into a key, XChaCha20-Poly1305 encrypts the export under it. Nothing ties it to the
 * vault, so the file opens on any device, or on a computer with `scripts/decrypt-export.py`.
 */
class ExportEncryption(
    private val sodium: Sodium,
    private val params: KdfParams = KdfParams.DEFAULT,
) {
    /** [plain] locked with [password], as the text of an encrypted export file. */
    fun seal(
        plain: ByteArray,
        password: CharArray,
    ): String {
        val salt = sodium.random(Sodium.SALT_BYTES)
        val key = requireNotNull(key(password, salt, params)) { "Argon2id failed" }
        val sealed = sodium.encrypt(plain, AD, key)
        sodium.wipe(key)
        val envelope =
            ExportEnvelope(salt = salt.base64(), ops = params.ops, mem = params.mem, nonce = sealed.nonce, cipher = sealed.cipher)
        return json.encodeToString(ExportEnvelope.serializer(), envelope)
    }

    /** The export inside [text], or why not; a wrong password is an expected outcome. */
    fun open(
        text: String,
        password: CharArray,
    ): ExportOpen {
        val envelope = envelope(text)
        val salt = envelope?.salt?.unbase64()?.takeIf { it.size == Sodium.SALT_BYTES }
        val key = if (envelope == null || salt == null) null else key(password, salt, KdfParams(envelope.ops, envelope.mem))
        val plain = key?.let { sodium.decrypt(Encrypted(envelope!!.nonce, envelope.cipher), AD, it).also { _ -> sodium.wipe(it) } }
        return when {
            envelope == null || salt == null -> ExportOpen.NotAnExport
            key == null -> ExportOpen.OutOfMemory
            plain == null -> ExportOpen.WrongPassword
            else -> ExportOpen.Opened(plain)
        }
    }

    /** [text] as an encrypted export of this format, or null if it is none. */
    private fun envelope(text: String): ExportEnvelope? =
        runCatching { json.decodeFromString(ExportEnvelope.serializer(), text) }
            .getOrNull()
            ?.takeIf { it.format == FORMAT && it.version == VERSION && it.kdf == KDF }

    /** NFC first, as for the vault passphrase, so another keyboard gives the same bytes. */
    private fun key(
        password: CharArray,
        salt: ByteArray,
        params: KdfParams,
    ): ByteArray? {
        val bytes = Normalizer.normalize(String(password), Normalizer.Form.NFC).toByteArray(Charsets.UTF_8)
        val key = sodium.argon2id(bytes, salt, params.ops, params.mem, Sodium.KEY_BYTES)
        sodium.wipe(bytes)
        return key
    }

    companion object {
        /** Whether [text] looks like an encrypted export, so the password is asked for first. */
        fun isSealed(text: String): Boolean =
            runCatching { json.decodeFromString(ExportEnvelope.serializer(), text).format == FORMAT }.getOrDefault(false)

        const val FORMAT = "kladde-export-encrypted"
        const val VERSION = 1
        const val KDF = "argon2id13"

        /** Binds the ciphertext to being an export file of format 1. */
        private val AD = "kladde/1/export".toByteArray(Charsets.UTF_8)

        private val json = Json { encodeDefaults = true }
    }
}

/** The outer JSON of an encrypted export; binary fields as unpadded base64url. */
@Serializable
internal data class ExportEnvelope(
    val format: String = ExportEncryption.FORMAT,
    val version: Int = ExportEncryption.VERSION,
    val kdf: String = ExportEncryption.KDF,
    val salt: String,
    val ops: Long,
    val mem: Long,
    val nonce: String,
    val cipher: String,
)

sealed interface ExportOpen {
    class Opened(
        val plain: ByteArray,
    ) : ExportOpen

    data object WrongPassword : ExportOpen

    data object NotAnExport : ExportOpen

    data object OutOfMemory : ExportOpen
}

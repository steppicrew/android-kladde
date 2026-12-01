package de.steppicrew.kladde.crypto

import java.text.Normalizer
import java.time.Instant

/** Argon2id cost; kept in the passphrase slot, so a later default doesn't lock out old vaults. */
data class KdfParams(
    val ops: Long,
    val mem: Long,
) {
    companion object {
        /** docs/crypto.md: above OWASP's minimum, small enough for small phones. */
        val DEFAULT = KdfParams(3, 64L * 1024 * 1024)
    }
}

/**
 * The vault key, only ever in memory. [close] wipes it; [toString] never shows it.
 */
class VaultKey internal constructor(
    private val bytes: ByteArray,
    private val sodium: Sodium,
) : AutoCloseable {
    /** The key SQLCipher opens the database with. */
    fun databaseKey(): ByteArray = sodium.kdf(Sodium.KEY_BYTES, DB_KEY_ID, DB_KEY_CONTEXT, bytes)

    /** A copy of the key itself, for the device slot to wrap; the caller wipes it. */
    fun export(): ByteArray = bytes.copyOf()

    internal fun boxSecretKeyKey(): ByteArray = sodium.kdf(Sodium.KEY_BYTES, BOX_SK_ID, BOX_SK_CONTEXT, bytes)

    override fun close() = sodium.wipe(bytes)

    override fun toString() = "VaultKey(redacted)"

    companion object {
        /** The key back from the device slot; null if it can't be one. Takes [bytes] over. */
        fun of(
            bytes: ByteArray,
            sodium: Sodium,
        ): VaultKey? = VaultKey(bytes, sodium).takeIf { bytes.size == Sodium.KEY_BYTES }

        private const val DB_KEY_ID = 1L
        private const val DB_KEY_CONTEXT = "KLdbkey1"
        private const val BOX_SK_ID = 2L
        private const val BOX_SK_CONTEXT = "KLboxsk1"
    }
}

/** Why the vault didn't open. Expected outcomes, not exceptions, and never logged with input. */
enum class UnlockFailure { WRONG_PASSPHRASE, MISTYPED_RECOVERY_KEY, WRONG_RECOVERY_KEY, NO_SUCH_SLOT, OUT_OF_MEMORY }

sealed interface Unlock {
    class Opened(
        val key: VaultKey,
    ) : Unlock

    data class Failed(
        val reason: UnlockFailure,
    ) : Unlock
}

/** A new vault: its header, its key, and the recovery key text to show the user once. */
class NewVault(
    val header: VaultHeader,
    val key: VaultKey,
    val recoveryKey: String,
) {
    override fun toString() = "NewVault(${header.vaultId})"
}

/** Creates and opens vaults (docs/crypto.md, format 1). */
class Vault(
    private val sodium: Sodium,
    private val params: KdfParams = KdfParams.DEFAULT,
) {
    fun create(
        passphrase: CharArray,
        vaultId: String,
        createdAt: Instant,
    ): NewVault {
        require(passphrase.size >= MIN_PASSPHRASE) { "passphrase too short" }
        val key = VaultKey(sodium.random(Sodium.KEY_BYTES), sodium)
        val recovery = sodium.random(Sodium.KEY_BYTES)
        val box = sodium.boxKeyPair()
        try {
            val boxKey = key.boxSecretKeyKey()
            val header =
                VaultHeader(
                    format = VaultHeader.FORMAT,
                    vaultId = vaultId,
                    createdAt = createdAt.toString(),
                    slots = listOf(passphraseSlot(passphrase, key, vaultId), recoverySlot(recovery, key, vaultId)),
                    boxPublicKey = box.publicKey.base64(),
                    boxSecretKey = sodium.encrypt(box.secretKey, ad(BOX_SK, vaultId), boxKey),
                )
            sodium.wipe(boxKey)
            return NewVault(header, key, RecoveryKey.format(recovery, sodium))
        } finally {
            sodium.wipe(recovery)
            sodium.wipe(box.secretKey)
        }
    }

    fun unlock(
        header: VaultHeader,
        passphrase: CharArray,
    ): Unlock {
        val slot = header.slots.filterIsInstance<PassphraseSlot>().firstOrNull()
        val salt = slot?.salt?.unbase64()
        val kek = salt?.let { passphraseKey(passphrase, it, KdfParams(slot.ops, slot.mem)) }
        return when {
            slot == null -> Unlock.Failed(UnlockFailure.NO_SUCH_SLOT)
            salt == null -> Unlock.Failed(UnlockFailure.WRONG_PASSPHRASE)
            kek == null -> Unlock.Failed(UnlockFailure.OUT_OF_MEMORY)
            else -> open(slot.wrapped, ad(PASSPHRASE, header.vaultId), kek, UnlockFailure.WRONG_PASSPHRASE)
        }
    }

    fun recover(
        header: VaultHeader,
        recoveryKey: String,
    ): Unlock {
        val slot = header.slots.filterIsInstance<RecoverySlot>().firstOrNull()
        val recovery = RecoveryKey.parse(recoveryKey, sodium)
        return when {
            slot == null -> Unlock.Failed(UnlockFailure.NO_SUCH_SLOT)
            recovery == null -> Unlock.Failed(UnlockFailure.MISTYPED_RECOVERY_KEY)
            else -> {
                val kek = RecoveryKey.kek(recovery, sodium)
                sodium.wipe(recovery)
                open(slot.wrapped, ad(RECOVERY, header.vaultId), kek, UnlockFailure.WRONG_RECOVERY_KEY)
            }
        }
    }

    /** The header with a new passphrase slot; the vault key, and so all data, stays as it is. */
    fun changePassphrase(
        header: VaultHeader,
        key: VaultKey,
        passphrase: CharArray,
    ): VaultHeader {
        require(passphrase.size >= MIN_PASSPHRASE) { "passphrase too short" }
        val others = header.slots.filterNot { it is PassphraseSlot }
        return header.copy(slots = listOf(passphraseSlot(passphrase, key, header.vaultId)) + others)
    }

    /**
     * The header with a new recovery slot, and the new recovery key text to show the user once; the
     * old recovery key no longer opens the vault. The vault key, and so all data, stays as it is.
     */
    fun newRecoveryKey(
        header: VaultHeader,
        key: VaultKey,
    ): Pair<VaultHeader, String> {
        val recovery = sodium.random(Sodium.KEY_BYTES)
        try {
            val others = header.slots.filterNot { it is RecoverySlot }
            return header.copy(slots = others + recoverySlot(recovery, key, header.vaultId)) to RecoveryKey.format(recovery, sodium)
        } finally {
            sodium.wipe(recovery)
        }
    }

    /** The vault's X25519 key pair, for opening records sealed to it while it was locked. */
    fun boxKeys(
        header: VaultHeader,
        key: VaultKey,
    ): BoxKeyPair? {
        val public = header.boxPublicKey.unbase64() ?: return null
        val boxKey = key.boxSecretKeyKey()
        val secret = sodium.decrypt(header.boxSecretKey, ad(BOX_SK, header.vaultId), boxKey)
        sodium.wipe(boxKey)
        return secret?.let { BoxKeyPair(public, it) }
    }

    private fun passphraseSlot(
        passphrase: CharArray,
        key: VaultKey,
        vaultId: String,
    ): PassphraseSlot {
        val salt = sodium.random(Sodium.SALT_BYTES)
        val kek = checkNotNull(passphraseKey(passphrase, salt, params)) { "argon2id failed" }
        val vk = key.export()
        val wrapped = sodium.encrypt(vk, ad(PASSPHRASE, vaultId), kek)
        sodium.wipe(vk)
        sodium.wipe(kek)
        return PassphraseSlot(PassphraseSlot.ARGON2ID13, salt.base64(), params.ops, params.mem, wrapped)
    }

    private fun recoverySlot(
        recovery: ByteArray,
        key: VaultKey,
        vaultId: String,
    ): RecoverySlot {
        val kek = RecoveryKey.kek(recovery, sodium)
        val vk = key.export()
        val wrapped = sodium.encrypt(vk, ad(RECOVERY, vaultId), kek)
        sodium.wipe(vk)
        sodium.wipe(kek)
        return RecoverySlot(wrapped)
    }

    /** NFC first, so the same passphrase typed on another keyboard gives the same bytes. */
    private fun passphraseKey(
        passphrase: CharArray,
        salt: ByteArray,
        params: KdfParams,
    ): ByteArray? {
        val bytes = Normalizer.normalize(String(passphrase), Normalizer.Form.NFC).toByteArray(Charsets.UTF_8)
        val kek = sodium.argon2id(bytes, salt, params.ops, params.mem, Sodium.KEY_BYTES)
        sodium.wipe(bytes)
        return kek
    }

    private fun open(
        wrapped: Encrypted,
        ad: ByteArray,
        kek: ByteArray,
        failure: UnlockFailure,
    ): Unlock {
        val vk = sodium.decrypt(wrapped, ad, kek)
        sodium.wipe(kek)
        val key = vk?.let { VaultKey.of(it, sodium) } ?: return Unlock.Failed(failure)
        return Unlock.Opened(key)
    }

    companion object {
        const val MIN_PASSPHRASE = 8

        private const val PASSPHRASE = "slot/passphrase"
        private const val RECOVERY = "slot/recovery"
        private const val BOX_SK = "boxsk"

        /** Binds a ciphertext to its purpose, vault and format (docs/crypto.md, "Associated data"). */
        fun ad(
            purpose: String,
            vaultId: String,
        ): ByteArray = "kladde/${VaultHeader.FORMAT}/$purpose/$vaultId".toByteArray(Charsets.UTF_8)
    }
}

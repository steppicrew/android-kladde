package de.steppicrew.kladde.vault

import android.content.Context
import android.util.AtomicFile
import android.util.Log
import de.steppicrew.kladde.crypto.DeviceSlot
import de.steppicrew.kladde.crypto.Sodium
import de.steppicrew.kladde.crypto.Unlock
import de.steppicrew.kladde.crypto.UnlockFailure
import de.steppicrew.kladde.crypto.Vault
import de.steppicrew.kladde.crypto.VaultHeader
import de.steppicrew.kladde.crypto.VaultKey
import de.steppicrew.kladde.model.VaultLock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Instant
import java.util.UUID

/** The database can't be opened: the vault exists but its key isn't in memory. */
class VaultLockedException : IllegalStateException("vault locked")

/**
 * The vault on this device (docs/crypto.md): the header and the device slot in
 * `noBackupFilesDir/vault`, and the vault key in memory while unlocked. With the device slot
 * (ADR 0003, A1) a new process opens the vault on its own; only a lost slot leaves it locked.
 */
class AppVault(
    context: Context,
    private val sodium: Sodium = AndroidSodium(),
    private val deviceKey: DeviceKey = DeviceKey(),
) : VaultLock {
    enum class State {
        /** No vault yet: the database is still plain, as before encryption existed. */
        NONE,

        /** A vault whose key isn't in memory: the passphrase or recovery key opens it. */
        LOCKED,

        UNLOCKED,
    }

    private val dir = File(context.noBackupFilesDir, "vault")
    private val headerFile = AtomicFile(File(dir, "header.json"))
    private val slotFile = AtomicFile(File(dir, "device.json"))
    private val vault = Vault(sodium)

    @Volatile
    private var key: VaultKey? = null

    private val mutableState = MutableStateFlow(open())
    val state: StateFlow<State> = mutableState

    private val mutableNeedsPassphrase = MutableStateFlow(false)

    /** True after the recovery key opened the vault, until a new passphrase is set. */
    val needsNewPassphrase: StateFlow<Boolean> = mutableNeedsPassphrase

    /** True while the data can be read: unlocked, or no vault yet (plain database). */
    override val isUnlocked: Boolean get() = state.value != State.LOCKED

    /** The key the database opens with: null for the plain database before a vault exists. */
    fun databaseKey(): ByteArray? =
        when (state.value) {
            State.NONE -> null
            State.UNLOCKED -> checkNotNull(key).databaseKey()
            State.LOCKED -> throw VaultLockedException()
        }

    /**
     * Creates the vault and its device slot, and returns the recovery key text to show once. The
     * running process keeps its plain database: the app restarts, and the next start encrypts it.
     */
    suspend fun create(passphrase: CharArray): String =
        withContext(Dispatchers.Default) {
            check(state.value == State.NONE) { "vault exists" }
            val created = vault.create(passphrase, UUID.randomUUID().toString(), Instant.now())
            created.key.use { key ->
                dir.mkdirs()
                // The slot first: a header without one asks for the passphrase, which still works.
                writeSlot(created.header.vaultId, key)
                headerFile.write(created.header.toJson())
            }
            created.recoveryKey
        }

    /** Opens the vault with the passphrase; when already open, only checks it (the in-app gate). */
    suspend fun unlock(passphrase: CharArray): UnlockFailure? =
        withContext(Dispatchers.Default) {
            val header = headerFile.readHeader() ?: return@withContext UnlockFailure.NO_SUCH_SLOT
            opened(header, vault.unlock(header, passphrase))
        }

    /** Opens the vault with the recovery key; the caller then asks for a new passphrase. */
    suspend fun recover(recoveryKey: String): UnlockFailure? =
        withContext(Dispatchers.Default) {
            val header = headerFile.readHeader() ?: return@withContext UnlockFailure.NO_SUCH_SLOT
            opened(header, vault.recover(header, recoveryKey)).also { if (it == null) mutableNeedsPassphrase.value = true }
        }

    /** A new passphrase slot; the vault key and all data stay as they are. */
    suspend fun changePassphrase(passphrase: CharArray) =
        withContext(Dispatchers.Default) {
            val header = checkNotNull(headerFile.readHeader()) { "no vault" }
            headerFile.write(vault.changePassphrase(header, checkNotNull(key) { "locked" }, passphrase).toJson())
            mutableNeedsPassphrase.value = false
        }

    /**
     * A new recovery key in place of the old one, after the [passphrase] was checked: Kladde is
     * open already, but whoever holds the unlocked phone must not get a key that opens the vault
     * elsewhere. [onCreated] gets the key text to show once; returns why it failed, else null.
     */
    suspend fun newRecoveryKey(
        passphrase: CharArray,
        onCreated: (String) -> Unit,
    ): UnlockFailure? =
        withContext(Dispatchers.Default) {
            val header = headerFile.readHeader() ?: return@withContext UnlockFailure.NO_SUCH_SLOT
            when (val checked = vault.unlock(header, passphrase)) {
                is Unlock.Failed -> checked.reason
                is Unlock.Opened -> {
                    checked.key.close()
                    val (changed, recoveryKey) = vault.newRecoveryKey(header, checkNotNull(key) { "locked" })
                    headerFile.write(changed.toJson())
                    withContext(Dispatchers.Main) { onCreated(recoveryKey) }
                    null
                }
            }
        }

    /** Debug builds: drops the key from memory, as a lost device slot would. */
    fun lock() {
        key?.close()
        key = null
        if (state.value == State.UNLOCKED) mutableState.value = State.LOCKED
    }

    private fun opened(
        header: VaultHeader,
        result: Unlock,
    ): UnlockFailure? {
        if (result is Unlock.Failed) return result.reason
        val opened = (result as Unlock.Opened).key
        if (key != null) {
            // Already open: the gate only wanted to know the passphrase was right.
            opened.close()
        } else {
            // The device slot was lost or refused: a new one, so the next start opens on its own.
            writeSlot(header.vaultId, opened)
            key = opened
            mutableState.value = State.UNLOCKED
        }
        return null
    }

    private fun open(): State {
        if (!headerFile.baseFile.exists()) return State.NONE
        val header = headerFile.readHeader()
        val slot = runCatching { DeviceSlot.fromJson(slotFile.readFully().decodeToString()) }.getOrNull()
        val bytes = slot?.takeIf { header != null && it.vaultId == header.vaultId }?.let(deviceKey::unwrap)
        key = bytes?.let { VaultKey.of(it, sodium) }
        if (key == null) Log.w(TAG, "vault: device slot unusable, locked")
        return if (key == null) State.LOCKED else State.UNLOCKED
    }

    private fun writeSlot(
        vaultId: String,
        key: VaultKey,
    ) {
        val bytes = key.export()
        try {
            slotFile.write(deviceKey.wrap(vaultId, bytes).toJson())
        } finally {
            sodium.wipe(bytes)
        }
    }

    private companion object {
        const val TAG = "Kladde"
    }
}

private fun AtomicFile.write(text: String) {
    val out = startWrite()
    try {
        out.write(text.toByteArray(Charsets.UTF_8))
        finishWrite(out)
    } catch (e: java.io.IOException) {
        failWrite(out)
        throw e
    }
}

private fun AtomicFile.readHeader(): VaultHeader? = runCatching { VaultHeader.fromJson(readFully().decodeToString()) }.getOrNull()

package de.steppicrew.kladde.crypto

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class VaultTest {
    private val sodium = JvmSodium()

    // Argon2id's minimum cost: these tests are about the format, not the cost.
    private val vault = Vault(sodium, KdfParams(1, 8192))
    private val created = Instant.parse("2026-11-28T12:00:00Z")
    private val passphrase = "Tageslauf im Dezember".toCharArray()
    private val fresh by lazy { vault.create(passphrase, "vault-1", created) }

    private fun Unlock.key(): ByteArray = (this as Unlock.Opened).key.export()

    @Test
    fun `the passphrase and the recovery key open the same vault key`() {
        val key = fresh.key.export()

        assertArrayEquals(key, vault.unlock(fresh.header, passphrase).key())
        assertArrayEquals(key, vault.recover(fresh.header, fresh.recoveryKey).key())
        // Written down by hand: lower case, other spacing, a 0 for an O.
        val handwritten =
            fresh.recoveryKey
                .lowercase()
                .replace(" ", "-")
                .replace('o', '0')
        assertArrayEquals(key, vault.recover(fresh.header, handwritten).key())
    }

    @Test
    fun `the header survives json, and a later format is not read`() {
        val json = fresh.header.toJson()

        assertEquals(fresh.header, VaultHeader.fromJson(json))
        assertNull(VaultHeader.fromJson(json.replace("\"format\":1", "\"format\":2")))
        assertNull(VaultHeader.fromJson("{"))
    }

    @Test
    fun `a wrong passphrase or recovery key fails as a result, not an exception`() {
        assertEquals(Unlock.Failed(UnlockFailure.WRONG_PASSPHRASE), vault.unlock(fresh.header, "Tageslauf im Dezembe".toCharArray()))

        val other = vault.create(passphrase, "vault-1", created)
        assertEquals(Unlock.Failed(UnlockFailure.WRONG_RECOVERY_KEY), vault.recover(fresh.header, other.recoveryKey))

        val typo = fresh.recoveryKey.replaceRange(0, 1, if (fresh.recoveryKey[0] == 'A') "B" else "A")
        assertEquals(Unlock.Failed(UnlockFailure.MISTYPED_RECOVERY_KEY), vault.recover(fresh.header, typo))
        assertEquals(Unlock.Failed(UnlockFailure.MISTYPED_RECOVERY_KEY), vault.recover(fresh.header, "ABCD"))
    }

    @Test
    fun `the same passphrase in another unicode form opens the vault`() {
        val composed = vault.create("Käsekuchen!".toCharArray(), "vault-1", created)

        val decomposed = "Käsekuchen!".toCharArray()
        assertTrue(vault.unlock(composed.header, decomposed) is Unlock.Opened)
    }

    @Test
    fun `a slot taken into another vault or made another kind of slot doesn't open`() {
        val other = vault.create(passphrase, "vault-2", created)
        val moved = other.header.copy(slots = fresh.header.slots)
        assertEquals(Unlock.Failed(UnlockFailure.WRONG_PASSPHRASE), vault.unlock(moved, passphrase))

        // The passphrase slot's ciphertext presented as the recovery slot's.
        val passSlot =
            fresh.header.slots
                .filterIsInstance<PassphraseSlot>()
                .single()
        val swapped = fresh.header.copy(slots = listOf(passSlot, RecoverySlot(passSlot.wrapped)))
        assertEquals(Unlock.Failed(UnlockFailure.WRONG_RECOVERY_KEY), vault.recover(swapped, fresh.recoveryKey))
    }

    @Test
    fun `a changed byte in a wrapped key fails`() {
        val slot =
            fresh.header.slots
                .filterIsInstance<PassphraseSlot>()
                .single()
        val cipher = slot.wrapped.cipher.unbase64()!!
        val nonce = slot.wrapped.nonce.unbase64()!!
        for (i in cipher.indices) {
            val changed = cipher.copyOf().also { it[i] = (it[i].toInt() xor 0x40).toByte() }
            val header = fresh.header.copy(slots = listOf(slot.copy(wrapped = slot.wrapped.copy(cipher = changed.base64()))))
            assertEquals(Unlock.Failed(UnlockFailure.WRONG_PASSPHRASE), vault.unlock(header, passphrase))
        }
        for (i in nonce.indices) {
            val changed = nonce.copyOf().also { it[i] = (it[i].toInt() xor 1).toByte() }
            val header = fresh.header.copy(slots = listOf(slot.copy(wrapped = slot.wrapped.copy(nonce = changed.base64()))))
            assertEquals(Unlock.Failed(UnlockFailure.WRONG_PASSPHRASE), vault.unlock(header, passphrase))
        }
        val salted = fresh.header.copy(slots = listOf(slot.copy(salt = sodium.random(Sodium.SALT_BYTES).base64())))
        assertEquals(Unlock.Failed(UnlockFailure.WRONG_PASSPHRASE), vault.unlock(salted, passphrase))
    }

    @Test
    fun `a new passphrase replaces the old one and keeps the vault key and the recovery key`() {
        val changed = vault.changePassphrase(fresh.header, fresh.key, "ein ganz neuer Satz".toCharArray())

        assertEquals(Unlock.Failed(UnlockFailure.WRONG_PASSPHRASE), vault.unlock(changed, passphrase))
        assertArrayEquals(fresh.key.export(), vault.unlock(changed, "ein ganz neuer Satz".toCharArray()).key())
        assertArrayEquals(fresh.key.export(), vault.recover(changed, fresh.recoveryKey).key())
        assertEquals(2, changed.slots.size)
    }

    @Test
    fun `a new recovery key replaces the old one, the passphrase and vault key stay`() {
        val (changed, recoveryKey) = vault.newRecoveryKey(fresh.header, fresh.key)

        assertEquals(Unlock.Failed(UnlockFailure.WRONG_RECOVERY_KEY), vault.recover(changed, fresh.recoveryKey))
        assertArrayEquals(fresh.key.export(), vault.recover(changed, recoveryKey).key())
        assertArrayEquals(fresh.key.export(), vault.unlock(changed, passphrase).key())
        assertEquals(2, changed.slots.size)
        assertFalse(recoveryKey == fresh.recoveryKey)
    }

    @Test
    fun `records sealed to the vault's public key open with its key pair`() {
        val keys = vault.boxKeys(fresh.header, fresh.key)!!
        val sealed = sodium.seal("Erledigt".toByteArray(), fresh.header.boxPublicKey.unbase64()!!)

        assertArrayEquals("Erledigt".toByteArray(), sodium.sealOpen(sealed, keys))
        val other = vault.create(passphrase, "vault-1", created)
        assertNull(vault.boxKeys(fresh.header, other.key))
    }

    @Test
    fun `the database key is fixed by the vault key and differs from it`() {
        val again = (vault.unlock(fresh.header, passphrase) as Unlock.Opened).key

        assertArrayEquals(fresh.key.databaseKey(), again.databaseKey())
        assertFalse(fresh.key.databaseKey().contentEquals(fresh.key.export()))
    }

    @Test
    fun `a closed key is wiped, and keys never show in text`() {
        val key = (vault.unlock(fresh.header, passphrase) as Unlock.Opened).key
        val shown = "$key ${vault.boxKeys(fresh.header, key)} $fresh"
        key.close()

        assertArrayEquals(ByteArray(Sodium.KEY_BYTES), key.export())
        assertFalse(shown.contains(fresh.recoveryKey.take(4)))
        assertNotNull(VaultKey.of(ByteArray(Sodium.KEY_BYTES), sodium))
        assertNull(VaultKey.of(ByteArray(3), sodium))
    }
}

package de.steppicrew.kladde.vault

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

/** The device slot against the real Keystore: a test alias, so the app's own key is never touched. */
@RunWith(AndroidJUnit4::class)
class DeviceKeyTest {
    private val key = DeviceKey("kladde-vault-test")
    private val vaultKey = ByteArray(32) { it.toByte() }

    @After
    fun delete() = key.delete()

    @Test
    fun aWrappedKeyComesBack() {
        assertArrayEquals(vaultKey, key.unwrap(key.wrap("vault-1", vaultKey)))
    }

    @Test
    fun aSlotMovedToAnotherVaultOrChangedIsRefused() {
        val slot = key.wrap("vault-1", vaultKey)

        assertNull(key.unwrap(slot.copy(vaultId = "vault-2")))
        assertNull(key.unwrap(slot.copy(cipher = slot.cipher.replaceRange(0, 1, if (slot.cipher[0] == 'A') "B" else "A"))))
    }

    @Test
    fun aDeletedPlatformKeyLeavesTheSlotUnusable() {
        val slot = key.wrap("vault-1", vaultKey)
        key.delete()

        assertNull(key.unwrap(slot))
    }
}

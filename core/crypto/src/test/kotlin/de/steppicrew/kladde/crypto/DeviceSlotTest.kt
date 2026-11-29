package de.steppicrew.kladde.crypto

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DeviceSlotTest {
    @Test
    fun `the slot file is format 1 json and reads back`() {
        val slot = DeviceSlot.of("vault-1", "kladde-vault-v1", byteArrayOf(1, 2, 3), byteArrayOf(4, 5))

        assertEquals(
            "{\"format\":1,\"vaultId\":\"vault-1\",\"keystoreAlias\":\"kladde-vault-v1\",\"iv\":\"AQID\",\"cipher\":\"BAU\"}",
            slot.toJson(),
        )
        assertEquals(slot, DeviceSlot.fromJson(slot.toJson()))
        assertArrayEquals(byteArrayOf(1, 2, 3), slot.ivBytes())
        assertNull(DeviceSlot.fromJson(slot.toJson().replace("\"format\":1", "\"format\":2")))
        assertNull(DeviceSlot.fromJson("not json"))
    }

    @Test
    fun `the associated data names the device slot and its vault`() {
        assertEquals("kladde/1/slot/device/vault-1", String(DeviceSlot.ad("vault-1")))
    }
}

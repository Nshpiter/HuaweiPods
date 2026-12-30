package moe.chenxy.huaweipods.pods

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FreeClipConnectionLockTest {
    @Test fun `only connected IDs can be locked and only the current owner unlocked`() {
        val id = "11:22:33:44:55:66"
        val devices = mapOf(id to "PC")
        val data = byteArrayOf(0x11, 0x22, 0x33, 0x44, 0x55, 0x66)
        val reply = byteArrayOf(0x2B, 0x36, 9, 7) + data
        val lock = FreeClipConnectionLock
        val free = lock.parse(devices, framedPacket(reply + 0))!!
        val held = lock.parse(devices, framedPacket(reply + 1))!!
        assertEquals(id, held.locked)
        assertArrayEquals(framedPacket(byteArrayOf(0x2B, 0x33, 8, 6) + data), lock.command(free, id, true))
        assertArrayEquals(framedPacket(byteArrayOf(0x2B, 0x33, 9, 6) + data), lock.command(held, id, false))
        assertNull(lock.command(free, "AA:BB:CC:DD:EE:FF", true))
        assertNull(lock.command(free, id, false))
        assertNull(lock.parse(emptyMap(), framedPacket(reply + 1)))
        assertNull(lock.parse(devices, framedPacket(reply + 2)))
    }

    @Test fun `another device reporting unlocked does not confirm the requested unlock`() {
        val pc = "11:22:33:44:55:66"
        val phone = "22:33:44:55:66:77"
        val devices = mapOf(pc to "PC", phone to "Phone")
        val reply = byteArrayOf(0x2B, 0x36, 9, 7, 0x22, 0x33, 0x44, 0x55, 0x66, 0x77)
        assertNull(FreeClipConnectionLock.parse(devices, framedPacket(reply + 0), pc))
        assertNull(FreeClipConnectionLock.parse(devices, framedPacket(reply + 1), pc))
        assertEquals(ConnectionLockState(devices, null), FreeClipConnectionLock.parse(devices, framedPacket(reply + 0), phone))
    }
}

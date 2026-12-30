package moe.chenxy.huaweipods.pods

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 2026-12-25 FreeClip 2 真机收发，已去除设备身份。 */
class FreeClip2FindEarbudsTest {
    @Test
    fun `ring packets match the exchange that made the left earbud sound and stop`() {
        assertArrayEquals(hex("5A0007002B5D010200006F63"), HuaweiFreeClip2Controller.ringPacket(FreeClip2Earbud.LEFT, true))
        assertArrayEquals(hex("5A0007002B5D010200017F42"), HuaweiFreeClip2Controller.ringPacket(FreeClip2Earbud.LEFT, false))
    }

    @Test
    fun `state query contains only captured reads and ends with wear state`() {
        assertArrayEquals(
            hex("5A0006002B5E01010075B1" + "5A0006002B5E0101016590" + "5A0007002B250100020078CA"),
            HuaweiFreeClip2Controller.findStateQueryPacket(),
        )
    }

    @Test
    fun `idle readback reports both earbuds silent and not worn`() {
        val silent = FreeClip2Earbud.entries.associateWith { false }
        assertEquals(
            FreeClip2FindState(ringing = silent, worn = silent),
            HuaweiFreeClip2Controller.parseFindState(
                hex("5A0007002B5E020200010A4C" + "5A0007002B5E02020101397D" + "5A000F002B25010100020100030100040100363F"),
            ),
        )
    }

    @Test
    fun `latest ring notification wins and write ACK is not a state`() {
        val started = hex("5A0007002B5E020200001A6D" + "5A0007002B5D02020000F4BF")
        val stopped = hex("5A0007002B5E020200010A4C" + "5A0007002B5D02020000F4BF")
        assertEquals(mapOf(FreeClip2Earbud.LEFT to true), HuaweiFreeClip2Controller.parseFindState(started).ringing)
        assertEquals(mapOf(FreeClip2Earbud.LEFT to false), HuaweiFreeClip2Controller.parseFindState(started + stopped).ringing)
    }

    @Test
    fun `error replies and corrupt frames stay unknown`() {
        // 荣耀指令 2B76 在 FreeClip 2 上返回的错误码，以及校验错误的响铃状态。
        val state = HuaweiFreeClip2Controller.parseFindState(
            hex("5A0009002B767F04000186A350C1" + "5A0007002B5E020200001A6E"),
        )
        assertTrue(state.ringing.isEmpty())
        assertTrue(state.worn.isEmpty())
    }

    private fun hex(value: String): ByteArray = value.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
}

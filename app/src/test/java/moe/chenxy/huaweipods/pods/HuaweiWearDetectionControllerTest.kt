package moe.chenxy.huaweipods.pods

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HuaweiWearDetectionControllerTest {
    @Test
    fun `captured models share exact wear detection packets`() {
        val supported = listOf(
            HuaweiDeviceRoute.HUAWEI_FREEBUDS5,
            HuaweiDeviceRoute.HUAWEI_FREEBUDS5I,
            HuaweiDeviceRoute.HUAWEI_FREEBUDS4E,
            HuaweiDeviceRoute.HUAWEI_FREEBUDS6I,
            HuaweiDeviceRoute.HUAWEI_FREEBUDS_PRO3,
            HuaweiDeviceRoute.HUAWEI_FREEBUDS_PRO5,
            HuaweiDeviceRoute.HUAWEI_FREEBUDS7I,
            HuaweiDeviceRoute.HUAWEI_FREECLIP2,
        )
        supported.forEach { route ->
            assertArrayEquals(
                route.name,
                hex("5A0005002B110100772A"),
                HuaweiWearDetectionController.stateQueryPacket(route),
            )
            assertArrayEquals(
                route.name,
                hex("5A0006002B10010101A956"),
                HuaweiWearDetectionController.setPacket(route, true),
            )
            assertArrayEquals(
                route.name,
                hex("5A0006002B10010100B977"),
                HuaweiWearDetectionController.setPacket(route, false),
            )
        }
    }

    @Test
    fun `uncaptured routes remain unavailable`() {
        assertNull(
            HuaweiWearDetectionController.stateQueryPacket(
                HuaweiDeviceRoute.HUAWEI_FREEBUDS_PRO4,
            ),
        )
    }

    @Test
    fun `wear detection parser accepts only boolean state`() {
        assertTrue(
            HuaweiWearDetectionController.parseState(
                hex("5A0006002B11010101DFE2"),
            ) == true,
        )
        assertFalse(
            HuaweiWearDetectionController.parseState(
                hex("5A0006002B11010100CFC3"),
            ) ?: true,
        )
        assertNull(
            HuaweiWearDetectionController.parseState(
                hex("5A0006002B11010102EFA1"),
            ),
        )
    }

    @Test
    fun `live wear requires two valid flags and ignores ear order and switch reports`() {
        val wear = HuaweiWearDetectionController
        assertArrayEquals(hex("5A0007002B250100020078CA"), wear.wornQuery())
        val one = framedPacket(hex("2B25010101020100"))
        assertEquals(1, wear.wornCount(one))
        assertEquals(1, wear.wornCount(framedPacket(hex("2B25020101010100"))))
        assertEquals(0, wear.wornCount(one + framedPacket(hex("2B25010100020100"))))
        assertEquals(2, wear.wornCount(framedPacket(hex("2B25010101020101"))))
        listOf("2B11010101", "2B25010100", "2B25010102020100", "2B25010100010101020100").forEach {
            assertNull(wear.wornCount(framedPacket(hex(it))))
        }
        assertNull(wear.wornCount(one.copyOf(one.size - 1)))
        assertNull(wear.wornCount(one.apply { this[8] = 0 }))
    }

    private fun hex(value: String): ByteArray = value.chunked(2)
        .map { it.toInt(16).toByte() }
        .toByteArray()
}

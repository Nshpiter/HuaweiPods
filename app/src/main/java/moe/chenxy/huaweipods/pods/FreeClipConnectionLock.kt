package moe.chenxy.huaweipods.pods

import android.bluetooth.BluetoothDevice
import android.content.Context
import android.os.SystemClock
import java.util.Locale
import kotlinx.serialization.Serializable

@Serializable
internal data class ConnectionLockState(val devices: Map<String, String>, val locked: String?)

internal object FreeClipConnectionLock {
    private val route = HuaweiDeviceRoute.HUAWEI_FREECLIP2
    private val query = framedPacket(byteArrayOf(0x2B, 0x36, 9, 0))

    private const val NO_OWNER = "00:00:00:00:00:00"

    fun parse(devices: Map<String, String>, bytes: ByteArray, expectedId: String? = null): ConnectionLockState? {
        val field = verifiedHeadsetFields(bytes, 0x36)?.get(9)?.takeIf { it.size == 7 } ?: return null
        val id = field.take(6).joinToString(":") { "%02X".format(Locale.ROOT, it.toInt() and 255) }
        return when (field[6].toInt()) {
            0 -> ConnectionLockState(devices, null).takeIf {
                id == NO_OWNER || (id in devices && (expectedId == null || expectedId == id))
            }
            1 -> ConnectionLockState(devices, id).takeIf { id in devices && (expectedId == null || expectedId == id) }
            else -> null
        }
    }

    fun command(state: ConnectionLockState, id: String, lock: Boolean): ByteArray? {
        if (id !in state.devices || !validId(id)) return null
        if (state.locked != (if (lock) null else id)) return null
        val bytes = id.split(':').map { it.toInt(16).toByte() }.toByteArray()
        return framedPacket(byteArrayOf(0x2B, 0x33, if (lock) 8 else 9, 6) + bytes)
    }

    private val addressPattern = Regex("[A-F0-9]{2}(:[A-F0-9]{2}){5}")
    private fun validId(id: String) = addressPattern.matches(id) && id != NO_OWNER && id != "FF:FF:FF:FF:FF:FF"

    fun request(
        context: Context, device: BluetoothDevice, id: String?, lock: Boolean,
        stillCurrent: () -> Boolean, done: (ConnectionLockState?) -> Unit,
    ) {
        val deadline = SystemClock.elapsedRealtime() + 6_500
        fun valid() = stillCurrent() && SystemClock.elapsedRealtime() < deadline
        fun read(packet: ByteArray, receive: (ByteArray) -> Unit) {
            HuaweiL2capAncController.requestRawPacketOnce(
                context, device, route, packet, "connection-lock", responseWindowMs = 850,
                keepSocket = true, freshReply = true, shouldWrite = ::valid,
                onComplete = { if (!it) done(null) },
            ) { if (valid()) receive(it) else done(null) }
        }
        read(HuaweiFreeBuds7iController.dualDeviceQueryPacket()) { response ->
            val devices = HuaweiFreeBuds7iController.parseDualDevices(response)
                .filter { it.connected && validId(it.address) }.associate { it.address to it.name.take(80) }
            if (devices.isEmpty()) return@read done(null)
            read(query) initial@{ data ->
                val state = parse(devices, data) ?: return@initial done(null)
                if (id == null) return@initial done(state)
                val packet = command(state, id, lock) ?: return@initial done(null)
                HuaweiL2capAncController.sendRawPacket(
                    context, device, route, packet, "connection-lock-set", shouldWrite = ::valid,
                ) { sent ->
                    if (!sent || !valid()) done(null)
                    else read(query) { reply ->
                        done(parse(devices, reply, id)?.takeIf { it.locked == id.takeIf { lock } })
                    }
                }
            }
        }
    }
}

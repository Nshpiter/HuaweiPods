package moe.chenxy.huaweipods.pods

import android.bluetooth.BluetoothDevice
import android.os.Build
import android.system.Os
import android.system.OsConstants
import kotlinx.serialization.Serializable
import moe.chenxy.huaweipods.BuildConfig

internal object PhoneSpatial {
    const val PREF_L2HC_ENABLED = "l2hc_enabled"

    @JvmStatic
    fun supportsL2hcPlatform(): Boolean = BuildConfig.L2HC_PILOT &&
        Build.VERSION.SDK_INT == 37 && android.os.Process.is64Bit() &&
        Build.SUPPORTED_ABIS.firstOrNull() == "arm64-v8a" &&
        Build.MANUFACTURER.equals("Xiaomi", ignoreCase = true) &&
        Os.sysconf(OsConstants._SC_PAGESIZE) == 4096L

    interface Provider {
        fun prepareHvs(): Boolean
        fun setHvs(device: BluetoothDevice, room: Int): Boolean
        fun update(device: BluetoothDevice?, change: Boolean?): PhoneSpatialState?
        val codecRevision: Long
        fun selectCodec(device: BluetoothDevice, codec: String, negotiateFormat: Boolean = false): Boolean
        fun setRestoreL2hc(device: BluetoothDevice, enabled: Boolean): Boolean
        fun selectBitrate(device: BluetoothDevice, kbps: Int): Boolean
    }

    @Volatile @JvmField var provider: Provider? = null
    @Volatile @JvmField var codecSlotOccupied = false
}

@Serializable
internal data class PhoneSpatialState(
    val enabled: Boolean,
    val available: Boolean,
    val bitrateKbps: Int,
    val processing: Boolean,
    val selectable: Boolean,
    val currentOutput: Boolean,
    val activeCodec: String? = null,
    val codecOptions: List<String> = emptyList(),
    val bitrateOptions: List<Int> = emptyList(),
    val preferredKbps: Int = 0,
    val restoreL2hc: Boolean? = null,
    val hvsScene: Int = 0,
)

// CodecInjectorL2HC 1.0.7: five rooms per wearing profile.
internal val HuaweiDeviceRoute.hvsRoomBase: Int?
    get() = when (this) {
        HuaweiDeviceRoute.HUAWEI_FREECLIP2 -> 5
        HuaweiDeviceRoute.HUAWEI_FREEBUDS_PRO5, HuaweiDeviceRoute.HUAWEI_FREEBUDS6I,
        HuaweiDeviceRoute.HUAWEI_FREEBUDS7I, HuaweiDeviceRoute.HUAWEI_FREEBUDS_NEO -> 0
        else -> null
    }

@Serializable
internal data class PlaybackStatus(
    val codec: String?,
    val spatial: PhoneSpatialState?,
    val codecSlotOccupied: Boolean = false,
)

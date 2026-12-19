package moe.chenxy.huaweipods.pods

import android.bluetooth.BluetoothDevice
import kotlinx.serialization.Serializable

// 实验版在蓝牙进程加载编码器后注册。普通版没有原生依赖。
internal object PhoneSpatial {
    interface Provider {
        fun update(device: BluetoothDevice?, change: Boolean?): PhoneSpatialState?
        fun selectCodec(device: BluetoothDevice, codec: String): Boolean
        fun selectBitrate(device: BluetoothDevice, kbps: Int): Boolean
    }

    @Volatile @JvmField var provider: Provider? = null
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
)

@Serializable
internal data class PlaybackStatus(val codec: String?, val spatial: PhoneSpatialState?)

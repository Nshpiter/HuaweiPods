package moe.chenxy.huaweipods.pods

import android.bluetooth.BluetoothCodecConfig
import android.bluetooth.BluetoothCodecStatus
import android.bluetooth.BluetoothDevice
import android.content.Context
import android.os.Build
import java.util.Optional

/** 在蓝牙进程读取目标设备的协商结果。旧系统没有扩展编码类型。 */
internal fun currentA2dpCodec(context: Context, device: BluetoothDevice): String? = runCatching {
    val loader = context.classLoader
    val a2dp = Class.forName("com.android.bluetooth.a2dp.A2dpService", false, loader)
    val service = runCatching { a2dp.getMethod("getA2dpService").invoke(null) }.getOrNull() ?: run {
        val adapter = Class.forName("com.android.bluetooth.btservice.AdapterService", false, loader)
        val instance = adapter.getMethod("deprecatedGetAdapterService").invoke(null)
        val result = adapter.getMethod("getA2dpService").invoke(instance)
        if (result is Optional<*>) result.orElse(null) else result
    } ?: return null
    val method = a2dp.getDeclaredMethod("getCodecStatus", BluetoothDevice::class.java)
    method.isAccessible = true
    val status = method.invoke(service, device) as? BluetoothCodecStatus ?: return null
    val config = status.codecConfig ?: return null
    val name = if (Build.VERSION.SDK_INT >= 35) config.extendedCodecType?.codecName else null
    @Suppress("DEPRECATION")
    val label = name?.takeIf { it.isNotBlank() } ?: when (config.codecType) {
        BluetoothCodecConfig.SOURCE_CODEC_TYPE_AAC -> "AAC"
        BluetoothCodecConfig.SOURCE_CODEC_TYPE_LDAC -> "LDAC"
        BluetoothCodecConfig.SOURCE_CODEC_TYPE_SBC -> "SBC"
        else -> return null
    }
    val rate = when (config.sampleRate) {
        BluetoothCodecConfig.SAMPLE_RATE_44100 -> "44.1 kHz"
        BluetoothCodecConfig.SAMPLE_RATE_48000 -> "48 kHz"
        BluetoothCodecConfig.SAMPLE_RATE_88200 -> "88.2 kHz"
        BluetoothCodecConfig.SAMPLE_RATE_96000 -> "96 kHz"
        else -> null
    }
    val depth = when (config.bitsPerSample) {
        BluetoothCodecConfig.BITS_PER_SAMPLE_16 -> "16 bit"
        BluetoothCodecConfig.BITS_PER_SAMPLE_24 -> "24 bit"
        BluetoothCodecConfig.BITS_PER_SAMPLE_32 -> "32 bit"
        else -> null
    }
    listOfNotNull(label, rate, depth).joinToString(" / ")
}.getOrNull()

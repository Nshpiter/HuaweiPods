package moe.chenxy.huaweipods.pods

import java.util.UUID

/** 仅开放已验证的控制操作，不允许 App 发送任意蓝牙指令。 */
internal object HuaweiSharedControlPolicy {
    const val EQ_READ = "eq_read"
    const val EQ_PRESET = "eq_preset"
    const val EQ_CUSTOM = "eq_custom"
    const val WIND_READ = "wind_read"
    const val WIND_SET = "wind_set"
    const val LOW_LATENCY_SET = "low_latency_set"
    const val CODEC_READ = "codec_read"
    const val CODEC_SET = "codec_set"
    const val CODEC_RESTORE_SET = "codec_restore_set"
    const val BITRATE_SET = "bitrate_set"
    const val PHONE_SPATIAL_SET = "phone_spatial_set"
    const val HVS_SET = "hvs_set"
    const val LOCK_READ = "lock_read"
    const val LOCK_SET = "lock_set"
    const val QUALITY_READ = "quality_read"
    const val QUALITY_SET = "quality_set"
    const val DUAL_READ = "dual_read"
    const val DUAL_SET = "dual_set"

    fun isRead(operation: String): Boolean = when (operation) {
        EQ_READ, WIND_READ, QUALITY_READ, DUAL_READ -> true
        else -> false
    }

    private fun connectionSetting(operation: String): FreeBuds7Setting? = when (operation) {
        QUALITY_READ, QUALITY_SET -> FreeBuds7Setting.HIGH_QUALITY
        DUAL_READ, DUAL_SET -> FreeBuds7Setting.AUTO_SWITCH
        else -> null
    }

    fun supports(route: HuaweiDeviceRoute): Boolean =
        route == HuaweiDeviceRoute.HUAWEI_FREEBUDS6I ||
            route == HuaweiDeviceRoute.HUAWEI_FREEBUDS_SE4_ANC

    fun supportsConnectionSettings(route: HuaweiDeviceRoute): Boolean =
        route == HuaweiDeviceRoute.HUAWEI_FREEBUDS6I || route == HuaweiDeviceRoute.HUAWEI_FREEBUDS_NEO

    fun validNonce(value: String?): Boolean = value != null &&
        runCatching { UUID.fromString(value).toString() == value }.getOrDefault(false)

    fun query(route: HuaweiDeviceRoute, operation: String): ByteArray? {
        connectionSetting(operation)?.let { return if (supportsConnectionSettings(route)) it.query() else null }
        if (!supports(route)) return null
        return when (operation) {
            EQ_READ, EQ_PRESET, EQ_CUSTOM -> HuaweiEqualizerCodec.stateQueryPacket()
            WIND_READ, WIND_SET -> HuaweiWindNoiseReductionController.queryPacket()
                .takeIf { route.supportsWindNoiseReduction }
            else -> null
        }
    }

    fun write(
        route: HuaweiDeviceRoute,
        operation: String,
        presetId: Int,
        name: String,
        gains: List<Int>,
        enabled: Boolean,
    ): ByteArray? = when {
        supportsConnectionSettings(route) && (operation == QUALITY_SET || operation == DUAL_SET) ->
            connectionSetting(operation)?.packet(enabled)
        !supports(route) -> null
        operation == EQ_PRESET -> HuaweiEqualizerCodec.buildBuiltInPresetPacket(route, presetId)
        operation == EQ_CUSTOM -> HuaweiEqualizerCodec.customWriteOperation(route)?.let {
            HuaweiEqualizerCodec.buildCustomPacket(gains, name, it)
        }
        operation == WIND_SET && route.supportsWindNoiseReduction ->
            HuaweiWindNoiseReductionController.setPacket(enabled)
        else -> null
    }

    fun verifiedResponse(
        operation: String,
        response: ByteArray,
        presetId: Int,
        enabled: Boolean,
        name: String = "",
        gains: List<Int> = emptyList(),
    ): Boolean = when (operation) {
        EQ_READ, EQ_PRESET, EQ_CUSTOM -> HuaweiEqualizerCodec.parseState(response)?.let {
            it.supported && when (operation) {
                EQ_PRESET -> it.selectedId == presetId
                EQ_CUSTOM -> it.selectedId == 0x64 && it.selectedGains == gains &&
                    it.selectedName == name.trim()
                else -> true
            }
        } == true
        WIND_READ -> HuaweiWindNoiseReductionController.parseState(response) != null
        WIND_SET -> HuaweiWindNoiseReductionController.parseState(response) == enabled
        QUALITY_READ, DUAL_READ -> connectionSetting(operation)?.parse(response) != null
        QUALITY_SET, DUAL_SET -> connectionSetting(operation)?.parse(response) == enabled
        else -> false
    }
}

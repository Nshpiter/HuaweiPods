package moe.chenxy.huaweipods.pods

import android.bluetooth.BluetoothDevice
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import moe.chenxy.huaweipods.BuildConfig
import moe.chenxy.huaweipods.utils.miuiStrongToast.data.HuaweiPodsAction
import moe.chenxy.huaweipods.utils.miuiStrongToast.data.sendIdentitySharingBroadcast

internal object HuaweiSharedControlHost {
    private val handler = Handler(Looper.getMainLooper())
    fun handle(
        context: Context,
        device: BluetoothDevice,
        route: HuaweiDeviceRoute,
        intent: Intent,
        writeLowLatency: (Boolean, (Boolean) -> Unit) -> Unit,
        onEqualizerConfirmed: (HuaweiEqualizerState) -> Unit,
        stillCurrent: () -> Boolean,
    ) {
        val nonce = intent.getStringExtra("nonce")
        if (!HuaweiSharedControlPolicy.validNonce(nonce)) return
        val operation = intent.getStringExtra("operation").orEmpty()
        val presetId = intent.getIntExtra("preset_id", -1)
        val enabled = intent.getBooleanExtra("enabled", false)
        val name = intent.getStringExtra("name").orEmpty()
        val gains = intent.getIntArrayExtra("gains")?.toList().orEmpty()
        val replied = AtomicBoolean(false)
        fun reply(response: ByteArray?) {
            if (!replied.compareAndSet(false, true)) return
            context.sendIdentitySharingBroadcast(Intent(HuaweiPodsAction.ACTION_SHARED_CONTROL_RESULT).apply {
                setPackage(BuildConfig.APPLICATION_ID)
                putExtra("nonce", nonce)
                putExtra("address", device.address)
                putExtra(HuaweiPodsAction.EXTRA_DEVICE_ROUTE, encodeHuaweiDeviceRouteForBroadcast(route))
                if (stillCurrent() && response != null) putExtra("response", response)
                addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
            })
        }
        fun replyPlayback(state: PhoneSpatialState?) {
            val codec = if (state?.currentOutput == false) null else currentA2dpCodec(context, device)
            if (state == null) return reply(codec?.encodeToByteArray())
            reply(Json.encodeToString(PlaybackStatus(codec, state)).encodeToByteArray())
        }
        val codecWrite = operation == HuaweiSharedControlPolicy.CODEC_SET
        if (codecWrite || operation == HuaweiSharedControlPolicy.BITRATE_SET) {
            if (!BuildConfig.L2HC_PILOT || !route.isSupported || !stillCurrent()) return reply(null)
            val control = PhoneSpatial.provider ?: return reply(null)
            val kbps = intent.getIntExtra("bitrate_kbps", -1)
            val accepted = runCatching {
                if (codecWrite) control.selectCodec(device, name) else control.selectBitrate(device, kbps)
            }.getOrDefault(false)
            if (!accepted) return reply(null)

            // 设置偏好是异步操作；连续两次读到目标状态才确认，不强制断开耳机。
            fun verify(remaining: Int, matched: Boolean) {
                if (!stillCurrent() || PhoneSpatial.provider !== control) return reply(null)
                val state = runCatching { control.update(device, null) }.getOrNull()
                val matches = state?.currentOutput == true && if (codecWrite) {
                    state.activeCodec == name
                } else {
                    state.available && kbps in state.bitrateOptions && state.preferredKbps == kbps &&
                        (kbps == 0 || state.bitrateKbps == 0 || state.bitrateKbps == kbps)
                }
                when {
                    (matched && matches) || remaining == 0 -> {
                        val confirmed = matched && matches
                        android.util.Log.i("HuaweiPods-L2HC", "operation=$operation confirmed=$confirmed " +
                            "output=${state?.currentOutput} codec=${state?.activeCodec} " +
                            "preferred=${state?.preferredKbps} actual=${state?.bitrateKbps}")
                        if (confirmed) replyPlayback(state) else reply(null)
                    }
                    else -> handler.postDelayed({ verify(remaining - 1, matches) }, 550L)
                }
            }
            handler.postDelayed({ verify(8, false) }, if (codecWrite) 900L else 200L)
            return
        }
        val spatialWrite = operation == HuaweiSharedControlPolicy.PHONE_SPATIAL_SET
        if (operation == HuaweiSharedControlPolicy.CODEC_READ || spatialWrite) {
            if (!route.isSupported || !stillCurrent() ||
                (!BuildConfig.L2HC_PILOT && route != HuaweiDeviceRoute.HUAWEI_FREEBUDS6I) ||
                (spatialWrite && !intent.hasExtra("enabled"))
            ) return reply(null)
            val state = runCatching {
                PhoneSpatial.provider?.update(device, enabled.takeIf { spatialWrite })
            }.getOrNull()
            if (spatialWrite && state?.enabled != enabled) return reply(null)
            return replyPlayback(state)
        }
        if (operation == HuaweiSharedControlPolicy.LOW_LATENCY_SET) {
            if (!route.supportsLowLatencyControl || !intent.hasExtra("enabled") || !stillCurrent()) {
                reply(null)
            } else {
                writeLowLatency(enabled) { success ->
                    reply(if (success) byteArrayOf(1) else null)
                }
            }
            return
        }
        val query = HuaweiSharedControlPolicy.query(route, operation) ?: return reply(null)
        fun readState() {
            if (!stillCurrent()) {
                reply(null)
                return
            }
            HuaweiL2capAncController.requestRawPacketOnce(
                context, device, route, query,
                description = "shared-control $operation",
                responseWindowMs = 1_500L,
                keepSocket = true,
                responseComplete = {
                    HuaweiSharedControlPolicy.verifiedResponse(operation, it, presetId, enabled, name, gains)
                },
                onComplete = { if (!it) reply(null) },
                onResponse = { response ->
                    val confirmed = response.takeIf {
                        HuaweiSharedControlPolicy.verifiedResponse(operation, it, presetId, enabled, name, gains)
                    }
                    reply(confirmed)
                    if (confirmed != null && route == HuaweiDeviceRoute.HUAWEI_FREEBUDS6I &&
                        (operation == HuaweiSharedControlPolicy.EQ_PRESET ||
                            operation == HuaweiSharedControlPolicy.EQ_CUSTOM) && stillCurrent()
                    ) {
                        HuaweiEqualizerCodec.parseState(confirmed)?.let(onEqualizerConfirmed)
                    }
                },
            )
        }
        if (HuaweiSharedControlPolicy.isRead(operation)) {
            readState()
        } else {
            if (!stillCurrent() || ((operation == HuaweiSharedControlPolicy.QUALITY_SET ||
                    operation == HuaweiSharedControlPolicy.DUAL_SET) && !intent.hasExtra("enabled"))
            ) return reply(null)
            val packet = HuaweiSharedControlPolicy.write(route, operation, presetId, name, gains, enabled)
            if (packet == null) {
                reply(null)
                return
            }
            HuaweiL2capAncController.sendRawPacket(
                context, device, route, packet, "shared-control $operation", keepSocket = true,
                shouldWrite = stillCurrent,
            ) { success ->
                if (success) handler.postDelayed({ readState() }, 250L) else reply(null)
            }
        }
    }
}

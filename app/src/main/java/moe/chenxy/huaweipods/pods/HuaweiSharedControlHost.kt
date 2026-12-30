package moe.chenxy.huaweipods.pods

import android.bluetooth.BluetoothDevice
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import moe.chenxy.huaweipods.BuildConfig
import moe.chenxy.huaweipods.hook.Log
import moe.chenxy.huaweipods.utils.miuiStrongToast.data.HuaweiPodsAction
import moe.chenxy.huaweipods.utils.miuiStrongToast.data.sendIdentitySharingBroadcast

internal object HuaweiSharedControlHost {
    private val handler = Handler(Looper.getMainLooper())
    private val preparingHvs = AtomicBoolean()
    private val lockPending = AtomicBoolean()

    // A2DP 协商成功不代表系统会把媒体送到耳机。只记录输出类型，不记录名称和地址。
    private fun mediaOutputTypes(context: Context): String = runCatching {
        val media = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build()
        val audio = context.getSystemService(AudioManager::class.java) ?: return "unknown"
        audio.getAudioDevicesForAttributes(media).joinToString(",") {
            when (it.type) {
                AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "A2DP"
                AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "speaker"
                else -> it.type.toString()
            }
        }.ifEmpty { "none" }
    }.getOrDefault("unknown")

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
            val occupied = state == null && PhoneSpatial.codecSlotOccupied
            if (state == null && !occupied) return reply(codec?.encodeToByteArray())
            reply(Json.encodeToString(PlaybackStatus(codec, state, occupied)).encodeToByteArray())
        }
        val codecWrite = operation == HuaweiSharedControlPolicy.CODEC_SET
        if (codecWrite || operation == HuaweiSharedControlPolicy.BITRATE_SET) {
            if (!BuildConfig.L2HC_PILOT || !route.isSupported || !stillCurrent()) return reply(null)
            val control = PhoneSpatial.provider ?: return reply(null)
            val kbps = intent.getIntExtra("bitrate_kbps", -1)
            val accepted = runCatching {
                if (codecWrite) control.selectCodec(device, name) else control.selectBitrate(device, kbps)
            }.getOrDefault(false)
            if (!accepted) {
                if (codecWrite) Log.w("HuaweiPods-L2HC", "Codec request rejected: $name media=${mediaOutputTypes(context)}")
                return reply(null)
            }

            // 仅在 K80 至尊版手动切换后持续读到 AAC 时，补发一次由系统协商格式的请求。
            var canNegotiate = codecWrite && name == "L2HC" && android.os.Build.DEVICE == "dali"
            val revision = control.codecRevision
            fun verify(remaining: Int, matched: Boolean) {
                if (!stillCurrent() || PhoneSpatial.provider !== control || control.codecRevision != revision) {
                    if (codecWrite) Log.w("HuaweiPods-L2HC", "Codec check cancelled: device or selection changed")
                    return reply(null)
                }
                val state = runCatching { control.update(device, null) }.getOrNull()
                if (canNegotiate) {
                    canNegotiate = state?.currentOutput == true && state.activeCodec == "AAC" && state.selectable
                    if (canNegotiate && remaining == 5) {
                        canNegotiate = false
                        val sent = runCatching { control.selectCodec(device, name, negotiateFormat = true) }
                            .getOrDefault(false)
                        Log.i("HuaweiPods-L2HC", "L2HC format negotiation retry sent=$sent")
                    }
                }
                val matches = state?.currentOutput == true && if (codecWrite) {
                    state.activeCodec == name
                } else {
                    state.available && kbps in state.bitrateOptions && state.preferredKbps == kbps &&
                        (kbps == 0 || state.bitrateKbps == 0 || state.bitrateKbps == kbps)
                }
                when {
                    (matched && matches) || remaining == 0 -> {
                        val confirmed = matched && matches
                        val output = if (codecWrite) " requested=$name media=${mediaOutputTypes(context)}" else ""
                        Log.i("HuaweiPods-L2HC", "operation=$operation confirmed=$confirmed$output " +
                            "a2dpActive=${state?.currentOutput} codec=${state?.activeCodec} " +
                            "preferred=${state?.preferredKbps} actual=${state?.bitrateKbps}")
                        if (!confirmed) return reply(null)
                        // 两次读回均为 L2HC 才记住偏好，不把已发送的请求当成成功。
                        if (codecWrite && name == "L2HC" && control.setRestoreL2hc(device, true)) {
                            replyPlayback(state.copy(restoreL2hc = true))
                        } else {
                            replyPlayback(state)
                        }
                    }
                    else -> handler.postDelayed({ verify(remaining - 1, matches) }, 550L)
                }
            }
            handler.postDelayed({ verify(8, false) }, if (codecWrite) 900L else 200L)
            return
        }
        if (operation == HuaweiSharedControlPolicy.LOCK_READ || operation == HuaweiSharedControlPolicy.LOCK_SET) {
            val write = operation == HuaweiSharedControlPolicy.LOCK_SET
            if (route != HuaweiDeviceRoute.HUAWEI_FREECLIP2 || !stillCurrent() ||
                (write && (name.length != 17 || !intent.hasExtra("enabled"))) ||
                !lockPending.compareAndSet(false, true)
            ) return reply(null)
            FreeClipConnectionLock.request(context, device, name.takeIf { write }, enabled, stillCurrent) { state ->
                lockPending.set(false)
                reply(state?.let { Json.encodeToString(it).encodeToByteArray() })
            }
            return
        }
        if (operation == HuaweiSharedControlPolicy.HVS_SET) {
            val control = PhoneSpatial.provider ?: return reply(null)
            val base = route.hvsRoomBase ?: return reply(null)
            if (!stillCurrent() || presetId !in 0..5 || control.update(device, null)?.available != true ||
                !preparingHvs.compareAndSet(false, true)
            ) return reply(null)
            val room = if (presetId == 0) -1 else base + presetId - 1
            val revision = control.codecRevision
            val deadline = android.os.SystemClock.elapsedRealtime() + 6_000
            CoroutineScope(Dispatchers.IO).launch {
                val ready = room < 0 || runCatching { control.prepareHvs() }.getOrDefault(false)
                // 回连策略、当前输出和编码变更都归蓝牙主线程管理。
                handler.post {
                    preparingHvs.set(false)
                    if (!ready || !stillCurrent() || PhoneSpatial.provider !== control ||
                        revision != control.codecRevision || android.os.SystemClock.elapsedRealtime() > deadline
                    ) return@post reply(null)
                    val state = runCatching {
                        if (!control.setHvs(device, room)) return@runCatching null
                        control.update(device, null)?.takeIf { it.available && it.hvsScene == presetId }
                    }.getOrNull()
                    if (state == null) reply(null) else replyPlayback(state)
                }
            }
            return
        }
        val spatialWrite = operation == HuaweiSharedControlPolicy.PHONE_SPATIAL_SET
        val restoreWrite = operation == HuaweiSharedControlPolicy.CODEC_RESTORE_SET
        if (operation == HuaweiSharedControlPolicy.CODEC_READ || spatialWrite || restoreWrite) {
            if (!route.isSupported || !stillCurrent() ||
                (spatialWrite && preparingHvs.get()) ||
                (!BuildConfig.L2HC_PILOT && !HuaweiSharedControlPolicy.supportsConnectionSettings(route)) ||
                ((spatialWrite || restoreWrite) && !intent.hasExtra("enabled"))
            ) return reply(null)
            val state = runCatching {
                val control = PhoneSpatial.provider
                if (restoreWrite && control?.setRestoreL2hc(device, enabled) != true) return reply(null)
                control?.update(device, enabled.takeIf { spatialWrite })
            }.getOrNull()
            if ((spatialWrite && state?.enabled != enabled) ||
                (restoreWrite && state?.restoreL2hc != enabled)
            ) return reply(null)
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
                freshReply = route == HuaweiDeviceRoute.HUAWEI_FREEBUDS_NEO,
                shouldWrite = stillCurrent,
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

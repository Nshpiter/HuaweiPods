package moe.chenxy.huaweipods.ui.components

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.delay
import kotlinx.serialization.json.Json
import moe.chenxy.huaweipods.BuildConfig
import moe.chenxy.huaweipods.R
import moe.chenxy.huaweipods.pods.FreeBuds7Setting
import moe.chenxy.huaweipods.pods.HuaweiDeviceRoute
import moe.chenxy.huaweipods.pods.HuaweiEqualizerController
import moe.chenxy.huaweipods.pods.HuaweiEqualizerState
import moe.chenxy.huaweipods.pods.HuaweiSharedControlClient
import moe.chenxy.huaweipods.pods.HuaweiSharedControlPolicy
import moe.chenxy.huaweipods.pods.PlaybackStatus
import moe.chenxy.huaweipods.pods.PhoneSpatialState
import moe.chenxy.huaweipods.pods.hvsRoomBase
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.preference.SwitchPreference

private data class FreeBuds6iPreset(val id: Int, val labelRes: Int)

private val freeBuds6iPresets = listOf(
    FreeBuds6iPreset(0x01, R.string.freebuds5_sound_effect_default),
    FreeBuds6iPreset(0x02, R.string.freebuds5_sound_effect_bass),
    FreeBuds6iPreset(0x03, R.string.freebuds5_sound_effect_treble),
    FreeBuds6iPreset(0x09, R.string.freebuds5_sound_effect_clear_voice),
)

/** FreeBuds 6i / SE 4 ANC 官方音效与自定义均衡器。 */
@Composable
fun FreeBuds6iControls(
    address: String,
    route: HuaweiDeviceRoute = HuaweiDeviceRoute.HUAWEI_FREEBUDS6I,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var equalizerState by remember(address, route) { mutableStateOf<HuaweiEqualizerState?>(null) }
    var reading by remember(address, route) { mutableStateOf(true) }
    var refreshGeneration by remember(address, route) { mutableIntStateOf(0) }

    fun refreshState() {
        refreshGeneration++
    }

    LifecycleResumeEffect(address, route, refreshGeneration) {
        var disposed = false
        reading = true
        val device = context.freeBuds6iBluetoothDevice(address)
        if (device != null) {
            HuaweiEqualizerController.requestState(
                context = context,
                device = device,
                route = route,
            ) { state ->
                if (!disposed) {
                    equalizerState = state?.takeIf { it.supported }
                    reading = false
                }
            }
        } else {
            reading = false
        }
        onPauseOrDispose { disposed = true }
    }

    val selectedPreset = freeBuds6iPresets.firstOrNull { it.id == equalizerState?.selectedId }
    val customSummary = when {
        reading -> stringResource(R.string.freebuds7i_state_unknown)
        equalizerState == null -> stringResource(R.string.huawei_equalizer_read_failed)
        equalizerState?.isCustom == true -> equalizerState?.selectedName
            ?: stringResource(R.string.freebuds7i_custom_equalizer)
        selectedPreset == null -> stringResource(R.string.huawei_equalizer_other_preset)
        else -> null
    }
    Column(modifier = Modifier.fillMaxWidth()) {
        FreeBuds7iChoicePreference(
            title = stringResource(R.string.freebuds5_sound_effect),
            selected = selectedPreset,
            values = freeBuds6iPresets,
            label = { stringResource(it.labelRes) },
            summaryOverride = customSummary,
            onSelected = { preset, complete ->
                val device = context.freeBuds6iBluetoothDevice(address)
                if (device == null) {
                    complete(false)
                } else {
                    HuaweiEqualizerController.setBuiltInPreset(
                        context = context,
                        device = device,
                        route = route,
                        presetId = preset.id,
                    ) { success ->
                        if (success) {
                            refreshState()
                        }
                        complete(success)
                    }
                }
            },
        )
        if (!reading && equalizerState == null) {
            TextButton(
                text = stringResource(R.string.huawei_equalizer_retry),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 8.dp),
                onClick = ::refreshState,
            )
        }
        HuaweiEqualizerPreference(
            address = address,
            route = route,
            readback = equalizerState,
            requestOnMount = false,
            onCustomApplied = { refreshState() },
        )
    }
}

@Composable
internal fun PodConnectionControls(address: String, route: HuaweiDeviceRoute) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val device = remember(context, address) { context.freeBuds6iBluetoothDevice(address) } ?: return
    androidx.compose.runtime.key(device, route) {
        PodConnectionControls(device, route)
    }
}

@Composable
private fun PodConnectionControls(device: BluetoothDevice, route: HuaweiDeviceRoute) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val connectionSettings = HuaweiSharedControlPolicy.supportsConnectionSettings(route)
    var playback by remember { mutableStateOf<PlaybackStatus?>(null) }
    var audioSerial by remember { mutableIntStateOf(0) }
    var readingAudio by remember { mutableStateOf(false) }
    var quality by remember { mutableStateOf<Boolean?>(null) }
    var dual by remember { mutableStateOf<Boolean?>(null) }
    var writing by remember { mutableStateOf(false) }
    var generation by remember { mutableIntStateOf(0) }
    var active by remember { mutableStateOf(false) }

    fun readPlayback(change: Boolean? = null, operation: String = HuaweiSharedControlPolicy.CODEC_READ) {
        if (change == null && readingAudio) return
        readingAudio = true
        val request = ++audioSerial
        HuaweiSharedControlClient.request(context, device, route, operation, enabled = change == true) { response ->
            if (!active || request != audioSerial) return@request
            readingAudio = false
            if (change != null) writing = false
            val data = response?.decodeToString()
            if (data == null && change != null) {
                Toast.makeText(context, R.string.connect_failed, Toast.LENGTH_SHORT).show()
                return@request
            }
            playback = when {
                data == null -> null
                data.startsWith("{") -> runCatching { Json.decodeFromString<PlaybackStatus>(data) }.getOrNull()
                else -> PlaybackStatus(data, null)
            }
        }
    }

    fun refresh() {
        val request = ++generation
        readPlayback()
        if (!connectionSettings) return
        HuaweiSharedControlClient.request(context, device, route, HuaweiSharedControlPolicy.QUALITY_READ) {
            if (request == generation) quality = it?.let(FreeBuds7Setting.HIGH_QUALITY::parse)
        }
        HuaweiSharedControlClient.request(context, device, route, HuaweiSharedControlPolicy.DUAL_READ) {
            if (request == generation) dual = it?.let(FreeBuds7Setting.AUTO_SWITCH::parse)
        }
    }

    fun change(operation: String, enabled: Boolean) {
        if (writing || !connectionSettings) return
        val request = ++generation
        audioSerial++
        readingAudio = false
        writing = true
        HuaweiSharedControlClient.request(context, device, route, operation, enabled = enabled) { response ->
            if (!active || request != generation) return@request
            writing = false
            if (response == null) {
                Toast.makeText(context, R.string.connect_failed, Toast.LENGTH_SHORT).show()
            } else if (operation == HuaweiSharedControlPolicy.QUALITY_SET) {
                quality = FreeBuds7Setting.HIGH_QUALITY.parse(response)
            } else {
                dual = FreeBuds7Setting.AUTO_SWITCH.parse(response)
            }
            // 耳机可能同时调整另一项偏好，手机编码由系统单独协商。
            refresh()
        }
    }

    LifecycleResumeEffect(device) {
        active = true
        if (!writing) refresh()
        onPauseOrDispose {
            active = false
            generation++
            audioSerial++
            readingAudio = false
            writing = false
            playback = null
            quality = null
            dual = null
        }
    }
    val field = playback?.spatial
    // 仅实验版可见时读取手机端编码状态，不轮询耳机。
    val occupied = playback?.codecSlotOccupied == true
    LaunchedEffect(active, writing, field?.available, field?.enabled, field?.hvsScene, occupied) {
        if (!active || writing || !BuildConfig.L2HC_PILOT || occupied) return@LaunchedEffect
        if (field == null) {
            // 蓝牙服务切换输出时可能暂时无响应，限次重试。
            repeat(2) {
                delay(8000L)
                readPlayback()
            }
            return@LaunchedEffect
        }
        if ((field.enabled || field.hvsScene != 0) && field.available && !field.processing) {
            delay(350L)
            readPlayback()
        }
        while (true) {
            delay(if (field.available) 3000L else 8000L)
            readPlayback()
        }
    }
    fun changePlayback(operation: String, enabled: Boolean) {
        if (!writing) {
            writing = true
            readPlayback(enabled, operation)
        }
    }
    fun selectAudio(operation: String, name: String, value: Int, complete: (Boolean) -> Unit) {
        if (!active || writing) return complete(false)
        writing = true
        readingAudio = false
        val serial = ++audioSerial
        HuaweiSharedControlClient.request(
            context, device, route, operation, name = name,
            bitrateKbps = if (operation == HuaweiSharedControlPolicy.BITRATE_SET) value else -1,
            presetId = if (operation == HuaweiSharedControlPolicy.HVS_SET) value else -1,
        ) { bytes ->
            if (!active || serial != audioSerial) return@request
            writing = false
            val result = bytes?.let { runCatching { Json.decodeFromString<PlaybackStatus>(it.decodeToString()) }.getOrNull() }
            if (result?.spatial != null) playback = result else readPlayback()
            complete(result?.spatial != null)
        }
    }
    val codec = playback?.codec
    if (!connectionSettings) {
        if (field != null || occupied) {
            Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                Column {
                    if (field != null) {
                        PhoneCodecPreferences(route, codec, field, writing, ::selectAudio, ::changePlayback)
                    } else {
                        codec?.let { BasicComponent(title = stringResource(R.string.freebuds6i_codec), summary = it) }
                        CodecSlotNotice()
                    }
                }
            }
        }
        return
    }
    val qualityFirst = quality
    if (qualityFirst != null) {
        SwitchPreference(
            title = stringResource(R.string.freebuds6i_quality_first),
            summary = if (field == null) codec?.let { stringResource(R.string.freebuds6i_active_codec, it) } else null,
            checked = qualityFirst,
            enabled = !writing,
            onCheckedChange = { enabled -> change(HuaweiSharedControlPolicy.QUALITY_SET, enabled) },
        )
    } else if (field == null) {
        codec?.let { BasicComponent(title = stringResource(R.string.freebuds6i_codec), summary = it) }
    }
    if (occupied) CodecSlotNotice()
    if (field != null) {
        PhoneCodecPreferences(route, codec, field, writing, ::selectAudio, ::changePlayback)
    }
    dual?.let {
        SwitchPreference(
            title = stringResource(R.string.freebuds7i_dual_device),
            checked = it,
            enabled = !writing,
            onCheckedChange = { enabled -> change(HuaweiSharedControlPolicy.DUAL_SET, enabled) },
        )
    }
}

@Composable
private fun CodecSlotNotice() {
    BasicComponent(title = "L2HC", summary = stringResource(R.string.l2hc_slot_occupied))
}

@Composable
private fun PhoneCodecPreferences(
    route: HuaweiDeviceRoute,
    codec: String?,
    field: PhoneSpatialState,
    writing: Boolean,
    select: (String, String, Int, (Boolean) -> Unit) -> Unit,
    change: (String, Boolean) -> Unit,
) {
    if (!field.currentOutput) {
        BasicComponent(title = "L2HC", summary = stringResource(R.string.l2hc_inactive))
        return
    }
    val summary = codec ?: field.activeCodec
    val choices = field.codecOptions
    val current = choices.indexOf(field.activeCodec)
    if (current >= 0 && choices.size == 2) {
        val context = LocalContext.current
        var requested by remember { mutableStateOf<String?>(null) }
        BasicComponent(
            title = stringResource(R.string.phone_audio_codec),
            summary = requested?.let { stringResource(R.string.phone_codec_switching, it) } ?: summary,
        )
        PodChoiceTabs(
            tabs = choices,
            selectedTabIndex = current,
            onTabSelected = { index ->
                if (!writing && requested == null && index != current) {
                    val name = choices[index]
                    requested = name
                    select(HuaweiSharedControlPolicy.CODEC_SET, name, -1) { success ->
                        requested = null
                        if (!success) Toast.makeText(context, R.string.phone_codec_rejected, Toast.LENGTH_SHORT).show()
                    }
                }
            },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 12.dp)
                .alpha(if (writing) 0.55f else 1f),
        )
    } else if (choices.any { it != field.activeCodec }) {
        FreeBuds7iChoicePreference(
            title = stringResource(R.string.phone_audio_codec),
            selected = field.activeCodec,
            values = field.codecOptions,
            label = { it },
            summaryOverride = summary,
            enabled = !writing,
            errorRes = R.string.phone_codec_rejected,
            onSelected = { value, complete -> select(HuaweiSharedControlPolicy.CODEC_SET, value, -1, complete) },
        )
    } else if (field.selectable && field.codecOptions.isEmpty()) {
        // 旧版蓝牙进程可返回正在使用的编码，但没有切换接口。
        BasicComponent(title = stringResource(R.string.phone_audio_codec), summary = stringResource(R.string.phone_codec_restart))
    } else if (field.available && "AAC" !in field.codecOptions) {
        BasicComponent(title = stringResource(R.string.phone_audio_codec), summary = stringResource(R.string.phone_codec_no_aac))
    } else if (summary != null) {
        BasicComponent(title = stringResource(R.string.freebuds6i_codec), summary = summary)
    }
    if (field.restoreL2hc != null && (field.available || field.restoreL2hc)) {
        SwitchPreference(
            title = stringResource(R.string.l2hc_restore),
            checked = field.restoreL2hc,
            enabled = !writing,
            onCheckedChange = { change(HuaweiSharedControlPolicy.CODEC_RESTORE_SET, it) },
        )
    }
    if (field.available && field.bitrateOptions.size > 1) {
        FreeBuds7iChoicePreference(
            title = stringResource(R.string.l2hc_bitrate),
            selected = field.preferredKbps,
            values = field.bitrateOptions,
            label = { if (it == 0) stringResource(R.string.l2hc_adaptive) else "$it kbps" },
            enabled = !writing,
            errorRes = R.string.phone_bitrate_rejected,
            onSelected = { value, complete -> select(HuaweiSharedControlPolicy.BITRATE_SET, "", value, complete) },
        )
    }
    if (field.available && route.hvsRoomBase != null) {
        val scenes = androidx.compose.ui.res.stringArrayResource(R.array.hvs_scenes)
        val selected = field.hvsScene.takeIf { it in scenes.indices }
        FreeBuds7iChoicePreference(
            title = stringResource(R.string.hvs_title),
            selected = selected,
            summaryOverride = if (selected != null && selected != 0 && field.processing)
                stringResource(R.string.hvs_active, scenes[selected], field.bitrateKbps) else null,
            values = scenes.indices.toList(),
            label = { scenes[it] },
            enabled = !writing,
            errorRes = R.string.hvs_unavailable,
            onSelected = { value, complete -> select(HuaweiSharedControlPolicy.HVS_SET, "", value, complete) },
        )
    }
    PhoneFieldPreference(field, writing) { change(HuaweiSharedControlPolicy.PHONE_SPATIAL_SET, it) }
}

@Composable
private fun PhoneFieldPreference(field: PhoneSpatialState, writing: Boolean, change: (Boolean) -> Unit) {
    val summary = when {
        !field.available -> stringResource(if (field.selectable) R.string.l2hc_selectable else R.string.l2hc_not_offered)
        field.hvsScene != 0 -> stringResource(R.string.hvs_exclusive)
        field.bitrateKbps <= 0 -> stringResource(R.string.phone_field_idle)
        field.processing -> stringResource(R.string.phone_field_active, field.bitrateKbps)
        else -> stringResource(R.string.phone_field_dry, field.bitrateKbps)
    }
    if (!field.available) {
        if (!field.selectable) BasicComponent(title = "L2HC", summary = summary)
        return
    }
    SwitchPreference(
        title = stringResource(R.string.phone_field_title),
        summary = summary,
        checked = field.enabled,
        enabled = !writing,
        onCheckedChange = change,
    )
}

@SuppressLint("MissingPermission")
private fun Context.freeBuds6iBluetoothDevice(address: String) =
    takeIf { BluetoothAdapter.checkBluetoothAddress(address) }
        ?.getSystemService(BluetoothManager::class.java)
        ?.adapter
        ?.getRemoteDevice(address)

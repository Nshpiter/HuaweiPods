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
    val is6i = route == HuaweiDeviceRoute.HUAWEI_FREEBUDS6I
    var playback by remember { mutableStateOf<PlaybackStatus?>(null) }
    var audioSerial by remember { mutableIntStateOf(0) }
    var readingAudio by remember { mutableStateOf(false) }
    var quality by remember { mutableStateOf<Boolean?>(null) }
    var dual by remember { mutableStateOf<Boolean?>(null) }
    var writing by remember { mutableStateOf(false) }
    var generation by remember { mutableIntStateOf(0) }
    var active by remember { mutableStateOf(false) }

    fun readPlayback(change: Boolean? = null) {
        if (change == null && readingAudio) return
        readingAudio = true
        val request = ++audioSerial
        val op = if (change == null) HuaweiSharedControlPolicy.CODEC_READ else HuaweiSharedControlPolicy.PHONE_SPATIAL_SET
        HuaweiSharedControlClient.request(context, device, route, op, enabled = change == true) { response ->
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
        if (!is6i) return
        HuaweiSharedControlClient.request(context, device, route, HuaweiSharedControlPolicy.QUALITY_READ) {
            if (request == generation) quality = it?.let(FreeBuds7Setting.HIGH_QUALITY::parse)
        }
        HuaweiSharedControlClient.request(context, device, route, HuaweiSharedControlPolicy.DUAL_READ) {
            if (request == generation) dual = it?.let(FreeBuds7Setting.AUTO_SWITCH::parse)
        }
    }

    fun change(operation: String, enabled: Boolean) {
        if (writing || !is6i) return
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
    LaunchedEffect(active, writing, field?.available, field?.enabled) {
        if (!active || writing || !BuildConfig.L2HC_PILOT) return@LaunchedEffect
        if (field == null) {
            // 蓝牙服务切换输出时可能暂时无响应，限次重试。
            repeat(2) {
                delay(8000L)
                readPlayback()
            }
            return@LaunchedEffect
        }
        if (field.enabled && field.available && !field.processing) {
            delay(350L)
            readPlayback()
        }
        while (true) {
            delay(if (field.available) 3000L else 8000L)
            readPlayback()
        }
    }
    fun changeField(enabled: Boolean) {
        if (!writing) {
            writing = true
            readPlayback(enabled)
        }
    }
    fun selectAudio(name: String?, kbps: Int?, complete: (Boolean) -> Unit) {
        if (!active || writing) return complete(false)
        writing = true
        readingAudio = false
        val serial = ++audioSerial
        val operation = if (name != null) HuaweiSharedControlPolicy.CODEC_SET else HuaweiSharedControlPolicy.BITRATE_SET
        HuaweiSharedControlClient.request(
            context, device, route, operation, name = name.orEmpty(), bitrateKbps = kbps ?: -1,
        ) { bytes ->
            if (!active || serial != audioSerial) return@request
            writing = false
            val result = bytes?.let { runCatching { Json.decodeFromString<PlaybackStatus>(it.decodeToString()) }.getOrNull() }
            if (result?.spatial != null) playback = result else readPlayback()
            complete(result?.spatial != null)
        }
    }
    val codec = playback?.codec
    if (!is6i) {
        if (field != null) {
            Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                Column {
                    PhoneCodecPreferences(codec, field, writing, ::selectAudio)
                    PhoneFieldPreference(field, writing, ::changeField)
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
    if (field != null) {
        PhoneCodecPreferences(codec, field, writing, ::selectAudio)
        PhoneFieldPreference(field, writing, ::changeField)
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
private fun PhoneCodecPreferences(
    codec: String?,
    field: PhoneSpatialState,
    writing: Boolean,
    select: (String?, Int?, (Boolean) -> Unit) -> Unit,
) {
    if (!field.currentOutput) return
    val summary = codec ?: field.activeCodec
    if (field.codecOptions.any { it != field.activeCodec }) {
        FreeBuds7iChoicePreference(
            title = stringResource(R.string.phone_audio_codec),
            selected = field.activeCodec,
            values = field.codecOptions,
            label = { it },
            summaryOverride = summary,
            enabled = !writing,
            errorRes = R.string.phone_codec_rejected,
            onSelected = { value, complete -> select(value, null, complete) },
        )
    } else if (field.selectable && field.codecOptions.isEmpty()) {
        // 旧版蓝牙进程可返回正在使用的编码，但没有切换接口。
        BasicComponent(title = stringResource(R.string.phone_audio_codec), summary = stringResource(R.string.phone_codec_restart))
    } else if (field.available && "AAC" !in field.codecOptions) {
        BasicComponent(title = stringResource(R.string.phone_audio_codec), summary = stringResource(R.string.phone_codec_no_aac))
    } else if (summary != null) {
        BasicComponent(title = stringResource(R.string.freebuds6i_codec), summary = summary)
    }
    if (field.available && field.bitrateOptions.size > 1) {
        FreeBuds7iChoicePreference(
            title = stringResource(R.string.l2hc_bitrate),
            selected = field.preferredKbps,
            values = field.bitrateOptions,
            label = { if (it == 0) stringResource(R.string.l2hc_adaptive) else "$it kbps" },
            enabled = !writing,
            errorRes = R.string.phone_bitrate_rejected,
            onSelected = { value, complete -> select(null, value, complete) },
        )
    }
}

@Composable
private fun PhoneFieldPreference(field: PhoneSpatialState, writing: Boolean, change: (Boolean) -> Unit) {
    val summary = when {
        !field.currentOutput -> stringResource(R.string.l2hc_inactive)
        !field.available -> stringResource(if (field.selectable) R.string.l2hc_selectable else R.string.l2hc_not_offered)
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

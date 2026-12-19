package moe.chenxy.huaweipods.ui.components

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import moe.chenxy.huaweipods.R
import moe.chenxy.huaweipods.config.ConfigManager
import moe.chenxy.huaweipods.config.LowLatencyPrefs
import moe.chenxy.huaweipods.HuaweiPodsApp
import moe.chenxy.huaweipods.pods.FreeBuds5SettingsState
import moe.chenxy.huaweipods.pods.FreeBuds5SoundEffect
import moe.chenxy.huaweipods.pods.HuaweiFreeBuds5Controller
import moe.chenxy.huaweipods.pods.HuaweiDeviceRoute
import moe.chenxy.huaweipods.pods.mergeFreeBuds5SettingsState
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Shared FreeBuds 5 / 5i settings backed by their guided captures. */
@Composable
fun FreeBuds5Controls(
    address: String,
    route: HuaweiDeviceRoute = HuaweiDeviceRoute.HUAWEI_FREEBUDS5,
) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences(ConfigManager.PREFS_NAME, Context.MODE_PRIVATE) }
    val keyPrefix = remember(address, route) {
        val modelPrefix = if (route == HuaweiDeviceRoute.HUAWEI_FREEBUDS5I) {
            "freebuds5i"
        } else {
            "freebuds5"
        }
        "${modelPrefix}_${address.uppercase().ifBlank { "unknown" }}_"
    }
    var settingsState by remember(address, route) {
        mutableStateOf(
            FreeBuds5SettingsState(
                wearDetection = prefs.nullableBoolean(keyPrefix + "wear_detection"),
                soundEffect = prefs.getString(keyPrefix + "sound_effect", null)
                    ?.let { name -> FreeBuds5SoundEffect.entries.firstOrNull { it.name == name } },
                highQualityAudio = prefs.nullableBoolean(keyPrefix + "high_quality_audio"),
            ),
        )
    }
    var lowLatency by remember(address, route) {
        mutableStateOf(
            LowLatencyPrefs.desiredOrNull(
                prefs,
                address,
                route,
            ),
        )
    }

    FreeBuds5ReadbackEffect(address, route) { update ->
        settingsState = mergeFreeBuds5SettingsState(settingsState, update)
        update.wearDetection?.let {
            prefs.edit().putBoolean(keyPrefix + "wear_detection", it).apply()
        }
        update.soundEffect?.let {
            prefs.edit().putString(keyPrefix + "sound_effect", it.name).apply()
        }
        update.highQualityAudio?.let {
            prefs.edit().putBoolean(keyPrefix + "high_quality_audio", it).apply()
        }
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        FreeBuds7iSectionTitle(R.string.freebuds5_smart_features)
        FreeBuds7iFeatureToggle(
            titleRes = R.string.freebuds5_wear_detection,
            value = settingsState.wearDetection,
            onChange = { enabled, complete ->
                context.setFreeBuds5WearDetection(address, route, enabled) { success ->
                    if (success) {
                        settingsState = mergeFreeBuds5SettingsState(
                            settingsState,
                            FreeBuds5SettingsState(wearDetection = enabled),
                        )
                        prefs.edit().putBoolean(keyPrefix + "wear_detection", enabled).apply()
                    }
                    complete(success)
                }
            },
        )

        FreeBuds7iSectionTitle(R.string.freebuds5_sound_and_connection)
        FreeBuds7iChoicePreference(
            title = stringResource(R.string.freebuds5_sound_effect),
            values = FreeBuds5SoundEffect.entries,
            label = { stringResource(it.labelRes()) },
            selected = settingsState.soundEffect,
            onSelected = { effect, complete ->
                context.setFreeBuds5SoundEffect(address, route, effect) { success ->
                    if (success) {
                        settingsState = mergeFreeBuds5SettingsState(
                            settingsState,
                            FreeBuds5SettingsState(soundEffect = effect),
                        )
                        prefs.edit().putString(keyPrefix + "sound_effect", effect.name).apply()
                    }
                    complete(success)
                }
            },
        )
        FreeBuds7iFeatureToggle(
            titleRes = R.string.freebuds5_high_quality_audio,
            value = settingsState.highQualityAudio,
            onChange = { enabled, complete ->
                context.setFreeBuds5HighQualityAudio(address, route, enabled) { success ->
                    if (success) {
                        settingsState = mergeFreeBuds5SettingsState(
                            settingsState,
                            FreeBuds5SettingsState(highQualityAudio = enabled),
                        )
                        prefs.edit().putBoolean(keyPrefix + "high_quality_audio", enabled).apply()
                    }
                    complete(success)
                }
            },
        )
        FreeBuds7iFeatureToggle(
            titleRes = R.string.freebuds5_low_latency,
            value = lowLatency,
            onChange = { enabled, complete ->
                context.setFreeBuds5LowLatency(address, route, enabled) { success ->
                    if (success) {
                        val stored = LowLatencyPrefs.setDesired(
                            prefs = prefs,
                            service = HuaweiPodsApp.xposedService,
                            address = address,
                            route = route,
                            enabled = enabled,
                        )
                        if (stored) lowLatency = enabled
                        complete(stored)
                    } else {
                        complete(false)
                    }
                }
            },
        )
        Text(
            text = stringResource(R.string.freebuds5_state_hint),
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            style = MiuixTheme.textStyles.body2,
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
        )
    }
}

@Composable
private fun FreeBuds5ReadbackEffect(
    address: String,
    route: HuaweiDeviceRoute,
    onReadback: (FreeBuds5SettingsState) -> Unit,
) {
    val context = LocalContext.current
    val currentOnReadback by rememberUpdatedState(onReadback)
    DisposableEffect(address, route, context) {
        val device = context.freeBuds5Device(address)
            ?: return@DisposableEffect onDispose { }
        var disposed = false
        fun publish(update: FreeBuds5SettingsState) {
            if (!disposed) currentOnReadback(update)
        }
        HuaweiFreeBuds5Controller.requestWearDetectionState(context, device, route) { value ->
            value?.let { publish(FreeBuds5SettingsState(wearDetection = it)) }
        }
        HuaweiFreeBuds5Controller.requestSoundEffectState(context, device, route) { value ->
            value?.let { publish(FreeBuds5SettingsState(soundEffect = it)) }
        }
        HuaweiFreeBuds5Controller.requestHighQualityAudioState(context, device, route) { value ->
            value?.let { publish(FreeBuds5SettingsState(highQualityAudio = it)) }
        }
        onDispose { disposed = true }
    }
}

@SuppressLint("MissingPermission")
private fun Context.freeBuds5Device(address: String) =
    takeIf { BluetoothAdapter.checkBluetoothAddress(address) }
        ?.getSystemService(BluetoothManager::class.java)
        ?.adapter
        ?.getRemoteDevice(address)

private fun Context.setFreeBuds5WearDetection(
    address: String,
    route: HuaweiDeviceRoute,
    enabled: Boolean,
    complete: (Boolean) -> Unit,
) {
    val device = freeBuds5Device(address) ?: return complete(false)
    HuaweiFreeBuds5Controller.setWearDetection(this, device, route, enabled, complete)
}

private fun Context.setFreeBuds5SoundEffect(
    address: String,
    route: HuaweiDeviceRoute,
    effect: FreeBuds5SoundEffect,
    complete: (Boolean) -> Unit,
) {
    val device = freeBuds5Device(address) ?: return complete(false)
    HuaweiFreeBuds5Controller.setSoundEffect(this, device, route, effect, complete)
}

private fun Context.setFreeBuds5HighQualityAudio(
    address: String,
    route: HuaweiDeviceRoute,
    enabled: Boolean,
    complete: (Boolean) -> Unit,
) {
    val device = freeBuds5Device(address) ?: return complete(false)
    HuaweiFreeBuds5Controller.setHighQualityAudio(this, device, route, enabled, complete)
}

private fun Context.setFreeBuds5LowLatency(
    address: String,
    route: HuaweiDeviceRoute,
    enabled: Boolean,
    complete: (Boolean) -> Unit,
) {
    val device = freeBuds5Device(address) ?: return complete(false)
    HuaweiFreeBuds5Controller.setLowLatency(this, device, route, enabled, complete)
}

private fun FreeBuds5SoundEffect.labelRes(): Int = when (this) {
    FreeBuds5SoundEffect.DEFAULT -> R.string.freebuds5_sound_effect_default
    FreeBuds5SoundEffect.BASS_ENHANCE -> R.string.freebuds5_sound_effect_bass
    FreeBuds5SoundEffect.TREBLE_ENHANCE -> R.string.freebuds5_sound_effect_treble
    FreeBuds5SoundEffect.CLEAR_VOICE -> R.string.freebuds5_sound_effect_clear_voice
}

private fun android.content.SharedPreferences.nullableBoolean(key: String): Boolean? =
    if (contains(key)) getBoolean(key, false) else null

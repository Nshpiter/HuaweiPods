package moe.chenxy.huaweipods.ui.components

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import moe.chenxy.huaweipods.R
import moe.chenxy.huaweipods.pods.HuaweiDeviceRoute
import moe.chenxy.huaweipods.pods.isFreeBuds4Series
import moe.chenxy.huaweipods.pods.HuaweiEqualizerController

private data class FreeBuds4ePreset(val id: Int, val labelRes: Int)

private val freeBuds4ePresets = listOf(
    FreeBuds4ePreset(1, R.string.freebuds5_sound_effect_default),
    FreeBuds4ePreset(2, R.string.freebuds5_sound_effect_bass),
    FreeBuds4ePreset(3, R.string.freebuds5_sound_effect_treble),
)

/** Shared FreeBuds 4 / 4E controls: official ZA09/ZAA4 services and the 4E capture. */
@Composable
fun FreeBuds4eControls(address: String, route: HuaweiDeviceRoute = HuaweiDeviceRoute.HUAWEI_FREEBUDS4E) {
    require(route.isFreeBuds4Series)
    val context = LocalContext.current
    var selectedId by remember(address) { mutableStateOf<Int?>(null) }

    DisposableEffect(address, context, route) {
        val device = context.bluetoothDevice(address)
            ?: return@DisposableEffect onDispose { }
        var disposed = false
        HuaweiEqualizerController.requestState(
            context,
            device,
            route,
        ) { state ->
            if (!disposed) selectedId = state?.selectedId?.takeIf { id ->
                freeBuds4ePresets.any { it.id == id }
            }
        }
        onDispose { disposed = true }
    }

    val selected = freeBuds4ePresets.firstOrNull { it.id == selectedId }
    FreeBuds7iChoicePreference(
        title = stringResource(R.string.freebuds5_sound_effect),
        selected = selected,
        values = freeBuds4ePresets,
        label = { stringResource(it.labelRes) },
        onSelected = { preset, complete ->
            val device = context.bluetoothDevice(address)
            if (device == null) {
                complete(false)
            } else {
                HuaweiEqualizerController.setBuiltInPreset(context, device, route, preset.id) { success ->
                    if (success) selectedId = preset.id
                    complete(success)
                }
            }
        },
    )
}

@SuppressLint("MissingPermission")
private fun Context.bluetoothDevice(address: String) =
    takeIf { BluetoothAdapter.checkBluetoothAddress(address) }
        ?.getSystemService(BluetoothManager::class.java)
        ?.adapter
        ?.getRemoteDevice(address)

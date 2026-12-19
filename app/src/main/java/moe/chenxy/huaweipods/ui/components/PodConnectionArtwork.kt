package moe.chenxy.huaweipods.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import moe.chenxy.huaweipods.config.ConfigManager
import moe.chenxy.huaweipods.config.PodImagePrefs
import moe.chenxy.huaweipods.pods.HuaweiDeviceInfoRoutePolicy
import moe.chenxy.huaweipods.pods.HuaweiDeviceRoute
import moe.chenxy.huaweipods.smartaudio.OfficialPodAnimationCache
import moe.chenxy.huaweipods.smartaudio.PodAnimationPlaylist
import moe.chenxy.huaweipods.smartaudio.SmartAudioImageCache
import moe.chenxy.huaweipods.smartaudio.SmartAudioResourceIdentityPolicy
import moe.chenxy.huaweipods.utils.PodImageLoader

@Composable
internal fun PodConnectionArtwork(
    address: String,
    route: HuaweiDeviceRoute,
    dark: Boolean,
    playing: Boolean,
    revision: Int,
) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences(ConfigManager.PREFS_NAME, Context.MODE_PRIVATE) }
    var bitmap by remember(address, route) { mutableStateOf<Bitmap?>(null) }
    var playlist by remember(address, route, dark) { mutableStateOf<PodAnimationPlaylist?>(null) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var resumed by remember(lifecycle) { mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) }

    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, _ ->
            resumed = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(address, route, dark, revision) {
        val assets = withContext(Dispatchers.IO) {
            val fallback = runCatching { PodImageLoader.loadBoxBitmap(context, prefs, address, route) }.getOrNull()
            val preference = PodImagePrefs.find(prefs, address)
            val latest = PodImagePrefs.latestCloudIdentities(prefs).firstOrNull {
                it.address.equals(address, ignoreCase = true)
            }
            val identity = SmartAudioResourceIdentityPolicy.normalize(
                address, latest?.modelId ?: preference?.cloudModelId,
                latest?.subModelId ?: preference?.cloudSubModelId,
            )?.takeIf {
                if (route == HuaweiDeviceRoute.HUAWEI_FREEBUDS3) it.modelId == "000027"
                else HuaweiDeviceInfoRoutePolicy.routeForModelId(it.modelId) == route
            }
            // 用户选择了自定义主图时继续尊重该选择。
            val animation = if (identity != null && preference?.boxImagePath.isNullOrBlank()) {
                runCatching { SmartAudioImageCache.request(context, identity) }
                    .onFailure { Log.w("HuaweiPods-animation", "Animation download scheduling failed", it) }
                OfficialPodAnimationCache.load(context, identity, dark).also {
                    Log.i("HuaweiPods-animation", "Artwork model=${identity.modelId}/${identity.subModelId} " +
                        "cached=${OfficialPodAnimationCache.isReady(context, identity)} playing=${it != null} dark=$dark")
                }
            } else {
                Log.i("HuaweiPods-animation", "Static artwork route=$route identity=${identity != null} " +
                    "custom=${!preference?.boxImagePath.isNullOrBlank()}")
                null
            }
            fallback to animation
        }
        bitmap = assets.first
        playlist = assets.second
    }

    Box(Modifier.widthIn(max = 240.dp).fillMaxWidth().height(200.dp).clipToBounds(), contentAlignment = Alignment.Center) {
        key(playlist) {
            var ready by remember { mutableStateOf(false) }
            var failed by remember { mutableStateOf(false) }
            if (!ready || failed) bitmap?.let {
                Image(it.asImageBitmap(), contentDescription = null, modifier = Modifier.size(180.dp))
            }
            val animation = playlist
            if (animation != null && !failed) {
                AndroidView(
                    factory = {
                        PodAnimationView(it, animation, onReady = { ready = true }, onFailure = { failed = true })
                    },
                    modifier = Modifier.fillMaxSize(),
                    update = { it.setPlaying(playing && resumed) },
                    onRelease = { it.release() },
                )
            }
        }
    }
}

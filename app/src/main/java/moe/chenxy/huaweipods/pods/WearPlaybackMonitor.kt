package moe.chenxy.huaweipods.pods

import android.bluetooth.BluetoothDevice
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log

internal class WearPlaybackMonitor private constructor(
    private val context: Context,
    private val device: BluetoothDevice,
    private val route: HuaweiDeviceRoute,
    private val audio: AudioManager,
    private val sessions: MediaSessionManager,
) : AudioManager.AudioPlaybackCallback(), Runnable {
    private val handler = Handler(Looper.getMainLooper())
    private val media = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build()
    @Volatile private var closed = false
    private var querying = false
    private var nextCheck = 0L
    private var failures = 0
    private var worn: Int? = null
    private var confirmTransition = false
    private var transitionAt = 0L
    private var playingSession: MediaSession.Token? = null
    private var paused: MediaController? = null
    private var pausedAt = 0L

    companion object {
        fun start(context: Context, device: BluetoothDevice, route: HuaweiDeviceRoute): WearPlaybackMonitor? {
            if (route != HuaweiDeviceRoute.HUAWEI_FREECLIP2 &&
                route != HuaweiDeviceRoute.HUAWEI_FREEBUDS_PRO5
            ) return null
            val audio = context.getSystemService(AudioManager::class.java) ?: return null
            val sessions = context.getSystemService(MediaSessionManager::class.java) ?: return null
            return runCatching {
                WearPlaybackMonitor(context, device, route, audio, sessions).also {
                    audio.registerAudioPlaybackCallback(it, it.handler)
                    it.schedule(2_000)
                }
            }.getOrNull()
        }
    }

    fun close() {
        closed = true
        handler.removeCallbacksAndMessages(null)
        runCatching { audio.unregisterAudioPlaybackCallback(this) }
    }

    override fun onPlaybackConfigChanged(configs: List<AudioPlaybackConfiguration>) {
        if (!querying && !handler.hasCallbacks(this)) schedule(500)
    }

    private fun schedule(delay: Long) {
        if (!closed) handler.postDelayed(this, delay)
    }

    private fun reset() {
        worn = null
        playingSession = null
        confirmTransition = false
        paused = null
        nextCheck = 0L
    }

    private fun activeOutput(): Boolean = audio.mode == AudioManager.MODE_NORMAL &&
        audio.getAudioDevicesForAttributes(media).singleOrNull()?.let {
            it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP && device.address.equals(it.address, true)
        } == true

    override fun run() {
        if (closed || querying) return
        runCatching {
            val now = SystemClock.elapsedRealtime()
            val playing = audio.isMusicActive
            if (now - pausedAt > 30_000 || (now - pausedAt > 2_000 && playing)) paused = null
            if ((!playing && paused == null) || !activeOutput()) {
                reset()
                return
            }
            val checkSwitch = now >= nextCheck
            val packet = if (checkSwitch) HuaweiWearDetectionController.stateQueryPacket(route) ?: return
                else HuaweiWearDetectionController.wornQuery()
            querying = true
            HuaweiL2capAncController.requestRawPacketOnce(
                context, device, route, packet, if (checkSwitch) "wear-enabled" else "worn-count",
                responseWindowMs = 450, keepSocket = true, freshReply = true,
                shouldWrite = { !closed && SystemClock.elapsedRealtime() - now < 4_000 },
                responseComplete = { parse(it, checkSwitch) != null },
                onComplete = { if (!it) accept(null, checkSwitch) },
            ) { accept(parse(it, checkSwitch), checkSwitch) }
        }.onFailure { stopOnError(it) }
    }

    private fun parse(bytes: ByteArray, checkSwitch: Boolean): Int? =
        if (checkSwitch) verifiedHeadsetFields(bytes, 0x11)?.get(1)?.singleOrNull()?.toInt()?.takeIf { it in 0..1 }
        else HuaweiWearDetectionController.wornCount(bytes)

    private fun accept(value: Int?, checkSwitch: Boolean) {
        if (closed) return
        querying = false
        runCatching {
            if (value == null) {
                if (confirmTransition) reset()
                if (++failures >= 3) {
                    reset()
                    failures = 0
                    Log.i("HuaweiPods-Wear", "No verified wear response for $route; suspending poll")
                    schedule(60_000)
                    return
                }
                schedule(3_000)
            } else if (checkSwitch) {
                if (value == 0) {
                    reset()
                    schedule(30_000)
                } else {
                    nextCheck = SystemClock.elapsedRealtime() + 15_000
                    val transition = confirmTransition
                    confirmTransition = false
                    if (transition) {
                        if (SystemClock.elapsedRealtime() - transitionAt > 2_000) reset()
                        else worn?.let(::onTransition)
                    }
                    schedule(if (transition) 1_500 else 0)
                }
            } else {
                failures = 0
                val previous = worn
                worn = value
                // 其他应用也能改佩戴开关。动作前重新读取一次，禁止用旧开关恢复播放。
                confirmTransition = previous != null && (previous == 0) != (value == 0)
                if (confirmTransition) {
                    transitionAt = SystemClock.elapsedRealtime()
                    nextCheck = 0L
                    if (value == 0) playingSession = sessions.getActiveSessions(null)
                        .singleOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }?.sessionToken
                }
                schedule(if (confirmTransition) 0 else 1_500)
            }
        }.onFailure { stopOnError(it) }
    }

    private fun onTransition(count: Int) {
        val pending = paused
        paused = null
        if (!activeOutput()) return reset()
        val players = sessions.getActiveSessions(null)
        val now = SystemClock.elapsedRealtime()
        if (count == 0) {
            val expected = playingSession ?: return
            playingSession = null
            val player = players.singleOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING } ?: return
            if (player.sessionToken != expected) return
            if (player.playbackInfo.playbackType != MediaController.PlaybackInfo.PLAYBACK_TYPE_LOCAL ||
                !audio.isMusicActive) return
            player.transportControls.pause()
            paused = player
            pausedAt = now
        } else if (pending != null && now - pausedAt <= 30_000 && !audio.isMusicActive &&
            players.firstOrNull()?.sessionToken == pending.sessionToken &&
            pending.playbackInfo.playbackType == MediaController.PlaybackInfo.PLAYBACK_TYPE_LOCAL
        ) {
            val state = pending.playbackState ?: return
            if (state.state == PlaybackState.STATE_PAUSED &&
                state.lastPositionUpdateTime - pausedAt in 0L..2_000L
            ) pending.transportControls.play()
        }
    }

    private fun stopOnError(error: Throwable) {
        Log.w("HuaweiPods-Wear", "Playback monitoring unavailable for $route", error)
        close()
    }
}

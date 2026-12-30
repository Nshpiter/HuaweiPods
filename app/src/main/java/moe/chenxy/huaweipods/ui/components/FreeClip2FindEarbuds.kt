package moe.chenxy.huaweipods.ui.components

import android.bluetooth.BluetoothDevice
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.findViewTreeLifecycleOwner
import moe.chenxy.huaweipods.R
import moe.chenxy.huaweipods.pods.FreeClip2Earbud
import moe.chenxy.huaweipods.pods.FreeClip2FindState
import moe.chenxy.huaweipods.pods.HuaweiFreeClip2Controller
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.preference.ArrowPreference

internal enum class FreeClip2FindPhase { IDLE, CHECKING, STARTING, RINGING, STOPPING, STOP_FAILED }

internal enum class FreeClip2FindError(val messageRes: Int) {
    NO_RESPONSE(R.string.freeclip2_find_no_response),
    UNSUPPORTED(R.string.freeclip2_find_unsupported),
    WEAR_UNKNOWN(R.string.freeclip2_find_wear_unknown),
    WORN(R.string.freeclip2_find_worn),
    START_UNCONFIRMED(R.string.freeclip2_find_start_unconfirmed),
    STOP_UNCONFIRMED(R.string.freeclip2_find_stop_unconfirmed),
}

internal interface FreeClip2FindTransport {
    /** [ringing] 为 true 时保留连接，避免响铃期间反复建链。 */
    fun read(ringing: Boolean, onState: (FreeClip2FindState?) -> Unit)
    fun start(earbud: FreeClip2Earbud, onConfirmed: (Boolean) -> Unit)
    fun stop(earbud: FreeClip2Earbud, onConfirmed: (Boolean) -> Unit)
}

/**
 * 一次只让一只耳机响铃。铃声很大，因此未确认目标耳机已摘下时绝不发送开始指令，
 * 并在重新佩戴、超时或离开页面时停止。所有方法与回调都在主线程执行。
 */
internal class FreeClip2FindSession(
    private val transport: FreeClip2FindTransport,
    private val schedule: (delayMs: Long, action: () -> Unit) -> Unit,
    private val onError: (FreeClip2FindError) -> Unit,
) {
    var earbud by mutableStateOf<FreeClip2Earbud?>(null)
        private set
    var phase by mutableStateOf(FreeClip2FindPhase.IDLE)
        private set

    /** 每次开始或停止都会更换，使旧的回读、轮询和超时失效。 */
    private var ticket = 0

    fun start(target: FreeClip2Earbud) {
        if (phase != FreeClip2FindPhase.IDLE) return
        val current = ++ticket
        earbud = target
        phase = FreeClip2FindPhase.CHECKING
        transport.read(ringing = false) checked@{ state ->
            if (current != ticket) return@checked
            val error = startError(state, target)
            if (error != null) {
                reset()
                onError(error)
                return@checked
            }
            phase = FreeClip2FindPhase.STARTING
            transport.start(target) started@{ confirmed ->
                if (current != ticket) return@started
                if (!confirmed) {
                    // 指令可能已生效、只是回复丢失，因此仍要停止。
                    onError(FreeClip2FindError.START_UNCONFIRMED)
                    stop()
                    return@started
                }
                phase = FreeClip2FindPhase.RINGING
                schedule(RING_LIMIT_MS) { if (current == ticket) stop() }
                poll(current, target)
            }
        }
    }

    fun stop() {
        val target = earbud ?: return
        when (phase) {
            FreeClip2FindPhase.IDLE, FreeClip2FindPhase.STOPPING -> return
            FreeClip2FindPhase.CHECKING -> {
                // 开始指令尚未发送，作废回读即可。
                ticket++
                reset()
                return
            }
            else -> Unit
        }
        val current = ++ticket
        phase = FreeClip2FindPhase.STOPPING
        transport.stop(target) stopped@{ confirmed ->
            if (current != ticket) return@stopped
            if (confirmed) {
                reset()
            } else {
                phase = FreeClip2FindPhase.STOP_FAILED
                onError(FreeClip2FindError.STOP_UNCONFIRMED)
            }
        }
    }

    private fun poll(current: Int, target: FreeClip2Earbud) {
        schedule(POLL_INTERVAL_MS) due@{
            if (current != ticket) return@due
            transport.read(ringing = true) polled@{ state ->
                if (current != ticket) return@polled
                when {
                    state?.worn?.get(target) == true -> {
                        onError(FreeClip2FindError.WORN)
                        stop()
                    }
                    // 耳机已自行停止；再发一次停止指令，顺便释放连接。
                    state?.ringing?.get(target) == false -> stop()
                    else -> poll(current, target)
                }
            }
        }
    }

    private fun reset() {
        earbud = null
        phase = FreeClip2FindPhase.IDLE
    }

    private fun startError(state: FreeClip2FindState?, target: FreeClip2Earbud): FreeClip2FindError? = when {
        state == null -> FreeClip2FindError.NO_RESPONSE
        state.ringing[target] == null -> FreeClip2FindError.UNSUPPORTED
        state.worn[target] == null -> FreeClip2FindError.WEAR_UNKNOWN
        state.worn[target] == true -> FreeClip2FindError.WORN
        else -> null
    }

    companion object {
        const val RING_LIMIT_MS = 60_000L
        const val POLL_INTERVAL_MS = 3_000L
    }
}

@Composable
internal fun FreeClip2FindEarbudsSection(address: String) {
    val context = LocalContext.current
    val view = LocalView.current
    val lifecycleOwner = view.findViewTreeLifecycleOwner()
    val device = remember(context, address) { context.freeClip2Device(address) } ?: return
    val session = remember(device) { createFindSession(context.applicationContext ?: context, device) }
    var confirming by remember(device) { mutableStateOf<FreeClip2Earbud?>(null) }
    var showConfirm by remember(device) { mutableStateOf(false) }

    DisposableEffect(session, lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) session.stop()
        }
        lifecycleOwner?.lifecycle?.addObserver(observer)
        onDispose {
            lifecycleOwner?.lifecycle?.removeObserver(observer)
            session.stop()
        }
    }
    // 熄屏会触发 ON_PAUSE 并停止响铃，寻找期间保持亮屏。
    val ringing = session.phase == FreeClip2FindPhase.RINGING
    DisposableEffect(view, ringing) {
        if (ringing) view.keepScreenOn = true
        onDispose { if (ringing) view.keepScreenOn = false }
    }

    FreeClip2Section(R.string.freeclip2_find_earbuds) {
        FreeClip2Earbud.entries.forEach { earbud ->
            val phase = if (session.earbud == earbud) session.phase else FreeClip2FindPhase.IDLE
            val stoppable = phase == FreeClip2FindPhase.RINGING || phase == FreeClip2FindPhase.STOP_FAILED
            ArrowPreference(
                title = stringResource(earbud.titleRes()),
                summary = stringResource(phase.summaryRes()),
                enabled = stoppable || session.phase == FreeClip2FindPhase.IDLE,
                onClick = {
                    if (stoppable) {
                        session.stop()
                    } else {
                        confirming = earbud
                        showConfirm = true
                    }
                },
            )
        }
    }
    OverlayDialog(
        title = confirming?.let { stringResource(it.titleRes()) }.orEmpty(),
        summary = stringResource(R.string.freeclip2_find_confirm),
        show = showConfirm,
        onDismissRequest = { showConfirm = false },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TextButton(
                text = stringResource(R.string.cancel),
                onClick = { showConfirm = false },
                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
            )
            TextButton(
                text = stringResource(R.string.freeclip2_find_ring),
                onClick = {
                    showConfirm = false
                    confirming?.let(session::start)
                },
                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                colors = ButtonDefaults.textButtonColorsPrimary(),
            )
        }
    }
}

private fun createFindSession(context: Context, device: BluetoothDevice): FreeClip2FindSession {
    val handler = Handler(Looper.getMainLooper())
    return FreeClip2FindSession(
        transport = object : FreeClip2FindTransport {
            override fun read(ringing: Boolean, onState: (FreeClip2FindState?) -> Unit) =
                HuaweiFreeClip2Controller.requestFindState(context, device, keepSocket = ringing, onState)

            override fun start(earbud: FreeClip2Earbud, onConfirmed: (Boolean) -> Unit) =
                HuaweiFreeClip2Controller.startRinging(context, device, earbud, onConfirmed)

            override fun stop(earbud: FreeClip2Earbud, onConfirmed: (Boolean) -> Unit) =
                HuaweiFreeClip2Controller.stopRinging(context, device, earbud, onConfirmed)
        },
        schedule = { delayMs, action -> handler.postDelayed(action, delayMs) },
        onError = { Toast.makeText(context, it.messageRes, Toast.LENGTH_LONG).show() },
    )
}

private fun FreeClip2Earbud.titleRes(): Int = when (this) {
    FreeClip2Earbud.LEFT -> R.string.freeclip2_find_left
    FreeClip2Earbud.RIGHT -> R.string.freeclip2_find_right
}

private fun FreeClip2FindPhase.summaryRes(): Int = when (this) {
    FreeClip2FindPhase.IDLE -> R.string.freeclip2_find_idle
    FreeClip2FindPhase.CHECKING, FreeClip2FindPhase.STARTING -> R.string.freeclip2_find_checking
    FreeClip2FindPhase.RINGING -> R.string.freeclip2_find_ringing
    FreeClip2FindPhase.STOPPING -> R.string.freeclip2_find_stopping
    FreeClip2FindPhase.STOP_FAILED -> R.string.freeclip2_find_stop_retry
}

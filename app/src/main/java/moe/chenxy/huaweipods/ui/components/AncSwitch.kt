package moe.chenxy.huaweipods.ui.components

import androidx.compose.foundation.Canvas as ComposeCanvas
import androidx.compose.foundation.background
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.semantics.Role
import moe.chenxy.huaweipods.pods.transparencySubModes
import top.yukonga.miuix.kmp.basic.TabRow
import top.yukonga.miuix.kmp.basic.TabRowDefaults
import top.yukonga.miuix.kmp.preference.SwitchPreference
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import moe.chenxy.huaweipods.R
import moe.chenxy.huaweipods.pods.HuaweiAncLevel
import moe.chenxy.huaweipods.pods.HuaweiDeviceRoute
import moe.chenxy.huaweipods.pods.NoiseControlMode
import moe.chenxy.huaweipods.pods.ancLevelOptions
import moe.chenxy.huaweipods.pods.isNoiseCancellation
import moe.chenxy.huaweipods.pods.supportsAncDirectionDial
import moe.chenxy.huaweipods.pods.supportsDiscreteAncLevels
import moe.chenxy.huaweipods.pods.supportsTransparency
import moe.chenxy.huaweipods.pods.defaultTransparencySubMode
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
fun AncSwitch(
    ancStatus: NoiseControlMode,
    onAncModeChange: (NoiseControlMode) -> Unit,
    deviceRoute: HuaweiDeviceRoute = HuaweiDeviceRoute.HUAWEI_FREEBUDS3,
    compact: Boolean = false,
    huaweiAncLevel: Int = 0,
    onHuaweiAncLevelChange: ((Int) -> Unit)? = null,
) {
    val verticalPadding = when {
        !deviceRoute.supportsTransparency -> 0.dp
        compact -> 8.dp
        else -> 16.dp
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = verticalPadding)
    ) {
        if (deviceRoute.supportsTransparency) {
            HuaweiNoiseControlSelector(
                selectedMode = ancStatus,
                onModeChange = onAncModeChange,
                compact = compact,
            )
        } else {
            HuaweiAncSimpleHeader(
                enabled = ancStatus.isNoiseCancellation(),
                onToggle = {
                    onAncModeChange(
                        if (ancStatus.isNoiseCancellation()) {
                            NoiseControlMode.OFF
                        } else {
                            NoiseControlMode.NOISE_CANCELLATION
                        },
                    )
                },
                compact = compact,
            )
        }

        if (
            ancStatus.isNoiseCancellation() &&
            onHuaweiAncLevelChange != null &&
            deviceRoute.supportsDiscreteAncLevels
        ) {
            HuaweiAncSubModeSelector(
                title = stringResource(R.string.anc_level_title),
                values = deviceRoute.ancLevelOptions.map { option ->
                    val label = when (option.level) {
                        HuaweiAncLevel.ADAPTIVE -> stringResource(
                            if (deviceRoute == HuaweiDeviceRoute.HUAWEI_FREEBUDS_PRO5) {
                                R.string.freebuds_pro5_anc_level_adaptive
                            } else {
                                R.string.anc_level_adaptive
                            },
                        )
                        HuaweiAncLevel.LIGHT -> stringResource(R.string.anc_level_light)
                        HuaweiAncLevel.BALANCED -> stringResource(R.string.anc_level_balanced)
                        HuaweiAncLevel.DEEP -> stringResource(R.string.anc_level_deep)
                    }
                    option.protocolValue to label
                },
                selectedValue = huaweiAncLevel,
                onValueChange = onHuaweiAncLevelChange,
                compact = compact,
                modifier = Modifier.padding(top = if (compact) 8.dp else 14.dp),
            )
        } else if (
            ancStatus == NoiseControlMode.TRANSPARENCY &&
            deviceRoute.transparencySubModes.size > 1 &&
            onHuaweiAncLevelChange != null &&
            deviceRoute.supportsTransparency
        ) {
            val standardValue = deviceRoute.defaultTransparencySubMode ?: 0xFF
            val standard = standardValue to stringResource(R.string.transparency_standard)
            val voice = 0x01 to stringResource(R.string.transparency_voice)
            val values = if (0x04 in deviceRoute.transparencySubModes) {
                listOf(
                    standard,
                    voice,
                    0x04 to stringResource(R.string.transparency_adaptive),
                )
            } else {
                listOf(standard, voice)
            }
            HuaweiAncSubModeSelector(
                title = stringResource(R.string.transparency_level_title),
                values = values,
                selectedValue = huaweiAncLevel,
                onValueChange = onHuaweiAncLevelChange,
                compact = compact,
                modifier = Modifier.padding(top = if (compact) 8.dp else 14.dp),
            )
        } else if (
            ancStatus.isNoiseCancellation() &&
            onHuaweiAncLevelChange != null &&
            deviceRoute.supportsAncDirectionDial
        ) {
            HuaweiAncLevelDial(
                level = huaweiAncLevel.coerceIn(0, 8),
                onLevelChange = onHuaweiAncLevelChange,
                compact = compact,
                modifier = Modifier.padding(top = if (compact) 8.dp else 14.dp)
            )
        }
    }
}

@Composable
private fun HuaweiNoiseControlSelector(
    selectedMode: NoiseControlMode,
    onModeChange: (NoiseControlMode) -> Unit,
    compact: Boolean,
) {
    HuaweiAncSubModeSelector(
        title = stringResource(R.string.noise_control_title),
        values = listOf(
            NoiseControlMode.TRANSPARENCY to stringResource(R.string.transparency_mode),
            NoiseControlMode.NOISE_CANCELLATION to stringResource(R.string.noise_cancellation_title),
            NoiseControlMode.OFF to stringResource(R.string.off),
        ),
        selectedValue = selectedMode,
        onValueChange = onModeChange,
        compact = compact,
    )
}

@Composable
private fun <T> HuaweiAncSubModeSelector(
    title: String,
    values: List<Pair<T, String>>,
    selectedValue: T,
    onValueChange: (T) -> Unit,
    compact: Boolean,
    modifier: Modifier = Modifier,
) {
    val inset = if (compact) 12.dp else 16.dp
    val selected = values.indexOfFirst { it.first == selectedValue }
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = inset),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = title,
            style = if (compact) MiuixTheme.textStyles.body1 else MiuixTheme.textStyles.headline1,
            color = MiuixTheme.colorScheme.onSurface,
        )
        val measurer = rememberTextMeasurer()
        val density = LocalDensity.current
        val textStyle = MiuixTheme.textStyles.body1.copy(fontWeight = FontWeight.Medium)
        val selectedBackground = MiuixTheme.colorScheme.primary.copy(alpha = 0.15f)
            .compositeOver(MiuixTheme.colorScheme.surface)
        val minWidth = with(density) {
            values.maxOf { measurer.measure(it.second, textStyle).size.width }.toDp() + 44.dp
        }
        // 未回读前不预选首项。长文案或大字体改用等高换行选项。
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            if (selected >= 0 && maxWidth / values.size >= minWidth && density.fontScale <= 1.2f) {
                TabRow(
                    tabs = values.map { it.second },
                    selectedTabIndex = selected,
                    onTabSelected = { onValueChange(values[it].first) },
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)),
                    colors = TabRowDefaults.tabRowColors(
                        backgroundColor = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.06f),
                        selectedBackgroundColor = selectedBackground,
                        selectedContentColor = MiuixTheme.colorScheme.primary,
                        contentColor = MiuixTheme.colorScheme.onSurface,
                    ),
                    height = if (compact) 40.dp else 44.dp,
                )
            } else {
                val columns = when {
                    maxWidth / values.size >= minWidth -> values.size
                    values.size == 4 && maxWidth / 2 >= minWidth -> 2
                    else -> 1
                }
                Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    values.chunked(columns).forEach { row ->
                        Row(
                            modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            row.forEach { (value, label) ->
                                val chosen = selectedValue == value
                                Box(
                                    modifier = Modifier.weight(1f).fillMaxHeight()
                                        .heightIn(min = if (compact) 40.dp else 44.dp)
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(
                                            if (chosen) selectedBackground
                                            else MiuixTheme.colorScheme.onSurface.copy(alpha = 0.06f),
                                        )
                                        .selectable(chosen, role = Role.RadioButton) { onValueChange(value) }
                                        .padding(horizontal = 8.dp, vertical = 8.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = label,
                                        style = textStyle,
                                        textAlign = TextAlign.Center,
                                        color = if (chosen) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurface,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HuaweiAncSimpleHeader(enabled: Boolean, onToggle: () -> Unit, compact: Boolean) {
    SwitchPreference(
        title = stringResource(R.string.noise_cancellation_title),
        checked = enabled,
        insideMargin = PaddingValues(
            horizontal = if (compact) 12.dp else 16.dp,
            vertical = if (compact) 8.dp else 16.dp,
        ),
        onCheckedChange = { onToggle() },
    )
}

@Composable
private fun HuaweiAncLevelDial(
    level: Int,
    onLevelChange: (Int) -> Unit,
    compact: Boolean,
    modifier: Modifier = Modifier
) {
    val primary = MiuixTheme.colorScheme.primary
    val tickColor = MiuixTheme.colorScheme.onBackground.copy(alpha = 0.28f)
    val diskColor = MiuixTheme.colorScheme.onBackground.copy(alpha = 0.035f)
    val ringColor = MiuixTheme.colorScheme.onBackground.copy(alpha = 0.10f)
    val dialSize = if (compact) 116.dp else 188.dp
    var displayedLevel by remember { mutableIntStateOf(level.coerceIn(0, HUAWEI_ANC_LEVEL_LAST)) }
    var sentLevel by remember { mutableIntStateOf(level.coerceIn(0, HUAWEI_ANC_LEVEL_LAST)) }

    LaunchedEffect(level) {
        val safeLevel = level.coerceIn(0, HUAWEI_ANC_LEVEL_LAST)
        displayedLevel = safeLevel
        sentLevel = safeLevel
    }

    fun updateLevel(nextLevel: Int) {
        val safeLevel = nextLevel.coerceIn(0, HUAWEI_ANC_LEVEL_LAST)
        displayedLevel = safeLevel
        if (safeLevel != sentLevel) {
            sentLevel = safeLevel
            onLevelChange(safeLevel)
        }
    }

    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center
    ) {
        ComposeCanvas(
            modifier = Modifier
                .size(dialSize)
                .pointerInput(onLevelChange) {
                    detectTapGestures { position ->
                        updateLevel(position.toHuaweiAncLevel(size.width.toFloat(), size.height.toFloat()))
                    }
                }
                .pointerInput(onLevelChange) {
                    detectDragGestures(
                        onDragStart = { position ->
                            updateLevel(position.toHuaweiAncLevel(size.width.toFloat(), size.height.toFloat()))
                        },
                        onDrag = { change, _ ->
                            updateLevel(change.position.toHuaweiAncLevel(size.width.toFloat(), size.height.toFloat()))
                        }
                    )
                }
        ) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val radius = min(size.width, size.height) * 0.34f
            val outerTickRadius = radius + 19.dp.toPx()
            val innerTickRadius = radius + 8.dp.toPx()
            val selectedTick = displayedLevel.toDialTick()

            drawCircle(
                color = diskColor,
                radius = radius * 1.08f,
                center = center
            )
            drawCircle(
                color = ringColor,
                radius = radius,
                center = center,
                style = Stroke(width = 1.5.dp.toPx())
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.18f),
                radius = radius * 0.72f,
                center = center,
                style = Stroke(width = 1.dp.toPx())
            )

            repeat(HUAWEI_ANC_DIAL_TICKS) { tick ->
                val major = tick % HUAWEI_ANC_TICKS_PER_LEVEL == 0
                val highlighted = circularDistance(tick, selectedTick, HUAWEI_ANC_DIAL_TICKS) <= 2
                val angle = Math.toRadians(tick * HUAWEI_ANC_DIAL_TICK_DEGREES.toDouble())
                val start = center.pointOnCircle(if (major) innerTickRadius - 3.dp.toPx() else innerTickRadius, angle)
                val end = center.pointOnCircle(outerTickRadius, angle)
                drawLine(
                    color = if (highlighted) primary else tickColor,
                    start = start,
                    end = end,
                    strokeWidth = if (highlighted) 2.dp.toPx() else 1.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }

            val knobAngle = Math.toRadians(displayedLevel.toDialDegrees().toDouble())
            val knobCenter = center.pointOnCircle(radius * 0.86f, knobAngle)
            val knobRadius = if (compact) 9.dp.toPx() else 15.dp.toPx()
            drawCircle(
                color = primary.copy(alpha = 0.16f),
                radius = knobRadius * 1.35f,
                center = knobCenter
            )
            drawCircle(
                color = primary,
                radius = knobRadius,
                center = knobCenter
            )
        }
    }
}
private const val HUAWEI_ANC_LEVEL_LAST = 8
private const val HUAWEI_ANC_DIAL_TICKS = 72
private const val HUAWEI_ANC_TICKS_PER_LEVEL = 8
private const val HUAWEI_ANC_DIAL_TICK_DEGREES = 5f
private const val HUAWEI_ANC_DIAL_START_DEGREES = 70f

private fun Int.toDialDegrees(): Float = HUAWEI_ANC_DIAL_START_DEGREES + (this * 360f / (HUAWEI_ANC_LEVEL_LAST + 1))

private fun Int.toDialTick(): Int = ((toDialDegrees() / HUAWEI_ANC_DIAL_TICK_DEGREES).roundToInt()) % HUAWEI_ANC_DIAL_TICKS

private fun Offset.toHuaweiAncLevel(width: Float, height: Float): Int {
    val dx = x - width / 2f
    val dy = y - height / 2f
    val degrees = ((atan2(dy, dx) * 180f / PI.toFloat()) + 360f) % 360f
    val normalized = (degrees - HUAWEI_ANC_DIAL_START_DEGREES + 360f) % 360f
    return ((normalized / (360f / (HUAWEI_ANC_LEVEL_LAST + 1))).roundToInt()) % (HUAWEI_ANC_LEVEL_LAST + 1)
}
private fun Offset.pointOnCircle(radius: Float, radians: Double): Offset {
    return Offset(
        x = x + cos(radians).toFloat() * radius,
        y = y + sin(radians).toFloat() * radius
    )
}

private fun circularDistance(a: Int, b: Int, modulo: Int): Int {
    val distance = abs(a - b)
    return min(distance, modulo - distance)
}

package moe.chenxy.huaweipods.hook

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.ScrollView
import android.widget.TextView
import moe.chenxy.huaweipods.R
import moe.chenxy.huaweipods.pods.FreeClip2SoundEffect
import moe.chenxy.huaweipods.pods.FreeClip2SpatialAudioMode
import moe.chenxy.huaweipods.pods.FreeClip2SpatialScene
import moe.chenxy.huaweipods.pods.HuaweiEqualizerPreset
import kotlin.math.roundToInt

/** FreeClip 2 在系统宿主页面中使用的紧凑音频控制区。 */
internal class HuaweiFreeClip2AudioControlsView(
    context: Context,
    private val onSpatialModeSelected: (FreeClip2SpatialAudioMode) -> Unit,
    private val onSpatialSceneSelected: (FreeClip2SpatialScene) -> Unit,
    private val onSoundEffectSelected: (FreeClip2SoundEffect) -> Unit,
    private val onBuiltInSoundEffectSelected: (Int) -> Unit = {},
    private val onCustomSoundEffectSelected: ((HuaweiEqualizerPreset) -> Unit)? = null,
) : LinearLayout(context) {
    /** 仅复制文字外观，不复制宿主 View 的尺寸和间距。 */
    internal data class SectionTitleStyle(
        val textSizePx: Float,
        val typeface: Typeface?,
        val textColor: Int,
        val includeFontPadding: Boolean,
        val letterSpacing: Float,
        val textScaleX: Float,
        val paintFlags: Int,
        val lineSpacingExtra: Float,
        val lineSpacingMultiplier: Float,
    ) {
        fun applyTo(target: TextView) {
            target.setTextSize(TypedValue.COMPLEX_UNIT_PX, textSizePx)
            target.typeface = typeface
            target.setTextColor(textColor)
            target.includeFontPadding = includeFontPadding
            target.letterSpacing = letterSpacing
            target.textScaleX = textScaleX
            target.paintFlags = paintFlags
            target.setLineSpacing(lineSpacingExtra, lineSpacingMultiplier)
        }

        companion object {
            fun capture(source: TextView) = SectionTitleStyle(
                textSizePx = source.textSize,
                typeface = source.typeface,
                textColor = source.currentTextColor,
                includeFontPadding = source.includeFontPadding,
                letterSpacing = source.letterSpacing,
                textScaleX = source.textScaleX,
                paintFlags = source.paintFlags,
                lineSpacingExtra = source.lineSpacingExtra,
                lineSpacingMultiplier = source.lineSpacingMultiplier,
            )
        }
    }

    data class Labels(
        val spatialAudio: String,
        val spatialModeOff: String,
        val spatialModeFixed: String,
        val spatialModeHeadTracking: String,
        val spatialScene: String,
        val spatialSceneDefault: String,
        val spatialSceneTheater: String,
        val spatialSceneCinema: String,
        val spatialSceneConcert: String,
        val soundEffect: String,
        val soundEffectDefault: String,
        val soundEffectSport: String,
        val soundEffectTreble: String,
        val soundEffectClearVoice: String,
        val soundEffectCustom: String,
        val soundEffectCustomEmpty: String,
    )

    data class BuiltInSoundEffectOption(
        val id: Int,
        val label: String,
    )

    init {
        orientation = VERTICAL
    }

    private var sectionTitleStyle: SectionTitleStyle? = null
    private var hostAccentColor: Int? = null
    private var nextSection = 0
    private var presetMenu: PopupWindow? = null

    // 宿主高频刷新音量和电量时复用同一组控件，保留滚动位置和弹出菜单的锚点。
    private inner class Section(context: Context) : LinearLayout(context) {
        val heading = TextView(context).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(context.dp(4), context.dp(8), context.dp(4), context.dp(4))
        }
        val header = LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(heading, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        }
        var select: (Int) -> Unit = {}
        val selector = HuaweiAncSubModeSelectorView(context) { select(it) }

        init {
            orientation = VERTICAL
            addView(header, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
            addView(selector, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        }

        // 仅 6i 的独立音效区使用标题栏菜单，不增加 FreeClip 2 固定槽位的高度。
        val customAction by lazy {
            TextView(context).apply {
                gravity = Gravity.END or Gravity.CENTER_VERTICAL
                isFocusable = true
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                minHeight = context.dp(44)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                setPaddingRelative(context.dp(8), 0, context.dp(6), 0)
                background = selector.segmentBackground(false, false, Color.GRAY)
                val arrowId = resources.getIdentifier("ic_arrow_down_24dp", "drawable", context.packageName)
                val arrow = context.getDrawable(arrowId.takeIf { it != 0 } ?: android.R.drawable.arrow_down_float)?.mutate()
                val size = context.dp(if (arrowId == 0) 10 else 18)
                arrow?.setBounds(0, 0, size, size)
                compoundDrawablePadding = context.dp(if (arrowId == 0) 6 else 2)
                setCompoundDrawablesRelative(null, null, arrow, null)
                header.addView(this, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
            }
        }
    }

    private fun finishSections() {
        if (childCount > nextSection) removeViews(nextSection, childCount - nextSection)
    }

    /**
     * 融合设备中心各版本的字号和字体可能变化，优先继承当前宿主卡片的标题样式。
     * Settings 等没有稳定参考 View 的入口继续使用模块自己的安全默认值。
     */
    internal fun setSectionTitleStyle(style: SectionTitleStyle?) {
        sectionTitleStyle = style
    }

    internal fun setHostAccentColor(color: Int?) {
        hostAccentColor = color
    }

    fun render(
        spatialMode: FreeClip2SpatialAudioMode,
        spatialScene: FreeClip2SpatialScene,
        soundEffect: FreeClip2SoundEffect,
        labels: Labels,
        darkSurface: Boolean,
        showSpatialMode: Boolean = true,
        showSpatialScene: Boolean,
        showSoundEffect: Boolean = true,
        showSoundEffectTitle: Boolean = true,
        compact: Boolean,
        customSoundEffects: List<HuaweiEqualizerPreset> = emptyList(),
        selectedCustomSoundEffectId: Int? = null,
    ) {
        nextSection = 0
        setPadding(
            context.dp(if (compact) 6 else 12),
            context.dp(6),
            context.dp(if (compact) 6 else 12),
            context.dp(10),
        )

        if (showSpatialMode) {
            addSelector(
                title = labels.spatialAudio,
                labels = listOf(
                    labels.spatialModeOff,
                    labels.spatialModeFixed,
                    labels.spatialModeHeadTracking,
                ),
                selectedIndex = FreeClip2SpatialAudioMode.entries.indexOf(spatialMode),
                darkSurface = darkSurface,
                hostGlassStyle = compact,
            ) { index ->
                FreeClip2SpatialAudioMode.entries.getOrNull(index)?.let(onSpatialModeSelected)
            }
        }

        if (showSpatialMode && showSpatialScene && spatialMode != FreeClip2SpatialAudioMode.OFF) {
            addSelector(
                title = labels.spatialScene,
                labels = listOf(
                    labels.spatialSceneDefault,
                    labels.spatialSceneTheater,
                    labels.spatialSceneCinema,
                    labels.spatialSceneConcert,
                ),
                selectedIndex = FreeClip2SpatialScene.entries.indexOf(spatialScene),
                darkSurface = darkSurface,
                hostGlassStyle = compact,
            ) { index ->
                FreeClip2SpatialScene.entries.getOrNull(index)?.let(onSpatialSceneSelected)
            }
        }

        if (showSoundEffect) {
            val visibleSoundEffects = if (onCustomSoundEffectSelected != null) {
                FreeClip2SoundEffect.entries
            } else {
                FreeClip2SoundEffect.selectableEntries
            }
            val soundEffectLabels = buildList {
                add(labels.soundEffectDefault)
                add(labels.soundEffectSport)
                add(labels.soundEffectTreble)
                add(labels.soundEffectClearVoice)
                if (onCustomSoundEffectSelected != null) add(labels.soundEffectCustom)
            }
            addSelector(
                title = if (soundEffect == FreeClip2SoundEffect.CUSTOM) {
                    val selectedName = customSoundEffects
                        .firstOrNull { it.id == selectedCustomSoundEffectId }
                        ?.name
                        ?: labels.soundEffectCustom
                    "${labels.soundEffect} · $selectedName"
                } else {
                    labels.soundEffect
                },
                labels = soundEffectLabels,
                selectedIndex = visibleSoundEffects.indexOf(soundEffect),
                darkSurface = darkSurface,
                showTitle = showSoundEffectTitle,
                hostGlassStyle = compact,
                reselectableIndices = setOf(
                    FreeClip2SoundEffect.entries.indexOf(FreeClip2SoundEffect.CUSTOM),
                ),
                onSelectedWithAnchor = { index, anchor ->
                    when (val effect = visibleSoundEffects.getOrNull(index)) {
                        FreeClip2SoundEffect.CUSTOM -> showCustomSoundEffectMenu(
                            anchor = anchor,
                            presets = customSoundEffects,
                            selectedId = selectedCustomSoundEffectId.takeIf { soundEffect == FreeClip2SoundEffect.CUSTOM },
                            emptyLabel = labels.soundEffectCustomEmpty,
                            darkSurface = darkSurface,
                        )
                        null -> Unit
                        else -> onSoundEffectSelected(effect)
                    }
                },
            ) { index ->
                when (val effect = visibleSoundEffects.getOrNull(index)) {
                    FreeClip2SoundEffect.CUSTOM -> Unit
                    null -> Unit
                    else -> onSoundEffectSelected(effect)
                }
            }
        }
        finishSections()
    }

    fun renderBuiltInSoundEffects(
        selectedId: Int?,
        options: List<BuiltInSoundEffectOption>,
        title: String,
        customTitle: String,
        customPresets: List<HuaweiEqualizerPreset>,
        emptyLabel: String,
        darkSurface: Boolean,
    ) {
        nextSection = 0
        val custom = selectedId in 0x64..0x66
        val selectedName = customPresets.firstOrNull { it.id == selectedId }?.name
        val section = addSelector(
            title = title,
            labels = options.map(BuiltInSoundEffectOption::label),
            selectedIndex = options.indexOfFirst { it.id == selectedId },
            darkSurface = darkSurface,
            hostGlassStyle = true,
        ) { index ->
            options.getOrNull(index)?.id?.let(onBuiltInSoundEffectSelected)
        }
        section.heading.setPaddingRelative(context.dp(6), 0, 0, 0)
        section.customAction.apply {
            val label = selectedName?.takeIf { custom && it.isNotBlank() } ?: customTitle
            if (text != label) text = label
            isSelected = custom
            contentDescription = if (label == customTitle) label else "$customTitle · $label"
            setTextColor(section.selector.optionTextColor(custom, darkSurface, hostAccentColor))
            compoundDrawablesRelative[2]?.setTint(currentTextColor)
            setOnClickListener { anchor ->
                section.showCustomSoundEffectMenu(anchor, customPresets, selectedId, emptyLabel, darkSurface)
            }
        }
        finishSections()
    }

    private fun addSelector(
        title: String,
        labels: List<String>,
        selectedIndex: Int,
        darkSurface: Boolean,
        showTitle: Boolean = true,
        hostGlassStyle: Boolean = false,
        reselectableIndices: Set<Int> = emptySet(),
        onSelectedWithAnchor: (Section.(Int, View) -> Unit)? = null,
        onSelected: (Int) -> Unit,
    ): Section {
        val section = getChildAt(nextSection++) as? Section ?: Section(context).also {
            addView(it, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        }
        section.header.visibility = if (showTitle) VISIBLE else GONE
        section.heading.apply {
            if (text != title) text = title
            val style = sectionTitleStyle
            if (style != null) {
                style.applyTo(this)
            } else {
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, if (hostGlassStyle) 14f else 16f)
                setTextColor(titleColor(darkSurface))
            }
        }
        section.select = onSelected
        section.selector.onSelectedWithAnchor = onSelectedWithAnchor?.let { action ->
            { index, anchor -> action(section, index, anchor) }
        }
        section.selector.render(
            options = labels.mapIndexed { index, label ->
                HuaweiAncSubModeSelectorView.Option(index, label, index in reselectableIndices)
            },
            selectedValue = selectedIndex,
            darkSurface = darkSurface,
            accentColor = hostAccentColor,
        )
        return section
    }

    override fun onDetachedFromWindow() {
        presetMenu?.dismiss()
        super.onDetachedFromWindow()
    }

    private fun Section.showCustomSoundEffectMenu(
        anchor: View,
        presets: List<HuaweiEqualizerPreset>,
        selectedId: Int?,
        emptyLabel: String,
        darkSurface: Boolean,
    ) {
        val callback = onCustomSoundEffectSelected ?: return
        if (!anchor.isAttachedToWindow || !anchor.isShown || presetMenu?.isShowing == true) return
        val accent = selector.optionTextColor(true, darkSurface, hostAccentColor)
        val normal = selector.optionTextColor(false, darkSurface, hostAccentColor)
        val inset = context.dp(6)
        val rows = LinearLayout(context).apply {
            orientation = VERTICAL
            setPadding(inset, inset, inset, inset)
        }
        val scroll = ScrollView(context).apply {
            overScrollMode = OVER_SCROLL_NEVER
            addView(rows, ViewGroup.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        }
        val popup = PopupWindow(scroll, LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, true).apply {
            setBackgroundDrawable(GradientDrawable().apply {
                cornerRadius = context.dp(16).toFloat()
                setColor(if (darkSurface) Color.rgb(46, 46, 49) else Color.WHITE)
            })
            elevation = context.dp(11).toFloat()
            isOutsideTouchable = true
            setIsClippedToScreen(true)
            setOnDismissListener { if (presetMenu === this) presetMenu = null }
        }
        if (presets.isEmpty()) {
            rows.addView(TextView(context).apply {
                text = emptyLabel
                gravity = Gravity.CENTER
                minHeight = context.dp(50)
                setPadding(inset * 2, inset, inset * 2, inset)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                setTextColor(normal)
            })
        }
        presets.sortedBy(HuaweiEqualizerPreset::id).forEach { preset ->
            val selected = preset.id == selectedId
            val row = LinearLayout(context).apply {
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = context.dp(50)
                setPaddingRelative(context.dp(14), context.dp(9), context.dp(14), context.dp(9))
                background = selector.segmentBackground(selected, darkSurface, accent)
                isSelected = selected
                isFocusable = true
                contentDescription = preset.name
                setOnClickListener {
                    popup.dismiss()
                    if (!selected && anchor.isAttachedToWindow) callback(preset)
                }
            }
            row.addView(TextView(context).apply {
                text = preset.name
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                setTextColor(if (selected) accent else normal)
                if (selected) typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            }, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
            row.addView(TextView(context).apply {
                text = "\u2713"
                setTextColor(accent)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
                importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
                visibility = if (selected) VISIBLE else INVISIBLE
            }, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
                marginStart = context.dp(12)
            })
            rows.addView(row, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        }

        // 使用宿主下拉菜单的尺寸范围，靠近屏幕边缘时限制高度，避免撑开详情卡片。
        val maxWidth = minOf(width, context.dp(288))
        val maxHeight = minOf(popup.getMaxAvailableHeight(anchor, inset), context.dp(416))
        if (maxWidth <= 0 || maxHeight <= 0) return
        scroll.minimumWidth = minOf(context.dp(200), maxWidth)
        scroll.measure(
            MeasureSpec.makeMeasureSpec(maxWidth, MeasureSpec.AT_MOST),
            MeasureSpec.makeMeasureSpec(maxHeight, MeasureSpec.AT_MOST),
        )
        popup.width = scroll.measuredWidth
        popup.height = scroll.measuredHeight
        try {
            popup.showAsDropDown(anchor, 0, inset, Gravity.END)
            presetMenu = popup
        } catch (_: WindowManager.BadTokenException) {
            // 融合中心可能在触摸抬起时已收起。
        }
    }

    private fun titleColor(darkSurface: Boolean): Int =
        if (darkSurface) Color.rgb(225, 228, 235) else Color.rgb(46, 52, 64)

    private fun Context.dp(value: Int): Int =
        (value * resources.displayMetrics.density).roundToInt()
}

/** 三个宿主入口共用同一套文案，避免空间音频和音效的名称再次漂移。 */
internal fun huaweiFreeClip2AudioLabels(
    resolve: (resId: Int, fallback: String) -> String,
) = HuaweiFreeClip2AudioControlsView.Labels(
    spatialAudio = resolve(R.string.freeclip2_spatial_audio, "空间音频"),
    spatialModeOff = resolve(R.string.off, "关闭"),
    spatialModeFixed = resolve(R.string.freeclip2_spatial_fixed, "固定"),
    spatialModeHeadTracking = resolve(R.string.freeclip2_spatial_head_tracking, "头部跟踪"),
    spatialScene = resolve(R.string.freeclip2_spatial_scene, "空间模式"),
    spatialSceneDefault = resolve(R.string.freeclip2_spatial_scene_default, "默认空间"),
    spatialSceneTheater = resolve(R.string.freeclip2_spatial_scene_theater, "有声剧场"),
    spatialSceneCinema = resolve(R.string.freeclip2_spatial_scene_cinema, "电影院"),
    spatialSceneConcert = resolve(R.string.freeclip2_spatial_scene_concert, "音乐厅"),
    soundEffect = resolve(R.string.freeclip2_sound_effect, "音效"),
    soundEffectDefault = resolve(R.string.freeclip2_sound_effect_default, "默认"),
    soundEffectSport = resolve(R.string.freeclip2_sound_effect_sport, "运动增效"),
    soundEffectTreble = resolve(R.string.freeclip2_sound_effect_treble, "高音增强"),
    soundEffectClearVoice = resolve(R.string.freeclip2_sound_effect_clear_voice, "清晰人声"),
    soundEffectCustom = resolve(R.string.freeclip2_sound_effect_custom, "自定义"),
    soundEffectCustomEmpty = resolve(
        R.string.freeclip2_sound_effect_custom_empty,
        "暂无已保存的自定义音效",
    ),
)

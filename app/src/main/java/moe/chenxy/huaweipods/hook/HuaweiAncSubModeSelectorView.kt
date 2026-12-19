package moe.chenxy.huaweipods.hook

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.roundToInt

/** 系统设置与融合设备中心共用的紧凑分段选择器。 */
internal class HuaweiAncSubModeSelectorView(
    context: Context,
    private val onSelected: (Int) -> Unit,
) : LinearLayout(context) {
    internal var onSelectedWithAnchor: ((Int, View) -> Unit)? = null

    data class Option(
        val value: Int,
        val label: String,
        val reselectable: Boolean = false,
    )

    private val strip = LinearLayout(context).apply {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        val inset = context.dp(3)
        setPadding(inset, inset, inset, inset)
    }
    private val scroller = HorizontalScrollView(context).apply {
        isFillViewport = true
        clipToOutline = true
        isHorizontalScrollBarEnabled = false
        overScrollMode = OVER_SCROLL_NEVER
        addView(strip, ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT,
        ))
    }
    private var previousOptions: List<Option> = emptyList()
    private var previousSelection: Int? = null
    private var previousAccent: Int? = null
    private var previousDark = false
    private var revealSelection = false

    init {
        orientation = VERTICAL
        setPadding(context.dp(4), context.dp(3), context.dp(4), context.dp(3))
        addView(scroller, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, context.dp(44)))
    }

    fun render(
        options: List<Option>,
        selectedValue: Int,
        darkSurface: Boolean,
        accentColor: Int? = null,
    ) {
        val accent = accentColor ?: resolveAccentColor()
        val structureChanged = previousOptions != options
        val colorsChanged = previousDark != darkSurface || previousAccent != accent
        if (!structureChanged && !colorsChanged && previousSelection == selectedValue) return

        if (structureChanged) {
            strip.removeAllViews()
            options.forEachIndexed { index, option ->
                val params = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT)
                if (index > 0) params.marginStart = context.dp(3)
                strip.addView(optionView(option), params)
            }
            previousOptions = options
        }
        if (colorsChanged) {
            scroller.background = roundedBackground(selectorBackgroundColor(darkSurface), 16)
            previousDark = darkSurface
            previousAccent = accent
        }
        options.forEachIndexed { index, option ->
            val item = strip.getChildAt(index) as TextView
            val selected = option.value == selectedValue
            if (structureChanged || colorsChanged || item.isSelected != selected) {
                item.isSelected = selected
                item.setTextColor(optionTextColor(selected, darkSurface, accent))
                item.background = segmentBackground(selected, darkSurface, accent)
            }
        }
        if (structureChanged || previousSelection != selectedValue) {
            previousSelection = selectedValue
            revealSelection = true
            requestLayout()
        }
    }

    // 按实际字号计算最小宽度。空间足够时等分，长标签或大字体才横滑。
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val count = strip.childCount
        if (count > 0) {
            val available = MeasureSpec.getSize(widthMeasureSpec) - paddingLeft - paddingRight -
                strip.paddingLeft - strip.paddingRight - (count - 1) * context.dp(3)
            val room = if (MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.UNSPECIFIED) 0 else available
            val textWidths = IntArray(count) { index ->
                val label = strip.getChildAt(index) as TextView
                kotlin.math.ceil(label.paint.measureText(label.text.toString())).toInt()
            }
            // 仅在能完整放下一行时收紧留白，避免末项只差几个像素也需要横滑。
            val compact = room > 0 &&
                textWidths.sumOf { maxOf(context.dp(52), it + context.dp(16)) } > room &&
                textWidths.sumOf { maxOf(context.dp(48), it + context.dp(10)) } <= room
            val minimum = context.dp(if (compact) 48 else 52)
            val padding = context.dp(if (compact) 10 else 16)
            val widths = IntArray(count) { index ->
                maxOf(minimum, textWidths[index] + padding)
            }
            val equal = room / count >= widths.max()
            val extra = (room - widths.sum()).coerceAtLeast(0)
            for (index in 0 until count) {
                val item = strip.getChildAt(index) as TextView
                val target = if (equal) room / count else widths[index] + extra / count
                if (item.layoutParams.width != target) {
                    item.layoutParams.width = target
                    item.forceLayout()
                    strip.forceLayout()
                    scroller.forceLayout()
                    revealSelection = true
                }
            }
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        if (!revealSelection || scroller.width <= 0) return
        revealSelection = false
        val selected = (0 until strip.childCount).firstOrNull { strip.getChildAt(it).isSelected }
            ?.let(strip::getChildAt) ?: return
        val leftEdge = strip.left + selected.left - strip.paddingLeft
        val rightEdge = strip.left + selected.right + strip.paddingRight
        when {
            leftEdge < scroller.scrollX -> scroller.scrollTo(leftEdge, 0)
            rightEdge > scroller.scrollX + scroller.width -> scroller.scrollTo(rightEdge - scroller.width, 0)
        }
    }

    private fun optionView(option: Option): TextView = TextView(context).apply {
        text = option.label
        gravity = Gravity.CENTER
        isFocusable = true
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
        includeFontPadding = false
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        setOnClickListener {
            if (!isSelected || option.reselectable) {
                val anchoredCallback = onSelectedWithAnchor
                if (anchoredCallback == null) onSelected(option.value)
                else anchoredCallback(option.value, this)
            }
        }
    }

    internal fun segmentBackground(selected: Boolean, darkSurface: Boolean, accent: Int): RippleDrawable {
        val fill = if (selected) tint(accent, if (darkSurface) 54 else 34) else Color.TRANSPARENT
        return RippleDrawable(
            ColorStateList.valueOf(tint(accent, 40)),
            roundedBackground(fill, 13),
            null,
        )
    }

    private fun tint(color: Int, alpha: Int) =
        Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color))

    private fun selectorBackgroundColor(darkSurface: Boolean): Int =
        if (darkSurface) Color.argb(16, 255, 255, 255) else Color.argb(14, 0, 0, 0)

    private fun roundedBackground(color: Int, radiusDp: Int) = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        setColor(color)
        cornerRadius = context.dp(radiusDp).toFloat()
    }

    private fun resolveAccentColor(): Int {
        val attributes = context.obtainStyledAttributes(intArrayOf(android.R.attr.colorAccent))
        return try {
            attributes.getColor(0, Color.rgb(33, 150, 243))
        } finally {
            attributes.recycle()
        }
    }

    internal fun optionTextColor(selected: Boolean, darkSurface: Boolean, accentColor: Int?): Int {
        if (!selected) return if (darkSurface) Color.rgb(226, 226, 230) else Color.rgb(63, 63, 68)
        val accent = accentColor ?: resolveAccentColor()
        val luminance = Color.luminance(accent)
        return when {
            darkSurface && luminance < 0.35f -> Color.rgb(133, 187, 255)
            !darkSurface && luminance > 0.20f -> Color.rgb(17, 91, 196)
            else -> accent
        }
    }

    private fun Context.dp(value: Int): Int =
        (value * resources.displayMetrics.density).roundToInt()
}

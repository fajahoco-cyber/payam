package ir.fanavaran.payamyar

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

/** ساخت اجزای تکراری ظاهر برنامه با کد. */
class Ui(private val c: Context) {
    val p = Palette.of(c)
    val regular: Typeface = font("Vazirmatn-Regular.ttf", Typeface.DEFAULT)
    val bold: Typeface = font("Vazirmatn-Bold.ttf", Typeface.DEFAULT_BOLD)

    private fun font(name: String, fallback: Typeface): Typeface = try {
        Typeface.createFromAsset(c.assets, "fonts/$name")
    } catch (e: Exception) {
        fallback
    }

    fun dp(v: Int) = (v * c.resources.displayMetrics.density).toInt()

    fun column() = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }

    fun row() = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL }

    fun text(value: String, size: Float = 14f, color: Int = p.ink, strong: Boolean = false) = TextView(c).apply {
        text = value
        textSize = size
        setTextColor(color)
        typeface = if (strong) bold else regular
        textDirection = View.TEXT_DIRECTION_ANY_RTL
        setPadding(0, dp(2), 0, dp(2))
    }

    fun shape(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
    }

    fun card(parent: LinearLayout, title: String? = null): LinearLayout {
        val box = column()
        box.background = shape(p.card, 16).apply { setStroke(dp(1), p.line) }
        box.elevation = dp(2).toFloat()
        box.setPadding(dp(16), dp(12), dp(16), dp(14))
        if (title != null) box.addView(text(title, 15f, p.ink, true))
        parent.addView(box, full(top = 12))
        return box
    }

    fun button(value: String, color: Int, height: Int = 48, action: () -> Unit) = Button(c).apply {
        text = value
        typeface = bold
        isAllCaps = false
        gravity = Gravity.CENTER
        setTextColor(android.graphics.Color.WHITE)
        background = shape(color, 14)
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(height)).apply { topMargin = dp(10) }
        setOnClickListener { action() }
    }

    fun full(top: Int = 0) = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
    ).apply { topMargin = dp(top) }
}

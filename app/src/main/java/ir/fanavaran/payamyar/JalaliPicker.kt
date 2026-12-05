package ir.fanavaran.payamyar

import android.app.AlertDialog
import android.content.Context
import android.view.Gravity
import android.view.View
import android.widget.NumberPicker
import java.util.GregorianCalendar
import java.util.Calendar

/** انتخاب تاریخ شمسی و ساعت. */
fun pickJalali(c: Context, ui: Ui, initial: Long, done: (Long) -> Unit) {
    val date = Jalali.from(initial)
    val time = GregorianCalendar().apply { timeInMillis = initial }
    fun picker(min: Int, max: Int, value: Int) = NumberPicker(c).apply {
        minValue = min
        maxValue = max
        this.value = value
        wrapSelectorWheel = true
        descendantFocusability = NumberPicker.FOCUS_BLOCK_DESCENDANTS
    }
    val thisYear = Jalali.from(System.currentTimeMillis()).year
    val year = picker(thisYear, thisYear + 3, date.year.coerceIn(thisYear, thisYear + 3))
    val month = picker(1, 12, date.month)
    month.displayedValues = Jalali.MONTHS
    val day = picker(1, Jalali.monthLength(date.year, date.month), date.day)
    val hour = picker(0, 23, time.get(Calendar.HOUR_OF_DAY))
    val minute = picker(0, 59, time.get(Calendar.MINUTE))
    val fix = NumberPicker.OnValueChangeListener { _, _, _ -> day.maxValue = Jalali.monthLength(year.value, month.value) }
    year.setOnValueChangedListener(fix)
    month.setOnValueChangedListener(fix)

    fun line(vararg items: Pair<String, NumberPicker>) = ui.row().apply {
        layoutDirection = View.LAYOUT_DIRECTION_RTL
        gravity = Gravity.CENTER
        for ((title, p) in items) {
            val box = ui.column()
            box.gravity = Gravity.CENTER_HORIZONTAL
            box.addView(ui.text(title, 12f, ui.p.gray))
            box.addView(p)
            box.setPadding(ui.dp(8), 0, ui.dp(8), 0)
            addView(box)
        }
    }
    val box = ui.column()
    box.setPadding(ui.dp(8), ui.dp(8), ui.dp(8), 0)
    box.addView(line("روز" to day, "ماه" to month, "سال" to year), ui.full())
    // ساعت و دقیقه از چپ به راست خوانده می‌شوند
    box.addView(line("دقیقه" to minute, "ساعت" to hour), ui.full(top = 8))
    val scroll = android.widget.ScrollView(c)
    scroll.addView(box)
    AlertDialog.Builder(c)
        .setTitle("تاریخ و ساعت ارسال")
        .setView(scroll)
        .setPositiveButton("تأیید") { _, _ -> done(Jalali.toMillis(year.value, month.value, day.value, hour.value, minute.value)) }
        .setNegativeButton("انصراف", null)
        .show()
}

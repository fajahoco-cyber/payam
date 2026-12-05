package ir.fanavaran.payamyar

import java.util.Calendar
import java.util.GregorianCalendar

/** قاعده‌های متن و زمان؛ بدون وابستگی به اندروید. */
object Rules {
    const val PLACEHOLDER = "{نام}"

    /** متن نهایی هر نفر. اگر addName روشن باشد، سطر «قبل نام بعد» به ابتدای متن اضافه می‌شود. */
    fun render(template: String, name: String, addName: Boolean, before: String, after: String): String {
        val body = template.replace(PLACEHOLDER, name).trim()
        if (!addName || name.isBlank()) return body
        val head = listOf(before.trim(), name.trim(), after.trim()).filter { it.isNotEmpty() }.joinToString(" ")
        return "$head\n$body"
    }

    private fun startOfDay(t: Long) = GregorianCalendar().apply {
        timeInMillis = t
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }

    fun dayStart(t: Long) = startOfDay(t).timeInMillis

    private fun at(t: Long, addDays: Int, hour: Int) = startOfDay(t).apply {
        add(Calendar.DAY_OF_MONTH, addDays)
        set(Calendar.HOUR_OF_DAY, hour)
    }.timeInMillis

    /** نزدیک‌ترین زمان مجاز از t به بعد. بازه از ساعت from تا قبل از ساعت to است. */
    fun allowedAt(t: Long, from: Int, to: Int): Long {
        if (from >= to) return t
        val start = at(t, 0, from)
        val end = at(t, 0, to)
        return when {
            t < start -> start
            t < end -> t
            else -> at(t, 1, from)
        }
    }

    fun tomorrow(t: Long, hour: Int) = at(t, 1, hour)

    /** نوبت بعدی تکرار که بعد از now باشد. */
    fun nextRepeat(previous: Long, stepDays: Int, now: Long): Long {
        val c = GregorianCalendar()
        c.timeInMillis = previous
        while (c.timeInMillis <= now) c.add(Calendar.DAY_OF_MONTH, stepDays)
        return c.timeInMillis
    }
}

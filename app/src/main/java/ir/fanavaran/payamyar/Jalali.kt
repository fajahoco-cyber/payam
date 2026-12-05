package ir.fanavaran.payamyar

import java.util.Calendar
import java.util.GregorianCalendar

/** تبدیل تاریخ شمسی و میلادی (الگوریتم رایج jalaali). */
object Jalali {
    class Date(val year: Int, val month: Int, val day: Int)

    val MONTHS = arrayOf(
        "فروردین", "اردیبهشت", "خرداد", "تیر", "مرداد", "شهریور",
        "مهر", "آبان", "آذر", "دی", "بهمن", "اسفند"
    )

    private val BREAKS = intArrayOf(
        -61, 9, 38, 199, 426, 686, 756, 818, 1111, 1181, 1210, 1635, 2060, 2097, 2192, 2262, 2324, 2394, 2456, 3178
    )

    private class Info(val leap: Int, val gregorianYear: Int, val march: Int)

    private fun info(jy: Int): Info {
        val gy = jy + 621
        var leapJ = -14
        var previous = BREAKS[0]
        var jump = 0
        for (i in 1 until BREAKS.size) {
            val next = BREAKS[i]
            jump = next - previous
            if (jy < next) break
            leapJ += jump / 33 * 8 + jump % 33 / 4
            previous = next
        }
        var n = jy - previous
        leapJ += n / 33 * 8 + (n % 33 + 3) / 4
        if (jump % 33 == 4 && jump - n == 4) leapJ++
        val leapG = gy / 4 - (gy / 100 + 1) * 3 / 4 - 150
        val march = 20 + leapJ - leapG
        if (jump - n < 6) n = n - jump + (jump + 4) / 33 * 33
        var leap = ((n + 1) % 33 - 1) % 4
        if (leap == -1) leap = 4
        return Info(leap, gy, march)
    }

    fun monthLength(year: Int, month: Int) = when {
        month <= 6 -> 31
        month <= 11 -> 30
        info(year).leap == 0 -> 30
        else -> 29
    }

    private fun dayOfYear(month: Int, day: Int) =
        if (month <= 7) (month - 1) * 31 + day - 1 else (month - 1) * 30 + 6 + day - 1

    fun toMillis(year: Int, month: Int, day: Int, hour: Int, minute: Int): Long {
        val i = info(year)
        val c = GregorianCalendar(i.gregorianYear, Calendar.MARCH, i.march, hour, minute, 0)
        c.set(Calendar.MILLISECOND, 0)
        c.add(Calendar.DAY_OF_MONTH, dayOfYear(month, day))
        return c.timeInMillis
    }

    fun from(millis: Long): Date {
        val c = GregorianCalendar()
        c.timeInMillis = millis
        var year = c.get(Calendar.YEAR) - 621
        if (millis < toMillis(year, 1, 1, 0, 0)) year--
        var month = 1
        while (month < 12 && millis >= toMillis(year, month + 1, 1, 0, 0)) month++
        var day = 1
        while (day < monthLength(year, month) && millis >= toMillis(year, month, day + 1, 0, 0)) day++
        return Date(year, month, day)
    }

    fun format(millis: Long): String {
        if (millis <= 0) return "—"
        val d = from(millis)
        val c = GregorianCalendar()
        c.timeInMillis = millis
        return "%04d/%02d/%02d  %02d:%02d".format(
            java.util.Locale.US, d.year, d.month, d.day, c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE)
        )
    }
}

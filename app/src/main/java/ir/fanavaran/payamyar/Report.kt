package ir.fanavaran.payamyar

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** گزارش متنی آزمایش‌ها؛ فقط در حافظه داخلی برنامه ذخیره می‌شود. */
object Report {
    var listener: (() -> Unit)? = null

    private fun file(c: Context) = File(c.filesDir, "report.txt")

    @Synchronized
    fun add(c: Context, line: String) {
        val time = SimpleDateFormat("HH:mm:ss.SSS", Locale.US).format(Date())
        file(c).appendText("$time  ${mask(line)}\n")
        listener?.invoke()
    }

    fun read(c: Context): String = file(c).let { if (it.exists()) it.readText() else "" }

    fun clear(c: Context) {
        file(c).delete()
        listener?.invoke()
    }

    /** شماره‌های طولانی در گزارش پنهان می‌شوند (فقط ۳ رقم آخر می‌ماند). */
    private fun mask(s: String): String =
        Regex("\\+?\\d(?:[\\d \\-]{5,}\\d)").replace(latinDigits(s)) { m ->
            val d = m.value.filter { it.isDigit() }
            if (d.length >= 7) "***" + d.takeLast(3) else m.value
        }
}

fun latinDigits(s: String): String = buildString {
    for (ch in s) {
        append(
            when (ch) {
                in '۰'..'۹' -> '0' + (ch - '۰')
                in '٠'..'٩' -> '0' + (ch - '٠')
                else -> ch
            }
        )
    }
}

/** تبدیل +98 ، 0098 ، 98 و 9xx به شکل 09xxxxxxxxx. شماره‌های دیگر فقط تمیز می‌شوند. */
fun cleanNumber(raw: String): String {
    var n = latinDigits(raw).filter { it.isDigit() || it == '+' }
    n = when {
        n.startsWith("+98") -> "0" + n.drop(3)
        n.startsWith("0098") -> "0" + n.drop(4)
        n.startsWith("989") && n.length == 12 -> "0" + n.drop(2)
        n.startsWith("9") && n.length == 10 -> "0$n"
        else -> n
    }
    return n
}

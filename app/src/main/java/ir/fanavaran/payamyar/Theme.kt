package ir.fanavaran.payamyar

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color

/** رنگ‌های برنامه و انتخاب ظاهر (هماهنگ با گوشی، روشن، تیره). */
class Palette(
    val dark: Boolean,
    val headerTop: Int, val headerBottom: Int, val primary: Int,
    val bg: Int, val card: Int, val ink: Int, val gray: Int, val line: Int
) {
    val yellow = Color.parseColor("#F5B800")
    val green = Color.parseColor("#1E9E6A")
    val red = Color.parseColor("#D64545")
    val amber = Color.parseColor("#D98200")

    companion object {
        const val SYSTEM = 0
        const val LIGHT = 1
        const val DARK = 2

        private fun prefs(c: Context) = c.getSharedPreferences("settings", Context.MODE_PRIVATE)

        fun mode(c: Context) = prefs(c).getInt("theme", SYSTEM)

        fun setMode(c: Context, mode: Int) = prefs(c).edit().putInt("theme", mode).apply()

        fun of(c: Context): Palette {
            val systemDark = c.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
                Configuration.UI_MODE_NIGHT_YES
            val dark = when (mode(c)) {
                LIGHT -> false
                DARK -> true
                else -> systemDark
            }
            fun p(s: String) = Color.parseColor(s)
            return if (dark) Palette(
                true, p("#0A1650"), p("#0A1650"), p("#6C86FF"),
                p("#0E1424"), p("#182039"), p("#E8ECF8"), p("#98A2C3"), p("#2A3355")
            ) else Palette(
                false, p("#022279"), p("#0A3AB0"), p("#0A3AB0"),
                p("#F3F5FA"), Color.WHITE, p("#1B2340"), p("#6B7490"), p("#DDE2EE")
            )
        }
    }
}

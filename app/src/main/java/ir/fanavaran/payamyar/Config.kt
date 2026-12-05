package ir.fanavaran.payamyar

import android.content.Context

/** تنظیمات ارسال پیامک. */
class Config(c: Context) {
    private val p = c.getSharedPreferences("settings", Context.MODE_PRIVATE)

    private fun int(key: String, default: Int) = p.getInt(key, default)
    private fun put(key: String, value: Int) = p.edit().putInt(key, value).apply()

    /** فاصله بین دو پیامک (ثانیه). */
    var interval: Int
        get() = int("interval", 65)
        set(v) = put("interval", v)
    /** سقف روزانه بر حسب بخش پیامک. */
    var dailyCap: Int
        get() = int("cap", 100)
        set(v) = put("cap", v)
    var fromHour: Int
        get() = int("from", 9)
        set(v) = put("from", v)
    var toHour: Int
        get() = int("to", 20)
        set(v) = put("to", v)
    var retries: Int
        get() = int("retries", 2)
        set(v) = put("retries", v)
    /** منفی یعنی سیم‌کارت پیش‌فرض گوشی. */
    var smsSub: Int
        get() = int("sub", -1)
        set(v) = put("sub", v)
    var paused: Boolean
        get() = p.getBoolean("paused", false)
        set(v) = p.edit().putBoolean("paused", v).apply()
    var lastSend: Long
        get() = p.getLong("lastSend", 0)
        set(v) = p.edit().putLong("lastSend", v).apply()
}

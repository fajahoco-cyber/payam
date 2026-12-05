package ir.fanavaran.payamyar

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build

/**
 * بررسی پیش‌نیاز تزریق صدا به تماس.
 * اندروید ۱۳ (AudioService.isPstnCallAudioInterceptable) وقتی تماس سیم‌کارتی را قابل دسترسی می‌داند
 * که هم خروجی «تلفن» (ارسال به خط) و هم ورودی «تلفن» (دریافت از خط) وجود داشته باشد.
 */
object AudioProbe {
    fun run(c: Context) {
        Report.add(c, "===== شناسایی صدای داخل تماس =====")
        Report.add(c, "گوشی: ${Build.MANUFACTURER} ${Build.MODEL}، اندروید ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        try {
            val devices = (c.getSystemService(Context.AUDIO_SERVICE) as AudioManager)
                .getDevices(AudioManager.GET_DEVICES_ALL)
            for (d in devices) {
                val direction = if (d.isSink) "خروجی" else "ورودی"
                Report.add(c, "دستگاه صوتی: $direction، نوع=${d.type}")
            }
            val up = devices.any { it.type == AudioDeviceInfo.TYPE_TELEPHONY && it.isSink }
            val down = devices.any { it.type == AudioDeviceInfo.TYPE_TELEPHONY && it.isSource }
            Report.add(c, "ارسال به خط تلفن: ${if (up) "دارد" else "ندارد"}، دریافت از خط: ${if (down) "دارد" else "ندارد"}")
            Report.add(
                c, when {
                    Build.VERSION.SDK_INT < 33 -> "نتیجه: اندروید قدیمی‌تر از ۱۳ است؛ این راه ممکن نیست"
                    up && down -> "نتیجه: پیش‌نیاز وجود دارد. آزمایش مرحله دوم با Shizuku ارزش دارد (هنوز تضمین نیست)"
                    else -> "نتیجه: پیش‌نیاز وجود ندارد؛ راه Shizuku روی این گوشی مناسب نیست"
                }
            )
        } catch (e: Exception) {
            Report.add(c, "ناموفق: $e")
        }
    }
}

package ir.fanavaran.payamyar

import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.text.InputType
import android.widget.LinearLayout
import android.widget.Toast

/** کارت‌های تنظیمات پیامک، اجرای پس‌زمینه و پاک کردن اطلاعات. */
object SmsSettings {

    fun batteryExempt(c: Context) =
        (c.getSystemService(Context.POWER_SERVICE) as PowerManager).isIgnoringBatteryOptimizations(c.packageName)

    fun add(activity: Activity, ui: Ui, parent: LinearLayout, reload: () -> Unit) {
        val config = Config(activity)
        fun toast(s: String) = Toast.makeText(activity, s, Toast.LENGTH_LONG).show()

        val card = ui.card(parent, "ارسال پیامک")
        val sims = smsSims(activity)
        card.addView(ui.text("سیم‌کارت پیش‌فرض برای پیام‌های جدید", 12f, ui.p.gray))
        val sim = ui.spinner(activity, sims.map { it.second }, maxOf(0, sims.indexOfFirst { it.first == config.smsSub }))
        card.addView(sim)
        fun number(title: String, value: Int): android.widget.EditText {
            card.addView(ui.text(title, 12f, ui.p.gray))
            val f = ui.field(activity, title, "$value", InputType.TYPE_CLASS_NUMBER)
            card.addView(f)
            return f
        }
        val interval = number("فاصله بین دو پیامک (ثانیه)", config.interval)
        val cap = number("سقف روزانه (بخش پیامک)", config.dailyCap)
        val from = number("ساعت شروع مجاز (۰ تا ۲۳)", config.fromHour)
        val to = number("ساعت پایان مجاز (۱ تا ۲۴)", config.toHour)
        val retries = number("تعداد تلاش مجدد برای ناموفق‌ها", config.retries)
        card.addView(ui.text(
            "اندروید معمولاً بیش از حدود ۳۰ پیامک در ۳۰ دقیقه را بدون تأیید دستی اجازه نمی‌دهد؛ " +
                "فاصله ۶۵ ثانیه زیر این حد است. محدودیت اپراتور را هم از او بپرسید.", 12f, ui.p.amber))
        card.addView(ui.button("ذخیره تنظیمات پیامک", ui.p.primary) {
            fun read(f: android.widget.EditText) = latinDigits(f.text.toString()).toIntOrNull()
            val i = read(interval)
            val c = read(cap)
            val a = read(from)
            val b = read(to)
            val r = read(retries)
            if (i == null || i !in 5..3600 || c == null || c !in 1..5000 || a == null || b == null ||
                a !in 0..23 || b !in 1..24 || a >= b || r == null || r !in 0..5
            ) {
                toast("عددها درست نیست (فاصله حداقل ۵ ثانیه، شروع کمتر از پایان، تلاش مجدد ۰ تا ۵)")
            } else {
                config.interval = i
                config.dailyCap = c
                config.fromHour = a
                config.toHour = b
                config.retries = r
                config.smsSub = sims.getOrNull(sim.selectedItemPosition)?.first ?: -1
                Scheduler.arm(activity)
                toast("ذخیره شد")
            }
        })

        val background = ui.card(parent, "اجرای به‌موقع در پس‌زمینه")
        val exact = Scheduler.canExact(activity)
        val battery = batteryExempt(activity)
        background.addView(ui.text("آلارم دقیق: ${if (exact) "فعال ✔" else "غیرفعال"}", 13f, if (exact) ui.p.green else ui.p.red))
        if (!exact && Build.VERSION.SDK_INT >= 31) {
            background.addView(ui.button("اجازه آلارم دقیق", ui.p.primary) {
                activity.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${activity.packageName}")))
            })
        }
        background.addView(ui.text("استثنای بهینه‌سازی باتری: ${if (battery) "فعال ✔" else "غیرفعال"}", 13f,
            if (battery) ui.p.green else ui.p.red))
        if (!battery) background.addView(ui.button("درخواست استثنای باتری", ui.p.primary) { askBattery(activity) })
        background.addView(ui.text(
            "سامسونگ: تنظیمات ← باتری ← محدودیت‌های استفاده در پس‌زمینه ← پیام‌یار را به «برنامه‌های هرگز به خواب نرو» اضافه کنید. " +
                "«توقف اجباری» برنامه همه زمان‌بندی‌ها را تا باز کردن دوباره برنامه متوقف می‌کند.", 12f, ui.p.gray))

        val data = ui.card(parent, "پاک کردن اطلاعات")
        data.addView(ui.button("پاک کردن مخاطبین، زمان‌بندی‌ها و گزارش‌ها", ui.p.red) {
            AlertDialog.Builder(activity)
                .setMessage("همه مخاطبین، زمان‌بندی‌ها و گزارش‌ها برای همیشه پاک شوند؟")
                .setPositiveButton("پاک شود") { _, _ ->
                    Store(activity).clearAll()
                    Report.clear(activity)
                    ExportProvider.folder(activity).listFiles()?.forEach { it.delete() }
                    Scheduler.arm(activity)
                    toast("پاک شد")
                    reload()
                }
                .setNegativeButton("انصراف", null)
                .show()
        })
    }

    @SuppressLint("BatteryLife")
    private fun askBattery(activity: Activity) {
        try {
            activity.startActivity(
                Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${activity.packageName}"))
            )
        } catch (e: Exception) {
            activity.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }
    }
}

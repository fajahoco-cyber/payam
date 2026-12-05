package ir.fanavaran.payamyar

import android.app.AlertDialog
import android.content.Intent
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView

/** فهرست پیامک‌های زمان‌بندی‌شده. */
class JobsActivity : BaseActivity() {

    override fun refresh() {
        val store = Store(this)
        val root = ui.column()
        root.setBackgroundColor(ui.p.bg)
        root.addView(header("پیامک‌های زمان‌بندی‌شده"))
        val body = ui.column()
        body.setPadding(ui.dp(14), 0, ui.dp(14), ui.dp(24))
        body.addView(ui.button("پیام جدید", ui.p.green) { startActivity(Intent(this, ComposeActivity::class.java)) })
        val jobs = store.jobs()
        if (jobs.isEmpty()) ui.card(body).addView(ui.text("زمان‌بندی ثبت نشده است.", 13f, ui.p.gray))
        for (job in jobs) {
            val card = ui.card(body, job.title)
            val state = if (job.nextRun > 0) "نوبت بعد: ${Jalali.format(job.nextRun)}" else "غیرفعال یا انجام‌شده"
            card.addView(ui.text(state, 13f, if (job.nextRun > 0) ui.p.primary else ui.p.gray))
            card.addView(ui.text("${Job.REPEATS[job.repeat]}، ${store.recipients(job).size} گیرنده", 12f, ui.p.gray))
            if (job.note.isNotEmpty()) card.addView(ui.text(job.note, 12f, ui.p.amber))
            val buttons = ui.row()
            fun add(title: String, color: Int, action: () -> Unit) {
                val b = ui.button(title, color, 40, action)
                b.textSize = 12f
                b.setPadding(0, 0, 0, 0)
                val lp = LinearLayout.LayoutParams(0, ui.dp(40), 1f)
                lp.setMargins(ui.dp(2), ui.dp(8), ui.dp(2), 0)
                buttons.addView(b, lp)
            }
            add("ویرایش", ui.p.primary) {
                startActivity(Intent(this, ComposeActivity::class.java).putExtra("job", job.id))
            }
            add("ارسال الان", ui.p.green) { sendNow(job) }
            if (job.nextRun > 0) add("لغو", ui.p.amber) {
                ask("زمان‌بندی لغو شود؟") {
                    job.nextRun = 0
                    store.save(job)
                    Scheduler.arm(this)
                }
            }
            add("حذف", ui.p.red) {
                ask("این زمان‌بندی حذف شود؟") {
                    store.deleteJob(job.id)
                    Scheduler.arm(this)
                }
            }
            card.addView(buttons)
        }
        val scroll = ScrollView(this)
        scroll.addView(body)
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
    }

    private fun ask(question: String, yes: () -> Unit) {
        AlertDialog.Builder(this)
            .setMessage(question)
            .setPositiveButton("بله") { _, _ -> yes(); refresh() }
            .setNegativeButton("خیر", null)
            .show()
    }

    /** یک نوبت اضافه همین حالا؛ زمان‌بندی اصلی تغییر نمی‌کند. */
    private fun sendNow(job: Job) {
        if (!Engine.canSend(this)) {
            requestPermissions(missingSmsPermissions(this).toTypedArray(), 1)
            return
        }
        val count = Store(this).recipients(job).size
        if (count == 0) return toast("گیرنده‌ای وجود ندارد")
        ask("همین حالا برای $count نفر در صف ارسال قرار گیرد؟") {
            Config(this).paused = false
            Store(this).createRun(job, System.currentTimeMillis())
            SendService.start(this)
            toast("در صف ارسال قرار گرفت")
        }
    }
}

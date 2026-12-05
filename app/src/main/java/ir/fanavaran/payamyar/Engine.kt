package ir.fanavaran.payamyar

import android.Manifest
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.telephony.SmsManager
import android.telephony.SmsMessage

/** تصمیم‌گیری درباره زمان ارسال و فرستادن پیام‌های صف. همه روی رشته اصلی اجرا می‌شود. */
object Engine {
    private const val LATE_LIMIT = 24 * 3600_000L
    private const val RETRY_DELAY = 5 * 60_000L

    fun canSend(c: Context) = c.checkSelfPermission(Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED

    fun fireDueJobs(c: Context) {
        val store = Store(c)
        val now = System.currentTimeMillis()
        for (job in store.dueJobs(now)) {
            val late = now - job.nextRun > LATE_LIMIT
            job.note = when {
                late -> "نوبت ${Jalali.format(job.nextRun)} به دلیل تأخیر بیش از یک روز ارسال نشد"
                store.createRun(job, now) == 0 -> "در نوبت ${Jalali.format(now)} گیرنده‌ای وجود نداشت"
                else -> ""
            }
            job.nextRun = when (job.repeat) {
                Job.DAILY -> Rules.nextRepeat(job.nextRun, 1, now)
                Job.WEEKLY -> Rules.nextRepeat(job.nextRun, 7, now)
                else -> 0
            }
            store.save(job)
        }
    }

    /** زمان مجاز ارسال بعدی با توجه به ساعت، فاصله و سقف روزانه؛ null یعنی صف خالی است. */
    fun nextSendTime(c: Context): Long? {
        val store = Store(c)
        val config = Config(c)
        val ready = store.nextTryTime() ?: return null
        val now = System.currentTimeMillis()
        var t = maxOf(now, ready, minOf(config.lastSend, now) + config.interval * 1000L)
        val sentToday = store.partsSince(Rules.dayStart(now))
        val parts = store.nextPending(maxOf(now, ready))?.parts ?: 1
        if (sentToday > 0 && sentToday + parts > config.dailyCap) t = maxOf(t, Rules.tomorrow(now, config.fromHour))
        return Rules.allowedAt(t, config.fromHour, config.toHour)
    }

    fun sendNext(c: Context) {
        val store = Store(c)
        val now = System.currentTimeMillis()
        val m = store.nextPending(now) ?: return
        val contactId = Db.get(c).idOf(m.phone)
        if (contactId == null || Db.get(c).contacts(m.phone).any { it.phone == m.phone && it.blocked }) {
            store.setStatus(m.id, Status.CANCELLED, if (contactId == null) "از مخاطبین حذف شده" else "ارسال نشود")
            return
        }
        val attempt = m.attempts + 1
        try {
            @Suppress("DEPRECATION")
            val manager: SmsManager =
                if (m.sub < 0) SmsManager.getDefault() else SmsManager.getSmsManagerForSubscriptionId(m.sub)
            val parts = manager.divideMessage(m.text)
            store.update(m.id, ContentValues().apply {
                put("status", Status.SENDING)
                put("attempts", attempt)
                put("parts", parts.size)
                put("parts_done", 0)
                put("parts_ok", 0)
                put("parts_delivered", 0)
                put("sent_at", now)
                put("error", "")
            })
            Config(c).lastSend = now
            val sent = ArrayList(parts.indices.map { pending(c, QueueReceiver.SENT, m.id, attempt, it) })
            val delivered = ArrayList(parts.indices.map { pending(c, QueueReceiver.DELIVERED, m.id, attempt, it) })
            manager.sendMultipartTextMessage(m.phone, null, parts, sent, delivered)
        } catch (e: Exception) {
            Config(c).lastSend = now
            store.update(m.id, ContentValues().apply { put("attempts", attempt) })
            failed(c, m.id, attempt, "خطا هنگام ارسال: ${e.message}")
        }
    }

    private fun pending(c: Context, action: String, id: Long, attempt: Int, part: Int): PendingIntent {
        val intent = Intent(c, QueueReceiver::class.java)
            .setAction(action)
            .setData(Uri.parse("sms://payamyar/q/$id/$attempt/$part/$action"))
            .putExtra("id", id)
            .putExtra("attempt", attempt)
        val mutable = if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
        return PendingIntent.getBroadcast(c, 0, intent, PendingIntent.FLAG_ONE_SHOT or mutable)
    }

    /** شکست کامل یک پیام: تلاش دوباره تا سقف تعیین‌شده. */
    fun failed(c: Context, id: Long, attempt: Int, error: String) {
        val store = Store(c)
        if (attempt <= Config(c).retries) {
            store.update(id, ContentValues().apply {
                put("status", Status.PENDING)
                put("next_try", System.currentTimeMillis() + RETRY_DELAY)
                put("sent_at", 0)
                put("error", "$error (تلاش دوباره)")
            })
        } else {
            store.setStatus(id, Status.FAILED, error)
        }
    }
}

/** تنها یک آلارم: نزدیک‌ترین کار بعدی. */
object Scheduler {
    fun canExact(c: Context): Boolean =
        Build.VERSION.SDK_INT < 31 || (c.getSystemService(Context.ALARM_SERVICE) as AlarmManager).canScheduleExactAlarms()

    fun nextTime(c: Context): Long? {
        if (Config(c).paused) return null
        val job = Store(c).nextJobTime().takeIf { it > 0 }
        val send = Engine.nextSendTime(c)
        return listOfNotNull(job, send).minOrNull()
    }

    fun arm(c: Context, minDelay: Long = 2000) {
        val alarms = c.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pi = PendingIntent.getBroadcast(
            c, 1, Intent(c, AlarmReceiver::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val next = nextTime(c)
        if (next == null) {
            alarms.cancel(pi)
            return
        }
        val at = maxOf(next, System.currentTimeMillis() + minDelay)
        try {
            if (canExact(c)) alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        } catch (e: SecurityException) {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        }
    }
}

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = SendService.start(context)
}

/** بعد از ریستارت، به‌روزرسانی برنامه یا تغییر ساعت، آلارم دوباره تنظیم می‌شود. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = Scheduler.arm(context)
}

/** نتیجه ارسال و تحویل پیام‌های صف. */
class QueueReceiver : BroadcastReceiver() {
    companion object {
        const val SENT = "ir.fanavaran.payamyar.Q_SENT"
        const val DELIVERED = "ir.fanavaran.payamyar.Q_DELIVERED"
        const val CHANGED = "ir.fanavaran.payamyar.CHANGED"
    }

    override fun onReceive(context: Context, intent: Intent) {
        val store = Store(context)
        val m = store.message(intent.getLongExtra("id", 0)) ?: return
        if (intent.getIntExtra("attempt", 0) != m.attempts) return
        if (intent.action == SENT) sent(context, store, m, resultCode, intent.getIntExtra("errorCode", -1))
        else delivered(store, m, intent)
        context.sendBroadcast(Intent(CHANGED).setPackage(context.packageName))
    }

    private fun sent(c: Context, store: Store, m: Message, code: Int, detail: Int) {
        if (m.status != Status.SENDING && m.status != Status.UNKNOWN && m.status != Status.DELIVERED) return
        val done = m.done + 1
        val ok = m.ok + if (code == android.app.Activity.RESULT_OK) 1 else 0
        val reason = when (code) {
            android.app.Activity.RESULT_OK -> ""
            SmsManager.RESULT_ERROR_NO_SERVICE -> "آنتن نیست"
            SmsManager.RESULT_ERROR_RADIO_OFF -> "حالت پرواز یا رادیو خاموش"
            SmsManager.RESULT_ERROR_LIMIT_EXCEEDED -> "سقف ارسال اندروید"
            else -> "خطای ارسال: کد $code / $detail"
        }
        store.update(m.id, ContentValues().apply {
            put("parts_done", done)
            put("parts_ok", ok)
            if (reason.isNotEmpty()) put("error", reason)
        })
        if (done < m.parts || m.status == Status.DELIVERED) return
        when (ok) {
            m.parts -> store.setStatus(m.id, Status.SENT, "")
            // اگر بخشی رفته باشد، تکرار خودکار باعث پیام تکراری می‌شود
            0 -> {
                Engine.failed(c, m.id, m.attempts, reason.ifEmpty { m.error })
                Scheduler.arm(c)
            }
            else -> store.setStatus(m.id, Status.UNKNOWN, "فقط $ok بخش از ${m.parts} ارسال شد")
        }
    }

    @Suppress("DEPRECATION")
    private fun delivered(store: Store, m: Message, intent: Intent) {
        val pdu = intent.getByteArrayExtra("pdu") ?: return
        val status = SmsMessage.createFromPdu(pdu, intent.getStringExtra("format"))?.status ?: return
        if (status == 0) {
            val count = m.delivered + 1
            store.update(m.id, ContentValues().apply {
                put("parts_delivered", count)
                if (count >= m.parts) {
                    put("status", Status.DELIVERED)
                    put("error", "")
                }
            })
        } else if (status >= 64) {
            store.setStatus(m.id, Status.FAILED, "مخابرات گزارش عدم تحویل داد (وضعیت $status)")
        }
    }
}

package ir.fanavaran.payamyar

import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.telephony.SmsManager
import android.telephony.SmsMessage

object Sms {
    const val SENT = "ir.fanavaran.payamyar.SMS_SENT"
    const val DELIVERED = "ir.fanavaran.payamyar.SMS_DELIVERED"

    /** subId برابر null یعنی سیم‌کارت پیش‌فرض پیامک گوشی. */
    @Suppress("DEPRECATION")
    fun send(c: Context, number: String, text: String, subId: Int?) {
        Report.add(c, "===== پیامک آزمایشی به $number =====")
        try {
            val manager: SmsManager =
                if (subId == null) SmsManager.getDefault() else SmsManager.getSmsManagerForSubscriptionId(subId)
            val parts = manager.divideMessage(text)
            Report.add(c, "تعداد کاراکتر: ${text.length}، تعداد بخش: ${parts.size}، سیم‌کارت: ${subId ?: "پیش‌فرض"}")
            val id = System.currentTimeMillis()
            val sent = ArrayList<PendingIntent>()
            val delivered = ArrayList<PendingIntent>()
            for (i in parts.indices) {
                sent.add(pending(c, SENT, id, i, parts.size))
                delivered.add(pending(c, DELIVERED, id, i, parts.size))
            }
            manager.sendMultipartTextMessage(number, null, parts, sent, delivered)
            Report.add(c, "پیامک به سیستم تحویل داده شد؛ منتظر نتیجه...")
        } catch (e: Exception) {
            Report.add(c, "ناموفق: $e")
        }
    }

    private fun pending(c: Context, action: String, id: Long, part: Int, total: Int): PendingIntent {
        val intent = Intent(c, SmsResultReceiver::class.java)
            .setAction(action)
            .setData(Uri.parse("sms://payamyar/$id/$part/$action"))
            .putExtra("part", part + 1)
            .putExtra("total", total)
        // سیستم باید بتواند اطلاعات تحویل را به Intent اضافه کند
        val mutable = if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
        return PendingIntent.getBroadcast(c, 0, intent, PendingIntent.FLAG_ONE_SHOT or mutable)
    }

    fun segments(text: String): Pair<Int, Int> {
        if (text.isEmpty()) return 0 to 0
        val r = SmsMessage.calculateLength(text, false)
        return r[0] to r[2]
    }
}

class SmsResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val label = "بخش ${intent.getIntExtra("part", 0)} از ${intent.getIntExtra("total", 0)}"
        if (intent.action == Sms.SENT) {
            val code = resultCode
            val text = when (code) {
                Activity.RESULT_OK -> "ارسال شد"
                SmsManager.RESULT_ERROR_NO_SERVICE -> "ناموفق: آنتن نیست"
                SmsManager.RESULT_ERROR_RADIO_OFF -> "ناموفق: حالت پرواز یا رادیو خاموش"
                SmsManager.RESULT_ERROR_LIMIT_EXCEEDED -> "ناموفق: سقف ارسال اندروید"
                else -> "ناموفق: کد $code، errorCode=${intent.getIntExtra("errorCode", -1)}"
            }
            Report.add(context, "$label: $text")
        } else {
            val pdu = intent.getByteArrayExtra("pdu")
            val status = pdu?.let {
                SmsMessage.createFromPdu(it, intent.getStringExtra("format"))?.status
            }
            val text = when {
                status == null -> "گزارش تحویل رسید ولی وضعیت آن خوانده نشد"
                status == 0 -> "تحویل شد"
                status < 64 -> "هنوز در راه است (وضعیت $status)"
                else -> "تحویل نشد (وضعیت $status)"
            }
            Report.add(context, "$label: $text")
        }
    }
}

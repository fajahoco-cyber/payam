package ir.fanavaran.payamyar

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager

/** تا وقتی پیام نزدیک در صف است فعال می‌ماند؛ برای فاصله‌های طولانی آلارم می‌گذارد و بسته می‌شود. */
class SendService : Service() {

    companion object {
        private const val CHANNEL = "sms_queue"
        private const val STAY_LIMIT = 3 * 60_000L

        fun start(c: Context) {
            try {
                c.startForegroundService(Intent(c, SendService::class.java))
            } catch (e: Exception) {
                // بدون مجوز آلارم دقیق ممکن است اندروید اجازه شروع در پس‌زمینه ندهد
                notifyUser(c, "برای ادامه ارسال، برنامه را باز کنید")
                // فاصله زیاد تا تلاش‌های پشت سر هم تکرار نشود
                Scheduler.arm(c, 15 * 60_000L)
            }
        }

        private fun channel(c: Context): NotificationManager {
            val manager = c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(NotificationChannel(CHANNEL, "ارسال پیامک", NotificationManager.IMPORTANCE_LOW))
            return manager
        }

        private fun notification(c: Context, text: String, ongoing: Boolean): Notification {
            val open = PendingIntent.getActivity(c, 2, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
            return Notification.Builder(c, CHANNEL)
                .setSmallIcon(R.drawable.ic_reports)
                .setContentTitle("پیام‌یار")
                .setContentText(text)
                .setContentIntent(open)
                .setOngoing(ongoing)
                .setAutoCancel(!ongoing)
                .build()
        }

        fun notifyUser(c: Context, text: String) = channel(c).notify(11, notification(c, text, false))
    }

    private val handler = Handler(Looper.getMainLooper())
    private var wake: PowerManager.WakeLock? = null
    private val loop = Runnable { step() }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        channel(this)
        val n = notification(this, "در حال ارسال پیامک‌های صف", true)
        if (Build.VERSION.SDK_INT >= 29) startForeground(10, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        else startForeground(10, n)
        if (wake == null) {
            wake = (getSystemService(Context.POWER_SERVICE) as PowerManager)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "payamyar:send")
                .apply { setReferenceCounted(false) }
        }
        handler.removeCallbacks(loop)
        handler.post(loop)
        return START_STICKY
    }

    private fun step() {
        try {
            wake?.acquire(STAY_LIMIT + 60_000)
            val config = Config(this)
            if (config.paused) return finish()
            if (!Engine.canSend(this)) {
                notifyUser(this, "مجوز ارسال پیامک داده نشده است")
                config.paused = true
                return finish()
            }
            Engine.fireDueJobs(this)
            Store(this).markStale(System.currentTimeMillis())
            var next = Engine.nextSendTime(this) ?: return finish()
            if (next <= System.currentTimeMillis()) {
                Engine.sendNext(this)
                sendBroadcast(Intent(QueueReceiver.CHANGED).setPackage(packageName))
                next = Engine.nextSendTime(this) ?: return finish()
            }
            val wait = maxOf(1000L, next - System.currentTimeMillis())
            if (wait > STAY_LIMIT) return finish()
            handler.postDelayed(loop, wait)
        } catch (e: Exception) {
            notifyUser(this, "خطا در ارسال: ${e.message}")
            finish()
        }
    }

    private fun finish() {
        handler.removeCallbacks(loop)
        Scheduler.arm(this)
        @Suppress("DEPRECATION")
        stopForeground(true)
        stopSelf()
    }

    override fun onDestroy() {
        handler.removeCallbacks(loop)
        wake?.let { if (it.isHeld) it.release() }
        super.onDestroy()
    }
}

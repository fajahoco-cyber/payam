package ir.fanavaran.payamyar

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.audiofx.LoudnessEnhancer
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.provider.CallLog
import android.telecom.TelecomManager
import android.telephony.TelephonyManager
import java.io.File

/** پیگیری یک تماس آزمایشی: بلندگو، پخش صدا، قطع تماس و ثبت مشاهده‌ها. */
class CallTestService : Service() {

    companion object {
        const val ACTION_START = "start"
        const val ACTION_PLAY = "play"
        const val ACTION_HANGUP = "hangup"
        const val ACTION_CANCEL = "cancel"

        const val SPEAKER_ACCESSIBILITY = 0
        const val SPEAKER_SYSTEM = 1
        const val SPEAKER_MANUAL = 2

        const val EXTRA_NUMBER = "number"
        const val EXTRA_SPEAKER = "speaker"
        const val EXTRA_WAIT_TIMER = "waitTimer"
        const val EXTRA_DELAY = "delay"
        const val EXTRA_VOICE_STREAM = "voiceStream"
        const val EXTRA_AUTO_HANGUP = "autoHangup"
        const val EXTRA_BOOST_DB = "boostDb"

        fun audioFile(c: Context) = File(c.filesDir, "test_audio")

        private const val MAX_CALL_MS = 120_000L
        private const val CHANNEL = "call_test"
    }

    private val handler = Handler(Looper.getMainLooper())
    private var running = false

    private var number = ""
    private var speakerMode = SPEAKER_MANUAL
    private var waitTimer = false
    private var delaySec = 12
    private var voiceStream = false
    private var autoHangup = true
    private var boostDb = 0
    private var booster: LoudnessEnhancer? = null

    private var startWall = 0L
    private var startMs = 0L
    private var offhookMs = 0L
    private var speakerDone = false
    private var played = false
    private var hangupAsked = false
    private var player: MediaPlayer? = null
    private var oldVolume = -1
    private var usedStream = AudioManager.STREAM_MUSIC

    private var lastDumpKey = ""
    private var dumps = 0
    private var firstTimer: String? = null
    private var answeredByScreen = false

    private val audio by lazy { getSystemService(Context.AUDIO_SERVICE) as AudioManager }

    private val tick = object : Runnable {
        override fun run() {
            if (!running) return
            step()
            if (running) handler.postDelayed(this, 500)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> begin(intent)
            ACTION_PLAY -> if (running) play("دکمه دستی") else stopSelf()
            ACTION_HANGUP -> if (running) hangUp("دکمه دستی") else stopSelf()
            ACTION_CANCEL -> {
                if (running) Report.add(this, "آزمایش لغو شد")
                finishTest()
            }
            else -> stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun begin(i: Intent) {
        showNotification()
        number = i.getStringExtra(EXTRA_NUMBER).orEmpty()
        speakerMode = i.getIntExtra(EXTRA_SPEAKER, SPEAKER_MANUAL)
        waitTimer = i.getBooleanExtra(EXTRA_WAIT_TIMER, false)
        delaySec = i.getIntExtra(EXTRA_DELAY, 12)
        voiceStream = i.getBooleanExtra(EXTRA_VOICE_STREAM, false)
        autoHangup = i.getBooleanExtra(EXTRA_AUTO_HANGUP, true)
        boostDb = i.getIntExtra(EXTRA_BOOST_DB, 0)

        startWall = System.currentTimeMillis()
        startMs = SystemClock.elapsedRealtime()
        offhookMs = 0
        speakerDone = false
        played = false
        hangupAsked = false
        lastDumpKey = ""
        dumps = 0
        firstTimer = null
        answeredByScreen = false
        running = true

        Report.add(this, "===== تماس آزمایشی =====")
        Report.add(this, "گوشی: ${Build.MANUFACTURER} ${Build.MODEL}، اندروید ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        Report.add(
            this, "تنظیم: بلندگو=$speakerMode، شروع پخش=${if (waitTimer) "با زمان‌سنج صفحه" else "بعد از $delaySec ثانیه"}، " +
                "مسیر صدا=${if (voiceStream) "مکالمه" else "رسانه"}، تقویت=$boostDb دسی‌بل، دسترسی‌پذیری=${CallScreenService.instance != null}"
        )
        handler.removeCallbacks(tick)
        handler.post(tick)
    }

    @Suppress("DEPRECATION")
    private fun callState(): Int = try {
        (getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager).callState
    } catch (e: SecurityException) {
        Report.add(this, "خطا در خواندن وضعیت تماس: ${e.message}")
        TelephonyManager.CALL_STATE_IDLE
    }

    private fun step() {
        val now = SystemClock.elapsedRealtime()
        val state = callState()
        if (offhookMs == 0L) {
            if (state == TelephonyManager.CALL_STATE_OFFHOOK) {
                offhookMs = now
                Report.add(this, "خط مشغول تماس شد (OFFHOOK). این به معنی جواب دادن طرف مقابل نیست.")
            } else if (now - startMs > 25_000) {
                Report.add(this, "ناموفق: تماس در ۲۵ ثانیه شروع نشد")
                finishTest()
            }
            return
        }
        if (state == TelephonyManager.CALL_STATE_IDLE) {
            Report.add(this, "تماس تمام شد. طول از شروع خط: ${(now - offhookMs) / 1000} ثانیه")
            running = false
            releasePlayer()
            handler.postDelayed({
                readCallLog()
                finishTest()
            }, 3000)
            return
        }
        val inCall = now - offhookMs
        observeScreen(inCall)
        if (!speakerDone && inCall > 2000) enableSpeaker(inCall)
        if (!played && !waitTimer && inCall >= delaySec * 1000L) play("تأخیر ثابت")
        if (!hangupAsked && inCall > MAX_CALL_MS) hangUp("سقف زمان آزمایش")
    }

    private fun observeScreen(inCall: Long) {
        val service = CallScreenService.instance ?: return
        val scan = try {
            service.scan()
        } catch (e: Exception) {
            Report.add(this, "خطا در خواندن صفحه: $e")
            return
        }
        // تغییر عددها (مثل زمان‌سنج) ثبت دوباره کل صفحه را لازم ندارد
        val key = latinDigits(scan.dump).replace(Regex("\\d"), "#")
        if (key != lastDumpKey && dumps < 25) {
            lastDumpKey = key
            dumps++
            Report.add(this, "صفحه تماس #$dumps (ثانیه ${inCall / 1000}):\n${scan.dump.ifEmpty { "(پنجره تماس دیده نشد)" }}")
        }
        val t = scan.timer ?: return
        if (answeredByScreen) return
        val first = firstTimer
        if (first == null) {
            firstTimer = t
            Report.add(this, "عدد شبیه زمان‌سنج دیده شد: $t (ثانیه ${inCall / 1000})")
        } else if (first != t) {
            // فقط وقتی عدد حرکت کند آن را زمان‌سنج مکالمه حساب می‌کنیم
            answeredByScreen = true
            Report.add(this, "زمان‌سنج حرکت کرد ($first ← $t): احتمالاً تماس جواب داده شد (ثانیه ${inCall / 1000})")
            if (waitTimer && !played) play("زمان‌سنج صفحه")
        }
    }

    @Suppress("DEPRECATION")
    private fun enableSpeaker(inCall: Long) {
        when (speakerMode) {
            SPEAKER_ACCESSIBILITY -> {
                val result = CallScreenService.instance?.clickSpeaker() ?: "NO_SERVICE"
                if (result == "CLICKED" || result == "ALREADY_ON") speakerDone = true
                if (speakerDone || inCall > 10_000) {
                    speakerDone = true
                    Report.add(this, "دکمه بلندگو با دسترسی‌پذیری: $result")
                }
            }
            SPEAKER_SYSTEM -> {
                speakerDone = true
                try {
                    if (Build.VERSION.SDK_INT >= 31) {
                        val device = audio.availableCommunicationDevices
                            .firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                        val ok = device != null && audio.setCommunicationDevice(device)
                        Report.add(this, "دستور سیستمی بلندگو (setCommunicationDevice): $ok")
                    }
                    audio.isSpeakerphoneOn = true
                    Report.add(this, "دستور سیستمی بلندگو داده شد؛ وضعیت گزارش‌شده: ${audio.isSpeakerphoneOn}. با گوش بررسی کنید.")
                } catch (e: Exception) {
                    Report.add(this, "خطای دستور بلندگو: $e")
                }
            }
            else -> speakerDone = true
        }
    }

    private fun play(reason: String) {
        if (offhookMs == 0L) return
        releasePlayer()
        played = true
        if (speakerMode == SPEAKER_ACCESSIBILITY) {
            val result = CallScreenService.instance?.clickSpeaker() ?: "NO_SERVICE"
            Report.add(this, "بررسی بلندگو پیش از پخش: $result")
        }
        try {
            usedStream = if (voiceStream) AudioManager.STREAM_VOICE_CALL else AudioManager.STREAM_MUSIC
            oldVolume = audio.getStreamVolume(usedStream)
            audio.setStreamVolume(usedStream, audio.getStreamMaxVolume(usedStream), 0)
            val attributes = AudioAttributes.Builder()
                .setUsage(if (voiceStream) AudioAttributes.USAGE_VOICE_COMMUNICATION else AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
            player = MediaPlayer().apply {
                setAudioAttributes(attributes)
                setDataSource(audioFile(this@CallTestService).absolutePath)
                setOnCompletionListener {
                    Report.add(this@CallTestService, "پخش فایل تا آخر انجام شد")
                    releasePlayer()
                    if (autoHangup) handler.postDelayed({ if (running) hangUp("پایان صدا") }, 1500)
                }
                setOnErrorListener { _, what, extra ->
                    Report.add(this@CallTestService, "خطای پخش: $what / $extra")
                    releasePlayer()
                    true
                }
                prepare()
                if (boostDb > 0) boost(audioSessionId)
                start()
            }
            Report.add(this, "پخش صدا شروع شد ($reason)")
            handler.postDelayed({ logAudioState() }, 1500)
        } catch (e: Exception) {
            Report.add(this, "ناموفق: پخش صدا شروع نشد: $e")
            releasePlayer()
        }
    }

    /** تقویت بلندی صدا؛ ممکن است صدا خش‌دار شود یا گوشی آن را نادیده بگیرد. */
    private fun boost(session: Int) {
        try {
            booster = LoudnessEnhancer(session).apply {
                setTargetGain(boostDb * 100)
                enabled = true
            }
        } catch (e: Exception) {
            Report.add(this, "تقویت صدا روی این گوشی فعال نشد: $e")
        }
    }

    private fun logAudioState() {
        val p = player ?: return
        try {
            val screen = when (CallScreenService.instance?.speakerOn()) {
                true -> "روشن"
                false -> "خاموش"
                null -> "نامعلوم"
            }
            val output = if (Build.VERSION.SDK_INT >= 28) p.routedDevice?.type else null
            Report.add(
                this, "حین پخش: بلندگو طبق صفحه=$screen، خروجی=${output ?: "نامعلوم"}، " +
                    "بلندی=${audio.getStreamVolume(usedStream)} از ${audio.getStreamMaxVolume(usedStream)}"
            )
        } catch (e: Exception) {
            Report.add(this, "خواندن وضعیت صدا انجام نشد: $e")
        }
    }

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    private fun hangUp(reason: String) {
        hangupAsked = true
        if (Build.VERSION.SDK_INT < 28) {
            Report.add(this, "قطع خودکار در اندروید قدیمی‌تر از 9 پشتیبانی نمی‌شود")
            return
        }
        try {
            val ok = (getSystemService(Context.TELECOM_SERVICE) as TelecomManager).endCall()
            Report.add(this, "درخواست قطع تماس ($reason): $ok")
        } catch (e: Exception) {
            Report.add(this, "خطای قطع تماس: $e")
        }
    }

    private fun readCallLog() {
        try {
            contentResolver.query(
                CallLog.Calls.CONTENT_URI,
                arrayOf(CallLog.Calls.NUMBER, CallLog.Calls.TYPE, CallLog.Calls.DURATION, CallLog.Calls.DATE),
                "${CallLog.Calls.DATE} >= ?",
                arrayOf((startWall - 5000).toString()),
                "${CallLog.Calls.DATE} DESC"
            )?.use { c ->
                while (c.moveToNext()) {
                    if (cleanNumber(c.getString(0).orEmpty()).takeLast(10) != number.takeLast(10)) continue
                    Report.add(this, "سابقه تماس: نوع=${c.getInt(1)}، مدت مکالمه=${c.getLong(2)} ثانیه")
                    return
                }
            }
            Report.add(this, "سابقه تماس: ردیفی برای این تماس پیدا نشد")
        } catch (e: Exception) {
            Report.add(this, "خطای خواندن سابقه تماس: $e")
        }
    }

    @Suppress("DEPRECATION")
    private fun releasePlayer() {
        booster?.release()
        booster = null
        player?.release()
        player = null
        if (oldVolume >= 0) {
            try {
                audio.setStreamVolume(usedStream, oldVolume, 0)
            } catch (e: Exception) {
                Report.add(this, "برگرداندن بلندی صدا انجام نشد: $e")
            }
            oldVolume = -1
        }
    }

    @Suppress("DEPRECATION")
    private fun finishTest() {
        running = false
        handler.removeCallbacksAndMessages(null)
        releasePlayer()
        if (speakerMode == SPEAKER_SYSTEM) {
            if (Build.VERSION.SDK_INT >= 31) audio.clearCommunicationDevice()
            audio.isSpeakerphoneOn = false
        }
        Report.add(this, "===== پایان آزمایش =====")
        stopForeground(true)
        stopSelf()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        releasePlayer()
        super.onDestroy()
    }

    private fun showNotification() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "تماس آزمایشی", NotificationManager.IMPORTANCE_DEFAULT).apply {
                setSound(null, null)
            }
        )
        fun action(title: String, act: String, code: Int): Notification.Action {
            val pi = PendingIntent.getService(
                this, code, Intent(this, CallTestService::class.java).setAction(act),
                PendingIntent.FLAG_IMMUTABLE
            )
            return Notification.Action.Builder(null, title, pi).build()
        }
        val n = Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_phone_call)
            .setContentTitle("تماس آزمایشی پیام‌یار")
            .setContentText("برای پخش یا قطع، اعلان را باز کنید")
            .setOngoing(true)
            .addAction(action("پخش صدا", ACTION_PLAY, 1))
            .addAction(action("قطع تماس", ACTION_HANGUP, 2))
            .build()
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        } else {
            startForeground(1, n)
        }
    }
}

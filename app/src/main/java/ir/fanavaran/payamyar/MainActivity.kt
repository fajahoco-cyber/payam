package ir.fanavaran.payamyar

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.telephony.SubscriptionManager
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast

/** صفحه آزمایشی مرحله ۰. ظاهر کامل برنامه در مرحله ۱ ساخته می‌شود. */
class MainActivity : Activity() {

    private val navy = Color.parseColor("#022279")
    private val navy2 = Color.parseColor("#0A3AB0")
    private val yellow = Color.parseColor("#F5B800")
    private val green = Color.parseColor("#1E9E6A")
    private val red = Color.parseColor("#D64545")
    private val ink = Color.parseColor("#1B2340")
    private val gray = Color.parseColor("#6B7490")
    private val bg = Color.parseColor("#F3F5FA")
    private val line = Color.parseColor("#DDE2EE")

    private var regular: Typeface = Typeface.DEFAULT
    private var bold: Typeface = Typeface.DEFAULT_BOLD

    private lateinit var permissionStatus: TextView
    private lateinit var audioStatus: TextView
    private lateinit var a11yStatus: TextView
    private lateinit var reportView: TextView
    private lateinit var callNumber: EditText
    private lateinit var delayInput: EditText
    private lateinit var callSim: Spinner
    private lateinit var smsSim: Spinner
    private lateinit var speakerGroup: RadioGroup
    private lateinit var startGroup: RadioGroup
    private lateinit var streamGroup: RadioGroup
    private lateinit var boostGroup: RadioGroup
    private lateinit var autoHangup: CheckBox
    private lateinit var smsNumber: EditText
    private lateinit var smsText: EditText

    private var callAccounts: List<PhoneAccountHandle?> = listOf(null)
    private var smsSubs: List<Int?> = listOf(null)
    private var preview: MediaPlayer? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        regular = font("Vazirmatn-Regular.ttf", Typeface.DEFAULT)
        bold = font("Vazirmatn-Bold.ttf", Typeface.DEFAULT_BOLD)
        window.decorView.layoutDirection = View.LAYOUT_DIRECTION_RTL
        setContentView(buildScreen())
    }

    override fun onResume() {
        super.onResume()
        Report.listener = { runOnUiThread { showReport() } }
        refresh()
    }

    override fun onPause() {
        Report.listener = null
        stopPreview()
        super.onPause()
    }

    private fun font(name: String, fallback: Typeface): Typeface = try {
        Typeface.createFromAsset(assets, "fonts/$name")
    } catch (e: Exception) {
        fallback
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    // ---------- ساخت صفحه ----------

    private fun buildScreen(): View {
        val root = column()
        root.setBackgroundColor(bg)

        val header = column()
        header.background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(navy, navy2))
        header.setPadding(dp(20), dp(16), dp(20), dp(16))
        header.addView(label("پیام‌یار (نسخه آزمایشی)", 20f, Color.WHITE, true))
        header.addView(label("فناوران جوان هرمزگان", 13f, yellow))
        root.addView(header)

        val body = column()
        body.setPadding(dp(12), dp(4), dp(12), dp(24))

        card(body, "۱) مجوزها") {
            permissionStatus = label("", 13f, gray)
            it.addView(permissionStatus)
            it.addView(button("درخواست مجوزها", navy2) { askPermissions() })
            it.addView(button("صفحه تنظیمات برنامه", gray) { openAppSettings() })
        }

        card(body, "۲) فایل صوتی") {
            audioStatus = label("", 13f, gray)
            it.addView(audioStatus)
            it.addView(button("انتخاب فایل (mp3 / wav / m4a)", navy2) { pickAudio() })
            it.addView(button("پخش آزمایشی / توقف", green) { togglePreview() })
        }

        card(body, "۳) شناسایی صفحه تماس") {
            a11yStatus = label("", 13f, gray)
            it.addView(a11yStatus)
            it.addView(button("باز کردن تنظیمات دسترسی‌پذیری", navy2) {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            })
        }

        card(body, "۴) تماس آزمایشی") {
            it.addView(label("فقط با شماره‌ای که صاحبش در جریان آزمایش است.", 12f, gray))
            callNumber = input("شماره تلفن", InputType.TYPE_CLASS_PHONE)
            it.addView(callNumber)
            it.addView(label("سیم‌کارت تماس", 13f, ink, true))
            callSim = Spinner(this)
            it.addView(callSim)
            it.addView(label("روشن کردن بلندگو", 13f, ink, true))
            speakerGroup = radios("خودکار با دسترسی‌پذیری", "دستور سیستمی اندروید", "خودم دستی می‌زنم")
            it.addView(speakerGroup)
            it.addView(label("زمان شروع پخش", 13f, ink, true))
            startGroup = radios("بعد از چند ثانیه (عدد زیر)", "وقتی زمان‌سنج مکالمه روی صفحه حرکت کرد")
            it.addView(startGroup)
            delayInput = input("ثانیه", InputType.TYPE_CLASS_NUMBER)
            delayInput.setText("12")
            it.addView(delayInput)
            it.addView(label("مسیر پخش صدا", 13f, ink, true))
            streamGroup = radios("صدای رسانه", "صدای مکالمه")
            it.addView(streamGroup)
            it.addView(label("تقویت صدا", 13f, ink, true))
            boostGroup = radios("بدون تقویت", "متوسط", "زیاد")
            it.addView(boostGroup)
            autoHangup = CheckBox(this).apply {
                text = "بعد از پایان صدا، تماس خودکار قطع شود"
                typeface = regular
                setTextColor(ink)
                isChecked = true
            }
            it.addView(autoHangup)
            it.addView(button("شروع تماس آزمایشی", green) { startCallTest() })
            it.addView(button("پخش صدا همین حالا", navy2) { command(CallTestService.ACTION_PLAY) })
            it.addView(button("قطع تماس / لغو", red) {
                command(CallTestService.ACTION_HANGUP)
            })
        }

        card(body, "۵) پیامک آزمایشی") {
            smsNumber = input("شماره موبایل", InputType.TYPE_CLASS_PHONE)
            it.addView(smsNumber)
            it.addView(label("سیم‌کارت پیامک", 13f, ink, true))
            smsSim = Spinner(this)
            it.addView(smsSim)
            smsText = input("متن پیام", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE)
            smsText.minLines = 3
            it.addView(smsText)
            val counter = label("۰ کاراکتر", 12f, gray)
            it.addView(counter)
            smsText.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    val text = s?.toString().orEmpty()
                    val (parts, _) = Sms.segments(text)
                    counter.text = "${text.length} کاراکتر، $parts بخش پیامک"
                }
            })
            smsText.setText("سلام، این یک پیامک آزمایشی از برنامه پیام‌یار است.")
            it.addView(button("ارسال پیامک آزمایشی", green) { confirmSms() })
        }

        card(body, "۶) گزارش آزمایش") {
            it.addView(button("شناسایی صدای داخل تماس", green) { AudioProbe.run(this) })
            it.addView(button("اشتراک‌گذاری گزارش", navy2) { shareReport() })
            it.addView(button("کپی کل گزارش", navy2) { copyReport() })
            it.addView(button("پاک کردن گزارش", gray) { Report.clear(this) })
            reportView = label("", 11f, ink)
            reportView.setTextIsSelectable(true)
            it.addView(reportView)
        }

        body.addView(label("طراحی و توسعه: فناوران جوان هرمزگان", 12f, gray).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(16), 0, 0)
        })

        val scroll = ScrollView(this)
        scroll.addView(body)
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        return root
    }

    private fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

    private fun card(parent: LinearLayout, title: String, fill: (LinearLayout) -> Unit) {
        val c = column()
        c.background = GradientDrawable().apply {
            setColor(Color.WHITE)
            cornerRadius = dp(16).toFloat()
            setStroke(dp(1), line)
        }
        c.elevation = dp(2).toFloat()
        c.setPadding(dp(14), dp(12), dp(14), dp(12))
        c.addView(label(title, 15f, navy, true))
        fill(c)
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.topMargin = dp(10)
        parent.addView(c, lp)
    }

    private fun label(value: String, size: Float, color: Int, strong: Boolean = false) = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(color)
        typeface = if (strong) bold else regular
        textDirection = View.TEXT_DIRECTION_ANY_RTL
        setPadding(0, dp(3), 0, dp(3))
    }

    private fun button(value: String, color: Int, action: () -> Unit) = Button(this).apply {
        text = value
        typeface = bold
        isAllCaps = false
        setTextColor(Color.WHITE)
        background = GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(12).toFloat()
        }
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)).apply { topMargin = dp(8) }
        setOnClickListener { action() }
    }

    private fun input(hintText: String, type: Int) = EditText(this).apply {
        hint = hintText
        inputType = type
        typeface = regular
        textSize = 15f
        setTextColor(ink)
        textDirection = View.TEXT_DIRECTION_ANY_RTL
    }

    private fun radios(vararg items: String) = RadioGroup(this).apply {
        items.forEachIndexed { index, value ->
            addView(RadioButton(context).apply {
                id = View.generateViewId()
                text = value
                typeface = regular
                setTextColor(ink)
                isChecked = index == 0
            })
        }
    }

    private fun RadioGroup.selected(): Int = indexOfChild(findViewById(checkedRadioButtonId))

    // ---------- وضعیت ----------

    private fun neededPermissions(): List<String> {
        val list = mutableListOf(
            Manifest.permission.CALL_PHONE,
            Manifest.permission.READ_PHONE_STATE,
            Manifest.permission.READ_PHONE_NUMBERS,
            Manifest.permission.READ_CALL_LOG,
            Manifest.permission.SEND_SMS
        )
        if (Build.VERSION.SDK_INT >= 28) list.add(Manifest.permission.ANSWER_PHONE_CALLS)
        if (Build.VERSION.SDK_INT >= 33) list.add(Manifest.permission.POST_NOTIFICATIONS)
        return list
    }

    private fun granted(p: String) = checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED

    private fun refresh() {
        val missing = neededPermissions().filter { !granted(it) }
        permissionStatus.text =
            if (missing.isEmpty()) "همه مجوزها داده شده ✔"
            else "مجوزهای داده‌نشده: " + missing.joinToString("، ") { it.substringAfterLast('.') }
        val audio = CallTestService.audioFile(this)
        audioStatus.text =
            if (audio.exists()) "فایل آماده است (${audio.length() / 1024} کیلوبایت)" else "هنوز فایلی انتخاب نشده"
        a11yStatus.text =
            if (CallScreenService.instance != null) "سرویس شناسایی روشن است ✔"
            else "خاموش است. در تنظیمات دسترسی‌پذیری ← برنامه‌های نصب‌شده، «پیام‌یار: شناسایی صفحه تماس» را روشن کنید."
        loadSims()
        showReport()
    }

    @SuppressLint("MissingPermission")
    private fun loadSims() {
        if (!granted(Manifest.permission.READ_PHONE_STATE)) {
            callAccounts = listOf(null)
            smsSubs = listOf(null)
            fill(callSim, listOf("پیش‌فرض گوشی"))
            fill(smsSim, listOf("پیش‌فرض گوشی"))
            return
        }
        // خطای یک بخش نباید فهرست بخش دیگر را خالی بگذارد
        try {
            val telecom = getSystemService(Context.TELECOM_SERVICE) as TelecomManager
            val accounts = telecom.callCapablePhoneAccounts
            val names = accounts.mapIndexed { i, h ->
                val name = if (granted(Manifest.permission.READ_PHONE_NUMBERS)) telecom.getPhoneAccount(h)?.label else null
                "${i + 1}: ${name ?: "سیم‌کارت"}"
            }
            callAccounts = listOf<PhoneAccountHandle?>(null) + accounts
            fill(callSim, listOf("پیش‌فرض گوشی") + names)
        } catch (e: Exception) {
            callAccounts = listOf(null)
            fill(callSim, listOf("پیش‌فرض گوشی"))
            Report.add(this, "خطای خواندن سیم‌کارت تماس: $e")
        }
        try {
            val subs = (getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE) as SubscriptionManager)
                .activeSubscriptionInfoList.orEmpty()
            smsSubs = listOf<Int?>(null) + subs.map { it.subscriptionId }
            fill(smsSim, listOf("پیش‌فرض گوشی") + subs.map { "سیم ${it.simSlotIndex + 1}: ${it.displayName}" })
        } catch (e: Exception) {
            smsSubs = listOf(null)
            fill(smsSim, listOf("پیش‌فرض گوشی"))
            Report.add(this, "خطای خواندن سیم‌کارت پیامک: $e")
        }
    }

    private fun fill(spinner: Spinner, items: List<String>) {
        val old = spinner.selectedItemPosition
        spinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, items)
        if (old in items.indices) spinner.setSelection(old)
    }

    private fun showReport() {
        val all = Report.read(this)
        reportView.text = if (all.length > 4000) "…\n" + all.takeLast(4000) else all
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

    // ---------- کارها ----------

    private fun askPermissions() {
        val missing = neededPermissions().filter { !granted(it) }
        if (missing.isEmpty()) toast("همه مجوزها داده شده") else requestPermissions(missing.toTypedArray(), 1)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        refresh()
    }

    private fun openAppSettings() {
        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
    }

    private fun pickAudio() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType("audio/*")
        startActivityForResult(intent, 2)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != 2 || resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        try {
            val temp = java.io.File(filesDir, "test_audio.tmp")
            contentResolver.openInputStream(uri)!!.use { input -> temp.outputStream().use { input.copyTo(it) } }
            val target = CallTestService.audioFile(this)
            target.delete()
            check(temp.renameTo(target))
            toast("فایل داخل برنامه کپی شد")
        } catch (e: Exception) {
            Report.add(this, "خطای کپی فایل صوتی: $e")
            toast("کپی فایل انجام نشد")
        }
        refresh()
    }

    private fun togglePreview() {
        if (preview != null) {
            stopPreview()
            return
        }
        val file = CallTestService.audioFile(this)
        if (!file.exists()) return toast("اول فایل صوتی را انتخاب کنید")
        try {
            preview = MediaPlayer().apply {
                setDataSource(file.absolutePath)
                setOnCompletionListener { stopPreview() }
                prepare()
                start()
            }
        } catch (e: Exception) {
            stopPreview()
            Report.add(this, "خطای پخش آزمایشی: $e")
            toast("این فایل پخش نشد")
        }
    }

    private fun stopPreview() {
        preview?.release()
        preview = null
    }

    @SuppressLint("MissingPermission")
    private fun startCallTest() {
        val number = cleanNumber(callNumber.text.toString())
        val speaker = speakerGroup.selected()
        val waitTimer = startGroup.selected() == 1
        if (neededPermissions().any { !granted(it) && it != Manifest.permission.POST_NOTIFICATIONS && it != Manifest.permission.READ_PHONE_NUMBERS }) {
            return toast("اول مجوزها را بدهید")
        }
        if (number.length < 3) return toast("شماره را وارد کنید")
        if (!CallTestService.audioFile(this).exists()) return toast("اول فایل صوتی را انتخاب کنید")
        if (CallScreenService.instance == null && (waitTimer || speaker == CallTestService.SPEAKER_ACCESSIBILITY)) {
            return toast("برای این انتخاب باید سرویس شناسایی (بخش ۳) روشن باشد")
        }
        stopPreview()
        val service = Intent(this, CallTestService::class.java)
            .setAction(CallTestService.ACTION_START)
            .putExtra(CallTestService.EXTRA_NUMBER, number)
            .putExtra(CallTestService.EXTRA_SPEAKER, speaker)
            .putExtra(CallTestService.EXTRA_WAIT_TIMER, waitTimer)
            .putExtra(CallTestService.EXTRA_DELAY, latinDigits(delayInput.text.toString()).toIntOrNull() ?: 12)
            .putExtra(CallTestService.EXTRA_VOICE_STREAM, streamGroup.selected() == 1)
            .putExtra(CallTestService.EXTRA_AUTO_HANGUP, autoHangup.isChecked)
            .putExtra(CallTestService.EXTRA_BOOST_DB, intArrayOf(0, 10, 20).getOrElse(boostGroup.selected()) { 0 })
        try {
            startForegroundService(service)
            val extras = Bundle()
            callAccounts.getOrNull(callSim.selectedItemPosition)?.let {
                extras.putParcelable(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, it)
            }
            (getSystemService(Context.TELECOM_SERVICE) as TelecomManager)
                .placeCall(Uri.fromParts("tel", number, null), extras)
        } catch (e: Exception) {
            Report.add(this, "ناموفق: شروع تماس: $e")
            command(CallTestService.ACTION_CANCEL)
        }
    }

    private fun command(action: String) {
        try {
            startService(Intent(this, CallTestService::class.java).setAction(action))
        } catch (e: Exception) {
            Report.add(this, "دستور اجرا نشد: $e")
        }
    }

    private fun confirmSms() {
        if (!granted(Manifest.permission.SEND_SMS)) return toast("اول مجوز پیامک را بدهید")
        val number = cleanNumber(smsNumber.text.toString())
        val text = smsText.text.toString()
        if (number.length < 3 || text.isBlank()) return toast("شماره و متن را وارد کنید")
        AlertDialog.Builder(this)
            .setTitle("ارسال پیامک")
            .setMessage("به $number ارسال شود؟ هزینه آن از سیم‌کارت کم می‌شود.")
            .setPositiveButton("ارسال") { _, _ ->
                Sms.send(this, number, text, smsSubs.getOrNull(smsSim.selectedItemPosition))
            }
            .setNegativeButton("انصراف", null)
            .show()
    }

    private fun shareReport() {
        val send = Intent(Intent.ACTION_SEND)
            .setType("text/plain")
            .putExtra(Intent.EXTRA_TEXT, Report.read(this).takeLast(100_000))
        startActivity(Intent.createChooser(send, "اشتراک‌گذاری گزارش"))
    }

    private fun copyReport() {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("report", Report.read(this).takeLast(100_000)))
        toast("کپی شد")
    }
}

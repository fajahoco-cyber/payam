package ir.fanavaran.payamyar

import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView

/** صفحه اصلی با چهار بخش و منوی پایین. */
class MainActivity : BaseActivity() {

    private class Tab(val title: String, val icon: Int)

    private val tabs = listOf(
        Tab("خانه", R.drawable.ic_home),
        Tab("مخاطبین", R.drawable.ic_contacts),
        Tab("گزارش‌ها", R.drawable.ic_reports),
        Tab("تنظیمات", R.drawable.ic_settings)
    )

    private lateinit var content: LinearLayout
    private lateinit var scroll: ScrollView
    private lateinit var nav: LinearLayout
    private var current = 0
    private lateinit var body: FrameLayout
    private lateinit var contactsScreen: ContactsScreen

    private var failedCount = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.navigationBarColor = ui.p.card
        if (!ui.p.dark) {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        }
        current = savedInstanceState?.getInt("tab") ?: 0

        val root = ui.column()
        root.setBackgroundColor(ui.p.bg)
        root.addView(mainHeader())
        content = ui.column()
        content.setPadding(ui.dp(14), ui.dp(2), ui.dp(14), ui.dp(20))
        scroll = ScrollView(this)
        scroll.isFillViewport = true
        scroll.addView(content)
        body = FrameLayout(this)
        body.addView(scroll)
        root.addView(body, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        contactsScreen = ContactsScreen(this, ui)
        nav = ui.row()
        nav.background = GradientDrawable().apply {
            setColor(ui.p.card)
            val r = ui.dp(24).toFloat()
            cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
        }
        nav.elevation = ui.dp(12).toFloat()
        nav.setPadding(ui.dp(8), ui.dp(8), ui.dp(8), ui.dp(8))
        root.addView(nav, ui.full())
        setContentView(root)
        show(current)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("tab", current)
    }

    private fun mainHeader(): View {
        val bar = ui.row()
        bar.gravity = Gravity.CENTER_VERTICAL
        bar.background = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(ui.p.headerTop, ui.p.headerBottom)
        )
        bar.setPadding(ui.dp(18), ui.dp(14), ui.dp(18), ui.dp(16))
        val icon = ImageView(this)
        icon.setImageResource(R.mipmap.ic_launcher)
        bar.addView(icon, LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)))
        val titles = ui.column()
        titles.setPadding(ui.dp(12), 0, ui.dp(12), 0)
        titles.addView(ui.text(getString(R.string.app_name), 20f, Color.WHITE, true))
        titles.addView(ui.text("فناوران جوان هرمزگان", 13f, ui.p.yellow))
        bar.addView(titles)
        return bar
    }

    override fun refresh() {
        // فهرست مخاطبین وضعیت انتخاب خودش را نگه می‌دارد
        if (::nav.isInitialized && current != 1) show(current, keepScroll = true) else if (::nav.isInitialized) drawNav()
    }

    override fun onChanged() {
        // فرم تنظیمات هنگام ارسال پیامک‌ها دوباره ساخته نمی‌شود تا نوشته‌ها پاک نشود
        if (current == 3) drawNav() else refresh()
    }

    override fun onResume() {
        Store(this).markStale(System.currentTimeMillis())
        super.onResume()
        val next = Scheduler.nextTime(this)
        if (next != null && next <= System.currentTimeMillis() + 1000 && Engine.canSend(this)) SendService.start(this)
        else Scheduler.arm(this)
    }

    private fun show(index: Int, keepScroll: Boolean = false) {
        current = index
        content.removeAllViews()
        // بخش مخاطبین فهرست اسکرول‌شونده خودش را دارد
        if (body.childCount > 1) body.removeViewAt(1)
        scroll.visibility = if (index == 1) View.GONE else View.VISIBLE
        when (index) {
            0 -> home()
            1 -> body.addView(contactsScreen.view())
            2 -> reports()
            else -> settings()
        }
        if (!keepScroll) scroll.scrollTo(0, 0)
        drawNav()
    }

    private fun drawNav() {
        nav.removeAllViews()
        failedCount = Store(this).count(Status.FAILED, Status.UNKNOWN)
        tabs.forEachIndexed { i, tab ->
            val active = i == current
            val color = if (active) ui.p.primary else ui.p.gray
            val item = ui.column()
            item.gravity = Gravity.CENTER_HORIZONTAL
            item.setOnClickListener { show(i) }

            val holder = FrameLayout(this)
            val pill = FrameLayout(this)
            if (active) pill.background = ui.shape((ui.p.primary and 0x00FFFFFF) or 0x2A000000, 16)
            val icon = ImageView(this)
            icon.setImageResource(tab.icon)
            icon.imageTintList = ColorStateList.valueOf(color)
            pill.addView(icon, FrameLayout.LayoutParams(ui.dp(24), ui.dp(24), Gravity.CENTER))
            holder.addView(pill, FrameLayout.LayoutParams(ui.dp(60), ui.dp(32), Gravity.CENTER))
            if (i == 2 && failedCount > 0) {
                val badge: TextView = ui.text(if (failedCount > 99) "99+" else "$failedCount", 10f, Color.WHITE, true)
                badge.background = ui.shape(ui.p.red, 10)
                badge.gravity = Gravity.CENTER
                badge.minWidth = ui.dp(18)
                badge.setPadding(ui.dp(4), 0, ui.dp(4), 0)
                holder.addView(badge, FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ui.dp(18), Gravity.TOP or Gravity.END))
            }
            item.addView(holder, LinearLayout.LayoutParams(ui.dp(72), ui.dp(36)))
            val label = ui.text(tab.title, 12f, color, active)
            label.gravity = Gravity.CENTER
            item.addView(label)
            nav.addView(item, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
    }

    // ---------- خانه ----------

    private fun home() {
        val db = Db.get(this)
        val store = Store(this)
        val config = Config(this)
        val sent = store.count(Status.SENT, Status.DELIVERED)
        val bad = store.count(Status.FAILED, Status.UNKNOWN)
        val waiting = store.count(Status.PENDING, Status.SENDING)
        val first = ui.row()
        stat(first, "مخاطبین", "${db.total()}", ui.p.primary)
        stat(first, "زمان‌بندی فعال", "${store.activeJobs()}", ui.p.amber)
        content.addView(first, ui.full(top = 12))
        val second = ui.row()
        stat(second, "پیامک موفق", "$sent", ui.p.green)
        stat(second, "ناموفق / بررسی", "$bad", ui.p.red)
        content.addView(second, ui.full(top = 10))

        val progress = ui.card(content, "پیشرفت ارسال")
        val active = store.runs().filter { it.waiting > 0 }
        val total = active.sumOf { it.total - it.counts[Status.CANCELLED] }
        val bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal)
        bar.max = maxOf(1, total)
        bar.progress = total - active.sumOf { it.waiting }
        bar.progressTintList = ColorStateList.valueOf(ui.p.green)
        progress.addView(bar, ui.full(top = 6))
        progress.addView(ui.text(
            if (total == 0) "پیامی در صف نیست" else "${bar.progress} از $total انجام شده، $waiting در انتظار", 12f, ui.p.gray))

        val status = ui.card(content, "وضعیت فعلی")
        val next = Scheduler.nextTime(this)
        status.addView(ui.text(
            when {
                config.paused -> "ارسال متوقف است"
                next == null -> "فعال؛ کاری در صف نیست"
                next <= System.currentTimeMillis() + 90_000 -> "در حال ارسال"
                else -> "فعال؛ کار بعدی: ${Jalali.format(next)}"
            }, 14f, if (config.paused) ui.p.red else ui.p.green, true))
        if (!Engine.canSend(this) && (waiting > 0 || store.activeJobs() > 0)) {
            status.addView(ui.text("مجوز ارسال پیامک داده نشده است.", 12f, ui.p.red))
            status.addView(ui.button("درخواست مجوز", ui.p.primary, 40) {
                requestPermissions(missingSmsPermissions(this).toTypedArray(), 1)
            })
        }
        if (store.activeJobs() > 0 && (!Scheduler.canExact(this) || !SmsSettings.batteryExempt(this))) {
            status.addView(ui.text("برای ارسال به‌موقع، در تنظیمات «آلارم دقیق» و «استثنای باتری» را فعال کنید.", 12f, ui.p.amber))
        }
        val toggle = ui.button(if (config.paused) "شروع ارسال" else "توقف ارسال", if (config.paused) ui.p.green else ui.p.red, 60) {
            config.paused = !config.paused
            if (config.paused) {
                stopService(Intent(this, SendService::class.java))
                Scheduler.arm(this)
            } else if (Engine.canSend(this)) {
                SendService.start(this)
            } else {
                requestPermissions(missingSmsPermissions(this).toTypedArray(), 1)
                Scheduler.arm(this)
            }
            show(0, keepScroll = true)
        }
        toggle.textSize = 18f
        status.addView(toggle)

        content.addView(ui.button("پیام جدید", ui.p.primary, 54) { startActivity(Intent(this, ComposeActivity::class.java)) })
        content.addView(ui.button("پیامک‌های زمان‌بندی‌شده", ui.p.primary) { startActivity(Intent(this, JobsActivity::class.java)) })

        val results = ui.card(content, "آخرین نتایج")
        val recent = store.recent(5)
        if (recent.isEmpty()) results.addView(ui.text("هنوز نتیجه‌ای ثبت نشده است.", 13f, ui.p.gray))
        for (m in recent) {
            val line = ui.row()
            line.addView(ui.text(m.name.ifEmpty { m.phone }, 13f),
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            line.addView(ui.text(Status.NAMES[m.status], 12f, statusColor(ui, m.status), true))
            results.addView(line, ui.full(top = 4))
        }

        val footer = ui.text("طراحی و توسعه: فناوران جوان هرمزگان", 12f, ui.p.gray)
        footer.gravity = Gravity.CENTER
        footer.setPadding(0, ui.dp(18), 0, 0)
        content.addView(footer, ui.full())
    }

    private fun stat(row: LinearLayout, title: String, value: String, color: Int) {
        val box = ui.column()
        box.background = ui.shape(ui.p.card, 16).apply { setStroke(ui.dp(1), ui.p.line) }
        box.elevation = ui.dp(2).toFloat()
        box.setPadding(ui.dp(14), ui.dp(10), ui.dp(14), ui.dp(10))
        box.addView(ui.text(value, 24f, color, true))
        box.addView(ui.text(title, 12f, ui.p.gray))
        val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        lp.setMargins(ui.dp(4), 0, ui.dp(4), 0)
        row.addView(box, lp)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data ?: return
        if (resultCode == RESULT_OK) contactsScreen.onResult(requestCode, uri)
    }

    // ---------- گزارش‌ها ----------

    private fun reports() {
        val runs = Store(this).runs()
        content.addView(ui.button("همه پیامک‌ها: جست‌وجو، فیلتر و خروجی", ui.p.primary) {
            startActivity(Intent(this, RunActivity::class.java))
        })
        if (runs.isEmpty()) ui.card(content).addView(ui.text("هنوز ارسالی انجام نشده است.", 13f, ui.p.gray))
        for (run in runs.take(100)) {
            val card = ui.card(content, run.title)
            card.addView(ui.text(Jalali.format(run.created), 12f, ui.p.gray))
            card.addView(statusBar(ui, run.counts),
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(10)).apply { topMargin = ui.dp(6) })
            card.addView(ui.text(
                "کل ${run.total}  •  موفق ${run.ok}  •  ناموفق ${run.bad}  •  در انتظار ${run.waiting}", 12f))
            card.setOnClickListener { startActivity(Intent(this, RunActivity::class.java).putExtra("run", run.id)) }
        }
    }

    // ---------- تنظیمات ----------

    private fun settings() {
        val look = ui.card(content, "ظاهر برنامه")
        val group = RadioGroup(this)
        val selected = Palette.mode(this)
        listOf("هماهنگ با گوشی", "روشن", "تیره").forEachIndexed { mode, title ->
            val radio = RadioButton(this)
            radio.id = View.generateViewId()
            radio.text = title
            radio.typeface = ui.regular
            radio.setTextColor(ui.p.ink)
            radio.buttonTintList = ColorStateList.valueOf(ui.p.primary)
            radio.isChecked = mode == selected
            radio.setOnClickListener {
                if (mode != Palette.mode(this)) {
                    Palette.setMode(this, mode)
                    recreate()
                }
            }
            group.addView(radio)
        }
        look.addView(group)

        SmsSettings.add(this, ui, content) { show(3) }

        val test = ui.card(content, "آزمایش تماس و پیامک")
        test.addView(ui.text("صفحه آزمایشی مرحله ۰ و شناسایی صفحه تماس.", 13f, ui.p.gray))
        test.addView(ui.button("باز کردن صفحه آزمایش", ui.p.primary) {
            startActivity(Intent(this, TestActivity::class.java))
        })

        val about = ui.card(content, "درباره")
        val line = ui.row()
        line.gravity = Gravity.CENTER_VERTICAL
        val icon = ImageView(this)
        icon.setImageResource(R.mipmap.ic_launcher)
        line.addView(icon, LinearLayout.LayoutParams(ui.dp(56), ui.dp(56)))
        val info = ui.column()
        info.setPadding(ui.dp(12), 0, ui.dp(12), 0)
        info.addView(ui.text(getString(R.string.app_name), 16f, ui.p.ink, true))
        @Suppress("DEPRECATION")
        val version = packageManager.getPackageInfo(packageName, 0).versionName
        info.addView(ui.text("نسخه $version", 13f, ui.p.gray))
        info.addView(ui.text("سازنده: فناوران جوان هرمزگان", 13f, ui.p.gray))
        line.addView(info)
        about.addView(line, ui.full(top = 8))
    }
}

package ir.fanavaran.payamyar

import android.app.Activity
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
class MainActivity : Activity() {

    private class Tab(val title: String, val icon: Int)

    private val tabs = listOf(
        Tab("خانه", R.drawable.ic_home),
        Tab("مخاطبین", R.drawable.ic_contacts),
        Tab("گزارش‌ها", R.drawable.ic_reports),
        Tab("تنظیمات", R.drawable.ic_settings)
    )

    private lateinit var ui: Ui
    private lateinit var content: LinearLayout
    private lateinit var scroll: ScrollView
    private lateinit var nav: LinearLayout
    private var current = 0
    private lateinit var body: FrameLayout
    private lateinit var contactsScreen: ContactsScreen

    /** تعداد موارد ناموفق؛ از مرحله ارسال پیامک مقدار واقعی می‌گیرد. */
    private val failedCount = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        setTheme(if (Palette.of(this).dark) R.style.AppTheme_Dark else R.style.AppTheme)
        super.onCreate(savedInstanceState)
        ui = Ui(this)
        window.statusBarColor = ui.p.headerTop
        window.navigationBarColor = ui.p.card
        if (!ui.p.dark) {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        }
        window.decorView.layoutDirection = View.LAYOUT_DIRECTION_RTL
        current = savedInstanceState?.getInt("tab") ?: 0

        val root = ui.column()
        root.setBackgroundColor(ui.p.bg)
        root.addView(header())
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

    private fun header(): View {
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

    private fun show(index: Int) {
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
        scroll.scrollTo(0, 0)
        drawNav()
    }

    private fun drawNav() {
        nav.removeAllViews()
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
        val first = ui.row()
        val db = Db.get(this)
        stat(first, "مخاطبین", "${db.total()}", ui.p.primary)
        stat(first, "ارسال نشود", "${db.blockedCount()}", ui.p.amber)
        content.addView(first, ui.full(top = 12))
        val second = ui.row()
        stat(second, "پیامک ارسال‌شده", "۰", ui.p.green)
        stat(second, "ناموفق", "۰", ui.p.red)
        content.addView(second, ui.full(top = 10))

        val progress = ui.card(content, "پیشرفت ارسال")
        val bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal)
        bar.max = 100
        bar.progress = 0
        bar.progressTintList = ColorStateList.valueOf(ui.p.green)
        progress.addView(bar, ui.full(top = 6))
        progress.addView(ui.text("هنوز ارسالی انجام نشده", 12f, ui.p.gray))

        val status = ui.card(content, "وضعیت فعلی")
        status.addView(ui.text("مخاطبین آماده است. پیامک زمان‌بندی‌شده در مرحله بعد فعال می‌شود.", 13f, ui.p.gray))
        val start = ui.button("شروع", ui.p.green, 60) {}
        start.textSize = 18f
        start.isEnabled = false
        start.alpha = 0.45f
        status.addView(start)

        val results = ui.card(content, "آخرین نتایج")
        results.addView(ui.text("هنوز نتیجه‌ای ثبت نشده است.", 13f, ui.p.gray))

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
        val c = ui.card(content, "گزارش‌ها")
        c.addView(ui.text("گزارش پیامک‌ها بعد از ساخت بخش پیامک اینجا نمایش داده می‌شود.", 13f, ui.p.gray))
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

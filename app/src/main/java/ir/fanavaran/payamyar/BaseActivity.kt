package ir.fanavaran.payamyar

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.telephony.SubscriptionManager
import android.text.InputType
import android.view.View
import android.widget.ArrayAdapter
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.Spinner
import android.widget.Toast

/** پایه مشترک صفحه‌ها: تم، سرتیتر و تازه‌سازی هنگام تغییر وضعیت پیام‌ها. */
abstract class BaseActivity : Activity() {
    protected lateinit var ui: Ui

    private val changes = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = onChanged()
    }

    protected open fun refresh() {}

    protected open fun onChanged() = refresh()

    override fun onCreate(savedInstanceState: Bundle?) {
        setTheme(if (Palette.of(this).dark) R.style.AppTheme_Dark else R.style.AppTheme)
        super.onCreate(savedInstanceState)
        ui = Ui(this)
        window.statusBarColor = ui.p.headerTop
        window.decorView.layoutDirection = View.LAYOUT_DIRECTION_RTL
    }

    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    override fun onResume() {
        super.onResume()
        val filter = IntentFilter(QueueReceiver.CHANGED)
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(changes, filter, Context.RECEIVER_NOT_EXPORTED)
        else registerReceiver(changes, filter)
        refresh()
    }

    override fun onPause() {
        unregisterReceiver(changes)
        super.onPause()
    }

    protected fun header(title: String): View {
        val bar = ui.column()
        bar.background = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(ui.p.headerTop, ui.p.headerBottom)
        )
        bar.setPadding(ui.dp(20), ui.dp(14), ui.dp(20), ui.dp(14))
        bar.addView(ui.text(title, 19f, Color.WHITE, true))
        bar.addView(ui.text("فناوران جوان هرمزگان", 12f, ui.p.yellow))
        return bar
    }

    fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()
}

fun Ui.field(c: Context, hintText: String, value: String, type: Int = InputType.TYPE_CLASS_TEXT) = EditText(c).apply {
    hint = hintText
    inputType = type
    setText(value)
    textSize = 14f
    typeface = regular
    setTextColor(p.ink)
    setHintTextColor(p.gray)
    textDirection = View.TEXT_DIRECTION_ANY_RTL
}

fun Ui.check(c: Context, title: String, checked: Boolean) = CheckBox(c).apply {
    text = title
    typeface = regular
    setTextColor(p.ink)
    buttonTintList = ColorStateList.valueOf(p.primary)
    isChecked = checked
}

fun Ui.radios(c: Context, items: List<String>, selected: Int, changed: (Int) -> Unit) = RadioGroup(c).apply {
    items.forEachIndexed { index, title ->
        val radio = RadioButton(c)
        radio.id = View.generateViewId()
        radio.text = title
        radio.typeface = regular
        radio.setTextColor(p.ink)
        radio.buttonTintList = ColorStateList.valueOf(p.primary)
        addView(radio)
        if (index == selected) check(radio.id)
    }
    setOnCheckedChangeListener { group, id -> changed(group.indexOfChild(group.findViewById(id))) }
}

fun Ui.spinner(c: Context, items: List<String>, selected: Int) = Spinner(c).apply {
    adapter = ArrayAdapter(c, android.R.layout.simple_spinner_dropdown_item, items)
    if (selected in items.indices) setSelection(selected)
}

/** فهرست سیم‌کارت‌ها برای پیامک؛ اولین مورد همیشه پیش‌فرض گوشی است. */
@SuppressLint("MissingPermission")
fun smsSims(c: Context): List<Pair<Int, String>> {
    val list = mutableListOf(-1 to "پیش‌فرض گوشی")
    if (c.checkSelfPermission(Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) return list
    try {
        (c.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE) as SubscriptionManager)
            .activeSubscriptionInfoList.orEmpty()
            .forEach { list.add(it.subscriptionId to "سیم ${it.simSlotIndex + 1}: ${it.displayName}") }
    } catch (e: Exception) {
        Report.add(c, "خطای خواندن سیم‌کارت پیامک: $e")
    }
    return list
}

fun missingSmsPermissions(c: Context): List<String> {
    val needed = mutableListOf(Manifest.permission.SEND_SMS, Manifest.permission.READ_PHONE_STATE)
    if (Build.VERSION.SDK_INT >= 33) needed.add(Manifest.permission.POST_NOTIFICATIONS)
    return needed.filter { c.checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
}

fun LinearLayout.addAll(vararg views: View) = views.forEach { addView(it) }

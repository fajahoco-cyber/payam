package ir.fanavaran.payamyar

import android.app.AlertDialog
import android.content.ClipData
import android.content.Intent
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.BaseAdapter
import android.widget.LinearLayout
import android.widget.ListView
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** گزارش یک نوبت ارسال؛ با runId برابر صفر، همه پیام‌ها. */
class RunActivity : BaseActivity() {

    private lateinit var store: Store
    private var runId = 0L
    private var filter = -1
    private var query = ""
    private var all: List<Message> = emptyList()
    private var shown: List<Message> = emptyList()
    private lateinit var summary: LinearLayout
    private lateinit var info: android.widget.TextView

    private val adapter = object : BaseAdapter() {
        override fun getCount() = shown.size
        override fun getItem(position: Int) = shown[position]
        override fun getItemId(position: Int) = shown[position].id
        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val m = shown[position]
            val outer = ui.column()
            outer.setPadding(ui.dp(14), ui.dp(4), ui.dp(14), ui.dp(4))
            val box = ui.row()
            box.gravity = Gravity.CENTER_VERTICAL
            box.background = ui.shape(ui.p.card, 14).apply { setStroke(ui.dp(1), ui.p.line) }
            box.setPadding(ui.dp(14), ui.dp(8), ui.dp(14), ui.dp(8))
            val texts = ui.column()
            texts.addView(ui.text(m.name.ifEmpty { m.phone }, 14f, ui.p.ink, true))
            texts.addView(ui.text("${m.phone}   ${if (m.sentAt > 0) Jalali.format(m.sentAt) else ""}", 12f, ui.p.gray))
            if (m.error.isNotEmpty()) texts.addView(ui.text(m.error, 11f, ui.p.amber))
            box.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            box.addView(ui.text(Status.NAMES[m.status], 12f, statusColor(ui, m.status), true))
            outer.addView(box, ui.full())
            return outer
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = Store(this)
        runId = intent.getLongExtra("run", 0)
        val root = ui.column()
        root.setBackgroundColor(ui.p.bg)
        root.addView(header(if (runId == 0L) "همه پیامک‌ها" else store.run(runId)?.title ?: "گزارش"))
        val top = ui.column()
        top.setPadding(ui.dp(14), 0, ui.dp(14), ui.dp(4))
        summary = ui.column()
        top.addView(summary)

        val buttons = ui.row()
        fun add(title: String, color: Int, action: () -> Unit) {
            val b = ui.button(title, color, 40, action)
            b.textSize = 12f
            b.setPadding(0, 0, 0, 0)
            val lp = LinearLayout.LayoutParams(0, ui.dp(40), 1f)
            lp.setMargins(ui.dp(2), ui.dp(8), ui.dp(2), 0)
            buttons.addView(b, lp)
        }
        add("خروجی", ui.p.primary) { exportMenu() }
        if (runId != 0L) {
            add("تلاش مجدد", ui.p.green) { retry() }
            add("لغو انتظار", ui.p.amber) {
                ask("پیام‌های در انتظار این نوبت لغو شوند؟") { store.cancel(runId); Scheduler.arm(this) }
            }
            add("حذف", ui.p.red) {
                ask("این گزارش و پیام‌های در انتظارش حذف شود؟") {
                    store.deleteRun(runId)
                    Scheduler.arm(this)
                    finish()
                }
            }
        }
        top.addView(buttons)
        val spinner = ui.spinner(this, listOf("همه وضعیت‌ها") + Status.NAMES, 0)
        spinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                filter = position - 1
                apply()
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
        val search = ui.field(this, "جست‌وجوی نام یا شماره", "")
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) {
                query = s?.toString().orEmpty().trim()
                apply()
            }
        })
        info = ui.text("", 12f, ui.p.gray)
        top.addAll(spinner, search, info)
        root.addView(top)
        val list = ListView(this)
        list.divider = ColorDrawable(0)
        list.dividerHeight = 0
        list.adapter = adapter
        list.setOnItemClickListener { _, _, position, _ -> shown.getOrNull(position)?.let { details(it) } }
        root.addView(list, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
    }

    private fun runs() = store.runs().filter { runId == 0L || it.id == runId }

    override fun refresh() {
        store.markStale(System.currentTimeMillis())
        all = if (runId == 0L) store.runs().flatMap { store.messages(it.id) } else store.messages(runId)
        summary.removeAllViews()
        val counts = IntArray(Status.NAMES.size)
        all.forEach { counts[it.status]++ }
        val card = ui.card(summary)
        card.addView(statusBar(ui, counts), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(10)))
        card.addView(ui.text(
            "کل ${all.size}  •  تحویل ${counts[Status.DELIVERED]}  •  ارسال ${counts[Status.SENT]}  •  " +
                "ناموفق ${counts[Status.FAILED] + counts[Status.UNKNOWN]}  •  " +
                "در انتظار ${counts[Status.PENDING] + counts[Status.SENDING]}  •  لغو ${counts[Status.CANCELLED]}", 12f
        ))
        apply()
    }

    private fun apply() {
        if (!::info.isInitialized) return
        val q = latinDigits(query)
        shown = all.filter {
            (filter < 0 || it.status == filter) && (query.isEmpty() || it.name.contains(query) || it.phone.contains(q))
        }
        info.text = "${shown.size} مورد"
        adapter.notifyDataSetChanged()
    }

    private fun details(m: Message) {
        AlertDialog.Builder(this)
            .setTitle(m.name.ifEmpty { m.phone })
            .setMessage(
                "${m.phone}\nوضعیت: ${Status.NAMES[m.status]}\nزمان ارسال: ${Jalali.format(m.sentAt)}\n" +
                    "بخش‌ها: ${m.parts}، تلاش: ${m.attempts}\n${m.error}\n\n${m.text}"
            )
            .setPositiveButton("بستن", null)
            .show()
    }

    private fun ask(question: String, yes: () -> Unit) {
        AlertDialog.Builder(this)
            .setMessage(question)
            .setPositiveButton("بله") { _, _ -> yes(); if (!isFinishing) refresh() }
            .setNegativeButton("خیر", null)
            .show()
    }

    private fun retry() {
        val bad = all.count { it.status == Status.FAILED || it.status == Status.UNKNOWN }
        if (bad == 0) return toast("مورد ناموفقی وجود ندارد")
        ask("$bad پیام دوباره ارسال شود؟ موارد «نیازمند بررسی» شاید قبلاً رسیده باشند و تکراری شوند.") {
            Config(this).paused = false
            store.retry(runId)
            SendService.start(this)
        }
    }

    private fun exportMenu() {
        if (shown.isEmpty()) return toast("چیزی برای خروجی نیست")
        AlertDialog.Builder(this)
            .setTitle("خروجی ${shown.size} مورد")
            .setItems(arrayOf("اشتراک‌گذاری Excel", "اشتراک‌گذاری CSV", "ذخیره Excel روی گوشی", "ذخیره CSV روی گوشی")) { _, w ->
                try {
                    val excel = w == 0 || w == 2
                    val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
                    val dir = ExportProvider.folder(this)
                    dir.listFiles()?.forEach { it.delete() }
                    val file = File(dir, "report-$stamp.${if (excel) "xlsx" else "csv"}")
                    file.writeBytes(if (excel) ReportExport.xlsx(runs(), shown) else ReportExport.csv(shown))
                    if (w < 2) share(file) else save(file)
                } catch (e: Exception) {
                    toast("ساخت خروجی انجام نشد: ${e.message}")
                }
            }
            .show()
    }

    private fun share(file: File) {
        val uri = ExportProvider.uri(this, file)
        val send = Intent(Intent.ACTION_SEND)
            .setType(ExportProvider.mime(file.name))
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = ClipData.newRawUri(file.name, uri)
        startActivity(Intent.createChooser(send, "اشتراک‌گذاری"))
    }

    private fun save(file: File) {
        startActivityForResult(
            Intent(Intent.ACTION_CREATE_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType(ExportProvider.mime(file.name))
                .putExtra(Intent.EXTRA_TITLE, file.name), 31
        )
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data ?: return
        if (requestCode != 31 || resultCode != RESULT_OK) return
        try {
            val file = ExportProvider.folder(this).listFiles()!!.maxByOrNull { it.lastModified() }!!
            contentResolver.openOutputStream(uri)!!.use { out -> file.inputStream().use { it.copyTo(out) } }
            toast("ذخیره شد")
        } catch (e: Exception) {
            toast("ذخیره انجام نشد: ${e.message}")
        }
    }
}

fun statusColor(ui: Ui, status: Int) = when (status) {
    Status.DELIVERED, Status.SENT -> ui.p.green
    Status.FAILED -> ui.p.red
    Status.UNKNOWN -> ui.p.amber
    Status.SENDING -> ui.p.primary
    else -> ui.p.gray
}

/** نوار رنگی سهم هر وضعیت. */
fun statusBar(ui: Ui, counts: IntArray): View {
    val bar = ui.row()
    bar.background = ui.shape(ui.p.line, 6)
    bar.clipToOutline = true
    val parts = listOf(
        counts[Status.DELIVERED] to ui.p.green,
        counts[Status.SENT] to ((ui.p.green and 0x00FFFFFF) or 0x99000000.toInt()),
        counts[Status.FAILED] to ui.p.red,
        counts[Status.UNKNOWN] to ui.p.amber,
        counts[Status.CANCELLED] to ui.p.gray,
        (counts[Status.PENDING] + counts[Status.SENDING]) to ui.p.line
    )
    val context = bar.context
    for ((n, color) in parts) {
        if (n == 0) continue
        val segment = View(context)
        segment.setBackgroundColor(color)
        bar.addView(segment, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, n.toFloat()))
    }
    return bar
}

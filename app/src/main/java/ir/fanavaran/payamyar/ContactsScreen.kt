package ir.fanavaran.payamyar

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.BaseAdapter
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.concurrent.thread

/** بخش مخاطبین: فهرست، جست‌وجو، گروه، ورود و خروجی. */
class ContactsScreen(private val activity: Activity, private val ui: Ui) {

    companion object {
        const val PICK_FILE = 20
        const val SAVE_FILE = 21
        private val HEADER = listOf("نام و نام خانوادگی", "شماره تلفن")
    }

    private val db = Db.get(activity)
    private var query = ""
    private var group: String? = null
    private var shown: List<Contact> = emptyList()
    private val selected = LinkedHashSet<Long>()
    private var selecting = false
    private var filling = false

    private lateinit var info: TextView
    private lateinit var groupSpinner: Spinner
    private lateinit var selectionBar: LinearLayout
    private var groupNames: List<String> = emptyList()

    private val adapter = object : BaseAdapter() {
        override fun getCount() = shown.size
        override fun getItem(position: Int) = shown[position]
        override fun getItemId(position: Int) = shown[position].id
        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val item = shown[position]
            val outer = ui.column()
            outer.setPadding(ui.dp(14), ui.dp(4), ui.dp(14), ui.dp(4))
            val box = ui.row()
            box.gravity = Gravity.CENTER_VERTICAL
            box.background = ui.shape(ui.p.card, 14).apply { setStroke(ui.dp(1), ui.p.line) }
            box.setPadding(ui.dp(14), ui.dp(8), ui.dp(14), ui.dp(8))
            if (selecting) {
                val check = CheckBox(activity)
                check.isChecked = item.id in selected
                check.isClickable = false
                check.isFocusable = false
                check.buttonTintList = ColorStateList.valueOf(ui.p.primary)
                box.addView(check)
            }
            val texts = ui.column()
            texts.addView(ui.text(item.name.ifEmpty { "(بدون نام)" }, 15f, ui.p.ink, true))
            texts.addView(ui.text(item.phone, 13f, ui.p.gray))
            box.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            val tags = ui.column()
            if (item.group.isNotEmpty()) tags.addView(ui.text(item.group, 12f, ui.p.primary))
            if (item.blocked) tags.addView(ui.text("ارسال نشود", 12f, ui.p.red, true))
            box.addView(tags)
            outer.addView(box, ui.full())
            return outer
        }
    }

    fun view(): View {
        val root = ui.column()
        val top = ui.column()
        top.setPadding(ui.dp(14), ui.dp(4), ui.dp(14), ui.dp(4))

        val actions = ui.row()
        fun action(title: String, color: Int, run: () -> Unit) {
            val b = ui.button(title, color, 44, run)
            b.textSize = 13f
            val lp = LinearLayout.LayoutParams(0, ui.dp(44), 1f)
            lp.setMargins(ui.dp(3), ui.dp(8), ui.dp(3), 0)
            actions.addView(b, lp)
        }
        action("افزودن", ui.p.green) { edit(null) }
        action("ورود", ui.p.primary) { importMenu() }
        action("خروجی", ui.p.primary) { exportMenu() }
        action("انتخاب", ui.p.gray) { toggleSelecting() }
        top.addView(actions)

        val search = field("جست‌وجوی نام یا شماره", query)
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) {
                query = s?.toString().orEmpty()
                reload()
            }
        })
        top.addView(search)
        groupSpinner = Spinner(activity)
        groupSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                if (filling) return
                val chosen = if (position == 0) null else groupNames.getOrNull(position - 1)
                if (chosen != group) {
                    group = chosen
                    reload()
                }
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
        top.addView(groupSpinner, ui.full())
        info = ui.text("", 12f, ui.p.gray)
        top.addView(info)

        selectionBar = ui.row()
        fun bulk(title: String, color: Int, run: () -> Unit) {
            val b = ui.button(title, color, 40, run)
            b.textSize = 12f
            b.setPadding(0, 0, 0, 0)
            val lp = LinearLayout.LayoutParams(0, ui.dp(40), 1f)
            lp.setMargins(ui.dp(2), 0, ui.dp(2), ui.dp(4))
            selectionBar.addView(b, lp)
        }
        bulk("همه", ui.p.gray) { selectAll() }
        bulk("گروه", ui.p.primary) { bulkGroup() }
        bulk("ارسال نشود", ui.p.amber) { bulkBlock() }
        bulk("حذف", ui.p.red) { bulkDelete() }
        top.addView(selectionBar)
        root.addView(top)

        val list = ListView(activity)
        list.divider = ColorDrawable(0)
        list.dividerHeight = 0
        list.adapter = adapter
        list.setOnItemClickListener { _, _, position, _ ->
            val item = shown.getOrNull(position) ?: return@setOnItemClickListener
            if (selecting) {
                if (!selected.remove(item.id)) selected.add(item.id)
                refreshInfo()
                adapter.notifyDataSetChanged()
            } else edit(item)
        }
        root.addView(list, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        fillGroups()
        reload()
        return root
    }

    private fun fillGroups() {
        groupNames = db.groups()
        if (group != null && group !in groupNames) group = null
        filling = true
        val adapter = object : ArrayAdapter<String>(
            activity, android.R.layout.simple_spinner_dropdown_item, listOf("همه گروه‌ها") + groupNames
        ) {}
        groupSpinner.adapter = adapter
        groupSpinner.setSelection(group?.let { groupNames.indexOf(it) + 1 } ?: 0, false)
        groupSpinner.post { filling = false }
    }

    private fun reload() {
        shown = db.contacts(query, group)
        selected.retainAll(shown.map { it.id }.toSet())
        refreshInfo()
        adapter.notifyDataSetChanged()
    }

    private fun refreshInfo() {
        selectionBar.visibility = if (selecting) View.VISIBLE else View.GONE
        info.text = when {
            selecting -> "${selected.size} نفر انتخاب شده از ${shown.size}"
            db.total() == 0 -> "هنوز مخاطبی ندارید. «ورود» یا «افزودن» را بزنید."
            else -> "${shown.size} مخاطب از ${db.total()}"
        }
    }

    private fun changed() {
        fillGroups()
        reload()
    }

    private fun toast(s: String) = Toast.makeText(activity, s, Toast.LENGTH_LONG).show()

    private fun field(hintText: String, value: String, type: Int = InputType.TYPE_CLASS_TEXT) = EditText(activity).apply {
        hint = hintText
        inputType = type
        setText(value)
        textSize = 14f
        typeface = ui.regular
        setTextColor(ui.p.ink)
        setHintTextColor(ui.p.gray)
        textDirection = View.TEXT_DIRECTION_ANY_RTL
    }

    private fun form(vararg views: View): LinearLayout {
        val box = ui.column()
        box.layoutDirection = View.LAYOUT_DIRECTION_RTL
        box.setPadding(ui.dp(20), ui.dp(8), ui.dp(20), 0)
        views.forEach { box.addView(it, ui.full()) }
        return box
    }

    // ---------- افزودن، ویرایش، گروهی ----------

    private fun edit(item: Contact?) {
        val name = field("نام و نام خانوادگی", item?.name.orEmpty())
        val phone = field("شماره موبایل", item?.phone.orEmpty(), InputType.TYPE_CLASS_PHONE)
        val tag = field("گروه (اختیاری)", item?.group.orEmpty())
        val blocked = CheckBox(activity)
        blocked.text = "ارسال نشود (نمی‌خواهد پیام بگیرد)"
        blocked.typeface = ui.regular
        blocked.isChecked = item?.blocked == true
        val builder = AlertDialog.Builder(activity)
            .setTitle(if (item == null) "مخاطب جدید" else "ویرایش مخاطب")
            .setView(form(name, phone, tag, blocked))
            .setPositiveButton("ذخیره", null)
            .setNegativeButton("انصراف", null)
        if (item != null) builder.setNeutralButton("حذف") { _, _ -> confirmDelete(listOf(item.id)) }
        val dialog = builder.show()
        // پنجره فقط وقتی بسته می‌شود که اطلاعات درست باشد
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val number = ContactParser.mobile(phone.text.toString())
            val title = name.text.toString().trim()
            when {
                title.isEmpty() -> toast("نام را وارد کنید")
                number == null -> toast("شماره موبایل درست نیست (مثال: 09123456789)")
                !db.save(item?.id, title, number, tag.text.toString().trim()) -> toast("این شماره قبلاً ثبت شده است")
                else -> {
                    val id = item?.id ?: db.idOf(number)!!
                    db.setBlocked(listOf(id), blocked.isChecked)
                    dialog.dismiss()
                    changed()
                }
            }
        }
    }

    private fun toggleSelecting() {
        selecting = !selecting
        selected.clear()
        refreshInfo()
        adapter.notifyDataSetChanged()
    }

    private fun selectAll() {
        if (selected.size == shown.size) selected.clear() else selected.addAll(shown.map { it.id })
        refreshInfo()
        adapter.notifyDataSetChanged()
    }

    private fun needSelection(): Boolean {
        if (selected.isEmpty()) toast("اول مخاطب انتخاب کنید")
        return selected.isNotEmpty()
    }

    private fun bulkGroup() {
        if (!needSelection()) return
        val tag = field("نام گروه (خالی = بدون گروه)", "")
        AlertDialog.Builder(activity)
            .setTitle("گروه ${selected.size} نفر")
            .setView(form(tag))
            .setPositiveButton("ثبت") { _, _ ->
                db.setGroup(selected.toList(), tag.text.toString().trim())
                changed()
            }
            .setNegativeButton("انصراف", null)
            .show()
    }

    private fun bulkBlock() {
        if (!needSelection()) return
        AlertDialog.Builder(activity)
            .setTitle("${selected.size} نفر")
            .setPositiveButton("ارسال نشود") { _, _ ->
                db.setBlocked(selected.toList(), true)
                changed()
            }
            .setNegativeButton("ارسال مجاز") { _, _ ->
                db.setBlocked(selected.toList(), false)
                changed()
            }
            .setNeutralButton("انصراف", null)
            .show()
    }

    private fun bulkDelete() {
        if (needSelection()) confirmDelete(selected.toList())
    }

    private fun confirmDelete(ids: List<Long>) {
        AlertDialog.Builder(activity)
            .setTitle("حذف")
            .setMessage("${ids.size} مخاطب حذف شود؟ برگشت‌پذیر نیست.")
            .setPositiveButton("حذف") { _, _ ->
                db.delete(ids)
                selected.removeAll(ids.toSet())
                changed()
            }
            .setNegativeButton("انصراف", null)
            .show()
    }

    // ---------- ورود ----------

    private fun importMenu() {
        AlertDialog.Builder(activity)
            .setTitle("ورود مخاطبین")
            .setItems(arrayOf("فایل Excel (xlsx) یا CSV", "چسباندن متن")) { _, which ->
                if (which == 0) pickFile() else pasteText()
            }
            .show()
    }

    private fun pickFile() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
        activity.startActivityForResult(intent, PICK_FILE)
    }

    private fun pasteText() {
        val text = field("هر سطر: نام و نام خانوادگی، شماره", "",
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE)
        text.minLines = 6
        text.maxLines = 10
        text.gravity = Gravity.TOP
        AlertDialog.Builder(activity)
            .setTitle("چسباندن متن")
            .setView(form(text))
            .setPositiveButton("بررسی") { _, _ ->
                preview(ContactParser.fromRows(Tables.parseText(text.text.toString())))
            }
            .setNegativeButton("انصراف", null)
            .show()
    }

    private fun readFile(uri: Uri) {
        toast("در حال خواندن فایل...")
        thread {
            try {
                val rows = activity.contentResolver.openInputStream(uri)!!.use { Tables.read(it) }
                val result = ContactParser.fromRows(rows)
                activity.runOnUiThread { if (!activity.isFinishing && !activity.isDestroyed) preview(result) }
            } catch (e: Exception) {
                activity.runOnUiThread { toast("خواندن فایل انجام نشد: ${e.message}") }
            }
        }
    }

    private fun preview(result: ContactParser.Result) {
        val existing = result.items.count { db.idOf(it.phone) != null }
        val summary = StringBuilder()
        summary.append("مخاطب جدید: ${result.items.size - existing}\n")
        summary.append("از قبل ثبت‌شده: $existing\n")
        summary.append("تکراری داخل ورودی: ${result.repeated}\n")
        summary.append("سطر نامعتبر: ${result.invalid.size}")
        if (result.items.isNotEmpty()) {
            summary.append("\n\nنمونه:")
            result.items.take(3).forEach { summary.append("\n${it.name.ifEmpty { "(بدون نام)" }} — ${it.phone}") }
        }
        if (result.invalid.isNotEmpty()) {
            summary.append("\n\nنامعتبرها:")
            result.invalid.take(8).forEach { summary.append("\n$it") }
        }
        val tag = field("گروه برای این ورودی (اختیاری)", "")
        val update = CheckBox(activity)
        update.text = "نام و گروه افراد قبلی به‌روز شود"
        update.typeface = ui.regular
        val scroll = android.widget.ScrollView(activity)
        scroll.addView(form(ui.text(summary.toString(), 13f), tag, update))
        val builder = AlertDialog.Builder(activity)
            .setTitle("پیش‌نمایش ورود")
            .setView(scroll)
            .setNegativeButton("انصراف", null)
        if (result.items.isNotEmpty()) {
            builder.setPositiveButton("ثبت") { _, _ ->
                val (added, updated) = db.import(result.items, tag.text.toString().trim(), update.isChecked)
                toast("$added مخاطب اضافه و $updated مخاطب به‌روز شد")
                changed()
            }
        }
        builder.show()
    }

    // ---------- خروجی ----------

    private fun exportMenu() {
        if (shown.isEmpty()) return toast("فهرست خالی است")
        AlertDialog.Builder(activity)
            .setTitle("خروجی ${shown.size} مخاطب نمایش‌داده‌شده")
            .setItems(arrayOf("اشتراک‌گذاری Excel", "اشتراک‌گذاری CSV", "ذخیره Excel روی گوشی", "ذخیره CSV روی گوشی")) { _, w ->
                try {
                    val file = build(w == 0 || w == 2)
                    if (w < 2) share(file) else save(file)
                } catch (e: Exception) {
                    toast("ساخت خروجی انجام نشد: ${e.message}")
                }
            }
            .show()
    }

    private fun build(excel: Boolean): File {
        val rows = shown.map { listOf(it.name, it.phone) }
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        val dir = ExportProvider.folder(activity)
        dir.listFiles()?.forEach { it.delete() }
        val file = File(dir, "contacts-$stamp.${if (excel) "xlsx" else "csv"}")
        file.writeBytes(if (excel) Tables.xlsx(HEADER, rows) else Tables.csv(HEADER, rows))
        return file
    }

    private fun share(file: File) {
        val uri = ExportProvider.uri(activity, file)
        val send = Intent(Intent.ACTION_SEND)
            .setType(ExportProvider.mime(file.name))
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = ClipData.newRawUri(file.name, uri)
        activity.startActivity(Intent.createChooser(send, "اشتراک‌گذاری"))
    }

    private fun save(file: File) {
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType(ExportProvider.mime(file.name))
            .putExtra(Intent.EXTRA_TITLE, file.name)
        activity.startActivityForResult(intent, SAVE_FILE)
    }

    fun onResult(requestCode: Int, uri: Uri) {
        if (requestCode == PICK_FILE) readFile(uri)
        if (requestCode == SAVE_FILE) {
            try {
                // آخرین خروجی ساخته‌شده همان فایلی است که کاربر می‌خواهد ذخیره کند
                val file = ExportProvider.folder(activity).listFiles()!!.maxByOrNull { it.lastModified() }!!
                activity.contentResolver.openOutputStream(uri)!!.use { out -> file.inputStream().use { it.copyTo(out) } }
                toast("ذخیره شد")
            } catch (e: Exception) {
                toast("ذخیره انجام نشد: ${e.message}")
            }
        }
    }
}

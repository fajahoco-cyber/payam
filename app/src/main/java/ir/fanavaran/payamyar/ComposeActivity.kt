package ir.fanavaran.payamyar

import android.app.AlertDialog
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner

/** نوشتن پیام، انتخاب گیرندگان و ارسال فوری یا زمان‌بندی. */
class ComposeActivity : BaseActivity() {

    private lateinit var store: Store
    private var job = Job()
    private var scheduled = false
    private var previewIndex = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = Store(this)
        val existing = store.job(intent.getLongExtra("job", 0))
        job = existing ?: Job(sub = Config(this).smsSub)
        scheduled = existing != null
        if (existing == null) job.nextRun = System.currentTimeMillis() + 3600_000
        if (existing != null && job.nextRun == 0L) job.nextRun = System.currentTimeMillis() + 3600_000
        build(existing != null)
        val missing = missingSmsPermissions(this)
        if (missing.isNotEmpty()) requestPermissions(missing.toTypedArray(), 1)
    }

    private lateinit var simSpinner: Spinner
    private var sims: List<Pair<Int, String>> = emptyList()

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        fillSims()
    }

    private fun fillSims() {
        sims = smsSims(this)
        simSpinner.adapter = android.widget.ArrayAdapter(
            this, android.R.layout.simple_spinner_dropdown_item, sims.map { it.second })
        simSpinner.setSelection(maxOf(0, sims.indexOfFirst { it.first == job.sub }))
        simSpinner.onItemSelectedListener = selected { sims.getOrNull(it)?.let { s -> job.sub = s.first } }
    }

    private fun selected(action: (Int) -> Unit) = object : AdapterView.OnItemSelectedListener {
        override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) = action(position)
        override fun onNothingSelected(parent: AdapterView<*>?) {}
    }

    private fun watch(action: (String) -> Unit) = object : TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        override fun afterTextChanged(s: Editable?) = action(s?.toString().orEmpty())
    }

    private fun build(editing: Boolean) {
        val root = ui.column()
        root.setBackgroundColor(ui.p.bg)
        root.addView(header(if (editing) "ویرایش زمان‌بندی" else "پیام جدید"))
        val body = ui.column()
        body.setPadding(ui.dp(14), 0, ui.dp(14), ui.dp(24))

        val message = ui.card(body, "متن پیام")
        val title = ui.field(this, "عنوان (برای گزارش، مثلاً یادآوری آذر)", job.title)
        title.addTextChangedListener(watch { job.title = it })
        val template = ui.field(this, "متن پیام", job.template,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE)
        template.minLines = 4
        val preview = ui.text("", 14f)
        val counter = ui.text("", 12f, ui.p.gray)
        val addName = ui.check(this, "افزودن خودکار نام به ابتدای پیام", job.addName)
        val before = ui.field(this, "عبارت قبل از نام (اختیاری)", job.before)
        val after = ui.field(this, "عبارت بعد از نام", job.after)

        fun update() {
            before.visibility = if (job.addName) View.VISIBLE else View.GONE
            after.visibility = before.visibility
            val people = store.recipients(job)
            if (people.isEmpty()) {
                preview.text = "برای پیش‌نمایش، گیرنده انتخاب کنید."
                counter.text = ""
                return
            }
            val person = people[previewIndex % people.size]
            val text = Rules.render(job.template, person.name, job.addName, job.before, job.after)
            preview.text = text
            val longest = people.maxByOrNull { it.name.length }!!
            val most = Sms.segments(Rules.render(job.template, longest.name, job.addName, job.before, job.after)).first
            counter.text = "پیش‌نمایش: ${text.length} کاراکتر، ${Sms.segments(text).first} بخش — " +
                "طولانی‌ترین حالت: $most بخش"
        }
        template.addTextChangedListener(watch { job.template = it; update() })
        before.addTextChangedListener(watch { job.before = it; update() })
        after.addTextChangedListener(watch { job.after = it; update() })
        addName.setOnCheckedChangeListener { _, on -> job.addName = on; update() }
        message.addAll(title, template)
        message.addView(ui.button("درج {نام} در محل مکان‌نما", ui.p.gray, 40) {
            val at = maxOf(0, template.selectionStart)
            template.text.insert(at, Rules.PLACEHOLDER)
        })
        message.addAll(addName, before, after)

        val people = ui.card(body, "گیرندگان")
        val groups = Db.get(this).groups()
        val groupSpinner = ui.spinner(this, groups.ifEmpty { listOf("(گروهی ندارید)") }, groups.indexOf(job.target))
        val pick = ui.button("انتخاب افراد", ui.p.primary, 40) {}
        val count = ui.text("", 13f, ui.p.primary, true)
        fun recipientsChanged() {
            groupSpinner.visibility = if (job.targetType == Job.GROUP) View.VISIBLE else View.GONE
            pick.visibility = if (job.targetType == Job.PEOPLE) View.VISIBLE else View.GONE
            count.text = "${store.recipients(job).size} گیرنده (بدون موارد «ارسال نشود»)"
            previewIndex = 0
            update()
        }
        val kind = ui.radios(this, listOf("همه مخاطبین", "یک گروه", "افراد دلخواه"), job.targetType) {
            if (job.targetType != it) {
                job.targetType = it
                job.target = if (it == Job.GROUP) groups.getOrNull(groupSpinner.selectedItemPosition).orEmpty() else ""
                recipientsChanged()
            }
        }
        groupSpinner.onItemSelectedListener = selected {
            if (job.targetType == Job.GROUP) {
                job.target = groups.getOrNull(it).orEmpty()
                recipientsChanged()
            }
        }
        pick.setOnClickListener { pickPeople { recipientsChanged() } }
        people.addAll(kind, groupSpinner, pick, count)

        val look = ui.card(body, "پیش‌نمایش")
        look.addAll(preview, counter)
        look.addView(ui.button("نفر بعدی", ui.p.gray, 40) { previewIndex++; update() })

        val sending = ui.card(body, "زمان و سیم‌کارت")
        sending.addView(ui.text("سیم‌کارت ارسال", 13f, ui.p.gray))
        simSpinner = Spinner(this)
        sending.addView(simSpinner)
        fillSims()
        val dateButton = ui.button("", ui.p.primary, 44) {}
        val repeat = ui.spinner(this, Job.REPEATS.toList(), job.repeat)
        repeat.onItemSelectedListener = selected { job.repeat = it }
        val confirm = ui.button("", ui.p.green, 56) { submit() }
        fun timeChanged() {
            dateButton.visibility = if (scheduled) View.VISIBLE else View.GONE
            repeat.visibility = dateButton.visibility
            dateButton.text = "زمان: ${Jalali.format(job.nextRun)}"
            confirm.text = if (scheduled) "ثبت زمان‌بندی" else "ارسال"
        }
        dateButton.setOnClickListener { pickJalali(this, ui, job.nextRun) { job.nextRun = it; timeChanged() } }
        if (!editing) {
            sending.addView(ui.radios(this, listOf("ارسال از همین حالا", "زمان‌بندی"), 0) {
                scheduled = it == 1
                timeChanged()
            })
        }
        sending.addAll(dateButton, repeat)
        body.addView(confirm)

        val scroll = ScrollView(this)
        scroll.addView(body)
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
        timeChanged()
        recipientsChanged()
    }

    private fun pickPeople(done: () -> Unit) {
        val all = Db.get(this).contacts().filter { !it.blocked }
        if (all.isEmpty()) return toast("مخاطبی ندارید")
        val chosen = job.target.split(',').mapNotNull { it.toLongOrNull() }.toMutableSet()
        val labels = all.map { "${it.name} — ${it.phone}" }.toTypedArray<CharSequence>()
        val checked = BooleanArray(all.size) { all[it].id in chosen }
        AlertDialog.Builder(this)
            .setTitle("انتخاب افراد")
            .setMultiChoiceItems(labels, checked) { _, i, on -> checked[i] = on }
            .setPositiveButton("تأیید") { _, _ ->
                job.target = all.filterIndexed { i, _ -> checked[i] }.joinToString(",") { it.id.toString() }
                done()
            }
            .setNegativeButton("انصراف", null)
            .show()
    }

    private fun submit() {
        if (Sms.segments(job.template).first == 0 || job.template.isBlank()) return toast("متن پیام را بنویسید")
        if (!Engine.canSend(this)) {
            requestPermissions(missingSmsPermissions(this).toTypedArray(), 1)
            return toast("مجوز ارسال پیامک لازم است")
        }
        val people = store.recipients(job)
        if (people.isEmpty()) return toast("گیرنده‌ای انتخاب نشده است")
        if (scheduled && job.nextRun <= System.currentTimeMillis()) return toast("زمان انتخاب‌شده گذشته است")
        if (job.title.isBlank()) job.title = job.template.trim().take(30)
        val config = Config(this)
        val parts = people.sumOf { Sms.segments(Rules.render(job.template, it.name, job.addName, job.before, job.after)).first }
        val info = StringBuilder("${people.size} گیرنده، جمعاً $parts بخش پیامک.\n")
        info.append("ساعت مجاز ${config.fromHour} تا ${config.toHour}، فاصله ${config.interval} ثانیه، سقف روزانه ${config.dailyCap} بخش.\n")
        info.append("حداقل زمان ارسال: حدود ${(people.size.toLong() * config.interval + 59) / 60} دقیقه.")
        if (parts > config.dailyCap) info.append("\nبیشتر از سقف روزانه است و چند روز طول می‌کشد.")
        if (scheduled && !Scheduler.canExact(this)) info.append("\nمجوز آلارم دقیق خاموش است؛ زمان ارسال ممکن است دیر شود.")
        if (config.paused) info.append("\nارسال متوقف است؛ با تأیید، دوباره فعال می‌شود.")
        AlertDialog.Builder(this)
            .setTitle(if (scheduled) "ثبت زمان‌بندی" else "ارسال پیامک")
            .setMessage(info.toString())
            .setPositiveButton("تأیید") { _, _ ->
                config.paused = false
                job.note = ""
                if (scheduled) {
                    store.save(job)
                    Scheduler.arm(this)
                    toast("زمان‌بندی ثبت شد")
                } else {
                    store.createRun(job, System.currentTimeMillis())
                    SendService.start(this)
                    toast("در صف ارسال قرار گرفت")
                }
                finish()
            }
            .setNegativeButton("انصراف", null)
            .show()
    }
}

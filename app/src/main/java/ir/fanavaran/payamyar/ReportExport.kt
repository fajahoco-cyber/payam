package ir.fanavaran.payamyar

/** سطرهای خروجی گزارش پیامک. */
object ReportExport {
    private val SUMMARY = listOf(
        "عنوان", "تاریخ ایجاد", "کل", "تحویل شد", "ارسال شد (بدون تأیید تحویل)", "ناموفق",
        "نیازمند بررسی", "در انتظار", "لغو شد", "درصد موفق"
    )
    private val DETAIL = listOf(
        "ردیف", "نام و نام خانوادگی", "شماره تلفن", "وضعیت", "زمان ارسال", "تعداد بخش", "تعداد تلاش", "علت خطا", "متن پیام"
    )

    private fun summary(runs: List<Run>) = runs.map { r ->
        val k = r.counts
        val counted = r.total - k[Status.CANCELLED]
        listOf(
            r.title, Jalali.format(r.created), "${r.total}", "${k[Status.DELIVERED]}", "${k[Status.SENT]}",
            "${k[Status.FAILED]}", "${k[Status.UNKNOWN]}", "${r.waiting}", "${k[Status.CANCELLED]}",
            if (counted == 0) "—" else "${r.ok * 100 / counted}٪"
        )
    }

    private fun detail(messages: List<Message>) = messages.mapIndexed { i, m ->
        listOf(
            "${i + 1}", m.name, m.phone, Status.NAMES[m.status], Jalali.format(m.sentAt),
            "${m.parts}", "${m.attempts}", m.error, m.text
        )
    }

    fun xlsx(runs: List<Run>, messages: List<Message>) = Tables.workbook(
        listOf(
            Tables.Sheet("خلاصه", SUMMARY, summary(runs)),
            Tables.Sheet("جزئیات", DETAIL, detail(messages))
        )
    )

    fun csv(messages: List<Message>) = Tables.csv(DETAIL, detail(messages))
}

package ir.fanavaran.payamyar

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase

object Status {
    const val PENDING = 0
    const val SENDING = 1
    const val SENT = 2
    const val DELIVERED = 3
    const val FAILED = 4
    const val CANCELLED = 5
    const val UNKNOWN = 6
    val NAMES = arrayOf("در انتظار", "در حال ارسال", "ارسال شد", "تحویل شد", "ناموفق", "لغو شد", "نیازمند بررسی")
}

class Job(
    var id: Long = 0, var title: String = "", var template: String = "",
    var addName: Boolean = true, var before: String = "", var after: String = "عزیز،",
    var targetType: Int = ALL, var target: String = "", var sub: Int = -1,
    var repeat: Int = ONCE, var nextRun: Long = 0, var note: String = ""
) {
    companion object {
        const val ALL = 0
        const val GROUP = 1
        const val PEOPLE = 2
        const val ONCE = 0
        const val DAILY = 1
        const val WEEKLY = 2
        val REPEATS = arrayOf("یک‌بار", "هر روز", "هر هفته")
    }
}

class Run(val id: Long, val title: String, val created: Long, val counts: IntArray) {
    val total get() = counts.sum()
    val ok get() = counts[Status.SENT] + counts[Status.DELIVERED]
    val bad get() = counts[Status.FAILED] + counts[Status.UNKNOWN]
    val waiting get() = counts[Status.PENDING] + counts[Status.SENDING]
}

class Message(
    val id: Long, val runId: Long, val name: String, val phone: String, val text: String, val sub: Int,
    val status: Int, val error: String, val attempts: Int, val parts: Int, val done: Int, val ok: Int,
    val delivered: Int, val sentAt: Long, val updated: Long
)

/** جدول‌ها و پرس‌وجوهای پیامک. */
class Store(c: Context) {
    private val helper = Db.get(c)
    private val db: SQLiteDatabase get() = helper.writableDatabase

    companion object {
        fun create(db: SQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE jobs(id INTEGER PRIMARY KEY AUTOINCREMENT, title TEXT NOT NULL, template TEXT NOT NULL, " +
                    "add_name INTEGER NOT NULL, before_name TEXT NOT NULL, after_name TEXT NOT NULL, " +
                    "target_type INTEGER NOT NULL, target TEXT NOT NULL, sub INTEGER NOT NULL, " +
                    "repeat INTEGER NOT NULL, next_run INTEGER NOT NULL, note TEXT NOT NULL DEFAULT '')"
            )
            db.execSQL("CREATE TABLE runs(id INTEGER PRIMARY KEY AUTOINCREMENT, title TEXT NOT NULL, created INTEGER NOT NULL)")
            db.execSQL(
                "CREATE TABLE messages(id INTEGER PRIMARY KEY AUTOINCREMENT, run_id INTEGER NOT NULL, " +
                    "name TEXT NOT NULL, phone TEXT NOT NULL, body TEXT NOT NULL, sub INTEGER NOT NULL, " +
                    "status INTEGER NOT NULL DEFAULT 0, error TEXT NOT NULL DEFAULT '', attempts INTEGER NOT NULL DEFAULT 0, " +
                    "parts INTEGER NOT NULL DEFAULT 1, parts_done INTEGER NOT NULL DEFAULT 0, parts_ok INTEGER NOT NULL DEFAULT 0, " +
                    "parts_delivered INTEGER NOT NULL DEFAULT 0, next_try INTEGER NOT NULL DEFAULT 0, " +
                    "sent_at INTEGER NOT NULL DEFAULT 0, updated INTEGER NOT NULL DEFAULT 0)"
            )
            db.execSQL("CREATE INDEX messages_run ON messages(run_id)")
            db.execSQL("CREATE INDEX messages_status ON messages(status, next_try)")
        }
    }

    private fun <T> list(sql: String, vararg args: Any, map: (Cursor) -> T): List<T> {
        val out = mutableListOf<T>()
        db.rawQuery(sql, args.map { it.toString() }.toTypedArray()).use { while (it.moveToNext()) out.add(map(it)) }
        return out
    }

    private fun number(sql: String, vararg args: Any): Long =
        list(sql, *args) { it.getLong(0) }.firstOrNull() ?: 0

    // ---------- زمان‌بندی‌ها ----------

    private fun job(c: Cursor) = Job(
        c.getLong(0), c.getString(1), c.getString(2), c.getInt(3) == 1, c.getString(4), c.getString(5),
        c.getInt(6), c.getString(7), c.getInt(8), c.getInt(9), c.getLong(10), c.getString(11)
    )

    private val jobColumns = "id,title,template,add_name,before_name,after_name,target_type,target,sub,repeat,next_run,note"

    fun jobs() = list("SELECT $jobColumns FROM jobs ORDER BY next_run = 0, next_run, id DESC") { job(it) }

    fun job(id: Long) = list("SELECT $jobColumns FROM jobs WHERE id = ?", id) { job(it) }.firstOrNull()

    fun dueJobs(now: Long) = list("SELECT $jobColumns FROM jobs WHERE next_run > 0 AND next_run <= ?", now) { job(it) }

    fun nextJobTime() = number("SELECT MIN(next_run) FROM jobs WHERE next_run > 0")

    fun activeJobs() = number("SELECT COUNT(*) FROM jobs WHERE next_run > 0").toInt()

    fun save(j: Job) {
        val v = ContentValues().apply {
            put("title", j.title)
            put("template", j.template)
            put("add_name", if (j.addName) 1 else 0)
            put("before_name", j.before)
            put("after_name", j.after)
            put("target_type", j.targetType)
            put("target", j.target)
            put("sub", j.sub)
            put("repeat", j.repeat)
            put("next_run", j.nextRun)
            put("note", j.note)
        }
        if (j.id == 0L) j.id = db.insertOrThrow("jobs", null, v)
        else db.update("jobs", v, "id = ?", arrayOf("${j.id}"))
    }

    fun deleteJob(id: Long) {
        db.delete("jobs", "id = ?", arrayOf("$id"))
    }

    /** گیرندگان فعلی؛ کسانی که «ارسال نشود» دارند حذف می‌شوند. */
    fun recipients(j: Job): List<Contact> {
        // گروه خالی نباید به معنی «همه افراد بدون گروه» شود
        if (j.targetType == Job.GROUP && j.target.isBlank()) return emptyList()
        val all = if (j.targetType == Job.GROUP) helper.contacts(group = j.target) else helper.contacts()
        val ids = if (j.targetType == Job.PEOPLE) j.target.split(',').mapNotNull { it.toLongOrNull() }.toSet() else null
        return all.filter { !it.blocked && (ids == null || it.id in ids) }
    }

    /** ساخت یک نوبت ارسال و گذاشتن پیام‌ها در صف. تعداد گیرندگان برمی‌گردد. */
    fun createRun(j: Job, now: Long): Int {
        val people = recipients(j)
        if (people.isEmpty()) return 0
        db.beginTransaction()
        try {
            val run = db.insertOrThrow("runs", null, ContentValues().apply {
                put("title", j.title)
                put("created", now)
            })
            for (p in people) {
                val body = Rules.render(j.template, p.name, j.addName, j.before, j.after)
                db.insertOrThrow("messages", null, ContentValues().apply {
                    put("run_id", run)
                    put("name", p.name)
                    put("phone", p.phone)
                    put("body", body)
                    put("sub", j.sub)
                    put("parts", maxOf(1, Sms.segments(body).first))
                    put("updated", now)
                })
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return people.size
    }

    // ---------- نوبت‌ها و پیام‌ها ----------

    fun runs(): List<Run> {
        val counts = HashMap<Long, IntArray>()
        list("SELECT run_id, status, COUNT(*) FROM messages GROUP BY run_id, status") {
            counts.getOrPut(it.getLong(0)) { IntArray(Status.NAMES.size) }[it.getInt(1)] = it.getInt(2)
        }
        return list("SELECT id, title, created FROM runs ORDER BY id DESC") {
            Run(it.getLong(0), it.getString(1), it.getLong(2), counts[it.getLong(0)] ?: IntArray(Status.NAMES.size))
        }
    }

    fun run(id: Long) = runs().firstOrNull { it.id == id }

    private val messageColumns =
        "id,run_id,name,phone,body,sub,status,error,attempts,parts,parts_done,parts_ok,parts_delivered,sent_at,updated"

    private fun message(c: Cursor) = Message(
        c.getLong(0), c.getLong(1), c.getString(2), c.getString(3), c.getString(4), c.getInt(5), c.getInt(6),
        c.getString(7), c.getInt(8), c.getInt(9), c.getInt(10), c.getInt(11), c.getInt(12), c.getLong(13), c.getLong(14)
    )

    fun messages(runId: Long) = list("SELECT $messageColumns FROM messages WHERE run_id = ? ORDER BY id", runId) { message(it) }

    fun message(id: Long) = list("SELECT $messageColumns FROM messages WHERE id = ?", id) { message(it) }.firstOrNull()

    fun nextPending(now: Long) = list(
        "SELECT $messageColumns FROM messages WHERE status = ${Status.PENDING} AND next_try <= ? ORDER BY id LIMIT 1", now
    ) { message(it) }.firstOrNull()

    /** زمان آماده شدن اولین پیام در صف؛ null یعنی صف خالی است. */
    fun nextTryTime(): Long? =
        list("SELECT next_try FROM messages WHERE status = ${Status.PENDING} ORDER BY next_try LIMIT 1") { it.getLong(0) }
            .firstOrNull()

    fun count(vararg status: Int) =
        number("SELECT COUNT(*) FROM messages WHERE status IN (${status.joinToString(",")})").toInt()

    fun totalMessages() = number("SELECT COUNT(*) FROM messages").toInt()

    fun partsSince(t: Long) = number("SELECT SUM(parts) FROM messages WHERE sent_at >= ?", t).toInt()

    fun recent(limit: Int) = list(
        "SELECT $messageColumns FROM messages WHERE status <> ${Status.PENDING} ORDER BY updated DESC LIMIT $limit"
    ) { message(it) }

    fun update(id: Long, values: ContentValues) {
        values.put("updated", System.currentTimeMillis())
        db.update("messages", values, "id = ?", arrayOf("$id"))
    }

    fun setStatus(id: Long, status: Int, error: String) = update(id, ContentValues().apply {
        put("status", status)
        put("error", error)
    })

    /** پیام‌هایی که نتیجه‌شان نرسیده؛ برای جلوگیری از ارسال دوباره، خودکار تکرار نمی‌شوند. */
    fun markStale(now: Long) {
        db.execSQL(
            "UPDATE messages SET status = ${Status.UNKNOWN}, error = 'نتیجه ارسال از گوشی نرسید' " +
                "WHERE status = ${Status.SENDING} AND updated < ${now - 5 * 60_000}"
        )
    }

    fun retry(runId: Long) {
        db.execSQL(
            "UPDATE messages SET status = ${Status.PENDING}, attempts = 0, next_try = 0, error = '' " +
                "WHERE run_id = $runId AND status IN (${Status.FAILED}, ${Status.UNKNOWN})"
        )
    }

    fun cancel(runId: Long) {
        db.execSQL(
            "UPDATE messages SET status = ${Status.CANCELLED}, error = 'لغو توسط کاربر' " +
                "WHERE run_id = $runId AND status = ${Status.PENDING}"
        )
    }

    fun deleteRun(id: Long) {
        db.delete("messages", "run_id = ?", arrayOf("$id"))
        db.delete("runs", "id = ?", arrayOf("$id"))
    }

    fun clearAll() {
        listOf("messages", "runs", "jobs", "contacts").forEach { db.delete(it, null, null) }
    }
}

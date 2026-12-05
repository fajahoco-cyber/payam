package ir.fanavaran.payamyar

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

class Contact(val id: Long, val name: String, val phone: String, val group: String, val blocked: Boolean)

/** دیتابیس برنامه؛ فقط روی همین گوشی. */
class Db private constructor(c: Context) : SQLiteOpenHelper(c, "payamyar.db", null, 2) {

    companion object {
        private var instance: Db? = null

        @Synchronized
        fun get(c: Context): Db = instance ?: Db(c.applicationContext).also { instance = it }
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE contacts(id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, " +
                "phone TEXT NOT NULL UNIQUE, grp TEXT NOT NULL DEFAULT '', blocked INTEGER NOT NULL DEFAULT 0)"
        )
        Store.create(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) Store.create(db)
    }

    fun contacts(query: String = "", group: String? = null): List<Contact> {
        val where = mutableListOf<String>()
        val args = mutableListOf<String>()
        val q = latinDigits(query).trim()
        if (q.isNotEmpty()) {
            where.add("(instr(name, ?) > 0 OR instr(name, ?) > 0 OR instr(phone, ?) > 0)")
            args.addAll(listOf(query.trim(), q, q))
        }
        if (group != null) {
            where.add("grp = ?")
            args.add(group)
        }
        val list = mutableListOf<Contact>()
        readableDatabase.query(
            "contacts", arrayOf("id", "name", "phone", "grp", "blocked"),
            where.joinToString(" AND ").ifEmpty { null }, args.toTypedArray(), null, null, "name, phone"
        ).use { c ->
            while (c.moveToNext()) {
                list.add(Contact(c.getLong(0), c.getString(1), c.getString(2), c.getString(3), c.getInt(4) == 1))
            }
        }
        return list
    }

    private fun count(where: String?): Int =
        readableDatabase.rawQuery("SELECT COUNT(*) FROM contacts" + (where?.let { " WHERE $it" } ?: ""), null)
            .use { if (it.moveToFirst()) it.getInt(0) else 0 }

    fun total() = count(null)

    fun blockedCount() = count("blocked = 1")

    fun groups(): List<String> {
        val list = mutableListOf<String>()
        readableDatabase.rawQuery("SELECT DISTINCT grp FROM contacts WHERE grp <> '' ORDER BY grp", null)
            .use { while (it.moveToNext()) list.add(it.getString(0)) }
        return list
    }

    fun idOf(phone: String): Long? =
        readableDatabase.rawQuery("SELECT id FROM contacts WHERE phone = ?", arrayOf(phone))
            .use { if (it.moveToFirst()) it.getLong(0) else null }

    private fun values(name: String, phone: String, group: String) = ContentValues().apply {
        put("name", name)
        put("phone", phone)
        put("grp", group)
    }

    /** id برابر null یعنی مخاطب جدید. اگر شماره تکراری باشد false برمی‌گردد. */
    fun save(id: Long?, name: String, phone: String, group: String): Boolean {
        val other = idOf(phone)
        if (other != null && other != id) return false
        if (id == null) writableDatabase.insertOrThrow("contacts", null, values(name, phone, group))
        else writableDatabase.update("contacts", values(name, phone, group), "id = ?", arrayOf("$id"))
        return true
    }

    /** نتیجه: تعداد اضافه‌شده و تعداد به‌روزشده. */
    fun import(items: List<ContactParser.Item>, group: String, update: Boolean): Pair<Int, Int> {
        var added = 0
        var updated = 0
        val db = writableDatabase
        db.beginTransaction()
        try {
            for (item in items) {
                val id = idOf(item.phone)
                if (id == null) {
                    db.insertOrThrow("contacts", null, values(item.name, item.phone, group))
                    added++
                } else if (update) {
                    val v = ContentValues()
                    if (item.name.isNotEmpty()) v.put("name", item.name)
                    if (group.isNotEmpty()) v.put("grp", group)
                    if (v.size() > 0) {
                        db.update("contacts", v, "id = ?", arrayOf("$id"))
                        updated++
                    }
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return added to updated
    }

    private fun each(ids: Collection<Long>, action: (SQLiteDatabase, Array<String>) -> Unit) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            for (id in ids) action(db, arrayOf("$id"))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun delete(ids: Collection<Long>) = each(ids) { db, a -> db.delete("contacts", "id = ?", a) }

    fun setGroup(ids: Collection<Long>, group: String) = each(ids) { db, a ->
        db.update("contacts", ContentValues().apply { put("grp", group) }, "id = ?", a)
    }

    fun setBlocked(ids: Collection<Long>, blocked: Boolean) = each(ids) { db, a ->
        db.update("contacts", ContentValues().apply { put("blocked", if (blocked) 1 else 0) }, "id = ?", a)
    }
}

package com.itemreport.app

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.util.Locale

data class Report(
    var id: Long = 0,
    var title: String = "",
    var prefix: String = "",
    var createdAt: Long = 0,
    var nextSeq: Int = 1,
    var itemCount: Int = 0
)

/** One picture of an item. [shown] is the file used in reports (stamped or same as [orig]). */
data class Photo(
    var orig: String = "",
    var shown: String = "",
    var takenAt: Long = 0
)

data class Item(
    var id: Long = 0,
    var reportId: Long = 0,
    var uid: String = "",
    var photos: List<Photo> = emptyList(),
    var stamped: Boolean = false,
    var name: String = "",
    var description: String = "",
    var area: String = "",
    var quantity: String = "",
    var length: String = "",
    var width: String = "",
    var height: String = "",
    var dimUnit: String = "",
    var weight: String = "",
    var weightUnit: String = "",
    var aisle: String = "",
    var rack: String = "",
    var shelf: String = "",
    var condition: String = "",
    var conditionAt: Long = 0
)

class Db private constructor(context: Context) :
    SQLiteOpenHelper(context, "itemreport.db", null, 2) {

    companion object {
        @Volatile
        private var instance: Db? = null

        fun get(context: Context): Db {
            val existing = instance
            if (existing != null) return existing
            synchronized(this) {
                val again = instance
                if (again != null) return again
                val created = Db(context.applicationContext)
                instance = created
                return created
            }
        }

        fun formatUid(prefix: String, seq: Int): String =
            prefix + String.format(Locale.US, "%04d", seq)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE reports (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "title TEXT NOT NULL, " +
                "prefix TEXT NOT NULL, " +
                "created_at INTEGER NOT NULL, " +
                "next_seq INTEGER NOT NULL)"
        )
        db.execSQL(
            "CREATE TABLE items (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "report_id INTEGER NOT NULL, " +
                "uid TEXT NOT NULL, " +
                "photo_orig TEXT, " +
                "photo_final TEXT, " +
                "photo_at INTEGER NOT NULL, " +
                "stamped INTEGER NOT NULL, " +
                "name TEXT NOT NULL, " +
                "description TEXT NOT NULL, " +
                "area TEXT NOT NULL, " +
                "quantity TEXT NOT NULL, " +
                "length TEXT NOT NULL, " +
                "width TEXT NOT NULL, " +
                "height TEXT NOT NULL, " +
                "dim_unit TEXT NOT NULL, " +
                "weight TEXT NOT NULL, " +
                "weight_unit TEXT NOT NULL, " +
                "aisle TEXT NOT NULL, " +
                "rack TEXT NOT NULL, " +
                "shelf TEXT NOT NULL, " +
                "condition TEXT NOT NULL, " +
                "condition_at INTEGER NOT NULL)"
        )
        db.execSQL("CREATE INDEX items_report ON items(report_id)")
        createPhotosTable(db)
    }

    private fun createPhotosTable(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE photos (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "item_id INTEGER NOT NULL, " +
                "pos INTEGER NOT NULL, " +
                "path_orig TEXT NOT NULL, " +
                "path_final TEXT NOT NULL, " +
                "taken_at INTEGER NOT NULL)"
        )
        db.execSQL("CREATE INDEX photos_item ON photos(item_id)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            // Version 1 kept a single photo in the items table.
            createPhotosTable(db)
            db.execSQL(
                "INSERT INTO photos (item_id, pos, path_orig, path_final, taken_at) " +
                    "SELECT id, 0, photo_orig, COALESCE(photo_final, photo_orig), photo_at " +
                    "FROM items WHERE photo_orig IS NOT NULL ORDER BY id"
            )
        }
    }

    // ---------- reports ----------

    fun reports(): List<Report> {
        val out = ArrayList<Report>()
        readableDatabase.rawQuery(
            "SELECT r.*, (SELECT COUNT(*) FROM items i WHERE i.report_id = r.id) AS cnt " +
                "FROM reports r ORDER BY r.created_at DESC",
            null
        ).use { c ->
            while (c.moveToNext()) out.add(readReport(c))
        }
        return out
    }

    fun report(id: Long): Report? {
        return readableDatabase.rawQuery(
            "SELECT r.*, (SELECT COUNT(*) FROM items i WHERE i.report_id = r.id) AS cnt " +
                "FROM reports r WHERE r.id = ?",
            arrayOf(id.toString())
        ).use { c ->
            if (c.moveToFirst()) readReport(c) else null
        }
    }

    fun insertReport(title: String, prefix: String, startSeq: Int): Long {
        val v = ContentValues()
        v.put("title", title)
        v.put("prefix", prefix)
        v.put("created_at", System.currentTimeMillis())
        v.put("next_seq", startSeq)
        return writableDatabase.insertOrThrow("reports", null, v)
    }

    fun updateReport(id: Long, title: String, prefix: String, nextSeq: Int) {
        val v = ContentValues()
        v.put("title", title)
        v.put("prefix", prefix)
        v.put("next_seq", nextSeq)
        writableDatabase.update("reports", v, "id = ?", arrayOf(id.toString()))
    }

    fun deleteReport(id: Long) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete(
                "photos",
                "item_id IN (SELECT id FROM items WHERE report_id = ?)",
                arrayOf(id.toString())
            )
            db.delete("items", "report_id = ?", arrayOf(id.toString()))
            db.delete("reports", "id = ?", arrayOf(id.toString()))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private fun readReport(c: Cursor): Report = Report(
        id = c.lng("id"),
        title = c.str("title"),
        prefix = c.str("prefix"),
        createdAt = c.lng("created_at"),
        nextSeq = c.lng("next_seq").toInt(),
        itemCount = c.lng("cnt").toInt()
    )

    // ---------- items ----------

    fun items(reportId: Long): List<Item> {
        val out = ArrayList<Item>()
        readableDatabase.rawQuery(
            "SELECT * FROM items WHERE report_id = ? ORDER BY id ASC",
            arrayOf(reportId.toString())
        ).use { c ->
            while (c.moveToNext()) out.add(readItem(c))
        }
        val byItem = HashMap<Long, ArrayList<Photo>>()
        readableDatabase.rawQuery(
            "SELECT p.* FROM photos p JOIN items i ON i.id = p.item_id " +
                "WHERE i.report_id = ? ORDER BY p.item_id, p.pos",
            arrayOf(reportId.toString())
        ).use { c ->
            while (c.moveToNext()) {
                byItem.getOrPut(c.lng("item_id")) { ArrayList() }.add(readPhoto(c))
            }
        }
        for (item in out) item.photos = byItem[item.id] ?: emptyList()
        return out
    }

    fun item(id: Long): Item? {
        val item = readableDatabase.rawQuery(
            "SELECT * FROM items WHERE id = ?",
            arrayOf(id.toString())
        ).use { c ->
            if (c.moveToFirst()) readItem(c) else null
        } ?: return null
        val photos = ArrayList<Photo>()
        readableDatabase.rawQuery(
            "SELECT * FROM photos WHERE item_id = ? ORDER BY pos",
            arrayOf(id.toString())
        ).use { c ->
            while (c.moveToNext()) photos.add(readPhoto(c))
        }
        item.photos = photos
        return item
    }

    /** Inserts the item and gives it the next sequential ID of its report. */
    fun insertItem(item: Item): Long {
        val db = writableDatabase
        db.beginTransaction()
        try {
            var prefix = ""
            var seq = 1
            db.rawQuery(
                "SELECT prefix, next_seq FROM reports WHERE id = ?",
                arrayOf(item.reportId.toString())
            ).use { c ->
                if (c.moveToFirst()) {
                    prefix = c.getString(0) ?: ""
                    seq = c.getInt(1)
                }
            }
            item.uid = formatUid(prefix, seq)
            val id = db.insertOrThrow("items", null, values(item))
            writePhotos(db, id, item.photos)
            db.execSQL(
                "UPDATE reports SET next_seq = ? WHERE id = ?",
                arrayOf<Any>(seq + 1, item.reportId)
            )
            db.setTransactionSuccessful()
            item.id = id
            return id
        } finally {
            db.endTransaction()
        }
    }

    fun updateItem(item: Item) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.update("items", values(item), "id = ?", arrayOf(item.id.toString()))
            db.delete("photos", "item_id = ?", arrayOf(item.id.toString()))
            writePhotos(db, item.id, item.photos)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun deleteItem(id: Long) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("photos", "item_id = ?", arrayOf(id.toString()))
            db.delete("items", "id = ?", arrayOf(id.toString()))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private fun writePhotos(db: SQLiteDatabase, itemId: Long, photos: List<Photo>) {
        for ((index, p) in photos.withIndex()) {
            val v = ContentValues()
            v.put("item_id", itemId)
            v.put("pos", index)
            v.put("path_orig", p.orig)
            v.put("path_final", p.shown)
            v.put("taken_at", p.takenAt)
            db.insertOrThrow("photos", null, v)
        }
    }

    private fun readPhoto(c: Cursor): Photo = Photo(
        orig = c.str("path_orig"),
        shown = c.str("path_final"),
        takenAt = c.lng("taken_at")
    )

    private fun values(i: Item): ContentValues {
        val v = ContentValues()
        v.put("report_id", i.reportId)
        v.put("uid", i.uid)
        // Columns from version 1; pictures now live in the photos table.
        v.putNull("photo_orig")
        v.putNull("photo_final")
        v.put("photo_at", 0L)
        v.put("stamped", if (i.stamped) 1 else 0)
        v.put("name", i.name)
        v.put("description", i.description)
        v.put("area", i.area)
        v.put("quantity", i.quantity)
        v.put("length", i.length)
        v.put("width", i.width)
        v.put("height", i.height)
        v.put("dim_unit", i.dimUnit)
        v.put("weight", i.weight)
        v.put("weight_unit", i.weightUnit)
        v.put("aisle", i.aisle)
        v.put("rack", i.rack)
        v.put("shelf", i.shelf)
        v.put("condition", i.condition)
        v.put("condition_at", i.conditionAt)
        return v
    }

    private fun readItem(c: Cursor): Item = Item(
        id = c.lng("id"),
        reportId = c.lng("report_id"),
        uid = c.str("uid"),
        stamped = c.lng("stamped") != 0L,
        name = c.str("name"),
        description = c.str("description"),
        area = c.str("area"),
        quantity = c.str("quantity"),
        length = c.str("length"),
        width = c.str("width"),
        height = c.str("height"),
        dimUnit = c.str("dim_unit"),
        weight = c.str("weight"),
        weightUnit = c.str("weight_unit"),
        aisle = c.str("aisle"),
        rack = c.str("rack"),
        shelf = c.str("shelf"),
        condition = c.str("condition"),
        conditionAt = c.lng("condition_at")
    )

    private fun Cursor.str(name: String): String = getString(getColumnIndexOrThrow(name)) ?: ""

    private fun Cursor.lng(name: String): Long = getLong(getColumnIndexOrThrow(name))
}

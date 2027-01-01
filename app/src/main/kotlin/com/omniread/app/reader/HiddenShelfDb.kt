package com.omniread.app.reader

import com.omniread.hidden.HiddenBook
import net.zetetic.database.sqlcipher.SQLiteDatabase
import java.io.Closeable
import java.io.File

/**
 * Hidden shelf storage encrypted by SQLCipher (feature #18). The file on disk is a SQLCipher database
 * (not a plaintext SQLite file); PRAGMA cipher_version exposes the native engine version.
 */
class HiddenShelfDb(
    file: File,
    password: String,
) : Closeable {
    private val db: SQLiteDatabase

    init {
        Loader.ensureLoaded()
        file.parentFile?.mkdirs()
        db = SQLiteDatabase.openOrCreateDatabase(file, password, null, null)
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS hidden_books (" +
                "id TEXT PRIMARY KEY, title TEXT NOT NULL, author TEXT NOT NULL DEFAULT '', " +
                "content TEXT NOT NULL DEFAULT '', added_at INTEGER NOT NULL DEFAULT 0)",
        )
    }

    fun cipherVersion(): String =
        runCatching {
            db.rawQuery("PRAGMA cipher_version", null).use { c ->
                if (c != null && c.moveToFirst()) c.getString(0).orEmpty() else ""
            }
        }.getOrDefault("")

    fun save(book: HiddenBook) {
        db.execSQL(
            "INSERT OR REPLACE INTO hidden_books(id, title, author, content, added_at) VALUES (?, ?, ?, ?, ?)",
            arrayOf(book.id, book.title, book.author, book.content, book.addedAt),
        )
    }

    fun all(): List<HiddenBook> {
        val out = ArrayList<HiddenBook>()
        db.rawQuery("SELECT id, title, author, content, added_at FROM hidden_books ORDER BY added_at ASC", null).use { c ->
            if (c != null) {
                while (c.moveToNext()) {
                    out +=
                        HiddenBook(
                            c.getString(0).orEmpty(),
                            c.getString(1).orEmpty(),
                            c.getString(2).orEmpty(),
                            c.getString(3).orEmpty(),
                            c.getLong(4),
                        )
                }
            }
        }
        return out
    }

    fun remove(id: String) {
        db.execSQL("DELETE FROM hidden_books WHERE id = ?", arrayOf<Any>(id))
    }

    override fun close() {
        runCatching { db.close() }
    }

    private object Loader {
        private var loaded = false

        @Synchronized
        fun ensureLoaded() {
            if (loaded) return
            runCatching { System.loadLibrary("sqlcipher") }
            loaded = true
        }
    }
}

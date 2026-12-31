package com.omniread.app.reader

import android.content.res.AssetManager
import com.omniread.reader.BookDocument
import com.omniread.reader.BookParser
import com.omniread.utility.BookDoctor

data class ShelfItem(
    val fileName: String,
    val title: String,
    val author: String,
    val format: String,
    val chapters: Int,
    val bytes: Int,
    val encoding: String,
)

data class ReaderPage(
    val chapterTitle: String,
    val text: String,
    val chapterIndex: Int,
    val pageInChapter: Int,
    val pagesInChapter: Int,
    val globalIndex: Int,
)

/** Bridges the pure JVM reader/Book Doctor cores to Android assets (bootstrap sample shelf). */
class BookRepository(
    private val assets: AssetManager,
    private val maxPageChars: Int = 520,
    private val filesDir: java.io.File? = null,
) {
    private val cache = LinkedHashMap<String, BookDocument>()
    private var shelfCache: List<ShelfItem>? = null

    private fun fileNames(): List<String> =
        (
            (assets.list("books") ?: emptyArray()).toList() +
                (filesDir?.listFiles()?.filter { it.isFile }?.map { it.name } ?: emptyList())
        ).filter {
            it.endsWith(".fb2", true) ||
                it.endsWith(".txt", true) ||
                it.endsWith(".epub", true) ||
                it.endsWith(".mobi", true) ||
                it.endsWith(".azw3", true) ||
                it.endsWith(".pdf", true) ||
                it.endsWith(".cbz", true) ||
                it.endsWith(".cbr", true)
        }.distinct().sorted()

    private fun bytes(name: String): ByteArray {
        val local = filesDir?.let { java.io.File(it, name) }
        return if (local != null && local.isFile) local.readBytes() else assets.open("books/$name").use { it.readBytes() }
    }

    /** Parses a bundled book; if raw parsing fails, runs Book Doctor repair and retries. */
    fun load(fileName: String): BookDocument {
        cache[fileName]?.let { return it }
        val raw = bytes(fileName)
        val doc =
            try {
                BookParser.parse(fileName, raw)
            } catch (_: Exception) {
                val repaired = BookDoctor.repair(raw).bytes
                BookParser.parse(fileName, repaired)
            }
        cache[fileName] = doc
        return doc
    }

    fun shelf(): List<ShelfItem> =
        shelfCache ?: fileNames()
            .map { name ->
                val raw = bytes(name)
                val doc = load(name)
                ShelfItem(name, doc.title, doc.author, doc.format.name, doc.chapters.size, raw.size, doc.encoding.display)
            }.also { shelfCache = it }

    fun diagnose(fileName: String): String {
        val raw = bytes(fileName)
        val d = BookDoctor.diagnose(raw)
        val toc =
            try {
                BookParser.parse(fileName, raw).chapters.map { it.title }
            } catch (_: Exception) {
                emptyList()
            }
        return buildString {
            append("Файл: $fileName (${raw.size} байт)\n")
            append("Кодировка: ${d.encoding.display} (уверенность ${(d.confidence * 100).toInt()}%)\n")
            append(
                "FB2: ${if (d.looksLikeFb2) "да" else "нет"} · HTML: ${if (d.looksLikeHtml) "да" else "нет"} · TOC: ${if (d.hasToc) "есть" else "нет"}\n",
            )
            append("Проблемы: ${if (d.issues.isEmpty()) "не обнаружены" else d.issues.joinToString(", ")}\n")
            append("Авто-TOC (${toc.size}): ${toc.joinToString(" · ")}\n")
            val plan =
                BookParser
                    .parse(fileName, raw)
                    .chapters
                    .firstOrNull()
                    ?.text
                    ?.take(180)
                    ?.replace("\n", " ") ?: ""
            append("Первая глава: $plan…")
        }
    }

    /** Paginates chapters into reader pages of ≤ maxPageChars, breaking at paragraph boundaries. */
    fun pages(fileName: String): List<ReaderPage> {
        val doc = load(fileName)
        val out = ArrayList<ReaderPage>()
        var global = 0
        doc.chapters.forEachIndexed { ci, ch ->
            val paras =
                ch.text
                    .split(Regex("\\n\\s*\\n|\\n"))
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
            val pages = ArrayList<String>()
            val sb = StringBuilder()
            for (p in paras) {
                if (sb.isNotEmpty() && sb.length + p.length + 2 > maxPageChars) {
                    pages += sb.toString().trim()
                    sb.setLength(0)
                }
                if (sb.isNotEmpty()) sb.append("\n\n")
                sb.append(p)
            }
            if (sb.isNotEmpty()) pages += sb.toString().trim()
            if (pages.isEmpty()) pages += ch.text.trim()
            pages.forEachIndexed {
                pi,
                text,
                ->
                out += ReaderPage(ch.title.ifBlank { "Глава ${ci + 1}" }, text, ci, pi, pages.size, global++)
            }
        }
        return out.ifEmpty { listOf(ReaderPage("Книга", "Текст не найден", 0, 0, 1, 0)) }
    }
}

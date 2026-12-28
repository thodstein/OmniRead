package com.omniread.database

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * API #10 — Backup, Obsidian/Anki export & Migrators (plus canonical book identity and Storage Autopilot).
 * Pure Kotlin/JVM: builds real ZIP archives with manifest, notes, progress; parsers for KOReader/Moon+/ReadEra.
 */

// ----- Canonical Book Identity (SHA-256 + fuzzy author::title + anchor) -----

data class CanonicalId(
    val sha256: String,
    val fuzzyKey: String,
    val anchor32: String,
) {
    val canonical: String get() = if (sha256.isNotBlank()) "sha256:$sha256" else "fuzzy:$fuzzyKey"
}

object BookIdentity {
    fun normalize(s: String): String =
        s
            .lowercase(Locale.ROOT)
            .replace('ё', 'е')
            .replace(Regex("[\\p{Punct}«»—–]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

    fun fuzzyKey(
        author: String,
        title: String,
    ): String = normalize(author) + "::" + normalize(title)

    /** 32-character text anchor around the cursor (cross-format position matching between FB2 and EPUB). */
    fun anchor(
        text: String,
        cursor: Int,
        radius: Int = 16,
    ): String {
        val start = (cursor - radius).coerceAtLeast(0)
        val end = (cursor + radius).coerceAtMost(text.length)
        return text
            .substring(start, end)
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(32)
    }

    fun identify(
        sha256Hex: String,
        author: String,
        title: String,
        bookText: String = "",
        cursor: Int = 0,
    ): CanonicalId =
        CanonicalId(sha256Hex.trim().lowercase(), fuzzyKey(author, title), if (bookText.isEmpty()) "" else anchor(bookText, cursor))
}

// ----- Backup snapshot -----

data class BackupBook(
    val id: String,
    val title: String,
    val author: String,
    val format: String,
    val sha256: String = "",
)

data class BackupProgress(
    val bookId: String,
    val percent: Float,
    val cfi: String = "",
    val anchor32: String = "",
)

data class BackupNote(
    val id: String,
    val bookId: String,
    val bookTitle: String,
    val author: String,
    val text: String,
    val tags: List<String> = emptyList(),
    val createdAt: Long = 0L,
)

data class BackupSnapshot(
    val books: List<BackupBook> = emptyList(),
    val progress: List<BackupProgress> = emptyList(),
    val notes: List<BackupNote> = emptyList(),
    val createdAt: Long = System.currentTimeMillis(),
)

object BackupWriter {
    const val SCHEMA = 1

    private fun esc(s: String): String = JsonPrimitive(s).toString()

    fun createZip(snapshot: BackupSnapshot): ByteArray {
        val files = LinkedHashMap<String, ByteArray>()
        val iso = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.ROOT).apply { timeZone = TimeZone.getTimeZone("UTC") }
        val manifest = "{\"schema\":$SCHEMA,\"app\":\"OmniRead\",\"createdAt\":${esc(
            iso.format(Date(snapshot.createdAt)),
        )},\"books\":${snapshot.books.size},\"notes\":${snapshot.notes.size},\"progress\":${snapshot.progress.size}}"
        files["manifest.json"] = manifest.toByteArray(StandardCharsets.UTF_8)
        files["library.json"] =
            (
                "[" +
                    snapshot.books.joinToString(
                        ",",
                    ) { b ->
                        "{\"id\":${esc(
                            b.id,
                        )},\"title\":${esc(b.title)},\"author\":${esc(b.author)},\"format\":${esc(b.format)},\"sha256\":${esc(b.sha256)}}"
                    } +
                    "]"
            ).toByteArray(StandardCharsets.UTF_8)
        files["progress.json"] =
            (
                "[" +
                    snapshot.progress.joinToString(
                        ",",
                    ) { p ->
                        "{\"bookId\":${esc(
                            p.bookId,
                        )},\"percent\":${p.percent},\"cfi\":${esc(p.cfi)},\"anchor32\":${esc(p.anchor32)}}"
                    } +
                    "]"
            ).toByteArray(StandardCharsets.UTF_8)
        for (n in snapshot.notes) {
            files["notes/${n.id.replace(Regex("[^A-Za-z0-9._-]"), "_")}.md"] =
                ObsidianExporter.renderNote(n).toByteArray(StandardCharsets.UTF_8)
        }
        return zip(files)
    }

    internal fun zip(files: Map<String, ByteArray>): ByteArray {
        val bos = ByteArrayOutputStream()
        ZipOutputStream(bos).use { z ->
            for ((name, data) in files) {
                z.putNextEntry(ZipEntry(name))
                z.write(data)
                z.closeEntry()
            }
        }
        return bos.toByteArray()
    }
}

object BackupReader {
    fun unzip(bytes: ByteArray): Map<String, ByteArray> {
        val out = LinkedHashMap<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zin ->
            while (true) {
                val e = zin.nextEntry ?: break
                if (e.isDirectory) continue
                val bos = ByteArrayOutputStream()
                val buf = ByteArray(8192)
                while (true) {
                    val n = zin.read(buf)
                    if (n <
                        0
                    ) {
                        break
                    }
                    bos.write(buf, 0, n)
                }
                out[e.name] = bos.toByteArray()
            }
        }
        return out
    }

    class BackupFormatException(
        message: String,
    ) : Exception(message)

    fun restore(bytes: ByteArray): BackupSnapshot {
        val files = unzip(bytes)
        val manifestB = files["manifest.json"] ?: throw BackupFormatException("Backup has no manifest.json")
        val manifest = Json.parseToJsonElement(String(manifestB, StandardCharsets.UTF_8)).jsonObject
        val schema = manifest["schema"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0
        if (schema != BackupWriter.SCHEMA) throw BackupFormatException("Unsupported backup schema: $schema")
        if (manifest["app"]?.jsonPrimitive?.contentOrNull != "OmniRead") throw BackupFormatException("Not an OmniRead backup")

        fun opt(name: String): String = files[name]?.let { String(it, StandardCharsets.UTF_8) } ?: "[]"
        val books =
            (Json.parseToJsonElement(opt("library.json")).jsonArray).map { el ->
                val o = el.jsonObject
                BackupBook(o.str("id"), o.str("title"), o.str("author"), o.str("format"), o.str("sha256"))
            }
        val progress =
            Json.parseToJsonElement(opt("progress.json")).jsonArray.map { el ->
                val o = el.jsonObject
                BackupProgress(
                    o.str("bookId"),
                    (o["percent"]?.jsonPrimitive?.contentOrNull?.toFloatOrNull() ?: 0f),
                    o.str("cfi"),
                    o.str("anchor32"),
                )
            }
        val notes =
            files.filterKeys { it.startsWith("notes/") && it.endsWith(".md") }.map { (_, data) ->
                ObsidianExporter.parseNote(String(data, StandardCharsets.UTF_8))
            }
        return BackupSnapshot(books, progress, notes)
    }

    private fun JsonObject.str(k: String): String = (this[k] as? JsonPrimitive)?.contentOrNull.orEmpty()
}

// ----- Obsidian export -----

object ObsidianExporter {
    fun renderNote(note: BackupNote): String {
        val created =
            SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).apply { timeZone = TimeZone.getTimeZone("UTC") }.format(
                Date(
                    if (note.createdAt >
                        0
                    ) {
                        note.createdAt
                    } else {
                        System.currentTimeMillis()
                    },
                ),
            )
        val tags = (if (note.tags.isEmpty()) listOf("omniread") else note.tags).joinToString(", ") { "\"${it.replace("\"", "")}\"" }
        return "---\ntitle: \"${note.bookTitle.replace(
            "\"",
            "'",
        )}\"\nauthor: \"${note.author.replace(
            "\"",
            "'",
        )}\"\nbook_id: \"${note.bookId}\"\nnote_id: \"${note.id}\"\ncreated: $created\ntags: [$tags]\n---\n\n# ${note.bookTitle}\n\n${note.text.trim()}\n\n%% omniread:${note.id} %%\n"
    }

    /** Exports notes grouped into one Markdown file per book. Returns relative-path -> content. */
    fun export(notes: List<BackupNote>): Map<String, String> =
        notes.groupBy { it.bookId }.entries.associate { (bookId, list) ->
            val safe = (list.first().bookTitle.ifBlank { bookId }).replace(Regex("[\\\\/:*?\"<>|]"), "_").take(80)
            "OmniRead/$safe.md" to list.joinToString("\n\n---\n\n") { renderNote(it) }
        }

    fun parseNote(md: String): BackupNote {
        fun fm(k: String): String =
            Regex("(?m)^$k:\\s*\"?(.*?)\"?\\s*$")
                .find(md)
                ?.groupValues
                ?.get(1)
                .orEmpty()
        val body =
            md
                .replace(Regex("(?s)^---\\n.*?\\n---\\n"), "")
                .replace(Regex("(?s)^# .*?\\n"), "")
                .replace(
                    Regex(
                        "(?m)^%% omniread:.*? %%" + "\\s*$",
                    ),
                    "",
                ).trim()
        val tags =
            Regex("(?m)^tags:\\s*\\[(.*?)]")
                .find(md)
                ?.groupValues
                ?.get(1)
                ?.split(',')
                ?.map {
                    it.trim().trim('"')
                }?.filter { it.isNotEmpty() }
                .orEmpty()
        return BackupNote(fm("note_id").ifEmpty { "note-${md.hashCode().toUInt()}" }, fm("book_id"), fm("title"), fm("author"), body, tags)
    }
}

// ----- Anki export -----

data class FlashCard(
    val front: String,
    val back: String,
    val tags: List<String> = emptyList(),
    val due: String = "",
)

object AnkiExporter {
    /** Tab-separated text importable by AnkiDroid (Anki 2.1 header lines). */
    fun exportTsv(
        cards: List<FlashCard>,
        deck: String = "OmniRead",
    ): String =
        buildString {
            appendLine("#separator:tab")
            appendLine("#html:false")
            appendLine("#notetype:Basic")
            appendLine("#deck column:4")
            appendLine("#tags column:3")
            for (c in cards) {
                appendLine(
                    "${c.front.replace(
                        "\t",
                        " ",
                    ).replace(
                        "\n",
                        "<br>",
                    )}\t${c.back.replace("\t", " ").replace("\n", "<br>")}\t${c.tags.joinToString(" ") { it.replace(" ", "_") }}\t$deck",
                )
            }
        }

    fun exportJson(cards: List<FlashCard>): String =
        "[" + cards.joinToString(",") { c ->
            val front = JsonPrimitive(c.front).toString()
            val back = JsonPrimitive(c.back).toString()
            val tags = c.tags.joinToString(",") { JsonPrimitive(it).toString() }
            val due = JsonPrimitive(c.due).toString()
            "{\"front\":$front,\"back\":$back,\"tags\":[$tags],\"due\":$due}"
        } + "]"

    fun parseTsv(tsv: String): List<FlashCard> =
        tsv
            .lineSequence()
            .filter { it.isNotBlank() && !it.startsWith("#") }
            .mapNotNull { line ->
                val p = line.split('\t')
                if (p.size <
                    2
                ) {
                    null
                } else {
                    FlashCard(
                        p[0],
                        p[1],
                        p
                            .getOrNull(2)
                            ?.split(' ')
                            ?.filter { it.isNotBlank() }
                            .orEmpty(),
                    )
                }
            }.toList()
}

// ----- Migrators: KOReader, Moon+ Reader, ReadEra -----

data class ImportedProgress(
    val title: String,
    val author: String,
    val percent: Float,
    val quotes: List<String> = emptyList(),
)

object KoreaderMigrator {
    private val percentRe = Regex("\\[?[\"']percent_finished[\"']\\]?\\s*[:=]\\s*([0-9.]+)")
    private val highlightTextRe = Regex("\\[\"highlight\"]\\s*=\\s*\\{[^}]*\\[\"text\"]\\s*=\\s*\"((?:[^\"\\\\]|\\\\.)*)\"")

    /** Parses KOReader sidecar metadata (*.sdr/metadata.epub.lua): percent_finished and highlighted text. */
    fun parseSidecar(lua: String, fallbackTitle: String): ImportedProgress {
        val percent = percentRe.find(lua)?.groupValues?.get(1)?.toFloatOrNull()?.takeIf { it in 0f..1f } ?: 0f
        val quotes = highlightTextRe.findAll(lua).map { it.groupValues[1].replace("\\\"", "\"").replace("\\n", " ") }.toList()
        val title = Regex("\\[?[\"']title[\"']\\]?\\s*[:=]\\s*[\"']([^\"']+)[\"']").find(lua)?.groupValues?.get(1) ?: fallbackTitle
        val author = Regex("\\[?[\"']authors[\"']\\]?\\s*[:=]\\s*[\"']([^\"']+)[\"']").find(lua)?.groupValues?.get(1).orEmpty()
        return ImportedProgress(title, author, percent * 100f, quotes)
    }
}

object MoonReaderMigrator {
    /** Moon+ Reader backup line format used by its sync/export: title|author|percent(0..100)|quote|quote... */
    fun parseBackup(text: String): List<ImportedProgress> =
        text.lines().mapNotNull { raw ->
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#")) return@mapNotNull null
            val p = line.split('|')
            if (p.size < 3) return@mapNotNull null
            val pct = p[2].trim().toFloatOrNull() ?: return@mapNotNull null
            ImportedProgress(
                p[0].trim(),
                p.getOrElse(1) { "" }.trim(),
                pct.coerceIn(0f, 100f),
                p.drop(3).map { it.trim() }.filter { it.isNotEmpty() },
            )
        }
}

object ReadEraMigrator {
    /** ReadEra CSV export: header title,author,percent,quotes(";"-separated inside quotes) with tolerant parsing. */
    fun parseCsv(csv: String): List<ImportedProgress> {
        val rows = csv.replace("\r\n", "\n").split('\n').filter { it.isNotBlank() }
        if (rows.isEmpty()) return emptyList()
        val header = rows.first().lowercase()
        val hasHeader = header.contains("title") && header.contains("percent")
        return (if (hasHeader) rows.drop(1) else rows).mapNotNull { row ->
            val cols = splitCsvRow(row)
            if (cols.size < 3) return@mapNotNull null
            val pct = cols[2].trim().trimEnd('%').toFloatOrNull() ?: return@mapNotNull null
            ImportedProgress(
                cols[0].trim(),
                cols[1].trim(),
                pct.coerceIn(0f, 100f),
                cols
                    .getOrNull(3)
                    ?.split(';')
                    ?.map {
                        it.trim()
                    }?.filter { it.isNotEmpty() }
                    .orEmpty(),
            )
        }
    }

    private fun splitCsvRow(row: String): List<String> {
        val out = ArrayList<String>()
        val sb = StringBuilder()
        var inQ = false
        for (ch in row) {
            when {
                ch == '"' -> inQ = !inQ
                ch == ',' && !inQ -> {
                    out += sb.toString()
                    sb.setLength(0)
                }
                else -> sb.append(ch)
            }
        }
        out += sb.toString()
        return out
    }
}

// ----- Storage Autopilot (feature #39) -----

data class BookFile(
    val bookId: String,
    val title: String,
    val sizeBytes: Long,
    val finished: Boolean,
    val backedUp: Boolean,
    val lastOpenedAt: Long,
)

data class AutopilotPolicy(
    val minSizeBytes: Long = 20L * 1024 * 1024,
    val onlyFinished: Boolean = true,
    val keepFreeBytes: Long =
        500L *
            1024 *
            1024,
)

object StorageAutopilot {
    /** Returns books safe to evict locally (kept: cover/progress/notes stay; remote copy exists). */
    fun plan(
        books: List<BookFile>,
        freeBytes: Long,
        policy: AutopilotPolicy = AutopilotPolicy(),
    ): List<BookFile> {
        val candidates =
            books
                .filter {
                    it.backedUp && it.sizeBytes >= policy.minSizeBytes && (!policy.onlyFinished || it.finished)
                }.sortedBy { it.lastOpenedAt }
        val need = (policy.keepFreeBytes - freeBytes).coerceAtLeast(0)
        if (need == 0L) return emptyList()
        val out = ArrayList<BookFile>()
        var freed = 0L
        for (b in candidates) {
            out += b
            freed += b.sizeBytes
            if (freed >= need) break
        }
        return out
    }
}

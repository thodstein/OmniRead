package com.omniread.translate

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import java.util.zip.GZIPInputStream

/**
 * API #4 — Offline Translate, OCR & Dictionary: StarDict / DSL / Wiktionary parsers, dictionary lookup,
 * Vocabulary Builder with % comprehension, translation cache, LibreTranslate-compatible fallback client over an
 * injectable HTTP transport, bilingual paragraph pairing. OCR/JNI (PaddleOCR/MNN) and Bergamot/slimt adapters
 * plug in behind the interfaces with explicit availability.
 */

data class DictionaryEntry(
    val word: String,
    val reading: String = "",
    val definitions: List<String>,
    val source: String = "",
)

// ----- StarDict (.ifo/.idx/.dict or .dict.dz) -----

class StarDictReader private constructor(
    private val entries: Map<String, DictionaryEntry>,
) {
    fun lookup(word: String): DictionaryEntry? = entries[word.trim().lowercase()]

    fun prefix(
        prefix: String,
        limit: Int = 20,
    ): List<DictionaryEntry> {
        val p = prefix.trim().lowercase()
        return entries
            .filterKeys { it.startsWith(p) }
            .values
            .sortedBy { it.word }
            .take(limit)
    }

    fun size(): Int = entries.size

    val bookName: String get() =
        entries.values
            .firstOrNull()
            ?.source
            .orEmpty()

    companion object {
        /** Parses .ifo + .idx + .dict (raw or dictzip/gzip) from in-memory bytes. */
        fun parse(
            ifo: String,
            idx: ByteArray,
            dict: ByteArray,
            dictIsGzip: Boolean = false,
        ): StarDictReader {
            val meta =
                ifo
                    .lineSequence()
                    .mapNotNull { l ->
                        val i = l.indexOf('=')
                        if (i >
                            0
                        ) {
                            l.substring(0, i).trim() to l.substring(i + 1).trim()
                        } else {
                            null
                        }
                    }.toMap()
            val count = meta["wordcount"]?.toIntOrNull() ?: Int.MAX_VALUE
            val bits = meta["idxoffsetbits"]?.toIntOrNull() ?: 32
            val bookName = meta["bookname"].orEmpty()
            val dictBytes = if (dictIsGzip) GZIPInputStream(dict.inputStream()).readBytes() else dict
            val bb = ByteBuffer.wrap(idx)
            val out = LinkedHashMap<String, DictionaryEntry>()
            var parsed = 0
            while (bb.hasRemaining() && parsed < count) {
                val sb = ByteArrayOutputStream()
                var b: Int = -1
                while (bb.hasRemaining()) {
                    b = bb.get().toInt() and 0xFF
                    if (b == 0) break
                    sb.write(b)
                }
                if (!bb.hasRemaining()) break
                val off: Long
                val size: Long
                if (bits ==
                    64
                ) {
                    if (bb.remaining() <
                        16
                    ) {
                        break
                    }
                    off = bb.long
                    size = bb.long
                } else {
                    if (bb.remaining() <
                        8
                    ) {
                        break
                    }
                    off = (bb.int.toLong() and 0xFFFFFFFFL)
                    size = (bb.int.toLong() and 0xFFFFFFFFL)
                }
                val word = String(sb.toByteArray(), StandardCharsets.UTF_8)
                if (off < 0 || size < 0 || off + size > dictBytes.size) {
                    parsed++
                    continue
                }
                val raw = String(dictBytes, off.toInt(), size.toInt(), StandardCharsets.UTF_8)
                val defs = cleanDefinitions(raw)
                val key = word.lowercase()
                val prev = out[key]
                out[key] =
                    if (prev ==
                        null
                    ) {
                        DictionaryEntry(word, definitions = defs, source = bookName)
                    } else {
                        prev.copy(
                            definitions =
                                prev.definitions + defs,
                        )
                    }
                parsed++
            }
            return StarDictReader(out)
        }

        /** StarDict article body uses a one-byte type tag per line: m=plain, l=locale, g=PTR, x=xdxf, t=phonetic, y=... */
        fun cleanDefinitions(raw: String): List<String> =
            raw
                .split('\u0000')
                .flatMap { part ->
                    part.replace("\r", "").split('\n').mapIndexedNotNull { i, line ->
                        if (i == 0) {
                            null
                        } else {
                            val tag = line.firstOrNull() ?: return@mapIndexedNotNull null
                            val body = line.drop(1).trim()
                            when (tag) {
                                'm', 'l', 'w' -> body
                                't' -> "[$body]"
                                else -> null
                            }?.takeIf { it.isNotBlank() }
                        }
                    }
                }.takeIf { it.isNotEmpty() } ?: listOf(raw.replace('\n', ' ').trim())
    }
}

// ----- DSL (GoldenDict / ABBYY Lingvo) -----

object DslParser {
    private fun clean(s: String): String =
        s
            .replace(Regex("\\[/?[a-z0-9]+]"), "") // [m1] [trn] [i] [/i] [b] ...
            .replace(Regex("\\[ref](.*?)\\[/ref]"), "$1")
            .replace(Regex("\\[!trs]|\\[/!trs]|\\[p]|\\[/p]"), " ")
            .replace(Regex("[ \\t]+"), " ")
            .trim()

    /** Parses DSL text into entries: article header = unindented line, body = following indented lines. */
    fun parse(text: String): List<DictionaryEntry> {
        val out = ArrayList<DictionaryEntry>()
        var head: String? = null
        val body = ArrayList<String>()

        fun flush() {
            val h =
                head ?: return
            val defs = body.map { clean(it) }.filter { it.isNotBlank() }
            if (defs.isNotEmpty()) {
                out +=
                    DictionaryEntry(clean(h), definitions = defs, source = "DSL")
            }
            head = null
            body.clear()
        }
        for (raw in text.replace("\r\n", "\n").split('\n')) {
            if (raw.isBlank()) continue
            if (raw.startsWith("#") || raw.startsWith("~")) continue // DSL directives/comments
            val indented = raw.first().isWhitespace()
            if (!indented) {
                flush()
                head = raw.trim()
            } else if (head != null) {
                body += raw.trim()
            }
        }
        flush()
        return out
    }
}

// ----- Wiktionary / Kaikki JSONL -----

object WiktionaryParser {
    fun parseJsonl(jsonl: String): List<DictionaryEntry> {
        val out = ArrayList<DictionaryEntry>()
        for (line in jsonl.lineSequence()) {
            if (line.isBlank()) continue
            val o =
                try {
                    Json.parseToJsonElement(line).jsonObject
                } catch (_: Exception) {
                    continue
                }
            val word = (o["word"] as? JsonPrimitive)?.contentOrNull ?: continue
            val pos = (o["pos"] as? JsonPrimitive)?.contentOrNull.orEmpty()
            val lang = (o["lang_code"] as? JsonPrimitive)?.contentOrNull.orEmpty()
            val senses = o["senses"]?.let { runCatching { it.jsonArray }.getOrNull() }.orEmpty()
            val defs =
                senses
                    .flatMap { s -> (s as? JsonObject)?.get("glosses")?.let { runCatching { it.jsonArray }.getOrNull() }.orEmpty() }
                    .mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
                    .filter { it.isNotBlank() }
                    .map { if (pos.isNotBlank()) "$pos: $it" else it }
            if (defs.isNotEmpty()) {
                out +=
                    DictionaryEntry(word, definitions = defs, source = if (lang.isNotBlank()) "Wiktionary:$lang" else "Wiktionary")
            }
        }
        return out
    }
}

class DictionaryStore(
    entries: List<DictionaryEntry> = emptyList(),
) {
    private val map = LinkedHashMap<String, MutableList<DictionaryEntry>>()

    init {
        addAll(entries)
    }

    fun add(e: DictionaryEntry) {
        map.getOrPut(e.word.lowercase()) { ArrayList() }.add(e)
    }

    fun addAll(list: List<DictionaryEntry>) {
        list.forEach { add(it) }
    }

    fun lookup(word: String): List<DictionaryEntry> = map[word.trim().lowercase()].orEmpty()

    fun size(): Int = map.values.sumOf { it.size }

    fun words(): Set<String> = map.keys
}

// ----- Vocabulary Builder (feature #35) -----

enum class VocabStatus { NEW, LEARNING, KNOWN }

class VocabBuilder(
    initial: Map<String, VocabStatus> = emptyMap(),
) {
    private val statuses = LinkedHashMap<String, VocabStatus>().apply { putAll(initial) }
    private val contexts = LinkedHashMap<String, MutableList<String>>()
    private val seenCount = HashMap<String, Int>()

    private fun norm(w: String) =
        w
            .trim()
            .lowercase()
            .replace('ё', 'е')
            .trim('.', ',', '!', '?', ';', ':', '«', '»', '"', '(', ')')

    fun status(word: String): VocabStatus = statuses[norm(word)] ?: VocabStatus.NEW

    fun mark(
        word: String,
        status: VocabStatus,
    ) {
        statuses[norm(word)] = status
    }

    fun addLookup(
        word: String,
        context: String,
    ) {
        val w = norm(word)
        if (w.isEmpty()) return
        statuses.putIfAbsent(w, VocabStatus.LEARNING) // looking a word up means it is being learned
        if (context.isNotBlank()) contexts.getOrPut(w) { ArrayList() }.apply { if (size < 5 && context !in this) add(context) }
    }

    fun contextsOf(word: String): List<String> = contexts[norm(word)].orEmpty()

    fun recordReading(text: String) {
        for (m in Regex("[\\p{L}\\p{N}'-]+").findAll(text.lowercase())) seenCount.merge(m.value, 1, Int::plus)
    }

    fun frequency(): List<Pair<String, Int>> = seenCount.entries.sortedByDescending { it.value }.map { it.key to it.value }

    fun knownCount(): Int = statuses.values.count { it == VocabStatus.KNOWN }

    fun size(): Int = statuses.size

    private fun tokenize(text: String): List<String> =
        Regex("[\\p{L}]+(?:['’-][\\p{L}]+)*")
            .findAll(text.lowercase().replace('ё', 'е'))
            .map {
                it.value
            }.toList()

    /** % of tokens the reader already knows (KNOWN or explicitly marked) — used to predict book difficulty. */
    fun comprehensionPercent(
        text: String,
        knownExtra: Set<String> = emptySet(),
    ): Double {
        val tokens = tokenize(text)
        if (tokens.isEmpty()) return 100.0
        val extra = knownExtra.map { norm(it) }.toSet()
        val known = tokens.count { t -> statuses[norm(t)] == VocabStatus.KNOWN || norm(t) in extra }
        return known * 100.0 / tokens.size
    }

    /** Distinct new words worth learning, most frequent first, annotated with current status. */
    fun unknownWords(
        text: String,
        limit: Int = 20,
    ): List<Pair<String, VocabStatus>> =
        tokenize(text)
            .filter {
                status(norm(it)) !=
                    VocabStatus.KNOWN &&
                    it.length >= 4
            }.groupingBy { norm(it) }
            .eachCount()
            .entries
            .sortedByDescending { it.value }
            .take(limit)
            .map { it.key to status(it.key) }
}

// ----- Translation pipeline -----

data class TranslationRequest(
    val text: String,
    val sourceLang: String = "auto",
    val targetLang: String = "ru",
    val format: String = "text",
)

fun interface HttpPost {
    fun post(
        url: String,
        headers: Map<String, String>,
        body: String,
    ): HttpResponse
}

data class HttpResponse(
    val code: Int,
    val body: String,
)

interface Translator {
    val id: String
    val isAvailable: Boolean

    fun translate(request: TranslationRequest): String
}

/** LibreTranslate-compatible fallback: the user supplies a self-hosted instance URL (no vendor cloud). */
class LibreTranslateClient(
    private val transport: HttpPost,
    private val baseUrl: String,
    private val apiKey: String = "",
) : Translator {
    override val id = "libretranslate"
    override val isAvailable = true

    override fun translate(request: TranslationRequest): String {
        val payload =
            "{\"q\":${JsonPrimitive(
                request.text,
            )},\"source\":${JsonPrimitive(
                request.sourceLang,
            )},\"target\":${JsonPrimitive(request.targetLang)},\"format\":${JsonPrimitive(request.format)}" +
                (if (apiKey.isNotBlank()) ",\"api_key\":${JsonPrimitive(apiKey)}" else "") +
                "}"
        val r = transport.post("${baseUrl.trimEnd('/')}/translate", mapOf("Content-Type" to "application/json"), payload)
        if (r.code !in 200..299) throw TranslationException("LibreTranslate HTTP ${r.code}: ${r.body.take(200)}")
        val o = Json.parseToJsonElement(r.body).jsonObject
        return (o["translatedText"] as? JsonPrimitive)?.contentOrNull
            ?: throw TranslationException("LibreTranslate response has no translatedText")
    }
}

class TranslationException(
    message: String,
) : Exception(message)

class DictionaryTranslator(
    private val store: DictionaryStore,
    override val id: String = "dictionary",
) : Translator {
    override val isAvailable: Boolean = true

    private fun gloss(e: DictionaryEntry?): String? = e?.definitions?.firstOrNull()?.replaceFirst(Regex("^(?:noun|verb|adj|adv|adjective|adverb|pronoun|preposition|conjunction|interjection): "), "")

    override fun translate(request: TranslationRequest): String {
        val direct = store.lookup(request.text).mapNotNull { gloss(it) }.takeIf { it.isNotEmpty() }
        if (direct != null) return direct.joinToString("; ")
        val words = request.text.split(Regex("\\s+")).filter { it.isNotBlank() }
        val parts = words.map { w ->
            val key = w.trim('.', ',', '!', '?', ';', ':', '"', '»', '«')
            val g = gloss(store.lookup(key).firstOrNull())
            if (g.isNullOrBlank()) w else g
        }
        return parts.joinToString(" ")
    }
}

/** Ordered fallback chain: first available/high-quality translator wins; later ones are fallbacks. */
class FallbackTranslator(
    private val translators: List<Translator>,
) : Translator {
    override val id = "fallback(${translators.joinToString(",") { it.id }})"
    override val isAvailable: Boolean get() = translators.any { it.isAvailable }

    override fun translate(request: TranslationRequest): String {
        var last: Exception? = null
        for (t in translators) {
            if (!t.isAvailable) continue
            try {
                return t.translate(request)
            } catch (e: Exception) {
                last = e
            }
        }
        throw last ?: TranslationException("No translator available")
    }
}

class TranslationCache(
    private val maxEntries: Int = 500,
) {
    private val map = LinkedHashMap<String, String>(16, 0.75f, true)

    fun key(req: TranslationRequest): String = "${req.sourceLang}>${req.targetLang}:${req.format}:${req.text.trim()}"

    fun get(req: TranslationRequest): String? = map[key(req)]

    fun put(
        req: TranslationRequest,
        translation: String,
    ) {
        map[key(req)] = translation
        while (map.size >
            maxEntries
        ) {
            val it = map.entries.iterator()
            it.next()
            it.remove()
        }
    }

    fun size(): Int = map.size

    fun cached(
        req: TranslationRequest,
        translator: Translator,
    ): String = get(req) ?: translator.translate(req).also { put(req, it) }
}

// ----- Bilingual parallel reading (feature #3) -----

data class ParallelParagraph(
    val original: String,
    val translated: String,
)

object ParallelReader {
    fun splitParagraphs(text: String): List<String> =
        text
            .replace("\r\n", "\n")
            .split(Regex("\\n\\s*\\n"))
            .map { it.trim() }
            .filter { it.isNotEmpty() }

    fun pair(
        original: String,
        translated: String,
    ): List<ParallelParagraph> {
        val o = splitParagraphs(original)
        val t = splitParagraphs(translated)
        return o.mapIndexed { i, p -> ParallelParagraph(p, t.getOrElse(i) { "" }) }
    }

    /** Translates paragraph-by-paragraph (cached), preserving structure; skips blank paragraphs. */
    fun translateParagraphs(
        text: String,
        targetLang: String,
        translator: Translator,
        cache: TranslationCache,
        sourceLang: String = "auto",
    ): List<ParallelParagraph> {
        val paras = splitParagraphs(text)
        return paras.map { p -> ParallelParagraph(p, cache.cached(TranslationRequest(p, sourceLang, targetLang), translator)) }
    }
}

/** OCR engine contract (PaddleOCR/MNN JNI on Android). JVM default reports unavailability honestly. */
interface OcrEngine {
    val isAvailable: Boolean

    fun recognize(imageBytes: ByteArray): List<String>
}

class UnavailableOcrEngine : OcrEngine {
    override val isAvailable = false

    override fun recognize(imageBytes: ByteArray): List<String> = emptyList()
}

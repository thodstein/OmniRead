package com.omniread.stt

import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.util.zip.CRC32
import java.util.zip.ZipEntry

/**
 * API #3 — Offline STT & Audio-to-Book: energy VAD over 16 kHz PCM, hands-free voice commands, Whispersync
 * text↔audio alignment, and Audio-to-Book export (Markdown + EPUB3). Engines (whisper.cpp / sherpa-onnx ASR)
 * plug in behind [SttEngine]; the JVM core is deterministic and testable without native libraries.
 */

data class TranscriptSegment(
    val startMs: Long,
    val endMs: Long,
    val text: String,
    val confidence: Float = 1f,
)

interface SttEngine {
    val id: String
    val isAvailable: Boolean

    /** Transcribes 16 kHz mono PCM16; returns segments with timestamps relative to [offsetMs]. */
    fun transcribe(
        pcm16k: ShortArray,
        sampleRateHz: Int = 16000,
        offsetMs: Long = 0,
    ): List<TranscriptSegment>
}

/** Test/fallback engine: returns nothing (never fabricates text). Availability is explicit. */
class UnavailableSttEngine(
    override val id: String = "unavailable",
) : SttEngine {
    override val isAvailable: Boolean = false

    override fun transcribe(
        pcm16k: ShortArray,
        sampleRateHz: Int,
        offsetMs: Long,
    ): List<TranscriptSegment> = emptyList()
}

/** Maps whisper.cpp / sherpa-onnx JNI results onto the common engine contract. */
class NativeSttEngine(
    override val id: String,
    private val nativeAvailable: Boolean,
    private val backend: (ShortArray, Int) -> List<TranscriptSegment>,
) : SttEngine {
    override val isAvailable: Boolean get() = nativeAvailable

    override fun transcribe(
        pcm16k: ShortArray,
        sampleRateHz: Int,
        offsetMs: Long,
    ): List<TranscriptSegment> =
        if (!nativeAvailable) {
            emptyList()
        } else {
            backend(pcm16k, sampleRateHz).map {
                it.copy(
                    startMs = it.startMs + offsetMs,
                    endMs =
                        it.endMs + offsetMs,
                )
            }
        }
}

data class SpeechSegment(
    val startSample: Long,
    val endSample: Long,
    val startMs: Long,
    val endMs: Long,
)

/** Energy + zero-crossing VAD. Frame 20 ms (320 samples @ 16 kHz), speech starts above [energyThreshold], ends after [hangoverFrames] quiet frames. */
class VadDetector(
    private val sampleRateHz: Int = 16000,
    private val frameMs: Int = 20,
    private val energyThreshold: Double = 0.012,
    private val minSpeechMs: Int = 200,
    private val hangoverFrames: Int = 15,
) {
    fun detect(samples: ShortArray): List<SpeechSegment> {
        val frame = sampleRateHz * frameMs / 1000
        if (frame <= 0 || samples.isEmpty()) return emptyList()
        val out = ArrayList<SpeechSegment>()
        var inSpeech = false
        var startFrame = 0
        var lastVoiceFrame = -1
        var quiet = 0
        val totalFrames = samples.size / frame
        for (f in 0 until totalFrames) {
            var sum = 0.0
            var zc = 0
            var prev = 0
            for (i in 0 until frame) {
                val s = samples[f * frame + i].toInt()
                val v =
                    s / 32768.0
                sum += v * v
                if (i > 0 && (s >= 0) != (prev >= 0)) zc++
                prev = s
            }
            val rms = kotlin.math.sqrt(sum / frame)
            val zcr = zc.toDouble() / frame
            val voiced = rms > energyThreshold && zcr < 0.35
            if (voiced) {
                if (!inSpeech) {
                    inSpeech = true
                    startFrame = f
                }
                lastVoiceFrame = f
                quiet = 0
            } else if (inSpeech) {
                quiet++
                if (quiet > hangoverFrames) {
                    val startSample = startFrame.toLong() * frame
                    val endSample = (lastVoiceFrame + 1).toLong() * frame
                    if ((endSample - startSample) * 1000 / sampleRateHz >=
                        minSpeechMs
                    ) {
                        out +=
                            SpeechSegment(startSample, endSample, startSample * 1000 / sampleRateHz, endSample * 1000 / sampleRateHz)
                    }
                    inSpeech = false
                    quiet = 0
                }
            }
        }
        if (inSpeech && lastVoiceFrame >= startFrame) {
            val startSample = startFrame.toLong() * frame
            val endSample = (lastVoiceFrame + 1).toLong() * frame
            if ((endSample - startSample) * 1000 / sampleRateHz >=
                minSpeechMs
            ) {
                out +=
                    SpeechSegment(startSample, endSample, startSample * 1000 / sampleRateHz, endSample * 1000 / sampleRateHz)
            }
        }
        return out
    }
}

enum class VoiceIntent { OPEN_BOOK, NEXT_PAGE, PREV_PAGE, BOOKMARK_ADD, TTS_TOGGLE, TRANSLATE_PARAGRAPH, DICTIONARY_LOOKUP, SEARCH, NOTE_ADD, UNKNOWN }

data class VoiceCommandResult(
    val intent: VoiceIntent,
    val slots: Map<String, String> = emptyMap(),
    val confidence: Float = 0f,
    val raw: String = "",
)

object VoiceCommandMatcher {
    private data class Rule(
        val intent: VoiceIntent,
        val regex: Regex,
    )

    private val rules =
        listOf(
            Rule(VoiceIntent.OPEN_BOOK, Regex("^(?:открой|запусти|open)\\s+(?:книгу\\s+)?(.+)$")),
            Rule(VoiceIntent.NEXT_PAGE, Regex("^(?:дальше|вперёд|следующая(?: страница)?|next(?: page)?)$")),
            Rule(VoiceIntent.PREV_PAGE, Regex("^(?:назад|предыдущая(?: страница)?|previous(?: page)?)$")),
            Rule(VoiceIntent.BOOKMARK_ADD, Regex("^(?:закладка|запомни (?:место|страницу)|bookmark)$")),
            Rule(VoiceIntent.TTS_TOGGLE, Regex("^(?:читай|озвучь|запусти озвучку|пауза|стоп читать|read(?: aloud)?|pause)$")),
            Rule(VoiceIntent.TRANSLATE_PARAGRAPH, Regex("^(?:переведи|translate)\\s*(?:абзац|параграф|текст)?$")),
            Rule(VoiceIntent.DICTIONARY_LOOKUP, Regex("^(?:что значит|значение слова|перевод слова|define)\\s+(.+)$")),
            Rule(VoiceIntent.SEARCH, Regex("^(?:найди|ищи|поиск|search)\\s+(.+)$")),
            Rule(VoiceIntent.NOTE_ADD, Regex("^(?:заметка|запиши|note)\\s*[:,-]?\\s*(.+)$")),
        )

    fun normalize(text: String): String =
        text
            .lowercase()
            .replace(
                'ё',
                'е',
            ).replace(
                Regex("[\\u2010-\\u2015]"),
                " ",
            ).replace(Regex("[^\\p{L}\\p{N}\\s:,-]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .trimEnd('.', '!', '?')

    fun match(text: String): VoiceCommandResult {
        val norm = normalize(text)
        if (norm.isEmpty()) return VoiceCommandResult(VoiceIntent.UNKNOWN, raw = text)
        for (r in rules) {
            val m = r.regex.matchEntire(norm) ?: continue
            val slot = if (m.groupValues.size > 1) m.groupValues[1].trim() else ""
            val slots =
                when (r.intent) {
                    VoiceIntent.OPEN_BOOK -> mapOf("book" to slot)
                    VoiceIntent.DICTIONARY_LOOKUP -> mapOf("word" to slot)
                    VoiceIntent.SEARCH -> mapOf("query" to slot)
                    VoiceIntent.NOTE_ADD -> mapOf("note" to slot)
                    else -> emptyMap()
                }
            return VoiceCommandResult(
                r.intent,
                slots,
                if (slot.isEmpty() &&
                    r.intent in listOf(VoiceIntent.OPEN_BOOK, VoiceIntent.DICTIONARY_LOOKUP, VoiceIntent.SEARCH, VoiceIntent.NOTE_ADD)
                ) {
                    0.6f
                } else {
                    0.95f
                },
                text,
            )
        }
        return VoiceCommandResult(VoiceIntent.UNKNOWN, raw = text)
    }
}

/** Local Whispersync (feature #5): monotonic mapping audio time ↔ character offset in the book text. */
data class SyncPoint(
    val audioMs: Long,
    val charOffset: Int,
)

object WhispersyncAligner {
    private fun normWords(s: String): List<Pair<String, Int>> {
        val out = ArrayList<Pair<String, Int>>()
        for (m in Regex("[\\p{L}\\p{N}]+").findAll(s.lowercase().replace('ё', 'е'))) out += m.value to m.range.first
        return out
    }

    /**
     * Aligns transcript segments (with timecodes) to the book text. Uses normalized token matching with a moving
     * cursor and extrapolates unmatched words by proportional time; returns a strictly increasing SyncPoint list.
     */
    fun align(
        bookText: String,
        segments: List<TranscriptSegment>,
        leadChars: Int = 0,
        leadMs: Long = 0,
    ): List<SyncPoint> {
        val book = normWords(bookText)
        if (book.isEmpty() || segments.isEmpty()) return emptyList()
        val points = ArrayList<SyncPoint>()
        var cursor = leadChars.coerceAtLeast(0)
        var prevMs = leadMs - 1
        for (seg in segments.sortedBy { it.startMs }) {
            val words = normWords(seg.text)
            if (words.isEmpty()) continue
            val dur = (seg.endMs - seg.startMs).coerceAtLeast(1L)
            for ((i, w) in words.withIndex()) {
                // search near the cursor (window 400 tokens) for the transcribed word
                var found = -1
                val limit = minOf(book.size, cursor + 400)
                for (j in cursor until limit) {
                    if (book[j].first == w.first) {
                        found = j
                        break
                    }
                }
                if (found < 0) continue
                val charOffset = book[found].second
                val t = seg.startMs + dur * i / words.size
                if (t > prevMs &&
                    (points.isEmpty() || charOffset >= points.last().charOffset)
                ) {
                    points += SyncPoint(t, charOffset)
                    prevMs = t
                }
                cursor = found + 1
            }
        }
        return points
    }

    /** Given audio position, returns nearest character offset (last sync point at or before audioMs). */
    fun charAt(
        points: List<SyncPoint>,
        audioMs: Long,
    ): Int? = points.lastOrNull { it.audioMs <= audioMs }?.charOffset

    fun audioAt(
        points: List<SyncPoint>,
        charOffset: Int,
    ): Long? = points.lastOrNull { it.charOffset <= charOffset }?.audioMs
}

/** Audio-to-Book (feature #37): transcript segments → structured Markdown or minimal valid EPUB3. */
object AudioToBookExporter {
    data class Meta(
        val title: String,
        val author: String = "",
        val language: String = "ru",
        val source: String = "",
    )

    fun toMarkdown(
        segments: List<TranscriptSegment>,
        meta: Meta,
        chapterEveryMs: Long = 300_000L,
    ): String =
        buildString {
            appendLine("# ${meta.title}")
            if (meta.author.isNotBlank()) appendLine().appendLine("_${meta.author}_")
            appendLine()
            if (meta.source.isNotBlank()) appendLine("Источник: ${meta.source}").appendLine()
            var nextChapter = 0L
            var n = 0
            for (s in segments) {
                if (s.startMs >=
                    nextChapter
                ) {
                    n++
                    nextChapter = s.startMs + chapterEveryMs
                    appendLine("## Глава $n — ${fmt(s.startMs)}")
                    appendLine()
                }
                appendLine("[${fmt(s.startMs)}] ${s.text.trim()}")
                appendLine()
            }
        }

    fun fmt(ms: Long): String {
        val total = ms / 1000
        return "%02d:%02d".format(total / 60, total % 60)
    }

    /** Builds an EPUB3 archive (stored entries, valid mimetype first). */
    fun toEpub(
        segments: List<TranscriptSegment>,
        meta: Meta,
        chapterEveryMs: Long = 300_000L,
    ): ByteArray {
        val chapters = ArrayList<Pair<String, String>>()
        var curTitle = "Глава 1"
        var sb = StringBuilder()
        var nextChapter = 0L
        var n = 1
        for (s in segments) {
            if (s.startMs >= nextChapter) {
                if (sb.isNotBlank()) chapters += curTitle to sb.toString()
                n++
                nextChapter = s.startMs + chapterEveryMs
                curTitle = "Глава $n — ${fmt(s.startMs)}"
                sb = StringBuilder()
            }
            sb.append("<p><span class=\"ts\">[${fmt(s.startMs)}]</span> ${esc(s.text.trim())}</p>\n")
        }
        if (sb.isNotBlank()) chapters += curTitle to sb.toString()
        if (chapters.isEmpty()) chapters += "Глава 1" to "<p></p>"
        val id =
            "urn:uuid:" +
                java.util.UUID
                    .nameUUIDFromBytes((meta.title + meta.author).toByteArray())
                    .toString()
        val manifest = StringBuilder()
        val spine = StringBuilder()
        val nav = StringBuilder()
        chapters.forEachIndexed {
            i,
            (t, _),
            ->
            manifest.append("<item id=\"c${i + 1}\" href=\"ch${i + 1}.xhtml\" media-type=\"application/xhtml+xml\"/>\n")
            spine.append("<itemref idref=\"c${i + 1}\"/>\n")
            nav.append("<li><a href=\"ch${i + 1}.xhtml\">${esc(t)}</a></li>\n")
        }
        manifest.append("<item id=\"nav\" href=\"nav.xhtml\" media-type=\"application/xhtml+xml\" properties=\"nav\"/>\n")
        spine.insert(0, "<itemref idref=\"nav\"/>\n")
        val opf = """<?xml version="1.0" encoding="UTF-8"?><package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="bookid"><metadata xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:identifier id="bookid">$id</dc:identifier><dc:title>${esc(
            meta.title,
        )}</dc:title><dc:creator>${esc(
            meta.author,
        )}</dc:creator><dc:language>${meta.language}</dc:language><meta property="dcterms:modified">2026-01-01T00:00:00Z</meta></metadata><manifest>$manifest</manifest><spine>$spine</spine></package>"""
        val navXhtml = xhtml("Содержание", "<nav epub:type=\"toc\" id=\"toc\"><h1>Содержание</h1><ol>$nav</ol></nav>", meta.language)
        val files = LinkedHashMap<String, ByteArray>()
        files["META-INF/container.xml"] =
            """<?xml version="1.0"?><container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container"><rootfiles><rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/></rootfiles></container>""".toByteArray()
        files["OEBPS/content.opf"] = opf.toByteArray(StandardCharsets.UTF_8)
        files["OEBPS/nav.xhtml"] = navXhtml.toByteArray(StandardCharsets.UTF_8)
        chapters.forEachIndexed { i, (t, body) ->
            files["OEBPS/ch${i + 1}.xhtml"] =
                xhtml(t, body, meta.language).toByteArray(StandardCharsets.UTF_8)
        }
        return zipStored(files)
    }

    private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

    private fun xhtml(
        title: String,
        body: String,
        lang: String,
    ) =
        """<?xml version="1.0" encoding="UTF-8"?><html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops" xml:lang="$lang"><head><title>${esc(
            title,
        )}</title></head><body>$body</body></html>"""

    /** STORED-only ZIP writer (EPUB allows stored mimetype; no external library, deterministic timestamps). */
    private fun zipStored(files: Map<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        val central = ByteArrayOutputStream()
        var offset = 0
        val entries = listOf("mimetype" to "application/epub+zip".toByteArray()) + files.map { it.key to it.value }
        for ((name, data) in entries) {
            val nameB = name.toByteArray(StandardCharsets.UTF_8)
            val crc = CRC32().also { it.update(data) }.value
            val local = ByteArrayOutputStream()
            val le =
                java.nio.ByteBuffer
                    .allocate(30)
                    .order(java.nio.ByteOrder.LITTLE_ENDIAN)
            le.putInt(0x04034b50)
            le.putShort(20)
            le.putShort(0)
            le.putShort(0)
            le.putShort(0)
            le.putShort(0)
            le.putInt(crc.toInt())
            le.putInt(data.size)
            le.putInt(data.size)
            le.putShort(nameB.size.toShort())
            le.putShort(0)
            local.write(le.array())
            local.write(nameB)
            local.write(data)
            val cen =
                java.nio.ByteBuffer
                    .allocate(46)
                    .order(java.nio.ByteOrder.LITTLE_ENDIAN)
            cen.putInt(0x02014b50)
            cen.putShort(20)
            cen.putShort(20)
            cen.putShort(0)
            cen.putShort(0)
            cen.putShort(0)
            cen.putShort(0)
            cen.putInt(crc.toInt())
            cen.putInt(data.size)
            cen.putInt(data.size)
            cen.putShort(nameB.size.toShort())
            cen.putShort(0)
            cen.putShort(0)
            cen.putShort(0)
            cen.putShort(0)
            cen.putInt(0)
            cen.putInt(offset)
            central.write(cen.array())
            central.write(nameB)
            out.write(local.toByteArray())
            offset += local.size()
        }
        val cenBytes = central.toByteArray()
        val end =
            java.nio.ByteBuffer
                .allocate(22)
                .order(java.nio.ByteOrder.LITTLE_ENDIAN)
        end.putInt(0x06054b50)
        end.putShort(0)
        end.putShort(0)
        end.putShort(entries.size.toShort())
        end.putShort(entries.size.toShort())
        end.putInt(cenBytes.size)
        end.putInt(offset)
        end.putShort(0)
        out.write(cenBytes)
        out.write(end.array())
        return out.toByteArray()
    }
}

@Suppress("unused")
private fun reservedZipEntry(): ZipEntry = ZipEntry("unused")

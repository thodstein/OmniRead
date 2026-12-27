package com.omniread.utility

import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets

/**
 * API #12 — Book Doctor, Ambient, Smart Context & Diagnostics (features #22, #23, #32, #39, #40).
 * Pure Kotlin/JVM; Android adds juniversalchardet/dumpsys/Glance adapters on top.
 */

enum class TextEncoding(
    val charsetName: String,
    val display: String,
) {
    UTF8("UTF-8", "UTF-8"),
    UTF8_BOM("UTF-8", "UTF-8 (BOM)"),
    WINDOWS_1251("windows-1251", "Windows-1251"),
    KOI8_R("KOI8-R", "KOI8-R"),
    IBM866("IBM866", "CP866"),
    ISO_8859_1("ISO-8859-1", "Latin-1"),
}

data class BookDiagnosis(
    val encoding: TextEncoding,
    val confidence: Float,
    val issues: List<String>,
    val looksLikeFb2: Boolean,
    val looksLikeHtml: Boolean,
    val hasToc: Boolean,
)

object BookDoctor {
    private val RU_COMMON = "оеаинтсрвлкмдпуяыьгзбчйхжшюцщэфъё".toSet()

    /** Strict UTF-8 validity check (rejects overlong/invalid sequences). */
    fun isValidUtf8(bytes: ByteArray): Boolean =
        try {
            StandardCharsets.UTF_8
                .newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes))
            true
        } catch (_: Exception) {
            false
        }

    /** Heuristic score: share of decoded Cyrillic letters that are common Russian letters. */
    private fun cyrillicScore(
        bytes: ByteArray,
        charset: Charset,
        probe: Int = 4096,
    ): Float {
        val text = String(bytes, 0, minOf(bytes.size, probe), charset)
        var cyr = 0
        var common = 0
        var other = 0
        for (ch in text) {
            when {
                ch in 'А'..'я' || ch == 'Ё' || ch == 'ё' -> {
                    cyr++
                    if (ch.lowercaseChar() in RU_COMMON) common++
                }
                ch.isLetter() && ch.code > 127 -> other++
            }
        }
        val total = cyr + other
        if (total == 0) return 0f
        val core = (cyr.toFloat() / total) * (if (cyr > 0) common.toFloat() / cyr else 0f)
        if (cyr < 8) return core
        // Frequent Russian bigrams separate a genuine decoding (CP1251/KOI8-R/CP866) from mojibake.
        val lower = text.lowercase()
        val bigrams =
            listOf(
                "ст",
                "но",
                "то",
                "на",
                "ен",
                "ов",
                "ни",
                "ра",
                "во",
                "ко",
                "ро",
                "по",
                "пр",
                "ос",
                "ли",
                "ре",
                "ер",
                "ал",
                "го",
                "не",
                "ть",
                "ся",
                "ет",
                "бы",
                "чт",
            )
        var hits = 0
        for (bg in bigrams) {
            var idx = lower.indexOf(bg)
            while (idx >= 0) {
                hits++
                idx = lower.indexOf(bg, idx + 2)
            }
        }
        val possible = (cyr / 2).coerceAtLeast(1)
        return core * (0.55f + 0.45f * (hits.toFloat() / possible).coerceAtMost(1f))
    }

    fun detectEncoding(bytes: ByteArray): Pair<TextEncoding, Float> {
        if (bytes.size >= 3 &&
            bytes[0] == 0xEF.toByte() &&
            bytes[1] == 0xBB.toByte() &&
            bytes[2] == 0xBF.toByte()
        ) {
            return TextEncoding.UTF8_BOM to 1f
        }
        if (isValidUtf8(bytes)) {
            val hasHigh = bytes.any { it < 0 }
            return TextEncoding.UTF8 to if (hasHigh) 0.99f else 0.9f
        }
        val candidates = listOf(TextEncoding.WINDOWS_1251, TextEncoding.KOI8_R, TextEncoding.IBM866)
        val scored = candidates.map { enc -> enc to cyrillicScore(bytes, Charset.forName(enc.charsetName)) }
        val best = scored.maxByOrNull { it.second } ?: (TextEncoding.WINDOWS_1251 to 0f)
        val second = scored.filter { it.first != best.first }.maxOfOrNull { it.second } ?: 0f
        val conf = (0.5f + (best.second - second)).coerceIn(0.3f, 0.99f) * if (best.second > 0.05f) 1f else 0.4f
        return best.first to conf
    }

    /** Detect XML declaration encoding (e.g. windows-1251) and trust it when valid for the payload. */
    fun declaredXmlEncoding(bytes: ByteArray): Charset? {
        val head = String(bytes, 0, minOf(bytes.size, 256), StandardCharsets.ISO_8859_1)
        val m = Regex("""encoding\s*=\s*["']([A-Za-z0-9_\-]+)["']""").find(head) ?: return null
        return try {
            Charset.forName(m.groupValues[1])
        } catch (_: Exception) {
            null
        }
    }

    fun diagnose(bytes: ByteArray): BookDiagnosis {
        val declared = declaredXmlEncoding(bytes)
        val (detected, conf) =
            if (declared != null && declared != StandardCharsets.UTF_8 && !isValidUtf8(bytes)) {
                val score = cyrillicScore(bytes, declared)
                if (score > 0.05f) mapCharset(declared) to (0.85f + score * 0.1f) else detectEncoding(bytes)
            } else {
                detectEncoding(bytes)
            }
        val text = decode(bytes, detected)
        val issues = ArrayList<String>()
        if (detected != TextEncoding.UTF8 && detected != TextEncoding.UTF8_BOM) issues += "legacy-encoding:${detected.display}"
        if (text.any { it.code < 0x20 && it != '\n' && it != '\r' && it != '\t' }) issues += "control-characters"
        if (Regex("&(?!(?:[A-Za-z]+|#\\d+|#x[0-9A-Fa-f]+);)").containsMatchIn(text)) issues += "unescaped-ampersand"
        if (text.contains("&nbsp;")) issues += "html-entity-nbsp"
        val looksFb2 = text.contains("<FictionBook", ignoreCase = true)
        val looksHtml = Regex("<html|<body|<p[ >]", RegexOption.IGNORE_CASE).containsMatchIn(text)
        val hasToc =
            Regex("<(?:nav|toc|table-of-contents)|<title>|id=\"toc\"", RegexOption.IGNORE_CASE).containsMatchIn(text) ||
                Regex("(?im)^\\s*(?:глава|chapter|part|часть)\\s+[0-9IVXLC]+").containsMatchIn(text)
        if (!hasToc) issues += "missing-toc"
        if (text.length > 500 && text.count { it == '\uFFFD' } > text.length / 200) issues += "replacement-characters"
        return BookDiagnosis(detected, conf, issues, looksFb2, looksHtml, hasToc)
    }

    private fun mapCharset(c: Charset): TextEncoding =
        when (c.name().uppercase()) {
            "UTF-8" -> TextEncoding.UTF8
            "WINDOWS-1251" -> TextEncoding.WINDOWS_1251
            "KOI8-R" -> TextEncoding.KOI8_R
            "IBM866", "CP866" -> TextEncoding.IBM866
            "ISO-8859-1" -> TextEncoding.ISO_8859_1
            else -> TextEncoding.WINDOWS_1251
        }

    fun decode(
        bytes: ByteArray,
        encoding: TextEncoding,
    ): String {
        var offset = 0
        if (encoding == TextEncoding.UTF8_BOM && bytes.size >= 3) offset = 3
        val cs = if (encoding == TextEncoding.UTF8_BOM) StandardCharsets.UTF_8 else Charset.forName(encoding.charsetName)
        return String(bytes, offset, bytes.size - offset, cs)
    }

    /** Repairs XML-ish markup: control chars, &nbsp;, bare ampersands, rudimentary unclosed tags. */
    fun repairXml(xml: String): String {
        var s = xml.replace("\uFEFF", "").replace("\u0000", "")
        s = s.filter { it == '\n' || it == '\r' || it == '\t' || it.code >= 0x20 }
        s = s.replace("&nbsp;", "&#160;")
        s = Regex("&(?!(?:[A-Za-z][A-Za-z0-9]*|#\\d+|#x[0-9A-Fa-f]+);)").replace(s, "&amp;")
        // Close the most common dangling inline tags inside paragraphs (FB2 files edited by hand often break here).
        for (tag in listOf("p", "emphasis", "strong", "title", "subtitle")) {
            val open = Regex("<$tag(?:\\s[^>]*)?>").findAll(s).count()
            val close = Regex("</$tag>").findAll(s).count()
            if (open > close && open > 0) {
                val closing = "</$tag>".repeat(open - close)
                val bodyEnd = s.lastIndexOf("</body>")
                s = if (bodyEnd >= 0) s.substring(0, bodyEnd) + closing + s.substring(bodyEnd) else s.trimEnd() + closing
            }
        }
        return s
    }

    /** Full repair: returns UTF-8 bytes and a human-readable report. */
    data class RepairResult(
        val bytes: ByteArray,
        val encoding: TextEncoding,
        val appliedFixes: List<String>,
        val diagnosis: BookDiagnosis,
    )

    fun repair(bytes: ByteArray): RepairResult {
        val d = diagnose(bytes)
        val text = decode(bytes, d.encoding)
        var fixed = text
        val fixes = ArrayList<String>()
        if (d.encoding != TextEncoding.UTF8 && d.encoding != TextEncoding.UTF8_BOM) fixes += "transcoded ${d.encoding.display} -> UTF-8"
        if (d.issues.contains("control-characters")) fixes += "stripped control characters"
        if (d.issues.contains("unescaped-ampersand") || d.issues.contains("html-entity-nbsp")) fixes += "repaired XML entities"
        if (d.looksLikeFb2 || d.looksLikeHtml || d.issues.contains("unescaped-ampersand")) fixed = repairXml(fixed)
        return RepairResult(fixed.toByteArray(StandardCharsets.UTF_8), d.encoding, fixes, d)
    }
}

data class TocEntry(
    val depth: Int,
    val title: String,
    val offset: Int,
)

object TocGenerator {
    private val htmlHeading = Regex("(?is)<h([1-3])[^>]*>(.*?)</h\\1>")
    private val textHeading = Regex("(?m)^[ \\t]{0,3}((?:Глава|Часть|Chapter|Part)\\s+[0-9IVXLC]+[^\\n]{0,80})$")
    private val chapterWord = Regex("(?m)^[ \\t]{0,3}((?:Эпилог|Пролог|Prologue|Epilogue)[^\\n]{0,60})$")

    fun generate(
        text: String,
        maxEntries: Int = 500,
    ): List<TocEntry> {
        val out = ArrayList<TocEntry>()
        for (m in htmlHeading.findAll(text)) {
            val title =
                m.groupValues[2]
                    .replace(Regex("<[^>]+>"), "")
                    .replace(Regex("\\s+"), " ")
                    .trim()
            if (title.isNotEmpty()) out += TocEntry(m.groupValues[1].toInt() - 1, title, m.range.first)
            if (out.size >= maxEntries) return out
        }
        if (out.isNotEmpty()) return out
        for (m in textHeading.findAll(text)) out += TocEntry(0, m.groupValues[1].trim(), m.range.first)
        for (m in chapterWord.findAll(text)) out += TocEntry(0, m.groupValues[1].trim(), m.range.first)
        return out.sortedBy { it.offset }.take(maxEntries)
    }

    /** Inserts an auto-generated HTML TOC right after <body> when none exists. */
    fun injectHtmlToc(html: String): Pair<String, List<TocEntry>> {
        val entries = generate(html)
        if (entries.isEmpty() || Regex("id=[\"']toc[\"']", RegexOption.IGNORE_CASE).containsMatchIn(html)) return html to entries
        val nav = StringBuilder("<nav id=\"toc\"><h2>Содержание</h2><ol>")
        entries.forEach {
            nav.append(
                "<li><a href=\"#omni-off-${it.offset}\">${it.title.replace("&", "&amp;").replace("<", "&lt;")}</a></li>",
            )
        }
        nav.append("</ol></nav>")
        val idx = html.indexOf("<body", ignoreCase = true).let { if (it < 0) -1 else html.indexOf('>', it) }
        val result = if (idx >= 0) html.substring(0, idx + 1) + nav + html.substring(idx + 1) else nav.toString() + html
        return result to entries
    }
}

object AmbientMixer {
    val LOOPS = listOf("rain", "campfire", "train", "library", "brown-noise")
    const val TTS_DUCK_FACTOR = 0.25f // -12 dB

    data class State(
        val volumes: Map<String, Float> = emptyMap(),
        val master: Float = 0.7f,
        val ttsSpeaking: Boolean = false,
    ) {
        fun setVolume(
            loop: String,
            value: Float,
        ) = copy(volumes = volumes + (loop to value.coerceIn(0f, 1f)))
    }

    fun effectiveGains(state: State): Map<String, Float> {
        val duck = if (state.ttsSpeaking) TTS_DUCK_FACTOR else 1f
        return LOOPS.associateWith { loop -> (state.volumes[loop] ?: 0f) * state.master * duck }
    }

    fun validateLoopNames(): List<String> = LOOPS.filter { it.isNotBlank() }
}

data class SmartContext(
    val bluetoothDevice: String? = null,
    val onHomeWifi: Boolean = false,
    val localMinuteOfDay: Int = 12 * 60,
    val batteryPercent: Int = 100,
)

sealed interface ContextAction {
    data object StartTts : ContextAction

    data object OledNightTheme : ContextAction

    data object AmberFilterOn : ContextAction

    data object SleepTimer15 : ContextAction

    data object AutoSync : ContextAction
}

data class ContextRule(
    val id: String,
    val description: String,
    val predicate: (SmartContext) -> Boolean,
    val actions: List<ContextAction>,
)

object SmartContextEngine {
    val DEFAULT_RULES =
        listOf(
            ContextRule("bt-car-tts", "Bluetooth-гарнитура/авто → запустить TTS", {
                it.bluetoothDevice?.contains("car", true) == true ||
                    it.bluetoothDevice?.contains("auto", true) == true ||
                    it.bluetoothDevice?.startsWith("bt:") == true
            }, listOf(ContextAction.StartTts)),
            ContextRule("night-oled", "22:00–07:00 → OLED + янтарный фильтр + таймер сна", {
                it.localMinuteOfDay >= 22 * 60 ||
                    it.localMinuteOfDay < 7 * 60
            }, listOf(ContextAction.OledNightTheme, ContextAction.AmberFilterOn, ContextAction.SleepTimer15)),
            ContextRule("home-wifi-sync", "Домашний Wi-Fi → автосинхронизация", { it.onHomeWifi }, listOf(ContextAction.AutoSync)),
        )

    fun evaluate(
        context: SmartContext,
        rules: List<ContextRule> = DEFAULT_RULES,
    ): List<ContextAction> =
        rules
            .filter {
                it.predicate(context)
            }.flatMap { it.actions }
            .distinct()
}

object HealthConsole {
    data class ApiCheck(
        val api: String,
        val ok: Boolean,
        val detail: String,
    )

    data class RtfBenchmark(
        val audioSeconds: Double,
        val wallSeconds: Double,
    ) {
        val rtf: Double get() =
            if (wallSeconds >
                0
            ) {
                audioSeconds / wallSeconds
            } else {
                Double.POSITIVE_INFINITY
            }
    }

    fun sanitizeLog(text: String): String =
        text
            .replace(Regex("(?i)\\b(Bearer|Basic)\\s+[A-Za-z0-9._~+/=-]+"), "$1 [redacted]")
            .replace(Regex("(?i)(token|password|secret|authorization|apikey|api_key)\\s*[:=]\\s*\\S+"), "$1=[redacted]")
            .replace(Regex("/Users/[^/\\s]+"), "/Users/[user]")
            .replace(Regex("/home/[^/\\s]+"), "/home/[user]")
            .replace(Regex("[A-Za-z]:\\\\Users\\\\[^\\\\\\s]+"), "C:\\\\Users\\\\[user]")
            .replace(Regex("([0-9a-fA-F]{2}:){5}[0-9a-fA-F]{2}"), "[mac]")

    fun report(
        checks: List<ApiCheck>,
        rtf: RtfBenchmark? = null,
    ): String =
        buildString {
            appendLine("OmniRead Health Console")
            checks.forEach { appendLine("${if (it.ok) "OK  " else "FAIL"} ${it.api}: ${sanitizeLog(it.detail)}") }
            if (rtf !=
                null
            ) {
                appendLine(
                    String.format(
                        java.util.Locale.ROOT,
                        "TTS RTF: %.2f (%.1f s audio in %.2f s wall)",
                        rtf.rtf,
                        rtf.audioSeconds,
                        rtf.wallSeconds,
                    ),
                )
            }
            appendLine("PASS ${checks.count { it.ok }}/${checks.size}")
        }
}

package com.omniread.tts

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject

/**
 * API #2 — Unified TTS & Android Auto: text normalization rules, dialogue voices, karaoke timeline, Edge-TTS
 * WebSocket protocol framing (own client; transport supplied by Ktor/Java-WebSocket on Android), Smart Rewind
 * and audio-focus state machine, WAV/chaptered-book export planning. No Python, no paid APIs.
 */

data class StressRule(
    val word: String,
    val stressed: String,
)

data class RegexRule(
    val name: String,
    val pattern: String,
    val replacement: String,
)

data class TtsRules(
    val skipPatterns: List<String> = emptyList(),
    val pausePatterns: List<Pair<String, String>> = emptyList(),
    val regexRules: List<RegexRule> = emptyList(),
    val stressDictionary: Map<String, String> = emptyMap(),
) {
    companion object {
        fun fromJson(jsonText: String): TtsRules {
            val o = Json.parseToJsonElement(jsonText).jsonObject

            fun arr(k: String) = (o[k] as? JsonArray)?.mapNotNull { it as? JsonPrimitive }?.mapNotNull { it.contentOrNull }.orEmpty()
            val pauses =
                (o["pausePatterns"] as? JsonArray)
                    ?.mapNotNull { el ->
                        val p = el as? JsonObject ?: return@mapNotNull null
                        val pat = (p["pattern"] as? JsonPrimitive)?.contentOrNull ?: return@mapNotNull null
                        val rep = (p["replacement"] as? JsonPrimitive)?.contentOrNull ?: ""
                        pat to rep
                    }.orEmpty()
            val regexes =
                (o["regexRules"] as? JsonArray)
                    ?.mapNotNull { el ->
                        val p = el as? JsonObject ?: return@mapNotNull null
                        RegexRule(
                            (p["name"] as? JsonPrimitive)?.contentOrNull.orEmpty(),
                            (p["pattern"] as? JsonPrimitive)?.contentOrNull.orEmpty(),
                            (p["replacement"] as? JsonPrimitive)?.contentOrNull ?: "",
                        )
                    }.orEmpty()
            val stress =
                (o["stressDictionary"] as? JsonObject)
                    ?.mapNotNull { (k, v) ->
                        (v as? JsonPrimitive)?.contentOrNull?.let { k to it }
                    }?.toMap()
                    .orEmpty()
            return TtsRules(arr("skipPatterns"), pauses, regexes, stress)
        }
    }
}

class TtsRuleEngine(
    private val rules: TtsRules,
) {
    fun apply(text: String): String {
        var s = text
        for (p in rules.skipPatterns) s = Regex(p).replace(s, " ")
        for ((pat, rep) in rules.pausePatterns) s = Regex(pat).replace(s, rep)
        for (r in rules.regexRules) {
            if (r.pattern.isNotEmpty()) {
                s =
                    java.util.regex.Pattern
                        .compile(
                            r.pattern,
                            java.util.regex.Pattern.UNICODE_CHARACTER_CLASS,
                        ).matcher(s)
                        .replaceAll(
                            java.util.regex.Matcher
                                .quoteReplacement(r.replacement),
                        )
            }
        }
        // Apply dictionary: normalize unstressed word to stressed form (dictionary keys are stressed words; build plain->stressed map).
        if (rules.stressDictionary.isNotEmpty()) {
            val plain = HashMap<String, String>()
            for ((k, v) in rules.stressDictionary) plain[k.replace("́", "").replace("+", "").lowercase()] = v
            s = Regex("[\\p{L}]+").replace(s) { m -> plain[m.value.lowercase()] ?: m.value }
        }
        return s.replace(Regex("[ \\t]+"), " ").replace(Regex(" +([,.;:!?])"), "$1").trim()
    }

    /** Very rough syllable/character estimate for voice rate planning (characters per second). */
    fun estimateDurationMs(
        text: String,
        charsPerSecond: Double = 14.0,
    ): Long = (text.length / charsPerSecond * 1000).toLong()
}

data class Utterance(
    val speaker: String?,
    val text: String,
    val start: Int,
    val end: Int,
)

object DialogueParser {
    private val dashLine = Regex("^(?:—|–|-)\\s*(.+)$")
    private val quotedSpeaker =
        Regex(
            "^(?:«[^»]+»|\"[^\"]+\"|—.+—)\\s*[,:—–-]?\\s*(?:сказал[аи]?|спросил[аи]?|ответил[аи]?|произнёс|проговорил[аи]?|крикнул[аи]?)\\s+([А-ЯЁA-Z][\\p{L}-]+(?:\\s+[А-ЯЁA-Z][\\p{L}-]+)?)",
        )

    fun parse(
        text: String,
        knownCharacters: List<String> = emptyList(),
    ): List<Utterance> {
        val out = ArrayList<Utterance>()
        var lastSpeaker: String? = null
        var offset = 0
        for (line in text.split('\n')) {
            val stripped = line.trim()
            val start = offset
            offset += line.length + 1
            if (stripped.isEmpty()) continue
            val dash = dashLine.matchEntire(stripped)
            if (dash != null) {
                val body = dash.groupValues[1]
                // Dialogue line with optional trailing attribution: «— Привет! — сказал Иван.»
                val speech = if (body.contains("—")) body.substringBeforeLast("—").trim() else body
                val attr = if (body.contains("—")) body.substringAfterLast("—").trim() else ""
                val speaker = knownCharacters.firstOrNull { attr.contains(it, ignoreCase = true) || body.startsWith("$it:") } ?: lastSpeaker
                val textOut = speech.substringAfter(":").trim().ifEmpty { speech }
                out += Utterance(speaker, textOut, start, start + line.length)
                lastSpeaker = speaker
                continue
            }
            val qm = quotedSpeaker.find(stripped)
            if (qm !=
                null
            ) {
                val sp =
                    knownCharacters.firstOrNull { qm.groupValues[1].contains(it, true) } ?: qm.groupValues[1]
                out +=
                    Utterance(sp, stripped, start, start + line.length)
                lastSpeaker = sp
                continue
            }
            val colon = Regex("^([А-ЯЁA-Z][\\p{L}-]{2,})\\s*:\\s*(.+)$").find(stripped)
            if (colon !=
                null
            ) {
                lastSpeaker = colon.groupValues[1]
                out += Utterance(lastSpeaker, colon.groupValues[2], start, start + line.length)
                continue
            }
            if (lastSpeaker != null) out += Utterance(lastSpeaker, stripped, start, start + line.length)
        }
        return out
    }

    /** Assigns distinct voices round-robin per speaker, keeping narrator as index 0. */
    fun assignVoices(
        utterances: List<Utterance>,
        voices: List<String>,
    ): Map<Utterance, String> {
        val order = LinkedHashMap<String?, Int>()
        val result = LinkedHashMap<Utterance, String>()
        if (voices.isEmpty()) return result
        for (u in utterances) {
            val idx = if (u.speaker == null) 0 else order.getOrPut(u.speaker) { order.size + 1 }
            result[u] = voices[idx % voices.size]
        }
        return result
    }
}

data class WordTiming(
    val word: String,
    val startMs: Long,
    val endMs: Long,
    val charStart: Int,
    val charEnd: Int,
)

object KaraokeTimeline {
    /** Distributes totalDurationMs across words proportionally to their length (+1 for pauses), with cumulative char offsets. */
    fun build(
        text: String,
        totalDurationMs: Long,
    ): List<WordTiming> {
        val words = Regex("\\S+").findAll(text).map { Triple(it.value, it.range.first, it.range.last + 1) }.toList()
        if (words.isEmpty() || totalDurationMs <= 0) return emptyList()
        val weights = words.map { it.first.length + 1.0 }
        val sum = weights.sum()
        var acc = 0.0
        return words.mapIndexed { i, (w, cs, ce) ->
            val start = (totalDurationMs * acc / sum).toLong()
            acc += weights[i]
            val end =
                (totalDurationMs * acc / sum).toLong().coerceAtLeast(
                    start + 1,
                )
            WordTiming(w, start, end, cs, ce)
        }
    }

    /** Finds index of the word active at positionMs (binary search). */
    fun wordAt(
        timeline: List<WordTiming>,
        positionMs: Long,
    ): Int {
        var lo = 0
        var hi = timeline.size - 1
        var ans = -1
        while (lo <= hi) {
            val mid = (lo + hi) / 2
            if (timeline[mid].startMs <= positionMs) {
                ans = mid
                lo = mid + 1
            } else {
                hi = mid - 1
            }
        }
        return ans
    }
}

data class Voice(
    val id: String,
    val name: String,
    val lang: String,
    val engine: String,
    val gender: String = "",
)

object VoiceCatalog {
    /** Built-in catalog of documented free engines. Local models are listed only when a matching artifact exists in models_manifest.json. */
    val BUILT_IN =
        listOf(
            Voice("system:ru-RU", "Системный голос (ru-RU)", "ru-RU", "system"),
            Voice("edge:ru-RU-SvetlanaNeural", "Svetlana (Edge-TTS)", "ru-RU", "edge-tts", "female"),
            Voice("edge:ru-RU-DmitryNeural", "Dmitry (Edge-TTS)", "ru-RU", "edge-tts", "male"),
            Voice("rhvoice:anna", "Anna (RHVoice)", "ru-RU", "rhvoice", "female"),
            Voice("rhvoice:aleksandr", "Aleksandr (RHVoice)", "ru-RU", "rhvoice", "male"),
            Voice("sherpa:kokoro-multi-lang", "Kokoro-82M multi-lang (ONNX)", "multi", "sherpa-onnx"),
            Voice("sherpa:vits-piper-ru-ruslan", "Ruslan (Piper ONNX)", "ru-RU", "sherpa-onnx", "male"),
            Voice("sherpa:vits-piper-ru-irina", "Irina (Piper ONNX)", "ru-RU", "sherpa-onnx", "female"),
        )
    val ENGINES = listOf("sherpa-onnx", "rhvoice", "edge-tts", "system")

    fun forFlavor(einkLite: Boolean): List<Voice> = BUILT_IN.filter { if (einkLite) it.engine != "sherpa-onnx" else true }
}

/** Edge-TTS WebSocket protocol framing (torchtts-compatible free endpoint; own Kotlin client, transport injected). */
object EdgeTtsProtocol {
    const val TRUSTED_CLIENT_TOKEN = "6A5AA1D4EAFF4E9FB37E23D68491D6F4"
    const val WSS_BASE = "wss://speech.platform.bing.com/consumer/speech/synthesize/readaloud/edge/v1"

    fun endpointUrl(
        token: String,
        connectionId: String,
    ): String = "$WSS_BASE?TrustedClientToken=$token&ConnectionId=$connectionId"

    fun configMessage(nowMs: Long): String =
        "X-Timestamp:${formatDate(nowMs)}\r\nContent-Type:application/json; charset=utf-8\r\nPath:speech.config\r\n\r\n" +
            "{\"context\":{\"synthesis\":{\"audio\":{\"metadataoptions\":{\"sentenceBoundaryEnabled\":\"true\",\"wordBoundaryEnabled\":\"true\"},\"outputFormat\":\"audio-24khz-48kbitrate-mono-mp3\"}}}}"

    fun ssmlMessage(
        requestId: String,
        ssml: String,
        nowMs: Long,
    ): String = "X-RequestId:$requestId\r\nContent-Type:application/ssml+xml\r\nX-Timestamp:${formatDate(nowMs)}Z\r\nPath:ssml\r\n\r\n$ssml"

    fun buildSsml(
        text: String,
        voice: String,
        ratePercent: Int = 0,
        pitchHz: Int = 0,
    ): String {
        val esc = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
        val rate = if (ratePercent >= 0) "+$ratePercent%" else "$ratePercent%"
        val pitch = if (pitchHz >= 0) "+${pitchHz}Hz" else "${pitchHz}Hz"
        return "<speak version='1.0' xmlns='http://www.w3.org/2001/10/synthesis' xml:lang='en-US'><voice name='$voice'><prosody pitch='$pitch' rate='$rate' volume='+0%'>$esc</prosody></voice></speak>"
    }

    /** Binary audio frame: [2-byte big-endian header length][header text][payload audio bytes]. */
    fun audioFrame(
        audio: ByteArray,
        header: String = "Path:audio\r\n",
    ): ByteArray {
        val h = header.toByteArray(Charsets.UTF_8)
        val out = ByteArray(2 + h.size + audio.size)
        out[0] = ((h.size shr 8) and 0xFF).toByte()
        out[1] = (h.size and 0xFF).toByte()
        System.arraycopy(h, 0, out, 2, h.size)
        System.arraycopy(audio, 0, out, 2 + h.size, audio.size)
        return out
    }

    data class ParsedFrame(
        val path: String,
        val headers: Map<String, String>,
        val audio: ByteArray,
        val text: String,
    )

    fun parseFrame(data: ByteArray): ParsedFrame? {
        if (data.size < 2) return null
        val hlen = ((data[0].toInt() and 0xFF) shl 8) or (data[1].toInt() and 0xFF)
        if (hlen + 2 > data.size) return null
        val header = String(data, 2, hlen, Charsets.UTF_8)
        val payload = data.copyOfRange(2 + hlen, data.size)
        val headers =
            header
                .split("\r\n")
                .mapNotNull { line ->
                    val i = line.indexOf(':')
                    if (i >
                        0
                    ) {
                        line.substring(0, i).trim() to line.substring(i + 1).trim()
                    } else {
                        null
                    }
                }.toMap()
        val path = headers["Path"] ?: return null
        return if (path ==
            "audio"
        ) {
            ParsedFrame(path, headers, payload, "")
        } else {
            ParsedFrame(path, headers, ByteArray(0), String(payload, Charsets.UTF_8))
        }
    }

    /** Parses word-boundary metadata from a `Path:audio.metadata` JSON payload into (text, offsetMs, durationMs). */
    fun parseWordBoundaries(json: String): List<Triple<String, Long, Long>> =
        try {
            val o = Json.parseToJsonElement(json).jsonObject
            (o["Metadata"] as? JsonArray)?.mapNotNull { el ->
                val md = (el as? JsonObject)?.get("Data") as? JsonObject ?: return@mapNotNull null
                val text = (md["text"] as? JsonObject)?.get("Text") as? JsonPrimitive ?: return@mapNotNull null
                val off = ((md["Offset"] as? JsonPrimitive)?.contentOrNull?.toLongOrNull() ?: 0L) / 10_000L
                val dur = ((md["Duration"] as? JsonPrimitive)?.contentOrNull?.toLongOrNull() ?: 0L) / 10_000L
                Triple(text.contentOrNull.orEmpty(), off, dur)
            } ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }

    private fun formatDate(nowMs: Long): String {
        val fmt = java.text.SimpleDateFormat("EEE MMM dd yyyy HH:mm:ss 'GMT+0000 (Coordinated Universal Time)'", java.util.Locale.US)
        fmt.timeZone = java.util.TimeZone.getTimeZone("UTC")
        return fmt.format(java.util.Date(nowMs))
    }
}

// ----- Audio focus / Smart Rewind (feature #21) -----

enum class AudioFocusEvent { GAIN, GAIN_TRANSIENT, LOSS, LOSS_TRANSIENT, LOSS_TRANSIENT_CAN_DUCK }

sealed interface FocusCommand {
    data object Play : FocusCommand

    data object Pause : FocusCommand

    data object PauseAndRemember : FocusCommand

    data class RewindThenPlay(
        val rewindMs: Long,
    ) : FocusCommand

    data class Duck(
        val gain: Float,
    ) : FocusCommand
}

class SmartRewindController(
    val rewindMs: Long = 5_000L,
    val duckGain: Float = 0.25f,
) {
    private var pausedByTransient = false

    fun onFocusChange(event: AudioFocusEvent): FocusCommand =
        when (event) {
            AudioFocusEvent.LOSS_TRANSIENT_CAN_DUCK -> FocusCommand.Duck(duckGain)
            AudioFocusEvent.LOSS_TRANSIENT -> {
                pausedByTransient = true
                FocusCommand.PauseAndRemember
            }
            AudioFocusEvent.LOSS -> {
                pausedByTransient = true
                FocusCommand.Pause
            }
            AudioFocusEvent.GAIN ->
                if (pausedByTransient) {
                    pausedByTransient = false
                    FocusCommand.RewindThenPlay(rewindMs)
                } else {
                    FocusCommand.Play
                }
            AudioFocusEvent.GAIN_TRANSIENT -> FocusCommand.Duck(1f)
        }

    fun isPausedByTransient(): Boolean = pausedByTransient
}

// ----- Export: chapters plan + WAV container -----

data class AudioChapter(
    val title: String,
    val startMs: Long,
    val durationMs: Long,
)

data class ExportPlan(
    val title: String,
    val author: String,
    val sampleRateHz: Int,
    val chapters: List<AudioChapter>,
) {
    val totalDurationMs: Long get() = chapters.sumOf { it.durationMs }
}

object AudioExport {
    /** Wraps PCM S16LE mono/stereo bytes into a RIFF/WAVE container. */
    fun wav(
        pcm: ByteArray,
        sampleRateHz: Int = 22050,
        channels: Int = 1,
        bitsPerSample: Int = 16,
    ): ByteArray {
        val out = ByteArray(44 + pcm.size)
        val bb =
            java.nio.ByteBuffer
                .wrap(out)
                .order(java.nio.ByteOrder.LITTLE_ENDIAN)
        out[0] = 'R'.code.toByte()
        out[1] = 'I'.code.toByte()
        out[2] = 'F'.code.toByte()
        out[3] = 'F'.code.toByte()
        bb.putInt(4, 36 + pcm.size)
        out[8] = 'W'.code.toByte()
        out[9] = 'A'.code.toByte()
        out[10] = 'V'.code.toByte()
        out[11] =
            'E'.code.toByte()
        out[12] = 'f'.code.toByte()
        out[13] = 'm'.code.toByte()
        out[14] = 't'.code.toByte()
        out[15] = ' '.code.toByte()
        bb.putInt(16, 16)
        bb.putShort(20, 1)
        bb.putShort(22, channels.toShort())
        bb.putInt(24, sampleRateHz)
        bb.putInt(28, sampleRateHz * channels * bitsPerSample / 8)
        bb.putShort(32, (channels * bitsPerSample / 8).toShort())
        bb.putShort(34, bitsPerSample.toShort())
        out[36] = 'd'.code.toByte()
        out[37] = 'a'.code.toByte()
        out[38] = 't'.code.toByte()
        out[39] = 'a'.code.toByte()
        bb.putInt(40, pcm.size)
        System.arraycopy(pcm, 0, out, 44, pcm.size)
        return out
    }

    /** Builds an export plan from chapter texts using a per-character duration estimate (before real synthesis). */
    fun plan(
        title: String,
        author: String,
        chapters: List<Pair<String, String>>,
        charsPerSecond: Double = 14.0,
        sampleRateHz: Int = 22050,
    ): ExportPlan {
        var cursor = 0L
        val list = ArrayList<AudioChapter>()
        for ((t, text) in chapters) {
            val dur = ((text.length / charsPerSecond) * 1000).toLong().coerceAtLeast(500)
            list += AudioChapter(t.ifBlank { "Глава ${list.size + 1}" }, cursor, dur)
            cursor += dur
        }
        return ExportPlan(title, author, sampleRateHz, list)
    }

    /** M4B/OPUS muxing requires the platform encoder (MediaMuxer/MediaCodec on Android, libopus in full); on JVM we expose a WAV fallback with the same chapter plan. */
    fun fallbackContainer(
        pcm: ByteArray,
        plan: ExportPlan,
    ): ByteArray = wav(pcm, plan.sampleRateHz)
}

/** Common TTS engine contract implemented by Android/NDK adapters (Sherpa-ONNX, RHVoice, Edge-TTS WS, Android TTS). */
interface TtsEngine {
    val id: String
    val isAvailable: Boolean

    fun voiceIds(): List<String>

    fun synthesize(
        text: String,
        voiceId: String,
        ratePercent: Int = 0,
    ): ByteArray
}

/** Deterministic offline fallback used by unit tests and as last-resort engine (silence is never returned: we surface UnsupportedOperation). */
class OfflineStubTtsEngine(
    override val id: String = "unavailable",
) : TtsEngine {
    override val isAvailable: Boolean = false

    override fun voiceIds(): List<String> = emptyList()

    override fun synthesize(
        text: String,
        voiceId: String,
        ratePercent: Int,
    ): ByteArray =
        throw UnsupportedOperationException(
            "TTS engine $id is not available in this build; configure Sherpa-ONNX/RHVoice/Edge-TTS/System TTS",
        )
}

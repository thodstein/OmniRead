package com.omniread.ai

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject

/**
 * API #9 — Local BYO LLM Assistant: strict spoiler-free context slices, prompt builders, OpenAI-compatible
 * LAN client (Ollama / LM Studio / llama.cpp server) over an injectable HTTP transport, SSE streaming parser.
 * No cloud provider is used by default; the user points the client at their own LAN endpoint.
 */

class SpoilerGuardException(
    message: String,
) : Exception(message)

object SpoilerGuard {
    /**
     * Returns the context safe to send to an LLM for a reader standing at [currentOffset] (char index in [bookText]).
     * Only text strictly BEFORE currentOffset is included, truncated to the last [windowChars] characters
     * (optionally starting at a paragraph boundary). Text after the reading position can never leak.
     */
    fun contextBefore(
        bookText: String,
        currentOffset: Int,
        windowChars: Int = 6000,
    ): String {
        require(windowChars > 0) { "windowChars must be positive" }
        val end = currentOffset.coerceIn(0, bookText.length)
        val start = (end - windowChars).coerceAtLeast(0)
        var slice = bookText.substring(start, end)
        if (start > 0) {
            val nl = slice.indexOf('\n')
            if (nl in 0 until slice.length / 2) slice = slice.substring(nl + 1)
        }
        return slice.trim()
    }

    /** Verifies that [prompt] contains no sentence fragment from text after [currentOffset] (first [probeChars] chars checked). */
    fun futureProbes(bookText: String, currentOffset: Int, probeChars: Int = 400): List<String> {
        val end = currentOffset.coerceIn(0, bookText.length)
        val future = bookText.substring(end).trim()
        if (future.isEmpty()) return emptyList()
        val known = bookText.substring(0, end).replace(Regex("\\s+"), " ")
        return future.split(Regex("(?<=[.!?…:])\\s+")).map { it.trim() }.filter { it.length >= 24 }
            .filter { !known.contains(it.replace(Regex("\\s+"), " ")) }
            .take(3).ifEmpty { listOf(future.take(probeChars)) }
    }

    /** Verifies that [prompt] contains no sentence fragment from text after [currentOffset] that the reader has not already seen. */
    fun assertNoSpoilers(prompt: String, bookText: String, currentOffset: Int, probeChars: Int = 400): Boolean {
        val probes = futureProbes(bookText, currentOffset, probeChars)
        val normPrompt = prompt.replace(Regex("\\s+"), " ")
        return probes.none { p -> val q = p.replace(Regex("\\s+"), " "); q.length >= 24 && normPrompt.contains(q) }
    }

    fun sliceBetween(
        bookText: String,
        fromOffset: Int,
        toOffset: Int,
    ): String = bookText.substring(fromOffset.coerceIn(0, bookText.length), toOffset.coerceIn(0, bookText.length))
}

data class ChatMessage(
    val role: String,
    val content: String,
)

object PromptBuilder {
    private const val SYSTEM_SPOILER_RULE = "Ты — литературный ассистент OmniRead. Отвечай только по предоставленному фрагменту. Не раскрывай события, которых нет во фрагменте; если ответ требует текста дальше — честно скажи, что это будет спойлер."

    fun chapterSummary(
        bookTitle: String,
        context: String,
    ): List<ChatMessage> =
        listOf(
            ChatMessage("system", SYSTEM_SPOILER_RULE),
            ChatMessage(
                "user",
                "Книга: «$bookTitle». Кратко перескажи прочитанную часть (3–5 предложений), выдели ключевые события и вопросы читателя.\n\nФрагмент (только прочитанное):\n$context",
            ),
        )

    fun characterCards(
        bookTitle: String,
        context: String,
    ): List<ChatMessage> =
        listOf(
            ChatMessage("system", SYSTEM_SPOILER_RULE),
            ChatMessage(
                "user",
                "Книга: «$bookTitle». Составь карточки персонажей, известных из прочитанной части: имя, роль, известные факты, связи. Не додумывай то, что не встречалось во фрагменте.\n\n$context",
            ),
        )

    fun explain(
        bookTitle: String,
        context: String,
        question: String,
    ): List<ChatMessage> =
        listOf(
            ChatMessage("system", SYSTEM_SPOILER_RULE),
            ChatMessage("user", "Книга: «$bookTitle». Вопрос читателя: $question\n\nПрочитанный фрагмент:\n$context"),
        )

    fun spoilerFreeContext(
        bookText: String,
        currentOffset: Int,
        bookTitle: String,
        question: String,
        windowChars: Int = 6000,
    ): List<ChatMessage> = explain(bookTitle, SpoilerGuard.contextBefore(bookText, currentOffset, windowChars), question)
}

interface HttpPost {
    fun post(
        url: String,
        headers: Map<String, String>,
        body: String,
    ): HttpResult
}

data class HttpResult(
    val code: Int,
    val body: String,
)

class LlmHttpException(
    val code: Int,
    message: String,
) : Exception(message)

class OpenAiCompatClient(
    private val transport: HttpPost,
    private val baseUrl: String,
    private val apiKey: String = "",
    private val model: String = "",
) {
    private fun headers(): Map<String, String> =
        buildMap {
            put("Content-Type", "application/json")
            if (apiKey.isNotBlank()) put("Authorization", "Bearer $apiKey")
        }

    fun models(): List<String> {
        val r = transport.post("${baseUrl.trimEnd('/')}/v1/models", headers(), "{}")
        if (r.code !in 200..299) throw LlmHttpException(r.code, "GET /v1/models failed: HTTP ${r.code}")
        val data = (Json.parseToJsonElement(r.body).jsonObject["data"] as? JsonArray) ?: return emptyList()
        return data.mapNotNull { (it as? JsonObject)?.get("id")?.let { id -> (id as? JsonPrimitive)?.contentOrNull } }
    }

    fun chat(
        messages: List<ChatMessage>,
        temperature: Double = 0.3,
        maxTokens: Int = 512,
        stream: Boolean = false,
    ): String {
        val modelName = model.ifBlank { models().firstOrNull() ?: throw LlmHttpException(404, "No model available on $baseUrl") }
        val payload = buildJson(modelName, messages, temperature, maxTokens, stream)
        val r = transport.post("${baseUrl.trimEnd('/')}/v1/chat/completions", headers(), payload)
        if (r.code !in 200..299) throw LlmHttpException(r.code, "POST /v1/chat/completions failed: HTTP ${r.code}: ${r.body.take(200)}")
        return if (stream) parseSseContent(r.body) else parseCompletionContent(r.body)
    }

    companion object {
        fun buildJson(
            model: String,
            messages: List<ChatMessage>,
            temperature: Double,
            maxTokens: Int,
            stream: Boolean,
        ): String {
            val msgs = messages.joinToString(",") { "{\"role\":${JsonPrimitive(it.role)},\"content\":${JsonPrimitive(it.content)}}" }
            return "{\"model\":${JsonPrimitive(
                model,
            )},\"messages\":[$msgs],\"temperature\":$temperature,\"max_tokens\":$maxTokens,\"stream\":$stream}"
        }

        fun parseCompletionContent(body: String): String {
            val o = Json.parseToJsonElement(body).jsonObject
            val choice = (o["choices"] as? JsonArray)?.firstOrNull() as? JsonObject ?: return ""
            val msg = choice["message"] as? JsonObject ?: return ""
            return (msg["content"] as? JsonPrimitive)?.contentOrNull.orEmpty()
        }

        /** Parses OpenAI-compatible SSE (`data: {...}` lines) and concatenates delta contents; stops at `[DONE]`. */
        fun parseSseContent(body: String): String {
            val sb = StringBuilder()
            for (raw in body.lineSequence()) {
                val line = raw.trim()
                if (!line.startsWith("data:")) continue
                val data = line.removePrefix("data:").trim()
                if (data == "[DONE]") break
                if (data.isEmpty() || !data.startsWith("{")) continue
                try {
                    val o = Json.parseToJsonElement(data).jsonObject
                    val choice = (o["choices"] as? JsonArray)?.firstOrNull() as? JsonObject ?: continue
                    val delta = choice["delta"] as? JsonObject ?: continue
                    (delta["content"] as? JsonPrimitive)?.contentOrNull?.let { sb.append(it) }
                } catch (_: Exception) {
                    // skip malformed keep-alive/comment frames
                }
            }
            return sb.toString()
        }
    }
}

/** Local llama.cpp (GGUF) adapter contract for `full` flavor; unavailable builds degrade to LAN client only. */
interface LocalLlmEngine {
    val isAvailable: Boolean

    fun generate(
        prompt: String,
        maxTokens: Int = 256,
    ): String
}

class UnavailableLocalLlm(
    override val isAvailable: Boolean = false,
) : LocalLlmEngine {
    override fun generate(
        prompt: String,
        maxTokens: Int,
    ): String =
        throw UnsupportedOperationException(
            "llama.cpp native library is not bundled in this build; use the LAN OpenAI-compatible client instead",
        )
}

/** High-level assistant: chooses local engine when available, otherwise LAN client; always spoiler-guarded. */
class AssistantService(
    private val local: LocalLlmEngine = UnavailableLocalLlm(),
    private val lan: OpenAiCompatClient? = null,
) {
    fun ask(
        bookTitle: String,
        bookText: String,
        currentOffset: Int,
        question: String,
        windowChars: Int = 6000,
    ): String {
        val messages = PromptBuilder.spoilerFreeContext(bookText, currentOffset, bookTitle, question, windowChars)
        if (!SpoilerGuard.assertNoSpoilers(
                messages.joinToString("\n") {
                    it.content
                },
                bookText,
                currentOffset,
            )
        ) {
            throw SpoilerGuardException("Prompt contained text beyond the reading position")
        }
        if (local.isAvailable) return local.generate(messages.joinToString("\n\n") { "${it.role}: ${it.content}" })
        val client =
            lan
                ?: throw IllegalStateException(
                    "No assistant backend configured: enable a local GGUF model or point OmniRead at an Ollama/LM Studio server in LAN",
                )
        return client.chat(messages)
    }
}

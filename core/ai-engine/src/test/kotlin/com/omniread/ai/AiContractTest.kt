package com.omniread.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AiContractTest {
    private val book =
        (
            "Глава 1. Иван вошёл в комнату. Он увидел письмо на столе. " +
                "Глава 2. Позже выяснилось, что письмо написала Мария, и это полностью меняет развязку романа. " +
                "Глава 3. Финал: Иван уезжает из города навсегда."
        ).repeat(20)
    private val offsetAtChapter2 = book.indexOf("Глава 2")

    @Test fun `spoiler guard never includes text after the reading position`() {
        val ctx = SpoilerGuard.contextBefore(book, offsetAtChapter2, windowChars = 5000)
        assertTrue(ctx.contains("письмо на столе"))
        assertFalse(ctx.contains("Мария"))
        assertFalse(ctx.contains("Финал"))
        assertFalse(ctx.contains("навсегда"))
        // window truncation respects the limit and paragraph boundary preference
        val paraText = "Первый абзац.\nВторой абзац очень длинный."
        val small = SpoilerGuard.contextBefore(paraText, paraText.length, windowChars = 20)
        assertTrue(small.length <= 20)
        assertTrue(small.endsWith("длинный."))
        // offset 0 yields empty context, offset beyond text clamps
        assertEquals("", SpoilerGuard.contextBefore(book, 0))
        assertTrue(SpoilerGuard.contextBefore(book, Int.MAX_VALUE).length <= 6000)
    }

    @Test fun `spoiler assertion catches leaked future sentences`() {
        val prompt = PromptBuilder.spoilerFreeContext(book, offsetAtChapter2, "Книга", "Что случилось с письмом?")
        val text = prompt.joinToString("\n") { it.content }
        assertTrue(SpoilerGuard.assertNoSpoilers(text, book, offsetAtChapter2))
        val leaking = text + "\n" + "Позже выяснилось, что письмо написала Мария, и это полностью меняет развязку романа."
        assertFalse(SpoilerGuard.assertNoSpoilers(leaking, book, offsetAtChapter2))
        assertTrue(SpoilerGuard.assertNoSpoilers("безопасный промпт", book, book.length))
        assertEquals("абв", SpoilerGuard.sliceBetween("абвгд", 0, 3))
    }

    @Test fun `prompt builder embeds spoiler rule and only read context`() {
        val msgs = PromptBuilder.spoilerFreeContext(book, offsetAtChapter2, "Роман", "Кто вошёл в комнату?")
        assertEquals(2, msgs.size)
        assertEquals("system", msgs[0].role)
        assertTrue(msgs[0].content.contains("Не раскрывай события"))
        val user = msgs[1].content
        assertTrue(user.contains("Кто вошёл в комнату?"))
        assertTrue(user.contains("Иван вошёл в комнату"))
        assertFalse(user.contains("Мария"))
        assertFalse(user.contains("уезжает"))
        assertEquals(2, PromptBuilder.chapterSummary("Роман", "текст").size)
        assertTrue(PromptBuilder.characterCards("Роман", "текст")[1].content.contains("карточки персонажей"))
        assertEquals("user", PromptBuilder.explain("Роман", "ctx", "q")[1].role)
    }

    @Test fun `openai compatible client lists models and parses completion`() {
        val calls = ArrayList<Triple<String, String, String>>()
        val transport =
            object : HttpPost {
                override fun post(
                    url: String,
                    headers: Map<String, String>,
                    body: String,
                ): HttpResult {
                    calls += Triple(url, headers["Authorization"].orEmpty(), body)
                    return when {
                        url.endsWith("/v1/models") -> HttpResult(200, """{"data":[{"id":"qwen2.5-1.5b-instruct"},{"id":"llama3.2:3b"}]}""")
                        url.endsWith(
                            "/v1/chat/completions",
                        ) -> HttpResult(200, """{"choices":[{"message":{"role":"assistant","content":"Иван вошёл в комнату."}}]}""")
                        else -> HttpResult(404, "{}")
                    }
                }
            }
        val client = OpenAiCompatClient(transport, "http://192.168.1.50:11434/", apiKey = "local-key")
        assertEquals(listOf("qwen2.5-1.5b-instruct", "llama3.2:3b"), client.models())
        val answer = client.chat(listOf(ChatMessage("user", "Кто вошёл?")))
        assertEquals("Иван вошёл в комнату.", answer)
        assertTrue(calls.last().first.endsWith("/v1/chat/completions"))
        assertEquals("Bearer local-key", calls.last().second)
        assertTrue(calls.last().third.contains("\"model\":\"qwen2.5-1.5b-instruct\""))
        assertTrue(calls.last().third.contains("\"stream\":false"))
        val err =
            try {
                OpenAiCompatClient(
                    object : HttpPost {
                        override fun post(
                            url: String,
                            headers: Map<String, String>,
                            body: String,
                        ) = HttpResult(503, "busy")
                    },
                    "http://x",
                ).chat(listOf(ChatMessage("user", "q")))
                throw AssertionError("expected LlmHttpException")
            } catch (
                e: LlmHttpException,
            ) {
                e
            }
        assertEquals(503, err.code) // /v1/models returns 503 in this fake transport
    }

    @Test fun `sse stream parser concatenates deltas and stops at done`() {
        val sse =
            "data: {\"choices\":[{\"delta\":{\"content\":\"При\"}}]}\n\n" +
                ": keep-alive\n\n" +
                "data: {\"choices\":[{\"delta\":{\"content\":\"вет\"}}]}\n\n" +
                "data: {\"choices\":[{\"delta\":{\"content\":\"!\"}}]}\n\n" +
                "data: [DONE]\n\n" +
                "data: {\"choices\":[{\"delta\":{\"content\":\"ПОСЛЕ\"}}]}\n"
        assertEquals("Привет!", OpenAiCompatClient.parseSseContent(sse))
        assertEquals("", OpenAiCompatClient.parseSseContent("data: not-json\n\ndata: [DONE]\n"))
        assertEquals("x", OpenAiCompatClient.parseCompletionContent("""{"choices":[{"message":{"content":"x"}}]}"""))
    }

    @Test fun `assistant service enforces spoiler guard and prefers local engine`() {
        val local =
            object : LocalLlmEngine {
                override val isAvailable = true

                override fun generate(
                    prompt: String,
                    maxTokens: Int,
                ) = "локальный ответ: ${prompt.length}"
            }
        val svc = AssistantService(local = local)
        val ans = svc.ask("Роман", book, offsetAtChapter2, "Что на столе?")
        assertTrue(ans.startsWith("локальный ответ:"))
        val noBackend = AssistantService(local = UnavailableLocalLlm(), lan = null)
        try {
            noBackend.ask("Роман", book, offsetAtChapter2, "Что на столе?")
            throw AssertionError("expected IllegalStateException")
        } catch (
            e: IllegalStateException,
        ) {
            assertTrue(e.message!!.contains("No assistant backend"))
        }
        val lan =
            OpenAiCompatClient(
                object : HttpPost {
                    override fun post(
                        url: String,
                        headers: Map<String, String>,
                        body: String,
                    ): HttpResult =
                        if (url.endsWith(
                                "/v1/models",
                            )
                        ) {
                            HttpResult(
                                200,
                                """{"data":[{"id":"m"}]}""",
                            )
                        } else {
                            HttpResult(200, """{"choices":[{"message":{"content":"по LAN"}}]}""")
                        }
                },
                "http://lan",
            )
        assertEquals("по LAN", AssistantService(UnavailableLocalLlm(), lan).ask("Роман", book, offsetAtChapter2, "вопрос"))
        try {
            UnavailableLocalLlm().generate("x")
            throw AssertionError("expected")
        } catch (_: UnsupportedOperationException) {
        }
    }
}

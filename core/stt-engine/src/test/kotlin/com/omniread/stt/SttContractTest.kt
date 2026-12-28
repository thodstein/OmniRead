package com.omniread.stt

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.nio.charset.StandardCharsets
import java.util.zip.ZipInputStream

class SttContractTest {
    private fun sine(
        ms: Int,
        amp: Double = 0.4,
        sr: Int = 16000,
    ): ShortArray {
        val n = sr * ms / 1000
        return ShortArray(n) { i -> (Math.sin(2 * Math.PI * 220 * i / sr) * amp * 32767).toInt().toShort() }
    }

    @Test fun `vad detects speech segments and ignores silence and clicks`() {
        val vad = VadDetector()
        val speech = sine(600)
        val silence = ShortArray(8000)
        val click = sine(40)
        val samples = silence + speech + silence + click + silence
        val segs = vad.detect(samples)
        assertEquals(1, segs.size)
        assertTrue(segs[0].startMs in 490..520)
        assertTrue(segs[0].endMs in 1100..1180)
        assertTrue(segs[0].endSample > segs[0].startSample)
        assertTrue(vad.detect(ShortArray(0)).isEmpty())
        assertTrue(vad.detect(ByteArray(100).map { 1000.toShort() }.toShortArray()).isEmpty())
    }

    @Test fun `voice command matcher recognizes navigation search and slots`() {
        val next = VoiceCommandMatcher.match("Дальше!")
        assertEquals(VoiceIntent.NEXT_PAGE, next.intent)
        assertEquals(0.95f, next.confidence, 0.001f)
        assertEquals(VoiceIntent.PREV_PAGE, VoiceCommandMatcher.match("предыдущая страница").intent)
        assertEquals(VoiceIntent.BOOKMARK_ADD, VoiceCommandMatcher.match("Закладка").intent)
        assertEquals(VoiceIntent.TTS_TOGGLE, VoiceCommandMatcher.match("читай").intent)
        assertEquals(VoiceIntent.TRANSLATE_PARAGRAPH, VoiceCommandMatcher.match("переведи абзац").intent)
        val open = VoiceCommandMatcher.match("Открой книгу Война и мир")
        assertEquals(VoiceIntent.OPEN_BOOK, open.intent)
        assertEquals("война и мир", open.slots["book"] ?: open.slots["book"])
        val define = VoiceCommandMatcher.match("Что значит слово метафора?")
        assertEquals(VoiceIntent.DICTIONARY_LOOKUP, define.intent)
        assertEquals("слово метафора", define.slots["word"])
        val search = VoiceCommandMatcher.match("Найди Порфирия Петровича")
        assertEquals(VoiceIntent.SEARCH, search.intent)
        assertEquals("порфирия петровича", search.slots["query"])
        val note = VoiceCommandMatcher.match("Запиши: важно перечитать главу")
        assertEquals(VoiceIntent.NOTE_ADD, note.intent)
        assertEquals("важно перечитать главу", note.slots["note"])
        assertEquals(VoiceIntent.UNKNOWN, VoiceCommandMatcher.match("погода на завтра").intent)
        assertEquals(VoiceIntent.UNKNOWN, VoiceCommandMatcher.match("   ").intent)
    }

    @Test fun `whispersync aligns segments to book text monotonically`() {
        val book = "Мороз и солнце; день чудесный! Ещё ты дремлешь, друг прелестный — пора, красавица, проснись!"
        val segs =
            listOf(
                TranscriptSegment(0, 2000, "мороз и солнце день чудесный"),
                TranscriptSegment(2000, 5000, "еще ты дремлешь друг прелестный"),
                TranscriptSegment(5000, 7000, "пора красавица проснись"),
            )
        val pts = WhispersyncAligner.align(book, segs)
        assertTrue(pts.size >= 10)
        assertTrue(pts.zipWithNext().all { (a, b) -> b.audioMs >= a.audioMs && b.charOffset >= a.charOffset })
        assertEquals(0, pts.first().charOffset)
        assertTrue(pts.last().charOffset >= book.indexOf("проснись"))
        val mid = WhispersyncAligner.charAt(pts, 2500)!!
        assertTrue(
            book.substring(mid).lowercase().startsWith("дремлешь") ||
                book.substring(mid).lowercase().startsWith("друг") ||
                book.substring(mid).lowercase().startsWith("прелестный") || book.substring(mid).lowercase().startsWith("ещё"),
        )
        assertEquals(0L, WhispersyncAligner.audioAt(pts, 0))
        assertNull(WhispersyncAligner.charAt(pts, -5))
        assertTrue(WhispersyncAligner.align("", segs).isEmpty())
        assertEquals(book.indexOf("и "), WhispersyncAligner.align(book, segs, leadChars = 0).first { it.charOffset > 0 }.charOffset)
    }

    @Test fun `audio to book exports markdown and valid epub`() {
        val segs =
            listOf(
                TranscriptSegment(0, 4000, "Лекция начинается."),
                TranscriptSegment(4000, 8000, "Первая тема: <книги> & чтение."),
                TranscriptSegment(400_000, 404_000, "Вторая глава."),
            )
        val meta = AudioToBookExporter.Meta("Лекция по чтению", "Иван Петров")
        val md = AudioToBookExporter.toMarkdown(segs, meta)
        assertTrue(md.startsWith("# Лекция по чтению"))
        assertTrue(md.contains("## Глава 1 — 00:00"))
        assertTrue(md.contains("[00:04] Первая тема"))
        assertTrue(md.contains("## Глава 2 — 06:40"))
        val epub = AudioToBookExporter.toEpub(segs, meta, chapterEveryMs = 60_000)
        val names = ArrayList<String>()
        val types = HashMap<String, Int>()
        ZipInputStream(ByteArrayInputStream(epub)).use { zin ->
            while (true) {
                val e =
                    zin.nextEntry ?: break
                names += e.name
                types[e.name] = e.method
                if (e.name.endsWith(".opf") ||
                    e.name.endsWith(".xhtml")
                ) {
                    val t = String(zin.readBytes(), StandardCharsets.UTF_8)
                    assertTrue(
                        t.contains("<") && !t.contains("<книги>"),
                    )
                } else {
                    zin.readBytes()
                }
            }
        }
        assertEquals("mimetype", names.first())
        assertEquals(0, types["mimetype"]) // stored first
        assertTrue(names.contains("META-INF/container.xml"))
        assertTrue(names.contains("OEBPS/content.opf"))
        assertTrue(names.contains("OEBPS/nav.xhtml"))
        assertEquals(2, names.count { it.startsWith("OEBPS/ch") })
    }

    @Test fun `native engine availability degrades without fabricating text`() {
        val unavailable = NativeSttEngine("whisper.cpp", false) { _, _ -> listOf(TranscriptSegment(0, 10, "nope")) }
        assertFalse(unavailable.isAvailable)
        assertTrue(unavailable.transcribe(ShortArray(160)).isEmpty())
        val fake = NativeSttEngine("sherpa", true) { pcm, sr -> listOf(TranscriptSegment(0, 1000L * pcm.size / sr, "привет")) }
        assertTrue(fake.isAvailable)
        val seg = fake.transcribe(ShortArray(24000), 16000, offsetMs = 500)[0]; assertEquals(500L, seg.startMs); assertEquals(2000L, seg.endMs)
        assertFalse(UnavailableSttEngine().isAvailable)
    }
}

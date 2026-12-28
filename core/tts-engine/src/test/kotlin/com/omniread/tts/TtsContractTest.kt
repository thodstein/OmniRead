package com.omniread.tts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class TtsContractTest {
    private val rulesJson = """{"skipPatterns":["\\[\\d+\\]","\\*+"],"pausePatterns":[{"pattern":"\\.\\.\\.","replacement":", пауза "}],
        "regexRules":[{"name":"etc","pattern":"\\bи т\\. д\\.","replacement":"и так далее"},{"name":"g","pattern":"\\bг\\.\\s*(?=[А-ЯЁ])","replacement":"город "}],
        "stressDictionary":{"за́мок":"за́мок","му́ка":"му́ка"}}"""

    @Test fun `rule engine loads assets json and normalizes text`() {
        val asset = java.io.File("../../assets/tts_rules/default_ru.json")
        assertTrue("assets/tts_rules/default_ru.json must exist", asset.exists())
        val engine = TtsRuleEngine(TtsRules.fromJson(rulesJson))
        val out = engine.apply("Привет[12] мир*** ... и т. д. в г. Москва, а также мука и замок")
        assertFalse(out.contains("[12]"))
        assertFalse(out.contains("***"))
        assertTrue("OUT=<$out>", out.contains("и так далее"))
        assertTrue(out.contains("город Москва"))
        assertTrue(out.contains("пауза"))
        assertTrue(out.contains("му́ка"))
        assertTrue(out.contains("за́мок"))
        assertEquals(1, Regex("пауза").findAll(out).count())
        assertTrue(TtsRuleEngine(TtsRules.fromJson(asset.readText())).apply("и т. д.").contains("и так далее"))
        assertTrue(engine.estimateDurationMs("а".repeat(140)) == 10_000L)
    }

    @Test fun `dialogue parser extracts speakers and assigns distinct voices`() {
        val text = "— Привет, как дела? — спросил Иван.\n— Всё хорошо! — ответила Мария.\nИван: Пойдём гулять.\nОбычный текст рассказчика."
        val u = DialogueParser.parse(text, listOf("Иван", "Мария"))
        assertEquals(4, u.size)
        assertEquals("Привет, как дела?", u[0].text)
        assertEquals("Иван", u[0].speaker)
        assertEquals("Всё хорошо!", u[1].text)
        assertEquals("Мария", u[1].speaker)
        assertEquals("Пойдём гулять.", u[2].text)
        assertEquals("Иван", u[2].speaker)
        assertEquals("Иван", u[3].speaker)
        val voices = DialogueParser.assignVoices(u, listOf("narrator", "voiceA", "voiceB"))
        assertEquals("voiceA", voices[u[0]])
        assertEquals("voiceB", voices[u[1]])
        assertEquals("voiceA", voices[u[2]])
        assertTrue(u.zipWithNext().all { (a, b) -> b.start > a.start })
    }

    @Test fun `karaoke timeline is monotonic positive and binary searchable`() {
        val text = "Мороз и солнце; день чудесный!"
        val tl = KaraokeTimeline.build(text, 5000)
        assertEquals(5, tl.size)
        assertEquals("Мороз", tl[0].word)
        assertEquals(0L, tl[0].startMs)
        assertEquals(5000L, tl.last().endMs)
        assertTrue(tl.zipWithNext().all { (a, b) -> a.endMs <= b.startMs && b.startMs >= 0 })
        assertEquals(text.substring(tl[2].charStart, tl[2].charEnd), tl[2].word)
        assertEquals(0, KaraokeTimeline.wordAt(tl, 0))
        assertEquals(4, KaraokeTimeline.wordAt(tl, 4999))
        assertEquals(-1, KaraokeTimeline.wordAt(tl, -1))
        assertTrue(KaraokeTimeline.build("", 1000).isEmpty())
    }

    @Test fun `edge tts protocol builds config ssml and parses binary audio frames and word boundaries`() {
        val cfg = EdgeTtsProtocol.configMessage(0)
        assertTrue(cfg.contains("Path:speech.config"))
        assertTrue(cfg.contains("audio-24khz-48kbitrate-mono-mp3"))
        val ssml = EdgeTtsProtocol.buildSsml("Привет <мир> & Co", "ru-RU-SvetlanaNeural", 10, -5)
        assertTrue(ssml.contains("name='ru-RU-SvetlanaNeural'"))
        assertTrue(ssml.contains("rate='+10%'"))
        assertTrue(ssml.contains("pitch='-5Hz'"))
        assertTrue(ssml.contains("Привет &lt;мир&gt; &amp; Co"))
        val msg = EdgeTtsProtocol.ssmlMessage("req1", ssml, 0)
        assertTrue(msg.contains("X-RequestId:req1"))
        assertTrue(msg.contains("Path:ssml"))
        assertTrue(EdgeTtsProtocol.endpointUrl("tok", "cid").contains("TrustedClientToken=tok"))
        val audio = byteArrayOf(1, 2, 3, 4, 5)
        val frame = EdgeTtsProtocol.audioFrame(audio)
        val parsed = EdgeTtsProtocol.parseFrame(frame)!!
        assertEquals("audio", parsed.path)
        assertTrue(parsed.audio.contentEquals(audio))
        val textFrame = EdgeTtsProtocol.audioFrame("{\"x\":1}".toByteArray(), "Path:audio.metadata\r\n")
        assertEquals("audio.metadata", EdgeTtsProtocol.parseFrame(textFrame)!!.path)
        val wb =
            EdgeTtsProtocol.parseWordBoundaries(
                """{"Metadata":[{"Type":"WordBoundary","Data":{"Offset":12500000,"Duration":2500000,"text":{"Text":"Привет"}}}]}""",
            )
        assertEquals(listOf(Triple("Привет", 1250L, 250L)), wb)
    }

    @Test fun `smart rewind pauses on transient loss and rewinds five seconds on regain`() {
        val c = SmartRewindController(rewindMs = 5000, duckGain = 0.25f)
        assertEquals(FocusCommand.Duck(0.25f), c.onFocusChange(AudioFocusEvent.LOSS_TRANSIENT_CAN_DUCK))
        assertEquals(FocusCommand.PauseAndRemember, c.onFocusChange(AudioFocusEvent.LOSS_TRANSIENT))
        assertTrue(c.isPausedByTransient())
        assertEquals(FocusCommand.RewindThenPlay(5000), c.onFocusChange(AudioFocusEvent.GAIN))
        assertFalse(c.isPausedByTransient())
        assertEquals(FocusCommand.Play, c.onFocusChange(AudioFocusEvent.GAIN))
        assertEquals(FocusCommand.Pause, c.onFocusChange(AudioFocusEvent.LOSS))
        assertEquals(FocusCommand.RewindThenPlay(5000), c.onFocusChange(AudioFocusEvent.GAIN)) // permanent loss also resumes with rewind
    }

    @Test fun `wav container and export plan are consistent`() {
        val pcm = ByteArray(2000) { (it % 100).toByte() }
        val wav = AudioExport.wav(pcm, 22050, 1)
        assertEquals("RIFF", String(wav, 0, 4))
        assertEquals("WAVE", String(wav, 8, 4))
        val bb = ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(36 + pcm.size, bb.getInt(4))
        assertEquals(22050, bb.getInt(24))
        assertEquals(pcm.size, bb.getInt(40))
        assertTrue(wav.copyOfRange(44, wav.size).contentEquals(pcm))
        val plan = AudioExport.plan("Книга", "Автор", listOf("Глава 1" to "а".repeat(140), "Глава 2" to "б".repeat(70)))
        assertEquals(2, plan.chapters.size)
        assertEquals(10_000L, plan.chapters[0].durationMs)
        assertEquals(5_000L, plan.chapters[1].durationMs)
        assertEquals(10_000L, plan.chapters[1].startMs)
        assertEquals(15_000L, plan.totalDurationMs)
        assertTrue(AudioExport.fallbackContainer(pcm, plan).size == 44 + pcm.size)
    }

    @Test fun `voice catalog exposes four engines and hides sherpa in eink lite`() {
        assertEquals(4, VoiceCatalog.ENGINES.size)
        assertTrue(VoiceCatalog.forFlavor(false).any { it.engine == "sherpa-onnx" })
        assertFalse(VoiceCatalog.forFlavor(true).any { it.engine == "sherpa-onnx" })
        assertTrue(VoiceCatalog.forFlavor(true).any { it.engine == "rhvoice" })
        val stub = OfflineStubTtsEngine()
        assertFalse(stub.isAvailable)
        try {
            stub.synthesize("x", "v")
            throw AssertionError("expected")
        } catch (_: UnsupportedOperationException) {
        }
    }
}

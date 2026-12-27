package com.omniread.utility

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets

class UtilityContractTest {
    private val russian = "Мороз и солнце; день чудесный! Ещё ты дремлешь, друг прелестный — пора, красавица, проснись. Открой сомкнуты негой взоры навстречу северной Авроры."

    private fun fb2(
        decl: String,
        charset: Charset,
        body: String,
        encode: Boolean = true,
    ): ByteArray {
        val xml = "<?xml version=\"1.0\" encoding=\"$decl\"?><FictionBook xmlns=\"http://www.gribuser.ru/xml/fictionbook/2.0\"><body><title><p>$body</p></title><section><title><p>Глава 1</p></title><p>$body</p></section></body></FictionBook>"
        return if (encode) xml.toByteArray(charset) else xml.toByteArray(StandardCharsets.UTF_8)
    }

    @Test fun `detects cp1251 koi8r cp866 and utf8 with declared encoding`() {
        val cp1251 = fb2("windows-1251", Charset.forName("windows-1251"), russian)
        val d1 = BookDoctor.diagnose(cp1251)
        assertEquals(TextEncoding.WINDOWS_1251, d1.encoding)
        assertTrue(d1.looksLikeFb2)
        assertTrue(d1.issues.contains("legacy-encoding:Windows-1251"))
        assertTrue(d1.confidence > 0.8f)

        val koi = fb2("koi8-r", Charset.forName("KOI8-R"), russian)
        assertEquals(TextEncoding.KOI8_R, BookDoctor.detectEncoding(koi).first)

        val cp866 = russian.toByteArray(Charset.forName("IBM866"))
        assertEquals(TextEncoding.IBM866, BookDoctor.detectEncoding(cp866).first)

        val utf8 = fb2("utf-8", StandardCharsets.UTF_8, russian)
        assertEquals(TextEncoding.UTF8, BookDoctor.diagnose(utf8).encoding)
        val bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + "Привет".toByteArray(StandardCharsets.UTF_8)
        assertEquals(TextEncoding.UTF8_BOM, BookDoctor.detectEncoding(bom).first)
    }

    @Test fun `repair transcodes cp1251 fb2 to utf8 and fixes broken xml`() {
        val broken =
            ("<?xml version=\"1.0\" encoding=\"windows-1251\"?><FictionBook><body><p>Привет&nbsp;мир & тут\u0007</p><p>Без закрытия</body></FictionBook>")
                .toByteArray(Charset.forName("windows-1251"))
        val res = BookDoctor.repair(broken)
        assertEquals(TextEncoding.WINDOWS_1251, res.encoding)
        val out = String(res.bytes, StandardCharsets.UTF_8)
        assertTrue(out.contains("Привет&#160;мир &amp; тут"))
        assertFalse(out.contains("\u0007"))
        assertTrue(out.contains("</p></FictionBook>") || out.contains("</p></body></FictionBook>"))
        assertTrue(res.appliedFixes.any { it.contains("UTF-8") })
        assertTrue(res.appliedFixes.any { it.contains("control") })
        assertTrue(res.diagnosis.issues.contains("unescaped-ampersand"))
    }

    @Test fun `auto toc from html headings and text chapter markers`() {
        val html = "<html><body><h1>Книга</h1><h2>Глава 1</h2><p>Текст</p><h2>Глава 2</h2><p>Ещё</p></body></html>"
        val toc = TocGenerator.generate(html)
        assertEquals(listOf("Книга", "Глава 1", "Глава 2"), toc.map { it.title })
        assertEquals(listOf(0, 1, 1), toc.map { it.depth })
        val (withToc, entries) = TocGenerator.injectHtmlToc(html)
        assertTrue(withToc.contains("<nav id=\"toc\">"))
        assertEquals(3, entries.size)
        val (again, _) = TocGenerator.injectHtmlToc(withToc)
        assertEquals(withToc, again)
        val plain = "Пролог\n\nТекст.\n\nГлава 1\n\nЕщё текст.\n\nЭпилог\n"
        assertEquals(listOf("Пролог", "Глава 1", "Эпилог"), TocGenerator.generate(plain).map { it.title })
    }

    @Test fun `ambient mixer ducks under tts`() {
        var st = AmbientMixer.State().setVolume("rain", 0.8f).setVolume("library", 0.4f)
        assertEquals(0.8f * 0.7f, AmbientMixer.effectiveGains(st)["rain"]!!, 0.0001f)
        st = st.copy(ttsSpeaking = true)
        assertEquals(0.8f * 0.7f * 0.25f, AmbientMixer.effectiveGains(st)["rain"]!!, 0.0001f)
        assertEquals(0f, AmbientMixer.effectiveGains(st)["train"]!!, 0.0001f)
        assertEquals(5, AmbientMixer.LOOPS.size)
    }

    @Test fun `smart context rules fire for car bluetooth night and home wifi`() {
        val car = SmartContextEngine.evaluate(SmartContext(bluetoothDevice = "Car Audio", onHomeWifi = true, localMinuteOfDay = 14 * 60))
        assertTrue(car.containsAll(listOf(ContextAction.StartTts, ContextAction.AutoSync)))
        assertFalse(car.contains(ContextAction.OledNightTheme))
        val night = SmartContextEngine.evaluate(SmartContext(localMinuteOfDay = 23 * 60 + 30))
        assertTrue(night.containsAll(listOf(ContextAction.OledNightTheme, ContextAction.AmberFilterOn, ContextAction.SleepTimer15)))
        assertFalse(night.contains(ContextAction.StartTts))
        val morning = SmartContextEngine.evaluate(SmartContext(localMinuteOfDay = 8 * 60))
        assertTrue(morning.isEmpty())
    }

    @Test fun `health console sanitizes secrets paths macs and reports rtf`() {
        val dirty = "Authorization: Bearer abc123 token=xyz path=C:\\Users\\Alice\\books pass=/home/bob/x mac=AA:BB:CC:DD:EE:FF"
        val clean = HealthConsole.sanitizeLog(dirty)
        assertFalse(clean.contains("abc123"))
        assertFalse(clean.contains("Alice"))
        assertFalse(clean.contains("bob"))
        assertFalse(clean.contains("AA:BB"))
        val report =
            HealthConsole.report(
                listOf(HealthConsole.ApiCheck("updater", true, "ok"), HealthConsole.ApiCheck("tts", false, "no engine")),
                HealthConsole.RtfBenchmark(60.0, 12.0),
            )
        assertTrue(report.contains("PASS 1/2"))
        assertTrue(report.contains("TTS RTF: 5.00"))
    }
}

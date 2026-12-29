package com.omniread.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.StandardCharsets

class MobiFormatTest {
    private fun put16(
        b: ByteArray,
        o: Int,
        v: Int,
    ) {
        b[o] = (v shr 8).toByte()
        b[o + 1] = v.toByte()
    }

    private fun put32(
        b: ByteArray,
        o: Int,
        v: Int,
    ) {
        b[o] = (v shr 24).toByte()
        b[o + 1] = (v shr 16).toByte()
        b[o + 2] = (v shr 8).toByte()
        b[o + 3] = v.toByte()
    }

    private fun mobi(
        compression: Int,
        title: String,
        html: String,
        textRecord: ByteArray = html.toByteArray(StandardCharsets.UTF_8),
    ): ByteArray {
        val titleBytes = title.toByteArray(StandardCharsets.UTF_8)
        val rec0 = ByteArray(16 + 132 + titleBytes.size)
        put16(rec0, 0, compression)
        put32(rec0, 4, html.toByteArray(StandardCharsets.UTF_8).size)
        put16(rec0, 8, 1)
        put16(rec0, 10, 4096)
        "MOBI".toByteArray(StandardCharsets.ISO_8859_1).copyInto(rec0, 16)
        put32(rec0, 20, 132)
        put32(rec0, 28, 65001)
        put32(rec0, 100, 148)
        put32(rec0, 104, titleBytes.size)
        titleBytes.copyInto(rec0, 148)
        val off0 = 78 + 2 * 8
        val off1 = off0 + rec0.size
        val bytes = ByteArray(off1 + textRecord.size)
        "book".toByteArray().copyInto(bytes, 0)
        "BOOKMOBI".toByteArray(StandardCharsets.ISO_8859_1).copyInto(bytes, 60)
        put16(bytes, 76, 2)
        put32(bytes, 78, off0)
        put32(bytes, 86, off1)
        rec0.copyInto(bytes, off0)
        textRecord.copyInto(bytes, off1)
        return bytes
    }

    @Test fun `mobi header title and pagebreak chapters parse`() {
        val html = "<html><body><h1>Глава первая</h1><p>Мороз и солнце.</p><mbp:pagebreak/><h2>Глава вторая</h2><p>День чудесный.</p></body></html>"
        val bytes = mobi(1, "Тестовая книга", html)
        assertEquals(BookFormat.MOBI, FormatDetector.byMagic("book.mobi", bytes))
        val doc = BookParser.parse("book.mobi", bytes)
        assertEquals(BookFormat.MOBI, doc.format)
        assertEquals("Тестовая книга", doc.title)
        assertEquals(2, doc.chapters.size)
        assertEquals("Глава первая", doc.chapters[0].title)
        assertTrue(doc.chapters[0].text.contains("Мороз и солнце"))
        assertEquals("Глава вторая", doc.chapters[1].title)
        assertTrue(doc.chapters[1].text.contains("День чудесный"))
    }

    @Test fun `mobi palmdoc compression decompresses literals and back references`() {
        val html = "<p>ABABA</p>"
        // literal 'A' 'B' then copy distance=2 length=3 -> "ABA", then literal '<' ... simplest: emit full html via literals except "AB" replaced
        val out = java.io.ByteArrayOutputStream()
        val prefix = "<p>".toByteArray()
        for (b in prefix) {
            if (b.toInt() in 9..0x7F) out.write(b.toInt()) else out.write(b.toInt() and 0xFF)
        }
        // "AB" as literals then back-reference copy dist=2 len=3 -> produces "ABA" => "ABABA"
        out.write('A'.code)
        out.write('B'.code)
        out.write(0x80)
        out.write(0x10)
        for (b in "</p>".toByteArray()) out.write(b.toInt())
        val bytes = mobi(2, "PalmDOC", html, out.toByteArray())
        val doc = BookParser.parse("book.azw3", bytes)
        assertEquals(BookFormat.AZW3, doc.format)
        assertTrue(doc.fullText.contains("ABABA"))
    }

    @Test fun `mobi rejects unsupported compression and tiny files`() {
        assertThrows(BookParseException::class.java) { BookParser.parse("x.mobi", ByteArray(20)) }
        val bad = mobi(17480, "Huff", "<p>x</p>")
        assertThrows(UnsupportedFormatException::class.java) { BookParser.parse("x.mobi", bad) }
    }

    @Test fun `cbr rejects corrupt archive with parse exception`() {
        assertThrows(BookParseException::class.java) { BookParser.parse("broken.cbr", "not a rar archive".toByteArray()) }
    }
}

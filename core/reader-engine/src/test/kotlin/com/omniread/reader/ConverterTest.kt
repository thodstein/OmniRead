package com.omniread.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream

class ConverterTest {
    private val doc =
        BookDocument(
            title = "Тестовая <книга> & К°",
            author = "А. Тестов",
            format = BookFormat.TXT,
            chapters =
                listOf(
                    Chapter("Глава первая", "Первый абзац.\n\nВторой абзац <с тегом> & амперсандом."),
                    Chapter("Глава вторая", "Текст второй главы."),
                ),
        )

    @Test fun `book writer produces valid epub3 with stored mimetype first`() {
        val bytes = BookWriter.toEpub(doc)
        ZipInputStream(ByteArrayInputStream(bytes)).use { zin ->
            val first = zin.nextEntry!!
            assertEquals("mimetype", first.name)
            assertEquals(0, first.method) // STORED
            val mime = zin.readBytes().toString(Charsets.US_ASCII)
            assertEquals("application/epub+zip", mime)
            val names = ArrayList<String>()
            while (true) {
                val e = zin.nextEntry ?: break
                names += e.name
            }
            assertTrue(names.contains("META-INF/container.xml"))
            assertTrue(names.contains("OEBPS/content.opf"))
            assertTrue(names.contains("OEBPS/nav.xhtml"))
            assertTrue(names.contains("OEBPS/ch1.xhtml"))
            assertTrue(names.contains("OEBPS/ch2.xhtml"))
        }
        val parsed = BookParser.parse("converted.epub", bytes)
        assertEquals(BookFormat.EPUB, parsed.format)
        assertEquals("Тестовая <книга> & К°", parsed.title)
        assertEquals("А. Тестов", parsed.author)
        assertEquals(2, parsed.chapters.size)
        assertEquals("Глава первая", parsed.chapters[0].title)
        assertTrue(parsed.chapters[0].text.contains("Первый абзац."))
        assertTrue(parsed.chapters[0].text.contains("Второй абзац <с тегом> & амперсандом."))
        assertTrue(parsed.chapters[1].text.contains("Текст второй главы."))
    }

    @Test fun `empty document still converts to readable epub with fallback chapter`() {
        val empty = BookDocument("", "", BookFormat.TXT, emptyList())
        val parsed = BookParser.parse("empty.epub", BookWriter.toEpub(empty, title = "", language = "en"))
        assertEquals("Без названия", parsed.title)
        assertEquals(1, parsed.chapters.size)
        assertTrue(parsed.chapters[0].text.contains("Без названия"))
    }
}

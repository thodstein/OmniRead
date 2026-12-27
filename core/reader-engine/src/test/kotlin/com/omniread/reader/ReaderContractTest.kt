package com.omniread.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ReaderContractTest {
    private fun zip(entries: Map<String, ByteArray>): ByteArray {
        val bos = ByteArrayOutputStream()
        ZipOutputStream(bos).use { z ->
            entries.forEach { (n, b) ->
                z.putNextEntry(ZipEntry(n))
                z.write(b)
                z.closeEntry()
            }
        }
        return bos.toByteArray()
    }

    private val fb2Xml = """<?xml version="1.0" encoding="windows-1251"?><FictionBook xmlns="http://www.gribuser.ru/xml/fictionbook/2.0"><description><title-info><book-title>Зимнее утро</book-title><author><first-name>Александр</first-name><last-name>Пушкин</last-name></author></title-info></description><body><section><title><p>Глава 1</p></title><p>Мороз и солнце; день чудесный!</p><p>Ещё ты дремлешь, друг прелестный —</p></section><section><title><p>Глава 2</p></title><p>Пора, красавица, проснись:</p></section></body></FictionBook>"""

    @Test fun `fb2 cp1251 parses title author and chapters`() {
        val bytes = fb2Xml.toByteArray(Charset.forName("windows-1251"))
        assertEquals(BookFormat.FB2, FormatDetector.byMagic("winter.fb2", bytes))
        val doc = BookParser.parse("winter.fb2", bytes)
        assertEquals("Зимнее утро", doc.title)
        assertEquals("Александр Пушкин", doc.author)
        assertEquals(listOf("Глава 1", "Глава 2"), doc.chapters.map { it.title })
        assertTrue(doc.chapters[0].text.contains("Мороз и солнце"))
        assertTrue(doc.fullText.contains("Пора, красавица"))
    }

    @Test fun `fb2 zip reads directly from archive`() {
        val z = zip(mapOf("book.fb2" to fb2Xml.toByteArray(Charset.forName("windows-1251")), "cover.jpg" to byteArrayOf(1, 2, 3)))
        assertEquals(BookFormat.FB2_ZIP, FormatDetector.byFileName("book.fb2.zip"))
        val doc = BookParser.parse("book.fb2.zip", z)
        assertEquals(2, doc.chapters.size)
        assertTrue(doc.notes.contains("entry:book.fb2"))
    }

    @Test fun `plain text and markdown split by chapter headings`() {
        val txt = "Моя книга\n\nГлава 1\nПервый абзац.\n\nГлава 2\nВторой абзац.".toByteArray(StandardCharsets.UTF_8)
        val doc = BookParser.parse("book.txt", txt)
        assertEquals(BookFormat.TXT, doc.format)
        assertEquals("Моя книга", doc.title)
        assertEquals(listOf("Глава 1", "Глава 2"), doc.chapters.map { it.title })
        val md = "# Заголовок\nТекст\n## Раздел\nЕщё".toByteArray(StandardCharsets.UTF_8)
        assertEquals(2, BookParser.parse("a.md", md).chapters.size)
    }

    @Test fun `docx extracts paragraphs and heading chapters`() {
        val docXml = """<?xml version="1.0" encoding="UTF-8"?><w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:body>
            <w:p><w:pPr><w:pStyle w:val="Heading1"/></w:pPr><w:r><w:t>Введение</w:t></w:r></w:p>
            <w:p><w:r><w:t>Первый абзац документа.</w:t></w:r></w:p>
            <w:p><w:pPr><w:pStyle w:val="Heading2"/></w:pPr><w:r><w:t>Детали</w:t></w:r></w:p>
            <w:p><w:r><w:t>Второй абзац.</w:t></w:r></w:p></w:body></w:document>"""
        val z =
            zip(
                mapOf(
                    "word/document.xml" to docXml.toByteArray(StandardCharsets.UTF_8),
                    "[Content_Types].xml" to "<Types/>".toByteArray(),
                ),
            )
        val doc = BookParser.parse("doc.docx", z)
        assertEquals(BookFormat.DOCX, doc.format)
        assertEquals(listOf("Введение", "Детали"), doc.chapters.map { it.title })
        assertTrue(doc.chapters[0].text.contains("Первый абзац"))
    }

    @Test fun `epub metadata spine and headings`() {
        val container = """<?xml version="1.0"?><container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container"><rootfiles><rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/></rootfiles></container>"""
        val opf = """<?xml version="1.0"?><package xmlns="http://www.idpf.org/2007/opf" xmlns:dc="http://purl.org/dc/elements/1.1/"><metadata><dc:title>Тестовая книга</dc:title><dc:creator>Иван Автор</dc:creator></metadata><manifest><item id="c1" href="ch1.xhtml"/><item id="c2" href="text/ch2.xhtml"/></manifest><spine><itemref idref="c1"/><itemref idref="c2"/></spine></package>"""
        val z =
            zip(
                mapOf(
                    "mimetype" to "application/epub+zip".toByteArray(),
                    "META-INF/container.xml" to container.toByteArray(),
                    "OEBPS/content.opf" to opf.toByteArray(),
                    "OEBPS/ch1.xhtml" to "<html><body><h1>Глава первая</h1><p>Привет &amp; здравствуй.</p></body></html>".toByteArray(),
                    "OEBPS/text/ch2.xhtml" to "<html><body><h2>Глава вторая</h2><p>Пока.</p></body></html>".toByteArray(),
                ),
            )
        val doc = BookParser.parse("book.epub", z)
        assertEquals("Тестовая книга", doc.title)
        assertEquals("Иван Автор", doc.author)
        assertEquals(listOf("Глава первая", "Глава вторая"), doc.chapters.map { it.title })
        assertTrue(doc.chapters[0].text.contains("Привет & здравствуй"))
    }

    @Test fun `cbz sorts pages naturally`() {
        val z =
            zip(
                mapOf(
                    "page10.png" to byteArrayOf(1),
                    "page2.png" to byteArrayOf(1),
                    "page1.jpg" to byteArrayOf(1),
                    "notes.txt" to "x".toByteArray(),
                ),
            )
        val doc = BookParser.parse("comic.cbz", z)
        assertEquals(BookFormat.CBZ, doc.format)
        assertEquals(listOf("page1.jpg", "page2.png", "page10.png"), doc.chapters.map { it.title })
    }

    @Test fun `pdf extracts literal text and detects scans`() {
        val pdf = "%PDF-1.4\n1 0 obj << /Title (Test PDF) >> endobj\n4 0 obj << /Length 60 >> stream\nBT /F1 12 Tf 72 720 Td (Hello OmniRead reader) Tj ET\nT* (Second line) Tj\nendstream endobj\ntrailer << /Root 1 0 R >>\n%%EOF"
        val doc = PdfTextExtractor.extract(pdf.toByteArray(StandardCharsets.ISO_8859_1))
        assertTrue(doc.title.contains("Test PDF"))
        assertTrue(doc.fullText.contains("Hello OmniRead reader"))
        val scan = "%PDF-1.4\n1 0 obj << /Length 4 >> stream\n\u0000\u0001\u0002\u0003\nendstream\n%%EOF"
        try {
            PdfTextExtractor.extract(scan.toByteArray(StandardCharsets.ISO_8859_1))
            throw AssertionError("expected UnsupportedFormatException")
        } catch (
            e: UnsupportedFormatException,
        ) {
            assertTrue(e.message!!.contains("OCR"))
        }
    }

    @Test fun `reflow orders columns and heals hyphenation`() {
        val blocks =
            listOf(
                Reflow.Block(320f, 100f, 200f, "Right top"),
                Reflow.Block(20f, 100f, 200f, "Left top"),
                Reflow.Block(20f, 50f, 200f, "Left header"),
            )
        val out = Reflow.reflow(blocks, columnCount = 2)
        assertTrue(out.indexOf("Left header") < out.indexOf("Left top"))
        assertTrue(out.indexOf("Left top") < out.indexOf("Right top"))
        assertEquals("долгоиграющий", Reflow.dehyphenate("долго-\nиграющий").replace("долго", "долго"))
        assertEquals("книга", Reflow.dehyphenate("кни-\nга"))
    }
}

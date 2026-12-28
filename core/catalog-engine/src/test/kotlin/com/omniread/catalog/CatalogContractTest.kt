package com.omniread.catalog

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class CatalogContractTest {
    private val atom = """<?xml version="1.0" encoding="utf-8"?>
        <feed xmlns="http://www.w3.org/2005/Atom">
          <title>Test OPDS</title>
          <link rel="next" href="/opds?page=2"/>
          <link rel="search" type="application/atom+xml" href="/opds/search"/>
          <entry>
            <title>Евгений Онегин</title><id>urn:book:1</id><author><name>Пушкин</name></author>
            <link rel="http://opds-spec.org/acquisition" type="application/epub+zip" href="/books/1.epub"/>
            <link rel="http://opds-spec.org/image" type="image/jpeg" href="covers/1.jpg"/>
          </entry>
          <entry>
            <title>Новая полка</title>
            <link rel="subsection" type="application/atom+xml;profile=opds-catalog" href="/opds/new"/>
          </entry>
        </feed>"""

    @Test fun `opds 1_2 atom feed resolves links and entries`() {
        val feed = OpdsParser.parse(atom.toByteArray(StandardCharsets.UTF_8), "https://catalog.example/opds")
        assertEquals("Test OPDS", feed.title)
        assertEquals("1.2", feed.opdsVersion)
        assertEquals("https://catalog.example/opds?page=2", feed.nextUrl)
        assertEquals("https://catalog.example/opds/search", feed.searchTemplate)
        assertEquals(2, feed.entries.size)
        val book = feed.entries[0]
        assertEquals("Евгений Онегин", book.title)
        assertEquals("Пушкин", book.author)
        assertEquals("https://catalog.example/books/1.epub", book.href)
        assertEquals("EPUB", book.format)
        assertEquals("https://catalog.example/covers/1.jpg", book.coverUrl)
        assertEquals("NAVIGATION", feed.entries[1].format)
        assertEquals("https://catalog.example/opds/new", feed.entries[1].href)
    }

    @Test fun `opds 2_0 json feed parsed`() {
        val json = """{"metadata":{"title":{"en":"OPDS 2 Feed"}},"links":[{"rel":"self","href":"/opds2"},{"rel":"next","href":"/opds2?page=2"}],
            "publications":[{"metadata":{"title":"Зимнее утро","author":{"name":"Пушкин"},"identifier":"urn:2"},"links":[{"rel":"http://opds-spec.org/acquisition","href":"/f/2.fb2","type":"application/fb2"}]}]}"""
        val feed = OpdsParser.parse(json.toByteArray(), "https://lib.example/opds2")
        assertEquals("2.0", feed.opdsVersion)
        assertEquals("OPDS 2 Feed", feed.title)
        assertEquals("https://lib.example/opds2?page=2", feed.nextUrl)
        assertEquals(1, feed.entries.size)
        assertEquals("FB2", feed.entries[0].format)
        assertEquals("https://lib.example/f/2.fb2", feed.entries[0].href)
    }

    @Test fun `legado source parses and builds search url`() {
        val src = """{"bookSourceName":"Gutenberg","bookSourceUrl":"https://www.gutenberg.org","bookSourceGroup":"public-domain","enabled":true,
            "searchUrl":"https://www.gutenberg.org/ebooks/search/?query={{key}}&page={{page}}",
            "ruleSearch":{"bookList":"li.book-listing","name":"span.title","author":"span.subtitle","bookUrl":"a@href","coverUrl":"img@src"}}"""
        val s = LegadoSourceParser.parse(src)
        assertEquals("Gutenberg", s.bookSourceName)
        assertEquals("a@href", s.ruleSearch.bookUrl)
        val url = LegadoSourceParser.buildSearchUrl(s, "зима и солнце", 2)
        assertTrue(url.contains("page=2"))
        assertTrue(url.contains("%D0%B7%D0%B8%D0%BC%D0%B0"))
        assertFalse(url.contains("{{key}}"))
        val html = """<li class="book-listing"><a href="/ebooks/1"><span class="title">Зимнее утро</span></a><span class="subtitle">Пушкин</span></li>"""
        assertEquals(listOf("/ebooks/1"), LegadoRuleEngine.extract(html, "a@href"))
        assertTrue(LegadoRuleEngine.extract(html, "span.title").contains("Зимнее утро"))
    }

    @Test fun `inpx zip parses records and searches by tokens`() {
        fun rec(vararg f: String) = f.joinToString("\u0004")
        val inp =
            listOf(
                rec("Пушкин Александр", "poetry", "Евгений Онегин", "Собрание", "1", "Pushkin/Onegin.fb2", "100", "0"),
                rec("Толстой Лев", "prose", "Война и мир", "Собрание", "2", "Tolstoy/War.fb2", "100", "0"),
                rec("Удалённый Автор", "prose", "Удалённая", "", "", "x.fb2", "100", "1"),
            ).joinToString("\n")
        val bos = ByteArrayOutputStream()
        ZipOutputStream(bos).use { z ->
            z.putNextEntry(ZipEntry("lib.inp"))
            z.write(inp.toByteArray(StandardCharsets.UTF_8))
            z.closeEntry()
        }
        val records = InpxIndex.parseInpxZip(bos.toByteArray())
        assertEquals(3, records.size)
        assertEquals("Евгений Онегин", records[0].title)
        assertEquals("Pushkin/Onegin.fb2", records[0].file)
        assertEquals("Pushkin/Onegin.fb2", records[0].file)
        val hits = InpxIndex.search(records, "пушкин онегин")
        assertEquals(1, hits.size)
        assertEquals("100", hits[0].libId)
        assertTrue(InpxIndex.search(records, "удалённая").isEmpty())
        assertEquals(1, InpxIndex.search(records, "война").size)
    }

    @Test fun `mirror resolver fails over and cools down`() {
        val r = MirrorResolver(maxFailures = 2, cooldownMs = 1000)
        val mirrors = listOf("https://m1", "https://m2")
        assertEquals("https://m1", r.next(mirrors, 0))
        r.recordSuccess("https://m1")
        r.recordFailure("https://m1", 0) // one failure only -> m2 has 0 failures so minBy picks m2
        assertEquals("https://m2", r.next(mirrors, 0))
        r.recordFailure("https://m1", 0)
        r.recordFailure("https://m2", 0)
        r.recordFailure("https://m1", 0)
        assertEquals("https://m2", r.next(mirrors, 10))
        r.recordFailure("https://m2", 10)
        try {
            r.next(mirrors, 20)
            throw AssertionError("expected cooldown error")
        } catch (
            e: SourceUnavailableException,
        ) {
            assertTrue(e.message!!.contains("cooling"))
        }
        assertEquals("https://m2", r.next(mirrors, 5000)) // after cooldown the mirror with fewer failures (m2: 2 vs m1: 3) wins
        r.recordSuccess("https://m1")
        assertEquals(0, r.health("https://m1"))
    }

    @Test fun `series radar emits watched author series and chapter events`() {
        val entries =
            listOf(
                CatalogEntry("Новая книга", "Пушкин", href = "https://x/new"),
                CatalogEntry("Продолжение", "Неизвестный", href = "https://x/ch", series = "Хроники"),
                CatalogEntry("Глава 101", "Автор", href = "https://x/book/1"),
                CatalogEntry("Старая книга", "Пушкин", href = "https://x/old"),
                CatalogEntry("Случайная", "Другой", href = "https://x/rand"),
            )
        val events =
            SeriesRadar.diff(
                "https://src",
                setOf("пушкин::старая книга"),
                setOf("https://x/book/1"),
                entries,
                setOf("Пушкин"),
                setOf("Хроники"),
            )
        assertEquals(3, events.size)
        assertEquals(setOf("watched-author", "watched-series", "new-chapter"), events.map { it.reason }.toSet())
        val again =
            SeriesRadar.diff(
                "https://src",
                setOf("пушкин::старая книга", "пушкин::новая книга"),
                emptySet(),
                entries.drop(1).dropLast(2),
                emptySet(),
                emptySet(),
            )
        assertTrue(again.isEmpty())
    }

    @Test fun `doh query wire format and answer parser`() {
        val q = DohCodec.buildQuery("example.com", DohCodec.TYPE_A, id = 0x1234)
        assertEquals(0x12, q[0].toInt() and 0xFF)
        assertEquals(0x34, q[1].toInt() and 0xFF)
        assertEquals(0x01, q[2].toInt() and 0xFF)
        assertEquals(1, q[5].toInt())
        assertTrue(String(q, StandardCharsets.ISO_8859_1).contains("example"))
        assertEquals(7, q[12].toInt()); assertEquals('e'.code, q[13].toInt())
        // synthetic response: header + question (example.com A IN) + one A answer 93.184.216.34
        val bos = ByteArrayOutputStream()
        bos.write(byteArrayOf(0x12, 0x34, 0x81.toByte(), 0x80.toByte(), 0, 1, 0, 1, 0, 0, 0, 0))
        bos.write(q.copyOfRange(12, q.size))
        bos.write(byteArrayOf(0xC0.toByte(), 0x0C.toByte(), 0, 1, 0, 1, 0, 0, 0, 60, 0, 4, 93, 184.toByte(), 216.toByte(), 34))
        val answers = DohCodec.parseAnswers(bos.toByteArray())
        assertEquals(listOf("93.184.216.34"), answers)
        val url = DohCodec.toGetUrl(q)
        assertTrue(url.startsWith(DohCodec.CLOUDFLARE + "?dns="))
        assertNotNull(url)
    }
}

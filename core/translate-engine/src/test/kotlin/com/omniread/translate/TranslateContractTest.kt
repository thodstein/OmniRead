package com.omniread.translate

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets
import java.util.zip.GZIPOutputStream

class TranslateContractTest {
    private fun buildStarDict(): Triple<String, ByteArray, ByteArray> {
        val a1 = "привет\nmпривет! hello world\nm2. приветствие".toByteArray(StandardCharsets.UTF_8)
        val a2 = "кошка\nmкошка; cat\n".toByteArray(StandardCharsets.UTF_8)
        val dict = a1 + a2
        val idxOut = ByteArrayOutputStream()
        for ((w, off, size) in listOf(Triple("привет", 0, a1.size), Triple("кошка", a1.size, a2.size))) {
            idxOut.write(w.toByteArray(StandardCharsets.UTF_8))
            idxOut.write(0)
            idxOut.write(
                ByteBuffer
                    .allocate(8)
                    .order(ByteOrder.BIG_ENDIAN)
                    .putInt(off)
                    .putInt(size)
                    .array(),
            )
        }
        val ifo = "StarDict's dict ifo file\nversion=2.4.2\nbookname=Test Ru-En\nwordcount=2\nidxfilesize=${idxOut.size()}\n"
        return Triple(ifo, idxOut.toByteArray(), dict)
    }

    @Test fun `stardict parses ifo idx dict and looks up case-insensitively`() {
        val (ifo, idx, dict) = buildStarDict()
        val reader = StarDictReader.parse(ifo, idx, dict)
        assertEquals(2, reader.size())
        assertEquals("Test Ru-En", reader.bookName)
        val e = reader.lookup("Привет")!!
        assertEquals("привет", e.word)
        assertTrue(e.definitions.any { it.contains("hello world") })
        assertTrue(e.definitions.any { it.contains("приветствие") })
        assertTrue(
            reader
                .lookup("кошка")!!
                .definitions
                .first()
                .contains("cat"),
        )
        assertNull(reader.lookup("missing"))
        assertTrue(reader.prefix("ко").any { it.word == "кошка" })
        val gz = ByteArrayOutputStream()
        GZIPOutputStream(gz).use { it.write(dict) }
        assertEquals("привет", StarDictReader.parse(ifo, idx, gz.toByteArray(), dictIsGzip = true).lookup("привет")!!.word)
        val badIdx =
            ByteBuffer
                .allocate(1 + 1 + 8)
                .put("x".toByteArray())
                .put(0)
                .putInt(999999)
                .putInt(10)
                .array()
        assertEquals(0, StarDictReader.parse("wordcount=1\n", badIdx, dict).size())
        assertEquals(listOf("fallback body"), StarDictReader.cleanDefinitions("fallback body"))
    }

    @Test fun `dsl parser strips tags and builds entries`() {
        val dsl = """#NAME "Test"
#INDEX_LANGUAGE "Russian"
привет
	[m1][trn]приве́т[/trn] hello[/m]
	[m2][i]разг.[/i] hi[/m]
[ref]кошка[/ref]
	[m1]cat [b]animal[/b][/m]
"""
        val entries = DslParser.parse(dsl)
        assertEquals(2, entries.size)
        assertEquals("привет", entries[0].word)
        assertTrue(entries[0].definitions[0].contains("hello"))
        assertTrue(entries[0].definitions[0].contains("приве́т"))
        assertTrue(entries[0].definitions[1].contains("hi"))
        assertFalse(entries[0].definitions[1].contains("[i]"))
        assertEquals("кошка", entries[1].word)
        assertTrue(entries[1].definitions[0].contains("cat animal"))
    }

    @Test fun `wiktionary jsonl parses glosses and language`() {
        val jsonl = """{"word":"book","lang_code":"en","pos":"noun","senses":[{"glosses":["a collection of sheets"]},{"glosses":["a long written work"]}]}
            {"word":"read","lang_code":"en","pos":"verb","senses":[{"glosses":["to look at and comprehend text"]}]}
            {"word":"broken","senses":[]}
            not json at all
            {"word":"пустой"}"""
        val entries = WiktionaryParser.parseJsonl(jsonl)
        assertEquals(2, entries.size)
        assertEquals("book", entries[0].word)
        assertEquals("Wiktionary:en", entries[0].source)
        assertEquals(listOf("noun: a collection of sheets", "noun: a long written work"), entries[0].definitions)
        assertEquals("verb: to look at and comprehend text", entries[1].definitions[0])
        val store = DictionaryStore(entries)
        assertEquals(2, store.size())
        assertEquals(1, store.lookup("book").size)
    }

    @Test fun `vocab builder tracks statuses contexts comprehension and frequency`() {
        val vb = VocabBuilder()
        assertEquals(VocabStatus.NEW, vb.status("метафора"))
        vb.addLookup("Метафора", "Это яркая метафора.")
        assertEquals(VocabStatus.LEARNING, vb.status("метафора"))
        assertEquals(listOf("Это яркая метафора."), vb.contextsOf("метафора"))
        vb.addLookup("метафора", "Другая метафора.")
        assertEquals(2, vb.contextsOf("метафора").size)
        val text = "Иван читает книгу. Он видит метафору и книгу." // tokens: иван читает книгу он видит метафору и книгу (8)
        assertEquals(12.5, vb.comprehensionPercent(text, setOf("и")), 0.001)
        vb.mark("Иван", VocabStatus.KNOWN)
        vb.mark("книгу", VocabStatus.KNOWN)
        assertEquals(50.0, vb.comprehensionPercent(text, setOf("и")), 0.001) // иван + книгу×2 + и = 4/8
        vb.mark("он", VocabStatus.KNOWN)
        vb.mark("видит", VocabStatus.KNOWN)
        vb.mark("метафору", VocabStatus.KNOWN)
        vb.mark("читает", VocabStatus.KNOWN)
        assertEquals(100.0, vb.comprehensionPercent(text, setOf("и")), 0.001)
        assertEquals(100.0, vb.comprehensionPercent("", emptySet()), 0.001)
        vb.recordReading(text)
        vb.recordReading("книгу книгу")
        assertEquals("книгу", vb.frequency().first().first)
        assertEquals("метафора", vb.unknownWords("Иван и метафора метафора новая", 5).first().first)
        assertEquals(6, vb.knownCount())
    }

    @Test fun `libre translate client dictionary fallback cache and bilingual pairing`() {
        val store =
            DictionaryStore(
                WiktionaryParser.parseJsonl(
                    """{"word":"cat","lang_code":"en","pos":"noun","senses":[{"glosses":["кошка"]}]}
            {"word":"dog","lang_code":"en","pos":"noun","senses":[{"glosses":["собака"]}]}""",
                ),
            )
        val dictT = DictionaryTranslator(store)
        assertEquals("кошка", dictT.translate(TranslationRequest("cat", "en", "ru")))
        assertEquals("кошка собака", dictT.translate(TranslationRequest("cat dog", "en", "ru")))
        val posts = ArrayList<String>()
        val lt =
            LibreTranslateClient(
                object : HttpPost {
                    override fun post(
                        url: String,
                        headers: Map<String, String>,
                        body: String,
                    ): HttpResponse {
                        posts +=
                            url
                        return HttpResponse(200, """{"translatedText":"Привет, мир"}""")
                    }
                },
                "https://lt.example/",
            )
        assertEquals("Привет, мир", lt.translate(TranslationRequest("Hello, world", "en", "ru")))
        assertTrue(posts[0].endsWith("/translate"))
        val failing =
            LibreTranslateClient(
                object : HttpPost {
                    override fun post(
                        url: String,
                        headers: Map<String, String>,
                        body: String,
                    ): HttpResponse = HttpResponse(503, "down")
                },
                "https://lt.example",
            )
        try {
            failing.translate(TranslationRequest("x"))
            throw AssertionError("expected")
        } catch (
            e: TranslationException,
        ) {
            assertTrue(e.message!!.contains("503"))
        }
        val fb = FallbackTranslator(listOf(failing, dictT))
        assertEquals("собака", fb.translate(TranslationRequest("dog", "en", "ru")))
        assertEquals("fallback(libretranslate,dictionary)", fb.id)
        val cache = TranslationCache(maxEntries = 2)
        val req = TranslationRequest("Hello, world", "en", "ru")
        assertEquals("Привет, мир", cache.cached(req, lt))
        assertEquals("Привет, мир", cache.cached(req, failing))
        assertEquals(1, cache.size())
        cache.put(TranslationRequest("a"), "1")
        cache.put(TranslationRequest("b"), "2")
        assertEquals(2, cache.size())
        val pairs = ParallelReader.pair("One.\n\nTwo.", "Один.\n\nДва.\n\nЛишнее.")
        assertEquals(listOf(ParallelParagraph("One.", "Один."), ParallelParagraph("Two.", "Два.")), pairs)
        assertEquals(listOf("a", "b"), ParallelReader.translateParagraphs("a\n\nb", "ru", dictT, TranslationCache()).map { it.original })
        assertFalse(UnavailableOcrEngine().isAvailable)
        assertTrue(UnavailableOcrEngine().recognize(byteArrayOf(1)).isEmpty())
    }
}

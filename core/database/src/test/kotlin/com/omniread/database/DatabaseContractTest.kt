package com.omniread.database

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class DatabaseContractTest {
    @Test fun `canonical identity normalizes author title and builds anchor`() {
        val a = BookIdentity.identify("AB".repeat(31) + "CD", "  Пушкин, Александр! ", "Евгений Онегин")
        assertEquals("ab".repeat(31) + "cd", a.sha256)
        assertEquals("пушкин александр::евгений онегин", a.fuzzyKey)
        assertEquals("sha256:" + a.sha256, a.canonical)
        assertEquals(
            BookIdentity.fuzzyKey("Пушкин Александр", "Евгений Онегин"),
            BookIdentity.fuzzyKey("пушкин, александр", "евгений   онегин"),
        )
        assertEquals(BookIdentity.fuzzyKey("Толстой", "Война и мир"), BookIdentity.fuzzyKey("толстой", "война и мир"))
        val text = "Мороз и солнце; день чудесный! Ещё ты дремлешь, друг прелестный."
        val anchor = BookIdentity.anchor(text, 25)
        assertEquals(32, anchor.length)
        assertTrue(anchor.contains("день чудесный"))
        val noSha = BookIdentity.identify("", "Пушкин", "Онегин")
        assertEquals("fuzzy:пушкин::онегин", noSha.canonical)
        assertEquals("", noSha.anchor32)
    }

    @Test fun `backup zip roundtrip restores books progress notes`() {
        val snap =
            BackupSnapshot(
                books =
                    listOf(
                        BackupBook("b1", "Евгений Онегин", "Пушкин", "FB2", "aa".repeat(32)),
                        BackupBook("b2", "Война и мир", "Толстой", "EPUB"),
                    ),
                progress = listOf(BackupProgress("b1", 0.42f, "epubcfi(/6/4!/4/2/2)", "день чудесный")),
                notes =
                    listOf(
                        BackupNote(
                            "n1",
                            "b1",
                            "Евгений Онегин",
                            "Пушкин",
                            "«Мой дядя самых честных правил» — ирония.",
                            listOf("цитата", "классика"),
                            1700000000000L,
                        ),
                    ),
                createdAt = 1735000000000L,
            )
        val zip = BackupWriter.createZip(snap)
        val files = BackupReader.unzip(zip)
        assertTrue(files.containsKey("manifest.json"))
        assertTrue(files.containsKey("library.json"))
        assertTrue(files.containsKey("progress.json"))
        assertTrue(files.keys.any { it.startsWith("notes/") })
        val restored = BackupReader.restore(zip)
        assertEquals(2, restored.books.size)
        assertEquals("Пушкин", restored.books[0].author)
        assertEquals("b2", restored.books[1].id)
        assertEquals(1, restored.progress.size)
        assertEquals(0.42f, restored.progress[0].percent, 0.0001f)
        assertEquals("день чудесный", restored.progress[0].anchor32)
        assertEquals(1, restored.notes.size)
        assertEquals("n1", restored.notes[0].id)
        assertEquals("Евгений Онегин", restored.notes[0].bookTitle)
        assertTrue(restored.notes[0].text.contains("ирония"))
        assertEquals(listOf("цитата", "классика"), restored.notes[0].tags)
        // corrupted backups are rejected
        val notOmni = BackupWriter.zip(mapOf("manifest.json" to """{"schema":1,"app":"Other"}""".toByteArray()))
        assertThrows(BackupReader.BackupFormatException::class.java) { BackupReader.restore(notOmni) }
        assertThrows(BackupReader.BackupFormatException::class.java) { BackupReader.restore(BackupWriter.zip(emptyMap())) }
        assertThrows(BackupReader.BackupFormatException::class.java) {
            BackupReader.restore(
                BackupWriter.zip(
                    mapOf(
                        "manifest.json" to """{"schema":99,"app":"OmniRead"}""".toByteArray(),
                    ),
                ),
            )
        }
    }

    @Test fun `obsidian exporter writes yaml frontmatter grouped per book`() {
        val notes =
            listOf(
                BackupNote("n1", "b1", "Евгений Онегин", "Пушкин", "Цитата один.", listOf("цитата"), 1700000000000L),
                BackupNote("n2", "b1", "Евгений Онегин", "Пушкин", "Заметка два.", emptyList(), 1700000000000L),
                BackupNote("n3", "b2", "Война и мир", "Толстой", "О Наташе.", listOf("персонажи"), 1700000000000L),
            )
        val exported = ObsidianExporter.export(notes)
        assertEquals(2, exported.size)
        val onegin = exported.entries.first { it.key.contains("Евгений") }.value
        assertTrue(onegin.contains("title: \"Евгений Онегин\""))
        assertTrue(onegin.contains("author: \"Пушкин\""))
        assertTrue(onegin.contains("book_id: \"b1\""))
        assertTrue(onegin.contains("tags: [\"цитата\"]"))
        assertTrue(onegin.contains("Цитата один."))
        assertTrue(onegin.contains("omniread:n1"))
        assertTrue(
            exported.entries
                .first { it.key.contains("Война") }
                .value
                .contains("tags: [\"персонажи\"]"),
        )
        val single = ObsidianExporter.renderNote(notes[0])
        val parsed = ObsidianExporter.parseNote(single)
        assertEquals("n1", parsed.id)
        assertEquals("b1", parsed.bookId)
        assertEquals("Евгений Онегин", parsed.bookTitle)
        assertEquals(listOf("цитата"), parsed.tags)
        assertTrue(parsed.text.contains("Цитата один."))
        assertFalse(parsed.text.contains("omniread:"))
        assertTrue(ObsidianExporter.parseNote(single.replace("\n", "\r\n")).text.contains("Цитата один."))
    }

    @Test fun `anki tsv export roundtrips and escapes tabs`() {
        val cards =
            listOf(
                FlashCard("ubiquitous", "вездесущий", listOf("vocab", "unit-1"), "2026-01-01"),
                FlashCard("line\nbreak", "tab\there", emptyList()),
            )
        val tsv = AnkiExporter.exportTsv(cards, deck = "OmniRead::EN")
        assertTrue(tsv.startsWith("#separator:tab"))
        assertTrue(tsv.contains("#tags column:3"))
        assertTrue(tsv.contains("вездесущий\tvocab unit-1\tOmniRead::EN"))
        assertTrue(tsv.contains("line<br>break\ttab here"))
        val parsed = AnkiExporter.parseTsv(tsv)
        assertEquals(2, parsed.size)
        assertEquals("ubiquitous", parsed[0].front)
        assertEquals(listOf("vocab", "unit-1"), parsed[0].tags)
        val json = AnkiExporter.exportJson(cards)
        assertTrue(json.contains("\"front\":\"ubiquitous\""))
        assertTrue(json.contains("\"due\":\"2026-01-01\""))
    }

    @Test fun `migrators import koreader moon and readera progress with quotes`() {
        val lua = """
            return {
                ["percent_finished"] = 0.427,
                ["authors"] = "Пушкин",
                ["title"] = "Евгений Онегин",
                ["annotations"] = {
                    { ["highlight"] = { ["text"] = "Мороз и солнце" } },
                    { ["highlight"] = { ["text"] = "день чудесный" } },
                }
            }"""
        val ko = KoreaderMigrator.parseSidecar(lua, "fallback")
        assertEquals("Евгений Онегин", ko.title)
        assertEquals("Пушкин", ko.author)
        assertEquals(42.7f, ko.percent, 0.01f)
        assertEquals(listOf("Мороз и солнце", "день чудесный"), ko.quotes)
        assertEquals(0f, KoreaderMigrator.parseSidecar("return {}", "book.sdr").percent)
        val moon =
            MoonReaderMigrator.parseBackup(
                "# Moon+ backup\nВойна и мир|Толстой|17.5|цитата 1|цитата 2\nbad line\nПреступление и наказание|Достоевский|68\n",
            )
        assertEquals(2, moon.size)
        assertEquals("Война и мир", moon[0].title)
        assertEquals(17.5f, moon[0].percent, 0.001f)
        assertEquals(listOf("цитата 1", "цитата 2"), moon[0].quotes)
        assertEquals(68f, moon[1].percent, 0.001f)
        val csv = "title,author,percent,quotes\n\"Мастер и Маргарита\",\"Булгаков\",\"99%\",\"цитата; ещё одна\"\n\"Книга\",\"Автор\",\"12\"\n"
        val re = ReadEraMigrator.parseCsv(csv)
        assertEquals(2, re.size)
        assertEquals("Мастер и Маргарита", re[0].title)
        assertEquals(99f, re[0].percent, 0.001f)
        assertEquals(listOf("цитата", "ещё одна"), re[0].quotes)
        assertEquals(0, ReadEraMigrator.parseCsv("").size)
    }

    @Test fun `storage autopilot evicts oldest backed up finished books until target free space`() {
        val books =
            listOf(
                BookFile("a", "Тяжелая прочитанная", 100, finished = true, backedUp = true, lastOpenedAt = 1),
                BookFile("b", "Тяжелая прочитанная 2", 100, finished = true, backedUp = true, lastOpenedAt = 2),
                BookFile("c", "Читаю сейчас", 200, finished = false, backedUp = true, lastOpenedAt = 3),
                BookFile("d", "Мелкая", 1, finished = true, backedUp = true, lastOpenedAt = 4),
                BookFile("e", "Без бэкапа", 300, finished = true, backedUp = false, lastOpenedAt = 5),
            )
        val policy = AutopilotPolicy(minSizeBytes = 50, onlyFinished = true, keepFreeBytes = 500)
        assertEquals(listOf("a"), StorageAutopilot.plan(books, freeBytes = 450, policy = policy).map { it.bookId })
        assertEquals(listOf("a", "b"), StorageAutopilot.plan(books, freeBytes = 350, policy = policy).map { it.bookId })
        assertTrue(StorageAutopilot.plan(books, freeBytes = 500, policy = policy).isEmpty())
        assertTrue(
            StorageAutopilot.plan(books, freeBytes = 0, policy = policy.copy(onlyFinished = false, minSizeBytes = 150)).none {
                it.bookId ==
                    "e"
            },
        )
    }
}

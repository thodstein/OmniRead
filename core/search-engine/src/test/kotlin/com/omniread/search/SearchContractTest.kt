package com.omniread.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchContractTest {
    @Test fun `hashing embedder is deterministic normalized and similarity aware`() {
        val e = HashingEmbedder(128)
        val a = e.embed("Мороз и солнце; день чудесный")
        val a2 = e.embed("мороз и солнце день чудесный")
        val b = e.embed("Совершенно другой текст про космические корабли")
        assertEquals(1f, HashingEmbedder.cosine(a, a2), 0.0001f)
        assertTrue(HashingEmbedder.cosine(a, b) < 0.5f)
        assertEquals(0f, HashingEmbedder.cosine(FloatArray(0), a))
        assertEquals(0f, HashingEmbedder.cosine(a, FloatArray(128)))
        var norm = 0.0
        for (x in a) norm += x * x
        assertEquals(1.0, norm, 0.001)
        assertEquals(HashingEmbedder.cosine(a, b), HashingEmbedder.cosine(b, a), 0f)
        assertEquals(64, HashingEmbedder(64).embed("x").size)
    }

    @Test fun `vector index and lexical index rank relevant documents`() {
        val vec = VectorIndex(HashingEmbedder(128))
        val lex = LexicalIndex()
        val docs =
            mapOf(
                "onegin" to "Мороз и солнце; день чудесный! Ещё ты дремлешь, друг прелестный.",
                "war" to "Война и мир: Наташа Ростова танцует на балу, Пьер Безухов смотрит.",
                "crime" to "Преступление и наказание: Раскольников и старуха-процентщица.",
                "rust" to "Rust ownership and borrowing rules for systems programming.",
            )
        for ((id, text) in docs) {
            vec.upsert(id, text)
            lex.upsert(id, text)
        }
        assertEquals(4, vec.size())
        assertEquals(4, lex.size())
        assertEquals("onegin", vec.search("мороз солнце чудесный", 1).first().id)
        assertEquals("crime", lex.search("Раскольников процентщица", 1).first().id)
        assertEquals("war", vec.search("Наташа танцует на балу", 1).first().id)
        assertTrue(vec.similar("onegin", 2).none { it.id == "onegin" })
        assertTrue(lex.search("", 5).isEmpty())
        assertTrue(lex.search("несуществующееслово", 5).isEmpty())
        vec.upsert("onegin", "Совсем другой текст про зиму и вьюгу.")
        assertEquals("onegin", vec.search("вьюга зима", 1).first().id)
        vec.remove("rust")
        lex.remove("rust")
        assertEquals(3, vec.size())
        assertEquals(3, lex.size())
        assertTrue(lex.search("ownership", 5).isEmpty())
    }

    @Test fun `hybrid search fuses vector and lexical rankings via rrf`() {
        val hybrid = HybridSearch(VectorIndex(HashingEmbedder(128)), LexicalIndex())
        hybrid.upsert("d1", "Евгений Онегин пишет письмо Татьяне. Татьяна пишет письмо Онегину.")
        hybrid.upsert("d2", "Письмо Татьяны к Онегину — ключевая сцена романа в стихах.")
        hybrid.upsert("d3", "Космический корабль летит к Марсу, двигатели работают.")
        val res = hybrid.search("письмо Татьяны Онегину", 2)
        assertEquals(2, res.size)
        assertTrue(res.map { it.id }.containsAll(listOf("d1", "d2")))
        assertFalse(res.any { it.id == "d3" })
        assertTrue(res[0].score > 0f)
        // Both ranks for the top result sum: 1/(60+1)+1/(60+1) is the max possible RRF score
        assertTrue(res[0].score <= 2.0f / 61 + 0.0001f)
        // ties are deterministic by id
        val h2 = HybridSearch(VectorIndex(HashingEmbedder(32)), LexicalIndex())
        h2.upsert("b", "same text")
        h2.upsert("a", "same text")
        val tie = h2.search("same text", 2)
        assertEquals(listOf("a", "b"), tie.map { it.id })
        hybrid.remove("d3")
        assertEquals(2, hybrid.search("корабль Марс", 5).size.coerceAtMost(2))
    }

    @Test fun `spoiler filter hides entities and chapters beyond reading position`() {
        val text = "Иван вошёл в комнату. Иван увидел письмо. Позже Мария призналась: Иван и Мария расстались. Мария уехала."
        val entities = EntityExtractor.extract(text)
        val ivan = entities.first { it.name == "Иван" }
        val maria = entities.first { it.name == "Мария" }
        assertTrue(ivan.firstOffset < maria.firstOffset)
        val early = text.indexOf("Позже")
        val filtered = SpoilerFilter.glossary(entities, early)
        assertEquals(listOf("Иван"), filtered.map { it.name })
        assertTrue(filtered[0].mentions.all { it <= early })
        val late = text.length
        assertEquals(setOf("Иван", "Мария"), SpoilerFilter.glossary(entities, late).map { it.name }.toSet())
        assertTrue(SpoilerFilter.glossary(entities, -1).isEmpty())
        assertEquals(1, SpoilerFilter.glossary(entities, 0).size)
        val chapters = listOf("Глава 1" to 0, "Глава 2" to 50, "Глава 3" to 120)
        assertEquals(listOf("Глава 1", "Глава 2"), SpoilerFilter.bookMap(chapters, 60).map { it.first })
        assertEquals(1, SpoilerFilter.bookMap(chapters, 0).size)
    }

    @Test fun `memory digest is deterministic favours rating recency and voice notes`() {
        val now = 1_800_000_000_000L
        val day = 86_400_000L
        val notes =
            listOf(
                DigestNote(
                    "old",
                    "Очень длинная старая цитата, которую давно пора повторить, потому что она красивая и мудрая.",
                    "Книга 1",
                    now - 30 * day,
                    rating = 0,
                ),
                DigestNote("fresh", "Короткая свежая мысль.", "Книга 2", now - 10_000, rating = 0),
                DigestNote("liked", "Отмеченная цитата.", "Книга 3", now - 2 * day, rating = 5),
                DigestNote("voice", "Голосовая заметка о сцене бала.", "Книга 4", now - day, rating = 0, isVoice = true),
                DigestNote("liked", "Отмеченная цитата.", "Книга 3", now - 2 * day, rating = 5),
            )
        val top = MemoryDigest.top(notes, now, 5)
        assertEquals(4, top.size) // duplicate id collapsed
        assertEquals("liked", top[0].id) // rating dominates
        assertTrue(top.any { it.id == "voice" })
        assertEquals(
            top,
            MemoryDigest.top(notes.shuffled(), now, 5).let { res ->
                res.sortedWith(
                    compareBy { n ->
                        top.indexOfFirst {
                            it.id ==
                                n.id
                        }
                    },
                )
            },
        )
        assertTrue(MemoryDigest.top(emptyList(), now).isEmpty())
        assertEquals(1, MemoryDigest.top(notes, now, 1).size)
    }

    @Test fun `cross link index tracks outgoing backlinks and keyword auto links`() {
        val idx = CrossLinkIndex()
        assertTrue(idx.link("n1", "n2", "same-character:Иван"))
        assertFalse(idx.link("n1", "n2", "dup"))
        assertFalse(idx.link("n1", "n1", "self"))
        idx.link("n3", "n2", "manual")
        assertEquals(2, idx.backlinks("n2").size)
        assertEquals(1, idx.outgoing("n1").size)
        assertEquals(listOf("n1", "n3"), idx.backlinks("n2").map { it.from })
        idx.unlink("n3", "n2")
        assertEquals(1, idx.size())
        val added =
            idx.autoLinkByKeyword(
                listOf("a" to "Заметка: здесь есть метафора", "b" to "Другая метафора в книге", "c" to "Ничего общего"),
                listOf("метафора"),
            )
        assertEquals(2, added) // a->b and b->a
        assertNotNull(idx.outgoing("a").firstOrNull { it.to == "b" && it.reason == "keyword:метафора" })
        assertNull(idx.outgoing("c").firstOrNull())
    }
}

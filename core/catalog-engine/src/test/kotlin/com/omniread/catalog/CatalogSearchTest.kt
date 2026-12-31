package com.omniread.catalog

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CatalogSearchTest {
    private val source =
        LegadoSourceParser.parse(
            """
            {"bookSourceName":"Gutenberg","bookSourceUrl":"https://www.gutenberg.org","searchUrl":"https://www.gutenberg.org/ebooks/search/?query={{key}}",
             "ruleSearch":{"bookList":"li.book-listing","name":"span.title","author":"span.subtitle","bookUrl":"a@href","coverUrl":"img@src"}}
            """.trimIndent(),
        )

    @Test fun `legado search splits blocks and resolves relative urls`() {
        val html =
            """
            <html><body><ul>
              <li class="book-listing"><a href="/ebooks/1342"><img src="/cache/1342.jpg"/><span class="title">Pride and Prejudice</span><span class="subtitle">Austen, Jane</span></a></li>
              <li class="book-listing other"><a href="https://example.org/ebooks/84"><span class="title">Frankenstein; Or, The Modern Prometheus</span><span class="subtitle">Shelley, Mary</span></a></li>
              <li class="ad"><a href="/promo"><span class="title">Promo</span></a></li>
            </ul></body></html>
            """.trimIndent()
        val results = LegadoRuleEngine.search(html, source)
        assertEquals(2, results.size)
        assertEquals("Pride and Prejudice", results[0].name)
        assertEquals("Austen, Jane", results[0].author)
        assertEquals("https://www.gutenberg.org/ebooks/1342", results[0].bookUrl)
        assertEquals("https://www.gutenberg.org/cache/1342.jpg", results[0].coverUrl)
        assertEquals("Gutenberg", results[0].sourceName)
        assertEquals("Frankenstein; Or, The Modern Prometheus", results[1].name)
        assertEquals("https://example.org/ebooks/84", results[1].bookUrl)
    }

    @Test fun `legado search handles empty html and missing rules`() {
        assertTrue(LegadoRuleEngine.search("<html></html>", source).isEmpty())
        val minimal =
            LegadoSourceParser.parse(
                """{"bookSourceName":"Min","bookSourceUrl":"https://x.test/","searchUrl":"https://x.test/?q={{key}}","ruleSearch":{"bookList":"li","name":"a","bookUrl":"a@href"}}""",
            )
        val res = LegadoRuleEngine.search("""<ul><li><a href="/b/1">Book One</a></li><li><a href="/b/2">Book Two</a></li></ul>""", minimal)
        assertEquals(listOf("Book One", "Book Two"), res.map { it.name })
        assertEquals("https://x.test/b/1", res[0].bookUrl)
    }
}

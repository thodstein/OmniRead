package com.omniread.quote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QuoteCardsTest {
    private val request =
        QuoteCardRequest(
            quote = "Мороз и солнце; день чудесный! Ещё ты дремлешь, друг прелестный — пора, красавица, проснись.",
            bookTitle = "Евгений Онегин",
            author = "Александр Пушкин",
        )

    @Test fun `wrap text respects max chars and paragraphs`() {
        val lines = QuoteCardStudio.wrapText("один два три четыре пять\n\nшесть семь", 9)
        assertTrue(lines.all { it.length <= 9 || !it.contains(' ') })
        assertEquals("один два", lines.first())
        assertTrue(lines.contains(""))
        assertEquals(listOf(""), QuoteCardStudio.wrapText("   ", 5).ifEmpty { listOf("") })
        assertEquals(listOf("слово"), QuoteCardStudio.wrapText("слово", 20))
    }

    @Test fun `svg card has editorial frame theme colors and escaped text`() {
        val svg = QuoteCardStudio.renderSvg(request.copy(quote = "Он сказал: <привет> & \"пока\" 'ok'"))
        assertTrue(svg.startsWith("<?xml"))
        assertTrue(svg.contains("width=\"1080\" height=\"1350\""))
        assertTrue(svg.contains("fill=\"${CardThemes.PAPER.background}\""))
        assertTrue(svg.contains("stroke=\"${CardThemes.PAPER.frame}\""))
        assertTrue(svg.contains("&lt;привет&gt;"))
        assertTrue(svg.contains("&amp;"))
        assertTrue(svg.contains("&quot;пока&quot;"))
        assertTrue(svg.contains("&apos;ok&apos;"))
        assertFalse(svg.contains("<привет>"))
        assertTrue(svg.contains("Александр Пушкин · Евгений Онегин"))
        assertTrue(svg.contains("OMNIREAD"))
        assertTrue(QuoteCardStudio.renderSvg(request).contains("textLength="))
    }

    @Test fun `eink theme is strictly monochrome and brand can be hidden`() {
        val svg = QuoteCardStudio.renderSvg(request.copy(theme = CardThemes.EINK, showBrand = false))
        val colors = Regex("#[0-9A-Fa-f]{6}").findAll(svg).map { it.value.uppercase() }.toSet()
        assertTrue(colors.all { it == "#FFFFFF" || it == "#000000" })
        assertFalse(svg.contains("OMNIREAD</text>"))
        assertEquals(1080, Regex("width=\"(\\d+)\"").find(svg)!!.groupValues[1].toInt())
    }

    @Test fun `long quotes shrink font size and empty quotes stay safe`() {
        val long = request.copy(quote = "Очень длинная цитата. ".repeat(40))
        val shrunk = QuoteCardStudio.fitFontSize(long)
        assertTrue(shrunk < request.fontSize && shrunk >= 24)
        val svg = QuoteCardStudio.renderSvg(long)
        assertTrue(svg.contains("font-size=\"$shrunk\""))
        val empty = QuoteCardStudio.renderSvg(request.copy(quote = "   ", bookTitle = ""))
        assertTrue(empty.contains("…"))
        assertTrue(QuoteCardStudio.charsPerLine(request) in 8..200)
    }

    @Test fun `file name and share text are sanitized`() {
        val name = QuoteCardStudio.fileName(QuoteCardRequest("x", "Война и мир / Том I", "Л. Н. Толстой", CardThemes.NIGHT))
        assertEquals("omniread-война-и-мир-том-i-л-н-толстой-night.svg", name)
        val text = QuoteCardStudio.plainText(request)
        assertTrue(text.contains("«Мороз и солнце"))
        assertTrue(text.contains("Александр Пушкин, «Евгений Онегин»"))
        assertTrue(QuoteCardStudio.xmlEscape("a&b<c>\"d\"'e'") == "a&amp;b&lt;c&gt;&quot;d&quot;&apos;e&apos;")
    }
}

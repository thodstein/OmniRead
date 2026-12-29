package com.omniread.quote

import java.util.Locale

/**
 * Quote Cards Studio (feature #30): vector SVG quote cards in Editorial Book Design styles.
 * Pure JVM so cards can be generated offline in tests and rendered/shared on Android without bitmap fonts.
 */
data class CardTheme(
    val id: String,
    val background: String,
    val ink: String,
    val muted: String,
    val accent: String,
    val frame: String,
)

object CardThemes {
    val PAPER = CardTheme("paper", "#F7F3EA", "#1C1917", "#6B625A", "#8C2F1B", "#D9CFC0")
    val NIGHT = CardTheme("night", "#12110F", "#F2EDE4", "#A39A8E", "#C96F4A", "#3A352F")
    val SEPIA = CardTheme("sepia", "#EFE3CC", "#3B2A1A", "#7A6246", "#8C2F1B", "#C9B48D")
    val EINK = CardTheme("eink", "#FFFFFF", "#000000", "#000000", "#000000", "#000000")
    val FOREST = CardTheme("forest", "#1F2A24", "#F1EBDD", "#A8B5A4", "#D7B46A", "#42574A")
    val ALL = listOf(PAPER, NIGHT, SEPIA, EINK, FOREST)
}

data class QuoteCardRequest(
    val quote: String,
    val bookTitle: String,
    val author: String = "",
    val theme: CardTheme = CardThemes.PAPER,
    val width: Int = 1080,
    val height: Int = 1350,
    val brand: String = "OmniRead",
    val showBrand: Boolean = true,
    val fontSize: Int = 56,
)

object QuoteCardStudio {
    private const val MAX_QUOTE_CHARS = 480

    fun xmlEscape(s: String): String =
        s
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&apos;")

    /** Greedy word wrap by visible characters; keeps long words intact and preserves paragraph breaks. */
    fun wrapText(
        text: String,
        maxChars: Int,
    ): List<String> {
        require(maxChars > 0) { "maxChars must be positive" }
        val out = ArrayList<String>()
        for (paragraph in text.replace("\r\n", "\n").split('\n')) {
            val words = paragraph.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
            if (words.isEmpty()) {
                if (out.isNotEmpty() && out.last().isNotEmpty()) out += ""
                continue
            }
            val line = StringBuilder()
            for (word in words) {
                when {
                    line.isEmpty() -> line.append(word)
                    line.length + 1 + word.length <= maxChars -> line.append(' ').append(word)
                    else -> {
                        out += line.toString()
                        line.setLength(0)
                        line.append(word)
                    }
                }
            }
            if (line.isNotEmpty()) out += line.toString()
        }
        return out.dropWhile { it.isEmpty() }.dropLastWhile { it.isEmpty() }
    }

    fun charsPerLine(req: QuoteCardRequest): Int = (req.width * 0.78 / (req.fontSize * 0.54)).toInt().coerceAtLeast(8)

    fun lineHeight(req: QuoteCardRequest): Int = (req.fontSize * 1.42).toInt()

    /** Picks a font size that keeps the wrapped quote inside the card's safe area. */
    fun fitFontSize(req: QuoteCardRequest): Int {
        var size = req.fontSize.coerceAtLeast(24)
        while (size > 24) {
            val test = req.copy(fontSize = size)
            val lines = wrapText(req.quote.trim().take(MAX_QUOTE_CHARS), charsPerLine(test))
            if (lines.size * lineHeight(test) <= (req.height * 0.58).toInt()) return size
            size -= 2
        }
        return 24
    }

    fun renderSvg(input: QuoteCardRequest): String {
        val req =
            input.copy(
                quote =
                    input.quote
                        .trim()
                        .ifEmpty { "…" }
                        .take(MAX_QUOTE_CHARS),
            )
        val t = req.theme
        val fontSize = fitFontSize(req)
        val sized = req.copy(fontSize = fontSize)
        val lines = wrapText(req.quote, charsPerLine(sized))
        val lh = lineHeight(sized)
        val pad = (req.width * 0.11).toInt()
        val quoteTop = (req.height * 0.24).toInt()
        val serif = "Georgia, 'PT Serif', Literata, 'Times New Roman', serif"
        val sans = "'Atkinson Hyperlegible', 'JetBrains Mono', sans-serif"
        val sb = StringBuilder()
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        sb.append(
            "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"${req.width}\" height=\"${req.height}\" viewBox=\"0 0 ${req.width} ${req.height}\" role=\"img\" aria-label=\"Quote card\">\n",
        )
        sb.append("  <title>${xmlEscape(req.bookTitle)}</title>\n")
        sb.append("  <rect width=\"${req.width}\" height=\"${req.height}\" fill=\"${t.background}\"/>\n")
        val frameInset = 36
        sb.append(
            "  <rect x=\"$frameInset\" y=\"$frameInset\" width=\"${req.width - frameInset * 2}\" height=\"${req.height - frameInset * 2}\" fill=\"none\" stroke=\"${t.frame}\" stroke-width=\"2\"/>\n",
        )
        sb.append("  <rect x=\"$pad\" y=\"${pad + 12}\" width=\"72\" height=\"4\" fill=\"${t.accent}\"/>\n")
        sb.append(
            "  <text x=\"$pad\" y=\"${quoteTop - lh}\" font-family=\"$serif\" font-size=\"${fontSize * 3}\" fill=\"${t.accent}\" opacity=\"0.35\">“</text>\n",
        )
        sb.append("  <g font-family=\"$serif\" font-size=\"$fontSize\" fill=\"${t.ink}\">\n")
        lines.forEachIndexed { i, line ->
            val y = quoteTop + i * lh + fontSize
            if (line.isNotEmpty()) {
                val words = line.count { it == ' ' } + 1
                val justify =
                    if (i < lines.size - 1 &&
                        words > 1
                    ) {
                        " textLength=\"${(req.width - pad * 2) * 0.92}\" lengthAdjust=\"spacing\""
                    } else {
                        ""
                    }
                sb.append("    <text x=\"$pad\" y=\"$y\"$justify>${xmlEscape(line)}</text>\n")
            }
        }
        sb.append("  </g>\n")
        val footerY = req.height - pad - 26
        sb.append(
            "  <line x1=\"$pad\" y1=\"${footerY - 44}\" x2=\"${pad + 64}\" y2=\"${footerY - 44}\" stroke=\"${t.accent}\" stroke-width=\"2\"/>\n",
        )
        val authorLine = if (req.author.isBlank()) req.bookTitle else "${req.author} · ${req.bookTitle}"
        val footerSpace = req.width - pad * 2 - if (req.showBrand) 190 else 0
        val maxFooter = (footerSpace / (26 * 0.55)).toInt().coerceAtLeast(12)
        sb.append(
            "  <text x=\"$pad\" y=\"$footerY\" font-family=\"$sans\" font-size=\"26\" fill=\"${t.ink}\">${xmlEscape(
                authorLine.take(maxFooter),
            )}</text>\n",
        )
        if (req.showBrand) {
            sb.append(
                "  <text x=\"${req.width - pad}\" y=\"$footerY\" text-anchor=\"end\" font-family=\"$sans\" font-size=\"22\" letter-spacing=\"2\" fill=\"${t.muted}\">${xmlEscape(
                    req.brand.uppercase(Locale.ROOT),
                )}</text>\n",
            )
        }
        sb.append("</svg>\n")
        return sb.toString()
    }

    fun fileName(req: QuoteCardRequest): String {
        val slug =
            (req.bookTitle + " " + req.author)
                .lowercase(Locale.ROOT)
                .replace(Regex("[^\\p{L}\\p{N}]+"), "-")
                .trim('-')
                .take(40)
                .ifEmpty { "quote" }
        return "omniread-$slug-${req.theme.id}.svg"
    }

    fun plainText(req: QuoteCardRequest): String =
        "«${req.quote.trim()}»\n— ${req.author.ifBlank { "Автор" }}, «${req.bookTitle}»\n\nOmniRead"
}
